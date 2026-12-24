package bybit_model

import java.sql.Timestamp

/** Bybit symbol metadata from `/v5/market/instruments-info`, keyed by symbol code for upsert. */
final case class SymbolFuturesInfoInsert(
  code: String,
  symbolType: String,
  fullName: Option[String],
  underlyingTicker: Option[String],
  marketRegion: Option[String]
)

/** Row of data.symbol_futures_info. */
final case class SymbolFuturesInfoRow(
  idSymbol: Int,
  symbolType: String,
  fullName: Option[String],
  underlyingTicker: Option[String],
  marketRegion: Option[String],
  tsDb: Timestamp
)
