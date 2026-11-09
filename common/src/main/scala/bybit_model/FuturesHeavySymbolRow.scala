package bybit_model

/**
 * One row of the "heaviest futures with price" block fed to the LLM (see the ranked CTE over
 * data.futures_data_price_oi_metrics_symbol joined with data.futures_data). One line per (snapshot `rn`, symbol), where
 * `oiRank` ranks the symbols of that snapshot by total open interest (1 = heaviest). `lastPrice` is the price at the
 * snapshot moment and `lastPrice1hAgo` the price one hour before it, so the LLM can see the per-symbol move.
 */
case class FuturesHeavySymbolRow(
  rn: Long,
  tsDb: java.time.LocalDateTime,
  oiRank: Long,
  code: String,
  grpCode: String,
  totalOiUsdt: Option[BigDecimal],
  prcntOi: Option[BigDecimal],
  lastPrice: Option[BigDecimal],
  lastPrice1hAgo: Option[BigDecimal]
)
