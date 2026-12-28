package service

import bybit.ByBitService
import bybit_model.{ LlmAdviceLast, LlmAdviceTradeLogInsert, TradeConfig }
import postgresql.{ DictChanges, DictEvent }
import zio.http.Client
import zio.{ durationInt, Ref, Semaphore, ZEnvironment, ZIO, ZLayer }

import java.sql.{ SQLException, Timestamp }
import javax.sql.DataSource

/**
 * Automatic futures trading on new LLM advice.
 *
 * Holds two in-memory Refs: the current data.trade_config row and the latest advice of the configured prompt. Listens
 * to trade_config changes (bb_dict_changed) and applies leverage only while trading is enabled. On each new advice of
 * the configured prompt it updates the advice Ref and, for buy/sell, asynchronously runs the trading checks (prompt
 * enabled, latest advice, no open positions, no previous trade log row) and opens a Market order with TP/SL.
 */
trait FuturesTraderService {
  def start: ZIO[DataSource with Client, Nothing, Unit]
  def onNewAdvice(
    adviceId: Int,
    promptId: Int,
    advice: String,
    adviceText: String
  ): ZIO[DataSource with Client, Nothing, Unit]
}

final class FuturesTraderServiceLive(
  db: DatabaseService,
  dc: DictChanges,
  bybit: ByBitService,
  configRef: Ref[Option[TradeConfig]],
  adviceRef: Ref[Option[LlmAdviceLast]],
  appliedLeverageRef: Ref[Option[(String, Int)]],
  tradingSemaphore: Semaphore
) extends FuturesTraderService {

  import FuturesTradeLogic._

  private val changeTables = Set("trade_config")

  private def withDs[A](ds: DataSource)(eff: ZIO[DataSource, SQLException, A]): ZIO[Any, SQLException, A] =
    eff.provideEnvironment(ZEnvironment(ds))

  private def refreshLastAdvice(ds: DataSource, promptId: Int): ZIO[Any, SQLException, Unit] =
    withDs(ds)(db.getLastLlmAdvice(promptId)).flatMap(adviceRef.set)

  /**
   * Ensures leverage of the current symbol/leverage pair is applied on Bybit. Fails if `set-leverage` fails so callers
   * can decide whether to log only (config reload) or abort an order attempt.
   */
  private def ensureLeverage(cfg: TradeConfig): ZIO[Client, Throwable, Unit] =
    appliedLeverageRef.get.flatMap {
      case Some((symbol, leverage)) if symbol == cfg.symbol && leverage == cfg.leverage => ZIO.unit
      case _                                                                            =>
        ZIO
          .scoped(bybit.setLeverage(cfg.symbol, cfg.leverage))
          .tapBoth(
            err =>
              appliedLeverageRef.set(None) *>
                ZIO.logError(s"Futures trader: setLeverage(${cfg.symbol}, ${cfg.leverage}) failed: ${err.getMessage}"),
            _ =>
              appliedLeverageRef.set(Some((cfg.symbol, cfg.leverage))) *>
                ZIO.logInfo(s"Futures trader: leverage set to ${cfg.leverage} for ${cfg.symbol}")
          )
    }

  private val OpenOrderIdPrefix = "OK orderId="

  private def parseOpenOrderId(res: String): Option[String] =
    Option(res)
      .map(_.trim)
      .filter(_.startsWith(OpenOrderIdPrefix))
      .map(_.stripPrefix(OpenOrderIdPrefix).trim)
      .filter(_.nonEmpty)

  private def tradeLog(
    cfg: TradeConfig,
    adviceId: Int,
    side: String,
    prepared: Option[PreparedOrder],
    res: String
  ): LlmAdviceTradeLogInsert =
    LlmAdviceTradeLogInsert(
      id = 0L,
      idLlmAdvice = adviceId,
      symbol = cfg.symbol,
      category = "linear",
      side = side,
      orderType = "Market",
      qtyBasic = prepared.map(_.qtyBasic),
      qtyUsdt = Some(cfg.volumeUsdt),
      takeProfit = prepared.map(p => formatNumber(p.takeProfit)),
      stopLoss = prepared.map(p => formatNumber(p.stopLoss)),
      tpTriggerBy = Some("MarkPrice"),
      slTriggerBy = Some("MarkPrice"),
      tpOrderType = Some("Market"),
      slOrderType = Some("Market"),
      res = res,
      openOrderId = parseOpenOrderId(res)
    )

  private def saveTradeLog(ds: DataSource, row: LlmAdviceTradeLogInsert): ZIO[Any, Nothing, Unit] =
    withDs(ds)(db.insertLlmAdviceTradeLog(row))
      .catchAll(e =>
        ZIO.logError(s"Futures trader: cannot save trade log for advice ${row.idLlmAdvice}: ${e.getMessage}")
      )

  /**
   * Prepares and sends one Market order. Once the advice passed the candidate checks, any failure is recorded in
   * llm_advice_trade_log with res=ERROR (and never retried because of unique(id_llm_advice)).
   */
  private def openPosition(
    ds: DataSource,
    cfg: TradeConfig,
    adviceId: Int,
    side: String
  ): ZIO[Client, Throwable, Unit] =
    for {
      preparedRef <- Ref.make[Option[PreparedOrder]](None)
      result      <- (for {
        priceOpt <- withDs(ds)(db.getLastFuturesPrice(cfg.symbol, PriceMaxAgeMinutes))
        price    <- ZIO
          .fromOption(priceOpt)
          .orElseFail(
            new RuntimeException(
              s"No fresh price for ${cfg.symbol} (max age $PriceMaxAgeMinutes min)"
            )
          )
        info     <- ZIO.scoped(bybit.getInstrumentsInfo(cfg.symbol))
        filters  <- ZIO.fromEither(parseFilters(info)).mapError(new RuntimeException(_))
        prepared <- ZIO.fromEither(prepareOrder(cfg, side, price, filters)).mapError(new RuntimeException(_))
        _        <- preparedRef.set(Some(prepared))
        _        <- ensureLeverage(cfg)
        ord      <- ZIO.scoped(bybit.orderCreateFutures(prepared.request))
      } yield ord).either
      prepared    <- preparedRef.get
      _           <- result match {
        case Right(ord) =>
          saveTradeLog(ds, tradeLog(cfg, adviceId, side, prepared, s"OK orderId=${ord.result.orderId}"))
        case Left(err)  =>
          val msg = Option(err.getMessage).filter(_.nonEmpty).getOrElse(err.toString)
          ZIO.logError(s"Futures trader: order attempt for advice $adviceId failed: $msg") *>
            saveTradeLog(ds, tradeLog(cfg, adviceId, side, prepared, s"ERROR: $msg"))
      }
    } yield ()

  /** Runs checks 1-3 and, when all pass, opens the position. */
  private def openIfEnabled(
    ds: DataSource,
    cfg: TradeConfig,
    adviceId: Int,
    promptId: Int
  ): ZIO[DataSource with Client, Throwable, Unit] =
    for {
      promptEnabled <- withDs(ds)(db.isLlmPromptEnabled(promptId))
      latestOpt     <- withDs(ds)(db.getLastLlmAdvice(cfg.llmPromptFmId))
      latest         = latestOpt.filter(_.id == adviceId)
      sideOpt        = latest.flatMap(a => sideFromAdvice(a.advice))
      _             <-
        if (!promptEnabled) ZIO.logDebug(s"Futures trader: prompt $promptId is disabled, skip")
        else
          latest match {
            case None                                        =>
              ZIO.logDebug(s"Futures trader: advice $adviceId is not the latest, skip")
            case Some(a) if sideFromAdvice(a.advice).isEmpty =>
              ZIO.logDebug(s"Futures trader: latest advice '${a.advice}' is not buy/sell, skip")
            case Some(_)                                     =>
              sideOpt match {
                case None       => ZIO.unit
                case Some(side) =>
                  for {
                    alreadyLogged <- withDs(ds)(db.hasLlmAdviceTradeLog(adviceId))
                    _             <-
                      if (alreadyLogged)
                        ZIO.logDebug(
                          s"Futures trader: advice $adviceId already has a trade log, skip"
                        )
                      else
                        ZIO
                          .scoped(bybit.getPositions())
                          .foldZIO(
                            err =>
                              ZIO
                                .logError(
                                  s"Futures trader: cannot check open positions: ${err.getMessage}"
                                )
                                .as(true),
                            resp =>
                              ZIO.succeed(
                                resp.result.list.exists(_.size.exists(_ > 0))
                              )
                          )
                          .flatMap { hasOpen =>
                            if (hasOpen)
                              ZIO.logInfo(
                                "Futures trader: open position exists, skip opening"
                              )
                            else openPosition(ds, cfg, adviceId, side).unit
                          }
                  } yield ()
              }
          }
    } yield ()

  private def attemptOpen(adviceId: Int, promptId: Int): ZIO[DataSource with Client, Nothing, Unit] =
    tradingSemaphore.withPermit(
      for {
        cfgOpt <- configRef.get
        _      <- cfgOpt match {
          case Some(cfg) if cfg.isEnabled =>
            for {
              ds <- ZIO.service[DataSource]
              _  <- openIfEnabled(ds, cfg, adviceId, promptId)
                .catchAll(e => ZIO.logError(s"Futures trader: advice $adviceId processing failed: ${e.getMessage}"))
            } yield ()
          case Some(_)                    => ZIO.logDebug("Futures trader: trading disabled by trade_config")
          case None                       => ZIO.logDebug("Futures trader: trade_config is empty")
        }
      } yield ()
    )

  /**
   * Reloads data.trade_config into the Ref. When trading is enabled, syncs leverage on startup, on false->true and when
   * leverage/symbol changes; when disabled, clears the applied-leverage marker so enabling calls set-leverage again.
   */
  private def refreshConfig: ZIO[DataSource with Client, Nothing, Unit] =
    (for {
      ds        <- ZIO.service[DataSource]
      oldCfgOpt <- configRef.get
      newCfgOpt <- withDs(ds)(db.getTradeConfig)
      _         <- configRef.set(newCfgOpt)
      _         <- newCfgOpt match {
        case Some(cfg) =>
          for {
            _ <- refreshLastAdvice(ds, cfg.llmPromptFmId)
            _ <-
              if (!cfg.isEnabled)
                appliedLeverageRef.set(None) *>
                  ZIO.logInfo("Futures trader: trading disabled by trade_config")
              else {
                val needSync =
                  oldCfgOpt.forall(o => !o.isEnabled || o.leverage != cfg.leverage || o.symbol != cfg.symbol)
                ZIO.logInfo(
                  s"Futures trader config: symbol=${cfg.symbol} leverage=${cfg.leverage} " +
                    s"volume_usdt=${cfg.volumeUsdt} tp=${cfg.tpPrcnt}% sl=${cfg.slPrcnt}% " +
                    s"prompt=${cfg.llmPromptFmId}"
                ) *>
                  (if (needSync)
                     ensureLeverage(cfg)
                       .catchAll(e => ZIO.logError(s"Futures trader: leverage sync failed: ${e.getMessage}"))
                   else ZIO.unit)
              }
          } yield ()
        case None      =>
          appliedLeverageRef.set(None) *> adviceRef.set(None) *>
            ZIO.logWarning("Futures trader: data.trade_config is empty, trading is not configured")
      }
    } yield ()).catchAll(e => ZIO.logError(s"Futures trader: config reload failed: ${e.getMessage}"))

  private def tradeConfigListener: ZIO[DataSource with Client, Nothing, Unit] =
    dc.events
      .collect {
        case DictEvent.TableChanged(table) if changeTables.contains(table) => ()
        case DictEvent.Resync                                              => ()
      }
      .groupedWithin(Int.MaxValue, 3.seconds)
      .foreach(chunk => if (chunk.isEmpty) ZIO.unit else refreshConfig)

  override def start: ZIO[DataSource with Client, Nothing, Unit] =
    for {
      _ <- ZIO.logInfo("Starting futures trader")
      _ <- refreshConfig
      _ <- tradeConfigListener.forkDaemon
    } yield ()

  override def onNewAdvice(
    adviceId: Int,
    promptId: Int,
    advice: String,
    adviceText: String
  ): ZIO[DataSource with Client, Nothing, Unit] =
    for {
      cfgOpt <- configRef.get
      _      <- cfgOpt match {
        case Some(cfg) if cfg.llmPromptFmId == promptId =>
          for {
            _ <- adviceRef.set(
              Some(
                LlmAdviceLast(
                  id = adviceId,
                  llmPromptFmId = promptId,
                  tsDb = new Timestamp(System.currentTimeMillis()),
                  advice = advice,
                  adviceText = adviceText
                )
              )
            )
            _ <- sideFromAdvice(advice) match {
              case Some(_) =>
                attemptOpen(adviceId, promptId).forkDaemon.unit
              case None    =>
                ZIO.logDebug(s"Futures trader: advice '$advice' is not buy/sell, no trade")
            }
          } yield ()
        case _                                          =>
          ZIO.logDebug(
            s"Futures trader: ignoring advice $adviceId for prompt $promptId (not configured prompt)"
          )
      }
    } yield ()
}

object FuturesTraderService {
  val live: ZLayer[DatabaseService with DictChanges with ByBitService, Nothing, FuturesTraderService] =
    ZLayer.fromZIO {
      for {
        db                 <- ZIO.service[DatabaseService]
        dc                 <- ZIO.service[DictChanges]
        bybit              <- ZIO.service[ByBitService]
        configRef          <- Ref.make[Option[TradeConfig]](None)
        adviceRef          <- Ref.make[Option[LlmAdviceLast]](None)
        appliedLeverageRef <- Ref.make[Option[(String, Int)]](None)
        semaphore          <- Semaphore.make(1)
      } yield new FuturesTraderServiceLive(db, dc, bybit, configRef, adviceRef, appliedLeverageRef, semaphore)
    }
}
