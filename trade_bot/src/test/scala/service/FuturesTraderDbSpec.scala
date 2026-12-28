package service

import bybit_model.LlmAdviceTradeLogInsert
import testsupport.{ DbTestFixtures, SqlSupport }
import zio.ZIO
import zio.test._
import zio.test.Assertion._

import javax.sql.DataSource

/**
 * Integration tests for the DB layer of automatic futures trading: migration seed, latest advice lookup, fresh price
 * selection and trade-log uniqueness. Uses the shared PostgreSQL test container.
 */
object FuturesTraderDbSpec extends ZIOSpecDefault {

  private val testSymbol = "ZZTESTETHUSDT"
  private val oldSymbol  = "ZZTESTOLDUSDT"

  private val cleanupPrices = SqlSupport.cleanup(
    s"""delete from data.futures_data
       | where id_symbol in (select id from data.symbol_futures where code in ('$testSymbol', '$oldSymbol'));
       | delete from data.symbol_futures where code in ('$testSymbol', '$oldSymbol')""".stripMargin
  )

  private val cleanupAdvice = SqlSupport.cleanup(
    """delete from data.llm_advice_trade_log
      | where id_llm_advice in (select id from data.llm_advice where advice_text like 'zztest-%');
      | delete from data.llm_advice where advice_text like 'zztest-%'""".stripMargin
  )

  private def insertSymbol(code: String): ZIO[DataSource, Throwable, Long] =
    SqlSupport.queryLong(
      s"""insert into data.symbol_futures(code) values ('$code')
         | on conflict (code) do update set code = excluded.code
         | returning id""".stripMargin
    )

  private def insertPrice(
    symbolId: Long,
    lastPrice: BigDecimal,
    markPrice: Option[BigDecimal],
    tsExpr: String
  ): ZIO[DataSource, Throwable, Unit] =
    SqlSupport.execute(
      s"""insert into data.futures_data(id_symbol, ts_db, last_price, mark_price)
         | values ($symbolId, $tsExpr, ${lastPrice.toString}, ${markPrice
          .map(_.toString)
          .getOrElse("null")})""".stripMargin
    )

  def spec: Spec[TestEnvironment, Any] =
    suite("FuturesTraderDbSpec")(
      test("trade_config seed exposes ETHUSDT, 25 USDT margin, 1% TP/SL, disabled by default") {
        for {
          cfg <- ZIO.serviceWithZIO[DatabaseService](_.getTradeConfig)
        } yield assertTrue(
          cfg.isDefined,
          cfg.get.id == 1,
          cfg.get.isEnabled == false,
          cfg.get.leverage == 1,
          cfg.get.symbol == "ETHUSDT",
          cfg.get.llmPromptFmId == 1,
          cfg.get.volumeUsdt == BigDecimal("25"),
          cfg.get.tpPrcnt == BigDecimal("1"),
          cfg.get.slPrcnt == BigDecimal("1")
        )
      },
      test("getLastLlmAdvice returns the latest advice of the prompt") {
        val program = for {
          _      <- cleanupAdvice
          _      <- SqlSupport.queryLong(
            "insert into data.llm_advice(llm_prompt_fm_id, advice, advice_text) values (1, 'hold', 'zztest-old') returning id"
          )
          newId  <- SqlSupport.queryLong(
            "insert into data.llm_advice(llm_prompt_fm_id, advice, advice_text) values (1, 'buy', 'zztest-new') returning id"
          )
          latest <- ZIO.serviceWithZIO[DatabaseService](_.getLastLlmAdvice(1))
        } yield assertTrue(latest.exists(a => a.id == newId.toInt && a.advice == "buy"))
        program.ensuring(cleanupAdvice)
      },
      test("prompt 1 is enabled in the seeded configuration") {
        for {
          enabled <- ZIO.serviceWithZIO[DatabaseService](_.isLlmPromptEnabled(1))
          missing <- ZIO.serviceWithZIO[DatabaseService](_.isLlmPromptEnabled(-999))
        } yield assertTrue(enabled, !missing)
      },
      test("getLastFuturesPrice prefers mark_price, falls back to last_price and respects max age") {
        val program =
          for {
            _          <- cleanupPrices
            id         <- insertSymbol(testSymbol)
            oldId      <- insertSymbol(oldSymbol)
            _          <- insertPrice(id, BigDecimal(1000), Some(BigDecimal(900)), "LOCALTIMESTAMP - interval '1 minute'")
            _          <- insertPrice(id, BigDecimal(1900), Some(BigDecimal(2000)), "LOCALTIMESTAMP")
            _          <- insertPrice(oldId, BigDecimal(500), None, "LOCALTIMESTAMP - interval '10 minutes'")
            fresh      <- ZIO.serviceWithZIO[DatabaseService](_.getLastFuturesPrice(testSymbol, 5))
            oldStrict  <- ZIO.serviceWithZIO[DatabaseService](_.getLastFuturesPrice(oldSymbol, 5))
            oldLoose   <- ZIO.serviceWithZIO[DatabaseService](_.getLastFuturesPrice(oldSymbol, 20))
            lastFallbk <- ZIO.serviceWithZIO[DatabaseService](_.getLastFuturesPrice(oldSymbol, 20))
          } yield assertTrue(
            fresh.contains(BigDecimal(2000)),
            oldStrict.isEmpty,
            oldLoose.contains(BigDecimal(500)),
            lastFallbk.contains(BigDecimal(500))
          )
        program.ensuring(cleanupPrices)
      },
      test("insertLlmAdviceTradeLog stores a row and unique(id_llm_advice) rejects duplicates") {
        val program = for {
          _        <- cleanupAdvice
          adviceId <- SqlSupport.queryLong(
            "insert into data.llm_advice(llm_prompt_fm_id, advice, advice_text) values (1, 'buy', 'zztest-log') returning id"
          )
          row       = LlmAdviceTradeLogInsert(
            id = 0L,
            idLlmAdvice = adviceId.toInt,
            symbol = "ETHUSDT",
            category = "linear",
            side = "Buy",
            orderType = "Market",
            qtyBasic = Some(BigDecimal("0.016")),
            qtyUsdt = Some(BigDecimal("50")),
            takeProfit = Some("3030"),
            stopLoss = Some("2970"),
            tpTriggerBy = Some("MarkPrice"),
            slTriggerBy = Some("MarkPrice"),
            tpOrderType = Some("Market"),
            slOrderType = Some("Market"),
            res = "OK orderId=1",
            openOrderId = Some("1")
          )
          _        <- ZIO.serviceWithZIO[DatabaseService](_.insertLlmAdviceTradeLog(row))
          has      <- ZIO.serviceWithZIO[DatabaseService](_.hasLlmAdviceTradeLog(adviceId.toInt))
          openId   <- SqlSupport.queryString(
            s"select open_order_id from data.llm_advice_trade_log where id_llm_advice = ${adviceId.toInt}"
          )
          dup      <- ZIO.serviceWithZIO[DatabaseService](_.insertLlmAdviceTradeLog(row)).either
        } yield assertTrue(has, openId.contains("1"), dup.isLeft)
        program.ensuring(cleanupAdvice)
      }
    ).provideLayerShared(DbTestFixtures.databaseService) @@ TestAspect.sequential
}
