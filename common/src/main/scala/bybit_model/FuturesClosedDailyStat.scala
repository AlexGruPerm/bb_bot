package bybit_model

/** One row of the /ftstat daily closed-positions report: TOTAL row plus per-day breakdown rows. */
final case class FuturesClosedDailyStat(
  day: String,
  pnl_prof: BigDecimal,
  pnl_loss: BigDecimal,
  pnl_sum: BigDecimal,
  cnt_prof: Long,
  cnt_loss: Long,
  cnt_sum: Long,
  percent_prof_orders: Option[BigDecimal],
  percent_loss_orders: Option[BigDecimal],
  avg_pnl_prof_orders: Option[BigDecimal],
  avg_pnl_loss_orders: Option[BigDecimal],
  avg_pnl: Option[BigDecimal]
)
