package service

import bybit_model.{
  ApiRespCreateOrderFutures,
  ApiRespInstrumentsInfo,
  FuturesOrderRequest,
  InstrumentInfo,
  LotSizeFilter,
  PriceFilter,
  TradeConfig
}
import zio.json.{ DecoderOps, EncoderOps }
import zio.test.Assertion._
import zio.test._

object FuturesTradeLogicSpec extends ZIOSpecDefault {

  import FuturesTradeLogic._

  private val cfg = TradeConfig(
    id = 1,
    isEnabled = true,
    leverage = 1,
    symbol = "ETHUSDT",
    llmPromptFmId = 1,
    volumeUsdt = BigDecimal(50),
    tpPrcnt = BigDecimal(1),
    slPrcnt = BigDecimal(1)
  )

  private val instrument = InstrumentInfo(
    symbol = "ETHUSDT",
    lotSizeFilter = LotSizeFilter(
      qtyStep = "0.001",
      minOrderQty = Some("0.001"),
      minNotionalValue = Some("5")
    ),
    priceFilter = PriceFilter(tickSize = "0.01")
  )

  private val filters = parseFilters(instrument).toOption.get

  def spec: Spec[TestEnvironment, Any] =
    suite("FuturesTradeLogicSpec")(
      test("parseFilters reads qtyStep, tickSize and minimums") {
        assertTrue(
          filters == InstrumentFilters(
            qtyStep = BigDecimal("0.001"),
            tickSize = BigDecimal("0.01"),
            minOrderQty = BigDecimal("0.001"),
            minNotionalValue = BigDecimal("5")
          )
        )
      },
      test("parseFilters treats missing minNotionalValue as 0 and rejects non-positive step") {
        val noMin = instrument.copy(lotSizeFilter = instrument.lotSizeFilter.copy(minNotionalValue = None))
        val bad   = instrument.copy(lotSizeFilter = instrument.lotSizeFilter.copy(qtyStep = "0"))
        assertTrue(
          parseFilters(noMin).map(_.minNotionalValue) == Right(BigDecimal(0)),
          parseFilters(bad).isLeft
        )
      },
      test("sideFromAdvice maps buy/sell case-insensitively and ignores hold") {
        assertTrue(
          sideFromAdvice("buy") == Some("Buy"),
          sideFromAdvice(" SELL ") == Some("Sell"),
          sideFromAdvice("hold") == None
        )
      },
      test("floorToStep rounds down and roundToTick rounds half-up") {
        assertTrue(
          floorToStep(BigDecimal("0.016999"), BigDecimal("0.001")) == BigDecimal("0.016"),
          roundToTick(BigDecimal("3366.6633"), BigDecimal("0.01")) == BigDecimal("3366.66"),
          formatNumber(BigDecimal("3030.00")) == "3030",
          formatNumber(BigDecimal("0.0160")) == "0.016"
        )
      },
      test("prepares a Buy market order with TP above and SL below the price") {
        val prepared = prepareOrder(cfg, "Buy", BigDecimal(3000), filters).toOption.get
        val req      = prepared.request

        assertTrue(
          prepared.qtyBasic == BigDecimal("0.016"),
          prepared.takeProfit == BigDecimal("3030"),
          prepared.stopLoss == BigDecimal("2970"),
          req.category == "linear",
          req.symbol == "ETHUSDT",
          req.side == "Buy",
          req.orderType == "Market",
          req.qty == "0.016",
          req.takeProfit == "3030",
          req.stopLoss == "2970",
          req.tpslMode == "Full",
          req.tpTriggerBy == "MarkPrice",
          req.slTriggerBy == "MarkPrice",
          req.tpOrderType == "Market",
          req.slOrderType == "Market",
          req.positionIdx == 0,
          req.reduceOnly == false,
          req.timeInForce == "IOC"
        )
      },
      test("prepares a Sell market order with TP below and SL above the price") {
        val prepared = prepareOrder(cfg, "Sell", BigDecimal(3000), filters).toOption.get
        assertTrue(
          prepared.request.side == "Sell",
          prepared.takeProfit == BigDecimal("2970"),
          prepared.stopLoss == BigDecimal("3030"),
          prepared.request.takeProfit == "2970",
          prepared.request.stopLoss == "3030"
        )
      },
      test("leverage scales the position quantity") {
        val prepared = prepareOrder(cfg.copy(leverage = 10), "Buy", BigDecimal(3000), filters).toOption.get
        assertTrue(prepared.qtyBasic == BigDecimal("0.166"))
      },
      test("rejects qty rounded to zero or below minimums") {
        val zeroQty          = prepareOrder(cfg.copy(volumeUsdt = BigDecimal("0.01")), "Buy", BigDecimal(3000), filters)
        val belowMinQty      = prepareOrder(
          cfg,
          "Buy",
          BigDecimal(3000),
          filters.copy(minOrderQty = BigDecimal("1"))
        )
        val belowMinNotional = prepareOrder(
          cfg,
          "Buy",
          BigDecimal(3000),
          filters.copy(minNotionalValue = BigDecimal("1000"))
        )
        assertTrue(
          zeroQty.left.exists(_.contains("qty after rounding is 0")),
          belowMinQty.left.exists(_.contains("minOrderQty")),
          belowMinNotional.left.exists(_.contains("minNotionalValue"))
        )
      },
      test("rejects unsupported side and non-positive price") {
        assertTrue(
          prepareOrder(cfg, "Hold", BigDecimal(3000), filters).isLeft,
          prepareOrder(cfg, "Buy", BigDecimal(0), filters).isLeft
        )
      },
      test("FuturesOrderRequest encodes Bybit field names") {
        val json = FuturesOrderRequest(
          category = "linear",
          symbol = "ETHUSDT",
          side = "Buy",
          orderType = "Market",
          qty = "0.016",
          takeProfit = "3030",
          stopLoss = "2970",
          tpslMode = "Full",
          tpTriggerBy = "MarkPrice",
          slTriggerBy = "MarkPrice",
          tpOrderType = "Market",
          slOrderType = "Market",
          positionIdx = 0,
          reduceOnly = false,
          timeInForce = "IOC"
        ).toJson

        assertTrue(
          json.contains("\"category\":\"linear\""),
          json.contains("\"symbol\":\"ETHUSDT\""),
          json.contains("\"orderType\":\"Market\""),
          json.contains("\"tpslMode\":\"Full\""),
          json.contains("\"tpTriggerBy\":\"MarkPrice\""),
          json.contains("\"positionIdx\":0"),
          json.contains("\"reduceOnly\":false"),
          json.contains("\"timeInForce\":\"IOC\"")
        )
      },
      test("decodes instruments-info response ignoring extra fields and missing optional retExtInfo/time") {
        val src    =
          """{"retCode":0,"retMsg":"OK","result":{"category":"linear","list":[{"symbol":"ETHUSDT","lotSizeFilter":{"qtyStep":"0.001","minOrderQty":"0.001","minNotionalValue":"5","maxOrderQty":"100"},"priceFilter":{"tickSize":"0.01","minPrice":"0.01"},"extra":"x"}]}}"""
        val parsed = src.fromJson[ApiRespInstrumentsInfo]
        assertTrue(
          parsed.isRight,
          parsed.toOption.flatMap(_.result.list.headOption).exists(_.symbol == "ETHUSDT"),
          parsed.toOption.flatMap(_.result.list.headOption).flatMap(_.lotSizeFilter.minNotionalValue) == Some("5")
        )
      },
      test("decodes futures create-order response with UUID string orderId") {
        val src    =
          """{"retCode":0,"retMsg":"OK","result":{"orderId":"c3615b8e-cfc7-4299-9cb4-4e9651cfae13","orderLinkId":""},"retExtInfo":{},"time":1797845288317}"""
        val parsed = src.fromJson[ApiRespCreateOrderFutures]
        assertTrue(
          parsed.isRight,
          parsed.toOption.map(_.result.orderId) == Some("c3615b8e-cfc7-4299-9cb4-4e9651cfae13")
        )
      }
    )
}
