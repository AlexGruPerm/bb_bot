package bybit_model

import zio.json.{ DeriveJsonDecoder, DeriveJsonEncoder, JsonDecoder, JsonEncoder }

/** Body of `POST /v5/order/create` for a linear futures Market order with TP/SL attached. */
final case class FuturesOrderRequest(
  category: String,
  symbol: String,
  side: String,
  orderType: String,
  qty: String,
  takeProfit: String,
  stopLoss: String,
  tpslMode: String,
  tpTriggerBy: String,
  slTriggerBy: String,
  tpOrderType: String,
  slOrderType: String,
  positionIdx: Int,
  reduceOnly: Boolean,
  timeInForce: String
)

object FuturesOrderRequest {
  implicit val encoder: JsonEncoder[FuturesOrderRequest] = DeriveJsonEncoder.gen[FuturesOrderRequest]
  implicit val decoder: JsonDecoder[FuturesOrderRequest] = DeriveJsonDecoder.gen[FuturesOrderRequest]
}

/** Body of `POST /v5/position/set-leverage`. */
final case class SetLeverageRequest(
  category: String,
  symbol: String,
  buyLeverage: String,
  sellLeverage: String
)

object SetLeverageRequest {
  implicit val encoder: JsonEncoder[SetLeverageRequest] = DeriveJsonEncoder.gen[SetLeverageRequest]
  implicit val decoder: JsonDecoder[SetLeverageRequest] = DeriveJsonDecoder.gen[SetLeverageRequest]
}

/** Response of `POST /v5/position/set-leverage`. */
final case class ApiRespSetLeverage(
  retCode: Int,
  retMsg: String,
  result: SetLeverageResult,
  retExtInfo: Option[Map[String, String]],
  time: Option[Long]
)

final case class SetLeverageResult(
  category: Option[String],
  symbol: Option[String],
  buyLeverage: Option[String],
  sellLeverage: Option[String]
)

object ApiRespSetLeverage {
  implicit val encoder: JsonEncoder[ApiRespSetLeverage] = DeriveJsonEncoder.gen[ApiRespSetLeverage]
  implicit val decoder: JsonDecoder[ApiRespSetLeverage] = DeriveJsonDecoder.gen[ApiRespSetLeverage]
}

object SetLeverageResult {
  implicit val encoder: JsonEncoder[SetLeverageResult] = DeriveJsonEncoder.gen[SetLeverageResult]
  implicit val decoder: JsonDecoder[SetLeverageResult] = DeriveJsonDecoder.gen[SetLeverageResult]
}

/** Response of `GET /v5/market/instruments-info`. */
final case class ApiRespInstrumentsInfo(
  retCode: Int,
  retMsg: String,
  result: InstrumentsInfoResult,
  retExtInfo: Option[Map[String, String]],
  time: Option[Long]
)

final case class InstrumentsInfoResult(
  category: String,
  list: List[InstrumentInfo],
  nextPageCursor: Option[String] = None
)

final case class InstrumentInfo(
  symbol: String,
  lotSizeFilter: LotSizeFilter,
  priceFilter: PriceFilter,
  symbolType: Option[String] = None,
  fullName: Option[String] = None,
  underlyingTicker: Option[String] = None,
  marketRegion: Option[String] = None
)

final case class LotSizeFilter(
  qtyStep: String,
  minOrderQty: Option[String],
  minNotionalValue: Option[String]
)

final case class PriceFilter(
  tickSize: String
)

object ApiRespInstrumentsInfo {
  implicit val encoder: JsonEncoder[ApiRespInstrumentsInfo] = DeriveJsonEncoder.gen[ApiRespInstrumentsInfo]
  implicit val decoder: JsonDecoder[ApiRespInstrumentsInfo] = DeriveJsonDecoder.gen[ApiRespInstrumentsInfo]
}

object InstrumentsInfoResult {
  implicit val encoder: JsonEncoder[InstrumentsInfoResult] = DeriveJsonEncoder.gen[InstrumentsInfoResult]
  implicit val decoder: JsonDecoder[InstrumentsInfoResult] = DeriveJsonDecoder.gen[InstrumentsInfoResult]
}

object InstrumentInfo {
  implicit val encoder: JsonEncoder[InstrumentInfo] = DeriveJsonEncoder.gen[InstrumentInfo]
  implicit val decoder: JsonDecoder[InstrumentInfo] = DeriveJsonDecoder.gen[InstrumentInfo]
}

object LotSizeFilter {
  implicit val encoder: JsonEncoder[LotSizeFilter] = DeriveJsonEncoder.gen[LotSizeFilter]
  implicit val decoder: JsonDecoder[LotSizeFilter] = DeriveJsonDecoder.gen[LotSizeFilter]
}

object PriceFilter {
  implicit val encoder: JsonEncoder[PriceFilter] = DeriveJsonEncoder.gen[PriceFilter]
  implicit val decoder: JsonDecoder[PriceFilter] = DeriveJsonDecoder.gen[PriceFilter]
}

/** Response of `POST /v5/order/create` for linear futures (Bybit returns orderId as a UUID string). */
final case class ApiRespCreateOrderFutures(
  retCode: Int,
  retMsg: String,
  result: CreateFuturesOrderResult,
  retExtInfo: Option[Map[String, String]],
  time: Option[Long]
)

final case class CreateFuturesOrderResult(
  orderId: String,
  orderLinkId: Option[String]
)

object ApiRespCreateOrderFutures {
  implicit val encoder: JsonEncoder[ApiRespCreateOrderFutures] = DeriveJsonEncoder.gen[ApiRespCreateOrderFutures]
  implicit val decoder: JsonDecoder[ApiRespCreateOrderFutures] = DeriveJsonDecoder.gen[ApiRespCreateOrderFutures]
}

object CreateFuturesOrderResult {
  implicit val encoder: JsonEncoder[CreateFuturesOrderResult] = DeriveJsonEncoder.gen[CreateFuturesOrderResult]
  implicit val decoder: JsonDecoder[CreateFuturesOrderResult] = DeriveJsonDecoder.gen[CreateFuturesOrderResult]
}
