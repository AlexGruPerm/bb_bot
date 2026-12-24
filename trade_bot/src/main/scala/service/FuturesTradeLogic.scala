package service

import bybit_model.{ FuturesOrderRequest, InstrumentInfo, TradeConfig }

import scala.math.BigDecimal.RoundingMode
import scala.util.Try

/**
 * Pure calculations of the automatic futures trading: side mapping, quantity/TP/SL derived from trade_config and
 * instrument filters. Kept free of ZIO/DB/network so it can be unit-tested directly.
 */
object FuturesTradeLogic {

  val PriceMaxAgeMinutes: Int = 5

  final case class InstrumentFilters(
    qtyStep: BigDecimal,
    tickSize: BigDecimal,
    minOrderQty: BigDecimal,
    minNotionalValue: BigDecimal
  )

  final case class PreparedOrder(
    qtyBasic: BigDecimal,
    takeProfit: BigDecimal,
    stopLoss: BigDecimal,
    request: FuturesOrderRequest
  )

  def sideFromAdvice(advice: String): Option[String] =
    advice.trim.toLowerCase match {
      case "buy"  => Some("Buy")
      case "sell" => Some("Sell")
      case _      => None
    }

  private def parseDecimal(name: String, raw: String): Either[String, BigDecimal] =
    Try(BigDecimal(raw.trim)).toEither.left.map(_ => s"Invalid $name: '$raw'")

  private def parseOptionalDecimal(name: String, raw: Option[String]): Either[String, BigDecimal] =
    raw.map(_.trim).filter(_.nonEmpty) match {
      case Some(v) => parseDecimal(name, v)
      case None    => Right(BigDecimal(0))
    }

  def parseFilters(info: InstrumentInfo): Either[String, InstrumentFilters] =
    for {
      qtyStep          <- parseDecimal("qtyStep", info.lotSizeFilter.qtyStep)
      tickSize         <- parseDecimal("tickSize", info.priceFilter.tickSize)
      minOrderQty      <- parseOptionalDecimal("minOrderQty", info.lotSizeFilter.minOrderQty)
      minNotionalValue <- parseOptionalDecimal("minNotionalValue", info.lotSizeFilter.minNotionalValue)
      _                <- Either.cond(qtyStep > 0, (), "qtyStep must be > 0")
      _                <- Either.cond(tickSize > 0, (), "tickSize must be > 0")
      _                <- Either.cond(minOrderQty >= 0, (), "minOrderQty must be >= 0")
      _                <- Either.cond(minNotionalValue >= 0, (), "minNotionalValue must be >= 0")
    } yield InstrumentFilters(qtyStep, tickSize, minOrderQty, minNotionalValue)

  /** Rounds down to a multiple of `step` (used for order qty so we never exceed the configured margin). */
  def floorToStep(value: BigDecimal, step: BigDecimal): BigDecimal =
    (value / step).setScale(0, RoundingMode.DOWN) * step

  /** Rounds a price to the nearest multiple of `tick`. */
  def roundToTick(value: BigDecimal, tick: BigDecimal): BigDecimal =
    (value / tick).setScale(0, RoundingMode.HALF_UP) * tick

  def formatNumber(value: BigDecimal): String =
    value.bigDecimal.stripTrailingZeros().toPlainString

  /**
   * Builds a Market order with attached TP/SL for the given side.
   *
   * @param price
   *   current price (mark_price/last_price from data.futures_data)
   */
  def prepareOrder(
    cfg: TradeConfig,
    side: String,
    price: BigDecimal,
    filters: InstrumentFilters
  ): Either[String, PreparedOrder] =
    if (price <= 0) Left(s"Price must be > 0, got $price")
    else if (cfg.volumeUsdt <= 0) Left(s"volume_usdt must be > 0, got ${cfg.volumeUsdt}")
    else if (cfg.leverage <= 0) Left(s"leverage must be > 0, got ${cfg.leverage}")
    else {
      val qtyRaw   = cfg.volumeUsdt * BigDecimal(cfg.leverage) / price
      val qty      = floorToStep(qtyRaw, filters.qtyStep)
      val notional = qty * price

      for {
        _    <- Either.cond(qty > 0, (), s"qty after rounding is 0 (raw=$qtyRaw, qtyStep=${filters.qtyStep})")
        _    <- Either.cond(
          qty >= filters.minOrderQty,
          (),
          s"qty $qty is below minOrderQty ${filters.minOrderQty}"
        )
        _    <- Either.cond(
          filters.minNotionalValue <= 0 || notional >= filters.minNotionalValue,
          (),
          s"notional $notional is below minNotionalValue ${filters.minNotionalValue}"
        )
        tpSl <- (side match {
          case "Buy"  =>
            Right[String, (BigDecimal, BigDecimal)](
              (price * (1 + cfg.tpPrcnt / 100), price * (1 - cfg.slPrcnt / 100))
            )
          case "Sell" =>
            Right[String, (BigDecimal, BigDecimal)](
              (price * (1 - cfg.tpPrcnt / 100), price * (1 + cfg.slPrcnt / 100))
            )
          case other  => Left(s"Unsupported side: $other")
        }): Either[String, (BigDecimal, BigDecimal)]
        tp    = roundToTick(tpSl._1, filters.tickSize)
        sl    = roundToTick(tpSl._2, filters.tickSize)
        _    <- Either.cond(
          side match {
            case "Buy"  => tp > price && sl < price
            case "Sell" => tp < price && sl > price
            case _      => false
          },
          (),
          s"TP/SL direction invalid after rounding: side=$side price=$price tp=$tp sl=$sl"
        )
      } yield PreparedOrder(
        qtyBasic = qty,
        takeProfit = tp,
        stopLoss = sl,
        request = FuturesOrderRequest(
          category = "linear",
          symbol = cfg.symbol,
          side = side,
          orderType = "Market",
          qty = formatNumber(qty),
          takeProfit = formatNumber(tp),
          stopLoss = formatNumber(sl),
          tpslMode = "Full",
          tpTriggerBy = "MarkPrice",
          slTriggerBy = "MarkPrice",
          tpOrderType = "Market",
          slOrderType = "Market",
          positionIdx = 0,
          reduceOnly = false,
          timeInForce = "IOC"
        )
      )
    }
}
