package postgresql

import bybit_model.Types.{ AdviceId, IntervalIntMins, SymbolId }
import service.DatabaseService
import bybit_model.{
  AdminAlert,
  Advice,
  AdviceInsert,
  AdviceMeta,
  AdviceToUser,
  ApiRespWalletBalance,
  CandleInsert,
  Coin,
  CommonWalletBalance,
  CurrentCandle,
  DbUser,
  ErrorLog,
  FuturesClosedDailyStat,
  FuturesDataResult,
  FuturesDataRow,
  FuturesHeavySymbolRow,
  FuturesMetrics,
  FuturesMetricsLlmRow,
  FuturesMetricsMeta,
  FuturesPositionClosedInsert,
  FuturesPositionInsert,
  FuturesPositionsConfig,
  InsertedCandle,
  Interval,
  KLine,
  KLineInsert,
  KLineTopic,
  LlmAdviceInsert,
  LlmAdviceLast,
  LlmAdviceSourceResponseInsert,
  LlmAdviceTradeLogInsert,
  LlmPrompt,
  LogLevel,
  OpenInterestInsert,
  OpenInterestResConverter,
  OpenInterestResult,
  OrderBookResConverter,
  OrderBookResult,
  OrderBookResultConverter,
  OrderBookResultInsert,
  OrderBookSnapshot,
  OrderBookSnapshotInsert,
  OrderItemInfo,
  OrderItemInfoInsert,
  PositionsNotifyConfig,
  RefAdviceMetaInterval,
  RefSymbolsIntervals,
  ReglamentLog,
  ReglamentMetaRow,
  ReglamentRow,
  Symbol,
  SymbolAdviceProc,
  SymbolFutures,
  SymbolFuturesInfoInsert,
  SymbolFuturesInfoRow,
  SymbolShort,
  SymbolSource,
  SymbolsAdviceProc,
  SymbolsBalance,
  TgCommandLog,
  TradeAdvice,
  TradeAdviceOrder,
  TradeAdviceSelect,
  TradeAdviceUpdate,
  TradeConfig,
  UsersInsert,
  ViewDeepLine,
  WalletBalanceCoinInsert,
  WalletBalanceInsert
}
import io.getquill.{ Delete, EntityQuery, Insert, Ord, Query, Quoted, Update }
import zio.{ durationInt, Ref, ZIO }
import zio._

import java.sql.{ SQLException, Timestamp }
import java.time.Instant
import java.util.concurrent.TimeoutException
import javax.sql.DataSource
import io.getquill.util.ContextLogger
import postgresql.QuillCtx.ctx

import java.time.format.DateTimeFormatter

final class PostgresqlService extends DatabaseService {

  implicit val logger: ContextLogger = new ContextLogger("quill")

  private val dbType: String = "PG"

  import QuillCtx.ctx._

  private val symbolSourceSchema = quote {
    querySchema[SymbolSource]("data.symbol")
  }

  private val symbolSchema = quote {
    querySchema[Symbol]("data.v_symbols")
  }

  private val symbolFutures = quote {
    querySchema[SymbolFutures]("data.symbol_futures")
  }

  private val symbolFuturesInfoSchema = quote {
    querySchema[SymbolFuturesInfoRow](
      "data.symbol_futures_info",
      _.idSymbol         -> "id_symbol",
      _.symbolType       -> "symbol_type",
      _.fullName         -> "full_name",
      _.underlyingTicker -> "underlying_ticker",
      _.marketRegion     -> "market_region",
      _.tsDb             -> "ts_db"
    )
  }

  private val symbolShort = quote {
    querySchema[SymbolShort]("data.symbol")
  }

  private val futuresMetricsSchema = quote {
    querySchema[FuturesMetrics]("data.futures_metrics")
  }

  private val futuresMetricsMetaSchema = quote {
    querySchema[FuturesMetricsMeta]("data.futures_metrics_meta")
  }

  private val intervalSchema = quote {
    querySchema[Interval]("data.interval")
  }

  private val adviceMetaSchema = quote {
    querySchema[AdviceMeta]("data.advice_meta")
  }

  private val refAdviceMetaIntervalSchema = quote {
    querySchema[RefAdviceMetaInterval]("data.ref_advice_meta_interval")
  }

  private val coinSchema = quote {
    querySchema[Coin]("data.coin")
  }

  private val LogLevelSchema = quote {
    querySchema[LogLevel]("data.log_level")
  }

  private val refSymbolsIntervalsSchema = quote {
    querySchema[RefSymbolsIntervals]("data.ref_symbols_intervals")
  }

  private val FuturesDataRowSchema = quote {
    querySchema[FuturesDataRow](
      "data.futures_data",
      _.idSymbol            -> "id_symbol",
      _.lastPrice           -> "last_price",
      _.indexPrice          -> "index_price",
      _.markPrice           -> "mark_price",
      _.prevPrice24h        -> "prev_price_24h",
      _.price24hPcnt        -> "price_24h_pcnt",
      _.highPrice24h        -> "high_price_24h",
      _.lowPrice24h         -> "low_price_24h",
      _.prevPrice1h         -> "prev_price_1h",
      _.openInterest        -> "open_interest",
      _.openInterestValue   -> "open_interest_value",
      _.turnover24h         -> "turnover_24h",
      _.volume24h           -> "volume_24h",
      _.fundingRate         -> "funding_rate",
      _.nextFundingTime     -> "next_funding_time",
      _.ask1Size            -> "ask1_size",
      _.bid1Price           -> "bid1_price",
      _.ask1Price           -> "ask1_price",
      _.bid1Size            -> "bid1_size",
      _.fundingIntervalHour -> "funding_interval_hour",
      _.fundingCap          -> "funding_cap"
    )
  }

  private val FuturesDataObservedRowSchema = quote {
    querySchema[FuturesDataRow](
      "data.futures_data_observed",
      _.idSymbol            -> "id_symbol",
      _.lastPrice           -> "last_price",
      _.indexPrice          -> "index_price",
      _.markPrice           -> "mark_price",
      _.prevPrice24h        -> "prev_price_24h",
      _.price24hPcnt        -> "price_24h_pcnt",
      _.highPrice24h        -> "high_price_24h",
      _.lowPrice24h         -> "low_price_24h",
      _.prevPrice1h         -> "prev_price_1h",
      _.openInterest        -> "open_interest",
      _.openInterestValue   -> "open_interest_value",
      _.turnover24h         -> "turnover_24h",
      _.volume24h           -> "volume_24h",
      _.fundingRate         -> "funding_rate",
      _.nextFundingTime     -> "next_funding_time",
      _.ask1Size            -> "ask1_size",
      _.bid1Price           -> "bid1_price",
      _.ask1Price           -> "ask1_price",
      _.bid1Size            -> "bid1_size",
      _.fundingIntervalHour -> "funding_interval_hour",
      _.fundingCap          -> "funding_cap"
    )
  }

  private val orderBookSnapshotSchema = quote {
    querySchema[OrderBookSnapshot](
      "data.order_book_snapshot",
      _.id        -> "id",
      _.id_symbol -> "id_symbol",
      _.ts_db     -> "ts_db",
      _.ts_bybit  -> "ts_bybit"
    )
  }

  private val orderBookResultInsertSchema = quote {
    querySchema[OrderBookResultInsert](
      "data.order_book",
      _.id_snapshot -> "id_snapshot",
      _.side        -> "side",
      _.price       -> "price",
      _.amount      -> "amount"
    )
  }

  private val openInterestInsertSchema = quote {
    querySchema[OpenInterestInsert](
      "data.open_interest",
      _.id_symbol -> "id_symbol",
      _.ts_bybit  -> "ts_bybit",
      _.oi        -> "oi"
    )
  }

  private val tradeAdviceSchema = quote {
    querySchema[TradeAdviceSelect](
      "data.v_trade_advice",
      _.trade_advice_id       -> "trade_advice_id",
      _.id_symbol             -> "id_symbol",
      _.category              -> "category",
      _.symbol                -> "symbol",
      _.isLeverage            -> "isleverage",
      _.side                  -> "side",
      _.orderType             -> "ordertype",
      _.qty                   -> "qty",
      _.marketUnit            -> "marketunit",
      _.slippageToleranceType -> "slippagetolerancetype",
      _.slippageTolerance     -> "slippagetolerance"
    )
  }

  private val tradeAdviceUpdateSchema = quote {
    querySchema[TradeAdviceUpdate](
      "data.trade_advice",
      _.id       -> "id",
      _.is_taken -> "is_taken",
      _.taken_ts -> "taken_ts"
    )
  }

  private val TradeAdviceOrderSchema = quote {
    querySchema[TradeAdviceOrder](
      "data.trade_advice_order",
      _.orderId         -> "orderId",
      _.id_trade_advice -> "id_trade_advice",
      _.ts_bybit        -> "ts_bybit"
    )
  }

  private val CandleSchema = quote {
    querySchema[CandleInsert](
      "data.candle",
      _.id         -> "id",
      _.id_symbol  -> "id_symbol",
      _.start_ts   -> "start_ts",
      _.end_ts     -> "end_ts",
      _.c_interval -> "c_interval",
      _.o          -> "o",
      _.h          -> "h",
      _.l          -> "l",
      _.c          -> "c",
      _.v          -> "v"
    )
  }

  private val KLineSchema = quote {
    querySchema[KLineInsert](
      "data.kline",
      _.id_candle -> "id_candle",
      _.start_ts  -> "start_ts",
      _.end_ts    -> "end_ts",
      _.o         -> "o",
      _.h         -> "h",
      _.l         -> "l",
      _.c         -> "c",
      _.v         -> "v"
    )
  }

  private val WalletBalanceSchema = quote {
    querySchema[WalletBalanceInsert](
      "data.wallet_balance",
      _.id                    -> "id",
      _.totalEquity           -> "totalEquity",
      _.totalInitialMargin    -> "totalInitialMargin",
      _.totalAvailableBalance -> "totalAvailableBalance",
      _.totalWalletBalance    -> "totalWalletBalance",
      _.ts_bybit              -> "ts_bybit"
    )
  }

  private val WalletBalanceCoinSchema = quote {
    querySchema[WalletBalanceCoinInsert](
      "data.wallet_balance_coin",
      _.id_wallet_balance -> "id_wallet_balance",
      _.id_coin           -> "id_coin",
      _.equity            -> "equity",
      _.usdValue          -> "usdValue",
      _.cumRealisedPnl    -> "cumRealisedPnl"
    )
  }

  private val OrderItemInfoSchema = quote {
    querySchema[OrderItemInfoInsert](
      "data.bb_order",
      _.orderId               -> "orderId",
      _.orderLinkId           -> "orderLinkId",
      _.symbol                -> "symbol",
      _.price                 -> "price",
      _.qty                   -> "qty",
      _.side                  -> "side",
      _.isLeverage            -> "isLeverage",
      _.orderStatus           -> "orderStatus",
      _.cancelType            -> "cancelType",
      _.rejectReason          -> "rejectReason",
      _.avgPrice              -> "avgPrice",
      _.cumExecFee            -> "cumExecFee",
      _.slippageToleranceType -> "slippageToleranceType",
      _.marketUnit            -> "marketUnit",
      _.slippageTolerance     -> "slippageTolerance"
    )
  }

  private val ErrorLogSchema = quote {
    querySchema[ErrorLog](
      "data.common_log",
      _.id_loglevel -> "id_log_level",
      _.bb_module   -> "module",
      _.bb_action   -> "action",
      _.error_class -> "error_class",
      _.msg         -> "msg",
      _.for_admin   -> "for_admin"
    )
  }

  private val adviceSchema = quote {
    querySchema[Advice](
      "data.advice",
      _.adviser_id -> "adviser_id",
      _.id_candle  -> "id_candle",
      _.id_symbol  -> "id_symbol",
      _.ts_db      -> "ts_db",
      _.start_ts   -> "start_ts",
      _.end_ts     -> "end_ts",
      _.c_interval -> "c_interval",
      _.o          -> "o",
      _.h          -> "h",
      _.l          -> "l",
      _.c          -> "c",
      _.v          -> "v",
      _.advice     -> "advice"
    )
  }

  private val adviceInsertSchema = quote {
    querySchema[AdviceInsert](
      "data.advice",
      _.id         -> "id",
      _.adviser_id -> "adviser_id",
      _.id_candle  -> "id_candle",
      _.id_symbol  -> "id_symbol",
      _.ts_db      -> "ts_db",
      _.start_ts   -> "start_ts",
      _.end_ts     -> "end_ts",
      _.c_interval -> "c_interval",
      _.o          -> "o",
      _.h          -> "h",
      _.l          -> "l",
      _.c          -> "c",
      _.v          -> "v",
      _.advice     -> "advice"
    )
  }

  private val InsertedCandle = quote {
    querySchema[InsertedCandle](
      "data.candle",
      _.id         -> "id",
      _.id_symbol  -> "id_symbol",
      _.ts_db      -> "ts_db",
      _.start_ts   -> "start_ts",
      _.end_ts     -> "end_ts",
      _.c_interval -> "c_interval",
      _.o          -> "o",
      _.h          -> "h",
      _.l          -> "l",
      _.c          -> "c",
      _.v          -> "v"
    )
  }

  private val futuresDataInsertSchema = quote {
    querySchema[FuturesDataRow](
      "data.futures_data",
      _.idSymbol            -> "id_symbol",
      _.lastPrice           -> "last_price",
      _.indexPrice          -> "index_price",
      _.markPrice           -> "mark_price",
      _.prevPrice24h        -> "prev_price_24h",
      _.price24hPcnt        -> "price_24h_pcnt",
      _.highPrice24h        -> "high_price_24h",
      _.lowPrice24h         -> "low_price_24h",
      _.prevPrice1h         -> "prev_price_1h",
      _.openInterest        -> "open_interest",
      _.openInterestValue   -> "open_interest_value",
      _.turnover24h         -> "turnover_24h",
      _.volume24h           -> "volume_24h",
      _.fundingRate         -> "funding_rate",
      _.nextFundingTime     -> "next_funding_time",
      _.ask1Size            -> "ask1_size",
      _.bid1Price           -> "bid1_price",
      _.ask1Price           -> "ask1_price",
      _.bid1Size            -> "bid1_size",
      _.fundingIntervalHour -> "funding_interval_hour",
      _.fundingCap          -> "funding_cap"
    )
  }

  private val reglamentMetaSchema = quote {
    querySchema[ReglamentMetaRow](
      "data.reglament_meta",
      _.id         -> "id",
      _.table_name -> "table_name",
      _.ts_column  -> "ts_column",
      _.keep_days  -> "keep_days",
      _.enabled    -> "enabled"
    ).filter(_.enabled)
  }

  val reglamentLogSchema = quote {
    querySchema[ReglamentLog](
      "data.reglament_log",
      _.id           -> "id",
      _.id_reglament -> "id_reglament",
      _.end_ts       -> "end_ts",
      _.deleted_rows -> "deleted_rows"
    )
  }

  private val usersSchema = quote {
    querySchema[DbUser]("data.users")
  }

  private val usersInsertSchema = quote {
    querySchema[UsersInsert]("data.users")
  }

  private val tgCommandLogSchema = quote {
    querySchema[TgCommandLog]("data.tg_command_log")
  }

  override def getSymbols: ZIO[DataSource, SQLException, Set[Symbol]] =
    run(symbolSchema.filter(_.is_enabled == lift(true))).map(_.toSet)

  override def getCoins: ZIO[DataSource, SQLException, Set[Coin]] =
    run(coinSchema).map(_.toSet)

  override def getLogLevels: ZIO[DataSource, SQLException, Set[LogLevel]] =
    run(LogLevelSchema).map(_.toSet)

  override def refSymbolsIntervals(symbols: Set[SymbolId]): ZIO[DataSource, SQLException, Set[RefSymbolsIntervals]] = {
    val q = quote {
      val idSet = liftQuery(symbols)
      refSymbolsIntervalsSchema.filter(r => idSet.contains(r.id_symbol))
    }
    run(q).map(_.toSet)
  }

  private def saveSnapshot(obInsert: OrderBookSnapshotInsert): ZIO[DataSource, SQLException, Long] =
    run(
      orderBookSnapshotSchema
        .insert(
          _.id_symbol -> lift(obInsert.id_symbol),
          _.ts_bybit  -> lift(obInsert.ts_bybit)
        )
        .returning(insertedRow => insertedRow.id)
    )

  private def saveCandle(
    klineTopic: KLineTopic,
    candleInsert: CandleInsert,
    ref: Ref[Map[KLineTopic, CurrentCandle]]
  ): ZIO[DataSource, SQLException, Long] = for {
    prev_id <- ref.get.map(_(klineTopic).id_candle)

    /**
     * when prev_id !=0 then normal flow of saving, when prev_id == 0 it can be 2 cases: 1) start of whole application
     * 2) restarted service when was problem with internet
     */
    _      <-
      if (prev_id != 0)
        run(
          CandleSchema
            .filter(_.id == lift(prev_id))
            .update(
              _.start_ts -> lift(candleInsert.start_ts),
              _.end_ts   -> lift(candleInsert.end_ts),
              _.o        -> lift(candleInsert.o),
              _.h        -> lift(candleInsert.h),
              _.l        -> lift(candleInsert.l),
              _.c        -> lift(candleInsert.c),
              _.v        -> lift(candleInsert.v)
            )
        )
      else
        run(
          CandleSchema
            .filter(c =>
              c.id_symbol == lift(candleInsert.id_symbol) &&
                c.c_interval == lift(candleInsert.c_interval) &&
                c.start_ts.isEmpty
            )
            .delete
        )
    new_id <- run(
      CandleSchema
        .insert(
          _.id_symbol  -> lift(candleInsert.id_symbol),
          _.c_interval -> lift(candleInsert.c_interval)
        )
        .returning(_.id)
    )
    _      <- ZIO.logDebug(s"saveCandle prev_id = $prev_id new_id = $new_id")
    _      <- ref.update { m =>
      m.get(klineTopic) match {
        case Some(c) => m.updated(klineTopic, c.copy(id_candle = new_id))
        case None    => m
      }
    }
  } yield new_id

  private def saveKLine(klineInsert: KLineInsert) = for {
    _ <- run(
      KLineSchema.insert(
        _.id_candle -> lift(klineInsert.id_candle),
        _.start_ts  -> lift(klineInsert.start_ts),
        _.end_ts    -> lift(klineInsert.end_ts),
        _.o         -> lift(klineInsert.o),
        _.h         -> lift(klineInsert.h),
        _.l         -> lift(klineInsert.l),
        _.c         -> lift(klineInsert.c),
        _.v         -> lift(klineInsert.v)
      )
    )
  } yield ()

  override def saveOrderBook(symbol: Symbol, orderBook: OrderBookResult): ZIO[DataSource, SQLException, Unit] = for {
    snapshotInsertedId <- saveSnapshot(OrderBookResConverter.obResToSnapshotInsert(symbol, orderBook))
    batchRows           = OrderBookResultConverter.obResToOrderBookResultInsert(snapshotInsertedId, orderBook)
    _                  <- run(
      liftQuery(batchRows).foreach { row =>
        orderBookResultInsertSchema.insert(
          _.id_snapshot -> row.id_snapshot,
          _.side        -> row.side,
          _.price       -> row.price,
          _.amount      -> row.amount
        )
      }
    )
  } yield ()

  override def saveOpenInterest(symbol: Symbol, openInterest: OpenInterestResult): ZIO[DataSource, SQLException, Unit] =
    for {
      _ <- run(
        liftQuery(OpenInterestResConverter.oiResToOpenInterestInsert(symbol, openInterest)).foreach { row =>
          openInterestInsertSchema.insert(
            _.id_symbol -> row.id_symbol,
            _.ts_bybit  -> row.ts_bybit,
            _.oi        -> row.oi
          )
        }
      )
    } yield ()

  override def saveFuturesData(futuresData: FuturesDataResult): ZIO[DataSource, SQLException, Unit] = for {
    // Add new symbols if not exists in table data.symbol_futures
    _ <- ctx.run(quote {
      liftQuery(futuresData.list.map(_.symbol).distinct).foreach { s =>
        symbolFutures
          .insert(
            _.code -> s
          )
          .onConflictIgnore(_.code)
      }
    })

    symbolIdMap <- ctx
      .run(quote {
        symbolFutures
          .filter(s => liftQuery(futuresData.list.map(_.symbol).distinct).contains(s.code))
          .map(s => s.code -> s.id)
      })
      .map(_.toMap)

    // only Observed symbols, store data in data.futures_data_observed
    symbolIdObservedMap <- ctx
      .run(quote {
        symbolFutures
          .filter(s => liftQuery(futuresData.list.map(_.symbol).distinct).contains(s.code))
          .filter(_.isObserved)
          .map(s => s.code -> s.id)
      })
      .map(_.toMap)

    rowsSymbol = futuresData.list.flatMap { fd =>
      symbolIdMap.get(fd.symbol).map { idSymbol =>
        FuturesDataRow.fromFuturesData(fd, idSymbol)
      }
    }

    rowsSymbolObserved = futuresData.list.filter(fd => symbolIdObservedMap.contains(fd.symbol)).flatMap { fd =>
      symbolIdObservedMap.get(fd.symbol).map { idSymbol =>
        FuturesDataRow.fromFuturesData(fd, idSymbol)
      }
    }

    _ <- ctx.run(quote {
      liftQuery(rowsSymbolObserved).foreach { row =>
        FuturesDataObservedRowSchema.insert(
          _.idSymbol            -> row.idSymbol,
          _.lastPrice           -> row.lastPrice,
          _.indexPrice          -> row.indexPrice,
          _.markPrice           -> row.markPrice,
          _.prevPrice24h        -> row.prevPrice24h,
          _.price24hPcnt        -> row.price24hPcnt,
          _.highPrice24h        -> row.highPrice24h,
          _.lowPrice24h         -> row.lowPrice24h,
          _.prevPrice1h         -> row.prevPrice1h,
          _.openInterest        -> row.openInterest,
          _.openInterestValue   -> row.openInterestValue,
          _.turnover24h         -> row.turnover24h,
          _.volume24h           -> row.volume24h,
          _.fundingRate         -> row.fundingRate,
          _.nextFundingTime     -> row.nextFundingTime,
          _.ask1Size            -> row.ask1Size,
          _.bid1Price           -> row.bid1Price,
          _.ask1Price           -> row.ask1Price,
          _.bid1Size            -> row.bid1Size,
          _.fundingIntervalHour -> row.fundingIntervalHour,
          _.fundingCap          -> row.fundingCap
        )
      }
    })

    _ <- ctx.run(quote {
      liftQuery(rowsSymbol).foreach { row =>
        FuturesDataRowSchema.insert(
          _.idSymbol            -> row.idSymbol,
          _.lastPrice           -> row.lastPrice,
          _.indexPrice          -> row.indexPrice,
          _.markPrice           -> row.markPrice,
          _.prevPrice24h        -> row.prevPrice24h,
          _.price24hPcnt        -> row.price24hPcnt,
          _.highPrice24h        -> row.highPrice24h,
          _.lowPrice24h         -> row.lowPrice24h,
          _.prevPrice1h         -> row.prevPrice1h,
          _.openInterest        -> row.openInterest,
          _.openInterestValue   -> row.openInterestValue,
          _.turnover24h         -> row.turnover24h,
          _.volume24h           -> row.volume24h,
          _.fundingRate         -> row.fundingRate,
          _.nextFundingTime     -> row.nextFundingTime,
          _.ask1Size            -> row.ask1Size,
          _.bid1Price           -> row.bid1Price,
          _.ask1Price           -> row.ask1Price,
          _.bid1Size            -> row.bid1Size,
          _.fundingIntervalHour -> row.fundingIntervalHour,
          _.fundingCap          -> row.fundingCap
        )
      }
    })

  } yield ()

  override def getFuturesMetrics: ZIO[DataSource, SQLException, List[FuturesMetrics]] =
    run(futuresMetricsSchema)

  override def getFuturesMetricsMeta: ZIO[DataSource, SQLException, List[FuturesMetricsMeta]] =
    run(futuresMetricsMetaSchema)

  override def getFuturesMetricsMetaById(id: Int): ZIO[DataSource, SQLException, Option[FuturesMetricsMeta]] =
    run(futuresMetricsMetaSchema.filter(_.id == lift(id))).map(_.headOption)

  /**
   * Runs both analysis queries (aggregate and per-symbol) for one (metric, meta) pair. Table names come from
   * `metric.metricTable` (the aggregate target, table data.$metricTable) and its `_symbol` counterpart. SQL is built by
   * substituting meta parameters, mirroring the existing raw-SQL convention (see deleteByMeta/markAdminAlertsSent).
   */
  override def executeFuturesMetricsAnalysis(
    metric: FuturesMetrics,
    meta: FuturesMetricsMeta
  ): ZIO[DataSource, SQLException, Unit] = for {
    _ <- runMetricsQuery(metricsAggregateSql(metric.metricTable, meta))
    _ <- runMetricsQuery(metricsSymbolSql(metric.metricTable, meta))
  } yield ()

  private def runMetricsQuery(sqlStr: String): ZIO[DataSource, SQLException, Long] = {
    val q = quote {
      sql"#$sqlStr".as[Insert[Long]]
    }
    ctx.run(q).tapError(e => ZIO.logError(s"Futures metrics SQL error: ${e.getMessage}"))
  }

  private val llmPromptsSchema = quote {
    querySchema[LlmPrompt](
      "data.llm_prompts_futures_metrics",
      _.idFuturesMetricsMeta -> "id_futures_metrics_meta",
      _.promptEn             -> "prompt_en",
      _.promptRu             -> "prompt_ru",
      _.promptLang           -> "prompt_lang",
      _.isEnabled            -> "is_enabled",
      _.executeEveryMins     -> "execute_every_mins",
      _.topN                 -> "top_n"
    )
  }

  private val llmAdviceSchema = quote {
    querySchema[LlmAdviceInsert](
      "data.llm_advice",
      _.id            -> "id",
      _.llmPromptFmId -> "llm_prompt_fm_id",
      _.advice        -> "advice",
      _.adviceText    -> "advice_text",
      _.isSentToUser  -> "is_sent_to_user"
    )
  }

  private val llmAdviceSourceResponseSchema = quote {
    querySchema[LlmAdviceSourceResponseInsert](
      "data.llm_advice_source_response",
      _.llmAdviceId -> "llm_advice_id",
      _.llmRequest  -> "llm_request",
      _.llmResponse -> "llm_response"
    )
  }

  override def getLlmPrompts: ZIO[DataSource, SQLException, List[LlmPrompt]] =
    run(llmPromptsSchema)

  /**
   * Ranked snapshot of data.futures_data_price_oi_metrics for the given meta: the last 90 distinct timestamps, newest
   * first, joined with data.futures_metrics_groups to decode the price/oi direction into grp_code.
   */
  override def getFuturesMetricsLlmSnapshot(metaId: Int): ZIO[DataSource, SQLException, List[FuturesMetricsLlmRow]] = {
    val sqlStr =
      s"""
         |with ranked as (
         |  select
         |    dense_rank() over (order by date_trunc('second', d.ts_db) desc) as rn,
         |    d.*
         |  from data.futures_data_price_oi_metrics d
         |  where d.id_futures_metrics_meta = $metaId
         |)
         |select r.ts_db,
         |       r.rn,
         |       r.id_futures_metrics_groups,
         |       g.grp_code,
         |       r.cnt,
         |       r.pct_of_analyzed_by_count,
         |       r.total_oi_usdt,
         |       r.prcnt_oi
         |from ranked r
         |join data.futures_metrics_groups g on g.id = r.id_futures_metrics_groups
         |where r.rn <= 90
         |order by r.rn asc, r.ts_db desc""".stripMargin
    val q      = quote {
      sql"#$sqlStr".as[Query[FuturesMetricsLlmRow]]
    }
    ctx.run(q)
  }

  /**
   * The heaviest `topN` futures (by total_oi_usdt) of each of the last 90 data.futures_data_price_oi_metrics_symbol
   * snapshots, with their price at the snapshot moment and one hour before it (nearest tick at/before each timestamp
   * from data.futures_data). The snapshot timestamp set and `rn` ranking mirror getFuturesMetricsLlmSnapshot, so the
   * rows line up with the group snapshot by `rn`.
   */
  override def getFuturesHeavySymbols(
    metaId: Int,
    topN: Int
  ): ZIO[DataSource, SQLException, List[FuturesHeavySymbolRow]] = {
    val sqlStr =
      s"""
         |with ranked_snaps as (
         |  select
         |    dense_rank() over (order by date_trunc('second', ts_db) desc) as rn,
         |    ts_db
         |  from data.futures_data_price_oi_metrics_symbol
         |  where id_futures_metrics_meta = $metaId
         |  group by ts_db
         |),
         |sym_snap as (
         |  select
         |    p.ts_db,
         |    rs.rn,
         |    p.id_symbol,
         |    sf.code,
         |    g.grp_code,
         |    p.total_oi_usdt,
         |    p.prcnt_oi,
         |    row_number() over (partition by p.ts_db order by p.total_oi_usdt desc nulls last) as oi_rank
         |  from data.futures_data_price_oi_metrics_symbol p
         |  join ranked_snaps rs               on rs.ts_db = p.ts_db
         |  join data.symbol_futures sf        on sf.id   = p.id_symbol
         |  join data.symbol_futures_info sfi  on sfi.id_symbol = p.id_symbol
         |  join data.futures_metrics_groups g on g.id    = p.id_futures_metrics_groups
         |  where p.id_futures_metrics_meta = $metaId
         |    and rs.rn <= 90
         |    and sfi.symbol_type in ('', 'innovation')
         |    and sf.code not like 'XAUT%'
         |    and sf.code not like 'PAXG%'
         |    and sf.code !~ '-'
         |)
         |select s.rn,
         |       s.ts_db,
         |       s.oi_rank,
         |       s.code,
         |       s.grp_code,
         |       s.total_oi_usdt,
         |       s.prcnt_oi,
         |       (select fd.last_price
         |          from data.futures_data fd
         |         where fd.id_symbol = s.id_symbol
         |           and fd.last_price is not null
         |           and fd.ts_db <= s.ts_db
         |         order by fd.ts_db desc
         |         limit 1) as last_price,
         |       (select fd.last_price
         |          from data.futures_data fd
         |         where fd.id_symbol = s.id_symbol
         |           and fd.last_price is not null
         |           and fd.ts_db <= s.ts_db - interval '1 hour'
         |         order by fd.ts_db desc
         |         limit 1) as last_price1h_ago
         |from sym_snap s
         |where s.oi_rank <= $topN
         |order by s.rn asc, s.oi_rank asc""".stripMargin
    val q      = quote {
      sql"#$sqlStr".as[Query[FuturesHeavySymbolRow]]
    }
    ctx.run(q)
  }

  override def insertLlmAdvice(
    promptId: Int,
    advice: String,
    adviceText: String
  ): ZIO[DataSource, SQLException, Int] =
    run(
      llmAdviceSchema
        .insertValue(lift(LlmAdviceInsert(0, promptId, advice, adviceText, isSentToUser = false)))
        .returningGenerated(_.id)
    )

  override def insertLlmAdviceSourceResponse(
    llmAdviceId: Option[Int],
    request: String,
    response: String
  ): ZIO[DataSource, SQLException, Unit] =
    run(
      llmAdviceSourceResponseSchema.insertValue(
        lift(LlmAdviceSourceResponseInsert(llmAdviceId, request, response))
      )
    ).unit

  override def markLlmAdviceSent(id: Int): ZIO[DataSource, SQLException, Unit] =
    run(
      llmAdviceSchema
        .filter(_.id == lift(id))
        .update(_.isSentToUser -> true)
    ).unit

  override def getLlmAdviceText(id: Int): ZIO[DataSource, SQLException, Option[String]] =
    run(
      llmAdviceSchema
        .filter(_.id == lift(id))
        .map(_.adviceText)
    ).map(_.headOption)

  private val tradeConfigSchema = quote {
    querySchema[TradeConfig](
      "data.trade_config",
      _.isEnabled     -> "is_enabled",
      _.llmPromptFmId -> "llm_prompt_fm_id",
      _.volumeUsdt    -> "volume_usdt",
      _.tpPrcnt       -> "tp_prcnt",
      _.slPrcnt       -> "sl_prcnt"
    )
  }

  override def getTradeConfig: ZIO[DataSource, SQLException, Option[TradeConfig]] =
    run(tradeConfigSchema).map(_.headOption)

  private val llmAdviceLastSchema = quote {
    querySchema[LlmAdviceLast](
      "data.llm_advice",
      _.llmPromptFmId -> "llm_prompt_fm_id",
      _.tsDb          -> "ts_db",
      _.adviceText    -> "advice_text"
    )
  }

  override def getLastLlmAdvice(promptId: Int): ZIO[DataSource, SQLException, Option[LlmAdviceLast]] =
    run(
      llmAdviceLastSchema
        .filter(_.llmPromptFmId == lift(promptId))
        .sortBy(_.id)(Ord.desc)
        .take(1)
    ).map(_.headOption)

  override def isLlmPromptEnabled(promptId: Int): ZIO[DataSource, SQLException, Boolean] =
    run(
      llmPromptsSchema
        .filter(_.id == lift(promptId))
        .map(_.isEnabled)
    ).map(_.headOption.getOrElse(false))

  override def getLastFuturesPrice(
    symbol: String,
    maxAgeMinutes: Int
  ): ZIO[DataSource, SQLException, Option[BigDecimal]] = {
    val q = quote {
      sql"""select coalesce(fd.mark_price, fd.last_price) as price
             from data.futures_data fd
             where fd.id_symbol = (select sf.id
                                     from data.symbol_futures sf
                                    where sf.code = ${lift(symbol)})
               and fd.ts_db > (localtimestamp - make_interval(mins => ${lift(maxAgeMinutes)}))
               and coalesce(fd.mark_price, fd.last_price) > 0
             order by fd.id desc
             limit 1""".as[Query[BigDecimal]]
    }
    run(q).map(_.headOption)
  }

  private val llmAdviceTradeLogSchema = quote {
    querySchema[LlmAdviceTradeLogInsert](
      "data.llm_advice_trade_log",
      _.idLlmAdvice -> "id_llm_advice",
      _.orderType   -> "order_type",
      _.qtyBasic    -> "qty_basic",
      _.qtyUsdt     -> "qty_usdt",
      _.takeProfit  -> "take_profit",
      _.stopLoss    -> "stop_loss",
      _.tpTriggerBy -> "tp_trigger_by",
      _.slTriggerBy -> "sl_trigger_by",
      _.tpOrderType -> "tp_order_type",
      _.slOrderType -> "sl_order_type",
      _.openOrderId -> "open_order_id"
    )
  }

  override def hasLlmAdviceTradeLog(idLlmAdvice: Int): ZIO[DataSource, SQLException, Boolean] =
    run(
      llmAdviceTradeLogSchema
        .filter(_.idLlmAdvice == lift(idLlmAdvice))
        .map(_.id)
    ).map(_.nonEmpty)

  override def insertLlmAdviceTradeLog(row: LlmAdviceTradeLogInsert): ZIO[DataSource, SQLException, Unit] =
    run(
      llmAdviceTradeLogSchema
        .insertValue(lift(row))
        .returningGenerated(_.id)
    ).unit

  override def getLastLlmAdviceIdForPosition(
    symbol: String,
    side: String
  ): ZIO[DataSource, SQLException, Option[Int]] = {
    val q = quote {
      sql"""select l.id_llm_advice
             from data.llm_advice_trade_log l
            where l.symbol = ${lift(symbol)}
              and lower(l.side) = lower(${lift(side)})
              and l.res like 'OK%'
            order by l.id desc
            limit 1""".as[Query[Int]]
    }
    run(q).map(_.headOption)
  }

  override def getFutSymbolsSnapTechAnal: ZIO[DataSource, SQLException, List[Int]] = {
    val q = quote {
      sql"""select s.id_symbol
              from data.fut_symbols_snap_tech_anal s
             order by s.id_symbol""".as[Query[Int]]
    }
    ctx.run(q)
  }

  override def saveFuturesTechAnalStat(idSymbol: Int, idLlmAdvice: Int): ZIO[DataSource, SQLException, Unit] = {
    val q = quote {
      sql"""insert into data.futures_tech_anal_stats (
                       ts_db, id_symbol, id_llm_advice, current_price,
                       ema12, ema26, ema50, trade_direction, adx_14,
                       er_4h, er_4h_signal)
            with last_price as (
                select fd.id_symbol,
                       coalesce(fd.mark_price, fd.last_price) as current_price
                  from data.futures_data fd
                 where fd.id_symbol = ${lift(idSymbol)}
                   and coalesce(fd.mark_price, fd.last_price) > 0
                 order by fd.ts_db desc
                 limit 1
            )
            select e12.ts_db,
                   lp.id_symbol,
                   ${lift(idLlmAdvice)},
                   lp.current_price,
                   e12.ema,
                   e26.ema,
                   e50.ema,
                   case
                       when lp.current_price > e50.ema and e12.ema > e26.ema then 'up'
                       when lp.current_price < e50.ema and e12.ema < e26.ema then 'down'
                       else 'flat'
                   end as trade_direction,
                   a.adx as adx_14,
                   er.er as er_4h,
                   case
                       when lp.id_symbol = 142 then (case when er.er < 0.13 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 157 then (case when er.er < 0.13 then 'flat' when er.er > 0.20 then 'trand' else '-' end)
                       when lp.id_symbol = 158 then (case when er.er < 0.14 then 'flat' when er.er > 0.20 then 'trand' else '-' end)
                       when lp.id_symbol = 241 then (case when er.er < 0.14 then 'flat' when er.er > 0.20 then 'trand' else '-' end)
                       when lp.id_symbol = 265 then (case when er.er < 0.13 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 279 then (case when er.er < 0.15 then 'flat' when er.er > 0.22 then 'trand' else '-' end)
                       when lp.id_symbol = 334 then (case when er.er < 0.13 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 365 then (case when er.er < 0.11 then 'flat' when er.er > 0.18 then 'trand' else '-' end)
                       when lp.id_symbol = 434 then (case when er.er < 0.12 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 444 then (case when er.er < 0.11 then 'flat' when er.er > 0.17 then 'trand' else '-' end)
                       when lp.id_symbol = 511 then (case when er.er < 0.12 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 672 then (case when er.er < 0.13 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 711 then (case when er.er < 0.14 then 'flat' when er.er > 0.20 then 'trand' else '-' end)
                       when lp.id_symbol = 746 then (case when er.er < 0.12 then 'flat' when er.er > 0.19 then 'trand' else '-' end)
                       when lp.id_symbol = 798 then (case when er.er < 0.11 then 'flat' when er.er > 0.18 then 'trand' else '-' end)
                       when lp.id_symbol = 834 then (case when er.er < 0.14 then 'flat' when er.er > 0.20 then 'trand' else '-' end)
                       when lp.id_symbol = 849 then (case when er.er < 0.13 then 'flat' when er.er > 0.18 then 'trand' else '-' end)
                       else '-'
                   end as er_4h_signal
              from data.fn_futures_ema(${lift(idSymbol)}, 12) e12
              join data.fn_futures_ema(${lift(idSymbol)}, 26) e26 using (ts_db)
              join data.fn_futures_ema(${lift(idSymbol)}, 50) e50 using (ts_db)
             cross join last_price lp
              left join data.fn_futures_adx(${lift(idSymbol)}, 14) a
                on a.ts_db = e12.ts_db
              left join data.fn_futures_er(${lift(idSymbol)}, 48) er
                on er.ts_db = e12.ts_db
             order by e12.ts_db desc
             limit 1""".as[Insert[Long]]
    }
    ctx.run(q).unit
  }

  override def getFuturesClosedDailyStats(
    daysBack: Int
  ): ZIO[DataSource, SQLException, List[FuturesClosedDailyStat]] = {
    val days = if (daysBack <= 0) 0 else daysBack
    val q    = quote {
      sql"""
        WITH base AS (
            SELECT date_trunc('day', fpc.ts_db) AS day_ts,
                   grouping(date_trunc('day', fpc.ts_db)) AS is_total,
                   count(DISTINCT date_trunc('day', fpc.ts_db)) AS days_cnt,
                   coalesce(sum(fpc.closed_pnl) FILTER (WHERE fpc.closed_pnl > 0), 0) AS pnl_prof,
                   coalesce(sum(fpc.closed_pnl) FILTER (WHERE fpc.closed_pnl < 0), 0) AS pnl_loss,
                   count(*) FILTER (WHERE fpc.closed_pnl > 0) AS cnt_prof,
                   count(*) FILTER (WHERE fpc.closed_pnl < 0) AS cnt_loss,
                   count(*) AS cnt_sum
              FROM data.futures_position_closed fpc
             WHERE fpc.ts_db > '2026-12-21 15:00:00.000'::timestamp
               AND (${lift(days)} = 0
                    OR fpc.ts_db >= date_trunc('day', localtimestamp)
                                     - make_interval(days => ${lift(days)} - 1))
             GROUP BY GROUPING SETS (
                 (date_trunc('day', fpc.ts_db)),
                 ()
             )
        ),
        res AS (
            SELECT CASE
                       WHEN b.is_total = 1 THEN 'TOTAL(' || b.days_cnt || ' days)'
                       ELSE to_char(b.day_ts, 'YYYY-MM-DD')
                   END AS day,
                   b.is_total,
                   b.day_ts,
                   round(b.pnl_prof, 2) AS pnl_prof,
                   round(b.pnl_loss, 2) AS pnl_loss,
                   round(b.pnl_prof + b.pnl_loss, 2) AS pnl_sum,
                   b.cnt_prof,
                   b.cnt_loss,
                   b.cnt_sum,
                   round((b.pnl_prof + b.pnl_loss) / nullif(b.cnt_sum, 0), 2) AS pnl_per_order,
                   round(100.0 * b.cnt_prof / nullif(b.cnt_sum, 0), 1) AS percent_prof_orders,
                   round(100.0 * b.cnt_loss / nullif(b.cnt_sum, 0), 1) AS percent_loss_orders,
                   round(b.pnl_prof / nullif(b.cnt_prof, 0), 2) AS avg_pnl_prof_orders,
                   round(b.pnl_loss / nullif(b.cnt_loss, 0), 2) AS avg_pnl_loss_orders,
                   round((b.pnl_prof + b.pnl_loss) / nullif(b.cnt_sum, 0), 2) AS avg_pnl
              FROM base b
             WHERE ${lift(days)} > 0 OR b.is_total = 1
        )
        SELECT day,
               pnl_prof,
               pnl_loss,
               pnl_sum,
               cnt_prof,
               cnt_loss,
               cnt_sum,
               pnl_per_order,
               percent_prof_orders,
               percent_loss_orders,
               avg_pnl_prof_orders,
               avg_pnl_loss_orders,
               avg_pnl
          FROM res
         ORDER BY is_total DESC, day_ts DESC
      """.as[Query[FuturesClosedDailyStat]]
    }
    ctx.run(q)
  }

  private val futuresPositionSchema = quote {
    querySchema[FuturesPositionInsert](
      "data.futures_position",
      _.idSymbolFutures -> "id_symbol_futures",
      _.avgPrice        -> "avg_price",
      _.markPrice       -> "mark_price",
      _.liqPrice        -> "liq_price",
      _.positionValue   -> "position_value",
      _.positionIdx     -> "position_idx",
      _.unrealisedPnl   -> "unrealised_pnl",
      _.curRealisedPnl  -> "cur_realised_pnl",
      _.cumRealisedPnl  -> "cum_realised_pnl",
      _.takeProfit      -> "take_profit",
      _.stopLoss        -> "stop_loss"
    )
  }

  private val futuresPositionClosedSchema = quote {
    querySchema[FuturesPositionClosedInsert](
      "data.futures_position_closed",
      _.idSymbolFutures -> "id_symbol_futures",
      _.orderId         -> "order_id",
      _.orderPrice      -> "order_price",
      _.orderType       -> "order_type",
      _.execType        -> "exec_type",
      _.closedSize      -> "closed_size",
      _.cumEntryValue   -> "cum_entry_value",
      _.avgEntryPrice   -> "avg_entry_price",
      _.cumExitValue    -> "cum_exit_value",
      _.avgExitPrice    -> "avg_exit_price",
      _.closedPnl       -> "closed_pnl",
      _.createdTime     -> "created_time",
      _.updatedTime     -> "updated_time",
      _.idTradeLog      -> "id_trade_log"
    )
  }

  private val futuresPositionsConfigSchema = quote {
    querySchema[FuturesPositionsConfig](
      "data.futures_positions_config",
      _.openPollSecs      -> "open_poll_secs",
      _.closedPollSecs    -> "closed_poll_secs",
      _.closedLookbackMin -> "closed_lookback_min",
      _.isEnabled         -> "is_enabled"
    )
  }

  override def getFuturesPositionsConfig: ZIO[DataSource, SQLException, Option[FuturesPositionsConfig]] =
    run(futuresPositionsConfigSchema).map(_.headOption)

  private val positionsNotifyConfigSchema = quote {
    querySchema[PositionsNotifyConfig](
      "data.positions_notify_config",
      _.checkIntervalMinutes      -> "check_interval_minutes",
      _.totalPnlThresholdPercent  -> "total_pnl_threshold_percent",
      _.singlePnlThresholdPercent -> "single_pnl_threshold_percent",
      _.isEnabled                 -> "is_enabled"
    )
  }

  override def getPositionsNotifyConfig: ZIO[DataSource, SQLException, Option[PositionsNotifyConfig]] =
    run(positionsNotifyConfigSchema).map(_.headOption)

  override def resolveSymbolFuturesId(code: String): ZIO[DataSource, SQLException, Int] =
    for {
      // A brand new Bybit symbol must be in the dictionary before futures_position can reference it.
      _  <- run(symbolFutures.insert(_.code -> lift(code)).onConflictIgnore(_.code))
      id <- run(symbolFutures.filter(_.code == lift(code)).map(_.id))
    } yield id.head

  override def saveSymbolFuturesInfo(items: List[SymbolFuturesInfoInsert]): ZIO[DataSource, SQLException, Unit] =
    ZIO
      .when(items.nonEmpty) {
        val unique = items.groupBy(_.code).values.map(_.last).toList
        val codes  = unique.map(_.code)
        for {
          // Instrument info is keyed by symbol code in Bybit; ensure every code exists before inserting the FK row.
          _     <- run(quote {
            liftQuery(codes).foreach { code =>
              symbolFutures.insert(_.code -> code).onConflictIgnore(_.code)
            }
          })
          idMap <- run(quote {
            symbolFutures
              .filter(s => liftQuery(codes).contains(s.code))
              .map(s => (s.code, s.id))
          }).map(_.toMap)
          ts     = Timestamp.from(Instant.now())
          rows   = unique.flatMap { item =>
            idMap.get(item.code).map { idSymbol =>
              SymbolFuturesInfoRow(
                idSymbol = idSymbol,
                symbolType = item.symbolType,
                fullName = item.fullName,
                underlyingTicker = item.underlyingTicker,
                marketRegion = item.marketRegion,
                tsDb = ts
              )
            }
          }
          _     <- run(quote {
            liftQuery(rows).foreach { row =>
              symbolFuturesInfoSchema
                .insertValue(row)
                .onConflictUpdate(_.idSymbol)(
                  (t, e) => t.symbolType       -> e.symbolType,
                  (t, e) => t.fullName         -> e.fullName,
                  (t, e) => t.underlyingTicker -> e.underlyingTicker,
                  (t, e) => t.marketRegion     -> e.marketRegion,
                  (t, e) => t.tsDb             -> e.tsDb
                )
            }
          })
        } yield ()
      }
      .unit

  override def saveFuturesPositions(positions: List[FuturesPositionInsert]): ZIO[DataSource, SQLException, Unit] =
    ZIO
      .when(positions.nonEmpty)(
        run(
          liftQuery(positions).foreach { row =>
            futuresPositionSchema.insertValue(row)
          }
        ).unit
      )
      .unit

  override def findTradeLogIdForClosedPosition(
    symbol: String,
    positionSide: String,
    createdTimeMs: Long
  ): ZIO[DataSource, SQLException, Option[Long]] = {
    val q = quote {
      sql"""select tl.id
              from data.llm_advice_trade_log tl
             where tl.symbol = ${lift(symbol)}
               and lower(tl.side) = lower(${lift(positionSide)})
               and tl.open_order_id is not null
               and abs(extract(epoch from (
                     tl.ts_db - to_timestamp(${lift(createdTimeMs)}::double precision / 1000.0)::timestamp
                   ))) <= 300
             order by abs(extract(epoch from (
                     tl.ts_db - to_timestamp(${lift(createdTimeMs)}::double precision / 1000.0)::timestamp
                   )))
             limit 1""".as[Query[Long]]
    }
    run(q).map(_.headOption)
  }

  override def saveFuturesPositionsClosed(
    items: List[FuturesPositionClosedInsert]
  ): ZIO[DataSource, SQLException, Unit] =
    ZIO
      .when(items.nonEmpty)(
        run(
          liftQuery(items).foreach { row =>
            futuresPositionClosedSchema
              .insertValue(row)
              .onConflictIgnore(_.idSymbolFutures, _.orderId, _.updatedTime)
          }
        ).unit
      )
      .unit

  /// Shared CTE for both metrics queries: latest data point per symbol + previous point for comparison.
  private def metricsCommonCte(
    windowMin: Int,
    cmpMin: Int,
    filterOi: BigDecimal,
    priceTh: BigDecimal,
    oiTh: BigDecimal
  ): String =
    s"""
       |latest as (
       |  select distinct on (fd.id_symbol)
       |         fd.id_symbol,
       |         fd.ts_db          as ts_now,
       |         fd.last_price     as price_now,
       |         fd.open_interest_value as oi_now
       |  from data.futures_data fd
       |  join data.symbol_futures sf       on sf.id = fd.id_symbol
       |  join data.symbol_futures_info sfi on sfi.id_symbol = fd.id_symbol
       |  where fd.ts_db >= (localtimestamp - make_interval(mins => $windowMin))
       |    and fd.last_price        is not null
       |    and fd.open_interest_value is not null
       |    and sfi.symbol_type in ('', 'innovation')
       |    and sf.code not like 'XAUT%'
       |    and sf.code not like 'PAXG%'
       |    and sf.code !~ '-'
       |  order by fd.id_symbol, fd.ts_db desc
       |),
       |tot_oi as (
       |  select coalesce(sum(l.oi_now), 0) as total_oi from latest l
       |),
       |keep_ds as (
       |  select sf.code, l.id_symbol, l.ts_now, l.price_now, l.oi_now, t.total_oi,
       |         round(l.oi_now*100.0/t.total_oi,2) as prcnt_tot_oi_after_filter
       |  from latest l
       |  left join data.symbol_futures sf on sf.id = l.id_symbol
       |  cross join tot_oi t
       |  where l.oi_now >= t.total_oi * $filterOi
       |),
       |prev as (
       |  select distinct on (fd.id_symbol)
       |         fd.id_symbol,
       |         fd.last_price     as price_prev,
       |         fd.open_interest_value as oi_prev,
       |         fd.ts_db
       |  from data.futures_data fd
       |  join keep_ds k on k.id_symbol = fd.id_symbol
       |  where fd.ts_db <= k.ts_now - make_interval(mins => $cmpMin)
       |    and fd.last_price        is not null
       |    and fd.open_interest_value is not null
       |  order by fd.id_symbol, fd.ts_db desc
       |),
       |cls as (
       |  select k.id_symbol, k.price_now, k.oi_now, k.prcnt_tot_oi_after_filter,
       |         p.price_prev, p.oi_prev,
       |         case when p.price_prev is not null and p.price_prev <> 0
       |              then (k.price_now - p.price_prev) / p.price_prev end as price_chg,
       |         case when p.oi_prev is not null and p.oi_prev <> 0
       |              then (k.oi_now - p.oi_prev) / p.oi_prev end as oi_chg
       |  from keep_ds k
       |  left join prev p on p.id_symbol = k.id_symbol
       |),
       |grp as (
       |  select cls.*,
       |         case when price_chg >  $priceTh  then 'up'   when price_chg < -1 * $priceTh then 'down' else 'flat' end as price_dir,
       |         case when oi_chg    >  $oiTh     then 'up'   when oi_chg    < -1 * $oiTh    then 'down' else 'flat' end as oi_dir
       |  from cls
       |)""".stripMargin

  private def metricsGroupCase: String =
    """
      |  case
      |    when price_dir = 'down' and oi_dir = 'down' then 1
      |    when price_dir = 'down' and oi_dir = 'up'   then 2
      |    when price_dir = 'up'   and oi_dir = 'down' then 3
      |    when price_dir = 'up'   and oi_dir = 'up'   then 4
      |    else 5
      |  end as id_futures_metrics_groups""".stripMargin

  private def metricsAggregateSql(metricTable: String, meta: FuturesMetricsMeta): String =
    s"""
       |insert into data.$metricTable(id_futures_metrics_meta,id_futures_metrics_groups,cnt,pct_of_analyzed_by_count,total_oi_usdt,prcnt_oi)
       |with
       |${metricsCommonCte(
        meta.filterWindowMin,
        meta.compareIntervalMin,
        meta.filterTotalOi,
        meta.priceChangeThreshold,
        meta.oiChangeThreshold
      )},
       |tot_kept as (
       |  select count(*) as cnt from grp
       |),
       |grouped as (
       |  select
       |    ${metricsGroupCase},
       |    count(*)     as cnt,
       |    sum(oi_now)  as total_oi_usdt
       |  from grp
       |  group by id_futures_metrics_groups
       |)
       |select
       |  ${meta.id} as id_futures_metrics_meta,
       |  g.id_futures_metrics_groups,
       |  g.cnt,
       |  round(100.0 * g.cnt / nullif(t.cnt, 0), 1) as pct_of_analyzed_by_count,
       |  round(g.total_oi_usdt, 0)                  as total_oi_usdt,
       |  round(g.total_oi_usdt * 100.0 / nullif((sum(g.total_oi_usdt) over()),0),2) as prcnt_oi
       |from grouped g
       |cross join tot_kept t
       |order by g.cnt desc""".stripMargin

  private def metricsSymbolSql(metricTable: String, meta: FuturesMetricsMeta): String =
    s"""
       |insert into data.${metricTable}_symbol(id_futures_metrics_meta,id_symbol,id_futures_metrics_groups,total_oi_usdt,prcnt_oi)
       |with
       |${metricsCommonCte(
        meta.filterWindowMin,
        meta.compareIntervalMin,
        meta.filterTotalOi,
        meta.priceChangeThreshold,
        meta.oiChangeThreshold
      )},
       |grouped as (
       |  select id_symbol,
       |    ${metricsGroupCase},
       |    sum(oi_now) as total_oi_usdt
       |  from grp
       |  group by id_symbol, price_dir, oi_dir
       |)
       |select
       |  ${meta.id} as id_futures_metrics_meta,
       |  g.id_symbol,
       |  g.id_futures_metrics_groups,
       |  round(g.total_oi_usdt, 0)                  as total_oi_usdt,
       |  round(g.total_oi_usdt * 100.0 / nullif((sum(g.total_oi_usdt) over()),0),2) as prcnt_oi
       |from grouped g
       |order by 1,2,3""".stripMargin

  /**
   * Save data in 2 tables: data.candle or data.kline. If data is confirmed, save into data.candle with updating
   * Ref[Map]. If data is not confirm, save into data.kline with foreign key to data.candle.
   */
  override def saveBar(
    kline: KLine,
    ref: Ref[Map[KLineTopic, CurrentCandle]],
    symbol: Symbol
  ): ZIO[DataSource, SQLException, Unit] = for {
    parsedKLineTopic <- ZIO.succeed(KLineTopic.parse(kline.topic, symbol))
    _                <- ref
      .get
      .flatMap(_.get(parsedKLineTopic) match {
        // save into data.candle with updating Ref[Map]
        case Some(_) if kline.data.confirm                                        =>
          saveCandle(parsedKLineTopic, kline.data.toCandleInsert(symbol.id), ref)
        // save into data.kline with foreign key to data.candle
        case Some(currCandle) if currCandle.id_candle != 0 && !kline.data.confirm =>
          saveKLine(kline.data.toKLineInsert(currCandle.id_candle))
        case _                                                                    => ZIO.unit
      })
  } yield ()

  /**
   * Save data in data.wallet_balance with returning id. Save data in data.wallet_balance_coin with foreign key to
   * data.wallet_balance.
   */
  override def saveWalletBalance(
    coins: Set[Coin],
    walletBalance: ApiRespWalletBalance
  ): ZIO[DataSource, SQLException, Unit] =
    // Bybit sometimes returns an empty account list; there is nothing to store then, and it must not be an error.
    walletBalance.result.balance match {
      case None          =>
        ZIO.logWarning("saveWalletBalance: Bybit returned an empty wallet balance list, nothing to save")
      case Some(balance) =>
        for {
          walletBalanceId <- run(
            WalletBalanceSchema
              .insertValue(lift(balance.toWalletBalanceInsert(walletBalance.time.getOrElse(0L))))
              .returningGenerated(_.id)
          )
          _               <- ZIO.logDebug(s"wallet_balance.id = $walletBalanceId")
          // Save into data.wallet_balance_coin only for coins that exist in data.coin
          // look saveWalletBalance in GraphQLService.scala
          coinsForInsert   = balance.coin.filter(c => coins.exists(_.code == c.coin)).map { coinBalance =>
            coinBalance.toWalletBalanceCoinInsert(
              id_wallet_balance = walletBalanceId,
              id_coin = coins.find(_.code == coinBalance.coin).map(_.id)
            )
          }
          // batch insert
          _               <- run(liftQuery(coinsForInsert).foreach(c => WalletBalanceCoinSchema.insertValue(c)))
        } yield ()
    }

  override def getCommonWalletBalance(maxWalletBalanceId: Long): ZIO[DataSource, SQLException, CommonWalletBalance] = {
    val q = quote {
      sql"""
      select wb.totalequity,
             (round(EXTRACT(EPOCH FROM (current_timestamp-to_timestamp(wb.ts_bybit::double precision/1000.0)))) < 10) as is_actual,
              round(EXTRACT(EPOCH FROM (current_timestamp-to_timestamp(wb.ts_bybit::double precision/1000.0))))       as diff_seconds,
             to_char(current_timestamp, 'DD.MM.YYYY HH24:MI:SS')                                  as ts_current,
             to_char(to_timestamp(wb.ts_bybit::double precision/1000.0), 'DD.MM.YYYY HH24:MI:SS') as ts_bybit
      from data.wallet_balance wb
      where wb.id = ${liftScalar(maxWalletBalanceId)}
       """.as[Query[CommonWalletBalance]]
    }
    run(q).flatMap {
      case balance :: _ => ZIO.succeed(balance)
      case Nil          => ZIO.fail(new SQLException("No wallet_balance rows found in data.wallet_balance"))
    }
  }

  override def getMaxWalletBalanceId: ZIO[DataSource, SQLException, Long] =
    run(WalletBalanceSchema.map(_.id).max)
      .map(_.getOrElse(0L))

  override def getSymbolsBalance(maxWalletBalanceId: Long): ZIO[DataSource, SQLException, List[SymbolsBalance]] = {
    val q = quote {
      (for {
        wbc <- WalletBalanceCoinSchema if wbc.id_wallet_balance == lift(maxWalletBalanceId)
        c   <- coinSchema if c.id == wbc.id_coin
        s   <- symbolSourceSchema.leftJoin(s => s.id_coin == c.id)
      } yield SymbolsBalance(
        s.map(_.id),
        s.map(_.code),
        c.code,
        s.map(_.is_enabled),
        wbc.equity,
        wbc.usdValue
      )).sortBy(_.usdvalue)(Ord.desc)
    }
    run(q)
  }

  /*
  temporary closed

  override def getTradeAdvice(symbol: Symbol): ZIO[DataSource, SQLException, Option[TradeAdviceSelect]] = for {
    advice <- run(tradeAdviceSchema.filter(_.id_symbol == lift(symbol.id))).map(_.headOption)
    _      <- advice match {
      case Some(adv) =>
        ZIO.logInfo(s"Branch SOME adv.trade_advice_id = ${adv.trade_advice_id}") *>
          run(
            tradeAdviceUpdateSchema
              .filter(_.id == lift(adv.trade_advice_id))
              .update(
                _.is_taken -> lift(true),
                _.taken_ts -> sql"localtimestamp".as[Instant]
              )
          ).unit
      case None      =>
        ZIO.unit
    }
  } yield advice

  override def saveTradeAdviceOrder(order: TradeAdviceOrder): ZIO[DataSource, SQLException, Unit] = for {
    _ <- run(
      TradeAdviceOrderSchema.insert(
        _.orderId         -> lift(order.orderId),
        _.id_trade_advice -> lift(order.id_trade_advice),
        _.ts_bybit        -> lift(order.ts_bybit)
      )
    )
  } yield ()
   */

  override def saveOrderHistory(order: OrderItemInfoInsert): ZIO[DataSource, SQLException, Unit] = for {
    _ <- run(
      OrderItemInfoSchema.insert(
        _.orderId               -> lift(order.orderId),
        _.orderLinkId           -> lift(order.orderLinkId),
        _.symbol                -> lift(order.symbol),
        _.price                 -> lift(order.price),
        _.qty                   -> lift(order.qty),
        _.side                  -> lift(order.side),
        _.isLeverage            -> lift(order.isLeverage),
        _.orderStatus           -> lift(order.orderStatus),
        _.cancelType            -> lift(order.cancelType),
        _.rejectReason          -> lift(order.rejectReason),
        _.avgPrice              -> lift(order.avgPrice),
        _.cumExecFee            -> lift(order.cumExecFee),
        _.slippageToleranceType -> lift(order.slippageToleranceType),
        _.marketUnit            -> lift(order.marketUnit),
        _.slippageTolerance     -> lift(order.slippageTolerance)
      )
    )
  } yield ()

  /*
  override def isAvailiable: ZIO[DataSource, SQLException, Boolean] = for {
    ds      <- ZIO.service[DataSource]
    isAvail <- ZIO
      .attemptBlockingInterrupt(ds.getConnection())
      .tapBoth(
        err => ZIO.logError(s"Error getting connection: ${err.getMessage}"),
        conn => ZIO.attempt(conn.close())
      )
      .foldZIO(
        _ => ZIO.succeed(false),
        _ => ZIO.succeed(true)
      )
      .timeout(zio.Duration.fromSeconds(5))
      .map {
        case Some(_) => true
        case None    => false
      }
  } yield isAvail
   */
  override def isAvailiable: ZIO[DataSource, SQLException, Boolean] = {
    val check = for {
      ds <- ZIO.service[DataSource]
      _  <- ZIO
        .attemptBlockingInterrupt(ds.getConnection())
        .tapBoth(
          err => ZIO.logError(s"Error getting connection: ${err.getMessage}"),
          conn => ZIO.attempt(conn.close())
        )
    } yield true

    check
      .timeout(zio.Duration.fromSeconds(5))
      .map(_.getOrElse(false)) // false при таймауте
      .catchAll {
        case _: TimeoutException => ZIO.succeed(false)
        case e                   => ZIO.fail(new SQLException("DB check failed", e))
      }
  }

  override def saveLogInDb(err: ErrorLog): ZIO[DataSource, SQLException, Unit] = for {
    _ <- ZIO.logInfo(s"POSTGRES DB AVAILABLE SAVE LOG ${err.error_class}")
    _ <- run(
      ErrorLogSchema.insert(
        _.id_loglevel -> lift(err.id_loglevel),
        _.bb_module   -> lift(err.bb_module),
        _.bb_action   -> lift(err.bb_action),
        _.error_class -> lift(err.error_class),
        _.msg         -> lift(err.msg),
        _.for_admin   -> lift(err.for_admin)
      )
    )
  } yield ()

  override def getAdminAlerts: ZIO[DataSource, SQLException, List[AdminAlert]] = {
    val q = quote {
      sql"""
       select cl.id,
         FLOOR(EXTRACT(EPOCH FROM (LOCALTIMESTAMP - cl.ts_db)) / 3600)::int || ' hour. ' ||
         FLOOR(EXTRACT(EPOCH FROM (LOCALTIMESTAMP - cl.ts_db)) % 3600 / 60)::int || ' min. ' ||
         FLOOR(EXTRACT(EPOCH FROM (LOCALTIMESTAMP - cl.ts_db)) % 60)::int || ' sec.'
         AS readable_diff,
         concat(cl."module", '.', cl."action") as module_action,
         cl.msg
        from data.common_log cl
       where cl.for_admin = true
         and cl.is_sent_admin = false
         and cl.error_class = 'SQLException'
         and cl.action = 'saveWalletBalance'
         and cl.id_log_level = 3
       order by id
       """.as[Query[AdminAlert]]
    }
    ctx.run(q)
  }

  override def markAdminAlertsSent(ids: List[Long]): ZIO[DataSource, SQLException, Unit] =
    if (ids.isEmpty) ZIO.unit
    else {
      val sqlStr =
        s"""UPDATE data.common_log
           | SET is_sent_admin = true, sent_admin_ts_db = LOCALTIMESTAMP
           | WHERE id IN (${ids.mkString(",")})""".stripMargin
      val q      = quote {
        sql"#$sqlStr".as[Update[Long]]
      }
      ctx.run(q).unit
    }

  private def deleteByMeta(meta: ReglamentMetaRow): ZIO[DataSource, SQLException, Long] = for {
    _            <- ZIO.unit
    sqlStr        =
      s"""DELETE FROM data.${meta.table_name}
         | WHERE ${meta.ts_column} < (
         |   SELECT max(${meta.ts_column})
         |     - interval '1 day' * ${meta.keep_days}
         |   FROM data.${meta.table_name}
         |   WHERE ${meta.ts_column} IS NOT NULL
         | )
         |""".stripMargin
    deleteAction  = quote {
      sql"#$sqlStr".as[Delete[Any]]
    }
    delRowsCount <- ctx.run(deleteAction).tapError(err => ZIO.logError(s"SQL Error: ${err.getMessage}"))
  } yield delRowsCount

  override def executeReglamentCleanup: ZIO[DataSource, SQLException, Unit] =
    for {
      metaRows <- run(reglamentMetaSchema)
      _        <- ZIO.foreachDiscard(metaRows) { meta =>
        for {
          logId   <- run(
            reglamentLogSchema
              .insert(_.id_reglament -> lift(meta.id))
              .returning(_.id)
          )
          deleted <- deleteByMeta(meta)
          _       <- run(quote {
            reglamentLogSchema
              .filter(_.id == lift(logId))
              .update(
                _.end_ts       -> sql"localtimestamp".as[Option[java.sql.Timestamp]],
                _.deleted_rows -> lift(deleted)
              )
          })
        } yield ()
      }
    } yield ()

  def getSymbolAdviceProcs(mins: Int): ZIO[DataSource, SQLException, List[SymbolAdviceProc]] = {
    val q = quote {
      for {
        am  <- adviceMetaSchema
        rmi <- refAdviceMetaIntervalSchema.join(_.id_advice_meta == am.id)
        i   <- intervalSchema.join(_.id == rmi.id_interval)
        vs  <- symbolSchema
        if i.mins.isDefined && i.mins.contains(lift(mins)) &&
          vs.is_enabled && vs.is_tradable
      } yield SymbolAdviceProc(
        adviserId = am.id,
        idSymbol = vs.id,
        procedureName = am.proc,
        mins = i.mins.getOrElse(0)
      )
    }
    run(q)
  }

  def getAdviceIntervals: ZIO[DataSource, SQLException, List[IntervalIntMins]] = {
    val q = quote {
      (for {
        am  <- adviceMetaSchema
        rmi <- refAdviceMetaIntervalSchema.join(_.id_advice_meta == am.id)
        i   <- intervalSchema.join(_.id == rmi.id_interval)
        vs  <- symbolSchema
        if i.mins.isDefined && vs.is_enabled && vs.is_tradable
      } yield i.mins.getOrElse(0)).distinct
    }
    run(q)
  }

  private def getAdvice(sap: SymbolsAdviceProc): ZIO[DataSource, SQLException, List[Advice]] = {
    val q = quote {
      val advisorIdLifted = lift(sap.adviserId)
      val idSymbolsLifted = lift(sap.idSymbols.toList)
      val cIntervalLifted = lift(sap.mins.toString)
      val funcName        = lift(sap.func)

      val subQuery: Query[(Int, Option[Timestamp])] =
        InsertedCandle
          .filter(c =>
            idSymbolsLifted.contains(c.id_symbol) &&
              c.start_ts.isDefined &&
              c.c_interval == cIntervalLifted
          )
          .groupBy(_.id_symbol)
          .map { case (symbol, g) =>
            (symbol, g.map(_.ts_db).max)
          }
      InsertedCandle
        .filter(c =>
          c.start_ts.isDefined &&
            c.c_interval == cIntervalLifted
        )
        .filter(c =>
          subQuery.contains((c.id_symbol, c.ts_db)) &&
            // ---------------------------------------------------------------
            // not exists filter
            !adviceInsertSchema
              .filter(a =>
                a.adviser_id == advisorIdLifted &&
                  a.id_symbol == c.id_symbol &&
                  a.c_interval == c.c_interval &&
                  c.start_ts.isDefined &&
                  a.start_ts >= (c.start_ts.map(_ - 17100000L).getOrElse(0L)) &&
                  a.start_ts <= (c.start_ts.map(_ - 1L).getOrElse(0L))
              )
              .nonEmpty &&
            // ---------------------------------------------------------------
            sql"data.call_advice_function($funcName, ${c.id_symbol}, ${c.start_ts})".as[Option[String]].isDefined
        )
        .map { c =>
          Advice(
            adviser_id = advisorIdLifted,
            id_candle = c.id,
            id_symbol = c.id_symbol,
            ts_db = c.ts_db,
            start_ts = c.start_ts.getOrElse(0L),
            end_ts = c.end_ts,
            c_interval = c.c_interval,
            o = c.o,
            h = c.h,
            l = c.l,
            c = c.c,
            v = c.v,
            advice = sql"data.call_advice_function($funcName, ${c.id_symbol}, ${c.start_ts})".as[Option[String]]
          )
        }
    }
    run(q)
  }

  private def saveAdvice(advice: List[Advice]): ZIO[DataSource, SQLException, List[AdviceId]] =
    ZIO.logInfo(s"saveAdvice size = ${advice.size}").when(advice.nonEmpty) *>
      ZIO.foreach(advice) { a =>
        val q = quote {
          adviceInsertSchema
            .insert(
              _.adviser_id -> lift(a.adviser_id),
              _.id_candle  -> lift(a.id_candle),
              _.id_symbol  -> lift(a.id_symbol),
              _.ts_db      -> lift(a.ts_db),
              _.start_ts   -> lift(a.start_ts),
              _.end_ts     -> lift(a.end_ts),
              _.c_interval -> lift(a.c_interval),
              _.o          -> lift(a.o),
              _.h          -> lift(a.h),
              _.l          -> lift(a.l),
              _.c          -> lift(a.c),
              _.v          -> lift(a.v),
              _.advice     -> lift(a.advice)
            )
            .returning(_.id)
        }
        run(q)
      }

  override def getAndSaveAdvice(sap: SymbolsAdviceProc): ZIO[DataSource, SQLException, List[AdviceId]] = for {
    advice <- getAdvice(sap)
      .tapError(e => ZIO.logError(s"SQL fail: ${e.getMessage}"))
      .tapDefect(cause => ZIO.logError(s"Defect in getAdvice: ${cause.prettyPrint}"))
      .catchAllDefect(defect => ZIO.fail(new SQLException("Defect in getAdvice", defect)))
    ids    <- saveAdvice(advice)
  } yield ids

  /**
   * Reads unsent tips from the database and marks them as data.advice.is_sent_to_user = true
   */
  override def getAllAdvice(): ZIO[DataSource, SQLException, List[AdviceToUser]] = {
    val q = quote {
      for {
        a  <- adviceInsertSchema
        am <- adviceMetaSchema.join(_.id == a.adviser_id)
        s  <- symbolShort.join(_.id == a.id_symbol)
        if !a.is_sent_to_user
      } yield AdviceToUser(
        adviser_id = a.adviser_id,
        advice_description = am.advice_description,
        proc = am.proc,
        advice_id = a.id,
        id_candle = a.id_candle,
        start_ts = a.start_ts,
        id_symbol = a.id_symbol,
        symbol_code = s.code,
        ts_db = a.ts_db,
        c_interval = a.c_interval,
        last_price = a.c,
        advice = a.advice.getOrElse("-")
      )
    }

    for {
      adviceList <- run(q)
      ids         = adviceList.map(_.advice_id)
      _          <- ZIO.when(ids.nonEmpty) {
        run(quote {
          adviceInsertSchema
            .filter(a => liftQuery(ids).contains(a.id))
            .update(_.is_sent_to_user -> lift(true))
        })
      }
    } yield adviceList
  }

  override def getViewDeep(interval: String, deep_bars: Int): ZIO[DataSource, SQLException, List[ViewDeepLine]] = {
    val query = quote {
      sql"""
      SELECT * FROM data.view_deep(
        p_interval => ${lift(interval)},
        p_deep_bars => ${lift(deep_bars)}
      )
    """.as[Query[ViewDeepLine]]
    }
    ctx.run(query)
  }

  // Only users whose session is still open (ts_db_end is null) are returned: deactivated users must never be
  // loaded into the in-memory cache nor counted in refresh logs.
  override def getUsers: ZIO[DataSource, SQLException, List[DbUser]] =
    run(usersSchema.filter(u => u.ts_db_end.isEmpty))

  override def upsertUser(user: UsersInsert): ZIO[DataSource, SQLException, Unit] =
    run(
      usersInsertSchema
        .insertValue(lift(user))
        .onConflictUpdate(_.user_id)(
          (t, e) => t.is_bot                      -> e.is_bot,
          (t, e) => t.first_name                  -> e.first_name,
          (t, e) => t.last_name                   -> e.last_name,
          (t, e) => t.username                    -> e.username,
          (t, e) => t.language_code               -> e.language_code,
          (t, e) => t.is_premium                  -> e.is_premium,
          (t, e) => t.added_to_attachment_menu    -> e.added_to_attachment_menu,
          (t, e) => t.can_join_groups             -> e.can_join_groups,
          (t, e) => t.can_read_all_group_messages -> e.can_read_all_group_messages,
          (t, e) => t.supports_inline_queries     -> e.supports_inline_queries
        )
    ).unit

  // Closes the user's session (ts_db_end) and records why, so the bot stops sending to an unreachable chat.
  override def deactivateUser(tgUserId: Long, reason: String): ZIO[DataSource, SQLException, Unit] =
    run(
      sql"""update data.users
            set    ts_db_end = LOCALTIMESTAMP,
                   reason    = ${lift(reason)}
            where  user_id   = ${lift(tgUserId)}""".as[Delete[Any]]
    ).unit

  override def saveTgCommandLog(idUser: Int, command: String): ZIO[DataSource, SQLException, Unit] =
    run(
      tgCommandLogSchema.insert(
        _.id_user -> lift(idUser),
        _.command -> lift(command)
      )
    ).unit

}
