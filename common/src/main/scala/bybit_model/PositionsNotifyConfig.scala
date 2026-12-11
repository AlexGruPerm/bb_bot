package bybit_model

/**
 * Single-row online configuration of the open positions PnL notifier (data.positions_notify_config).
 *
 * @param checkIntervalMinutes
 *   how often to poll open positions and compare unrealised PnL
 * @param totalPnlThresholdPercent
 *   notify admins when the total unrealised PnL changes by this percent
 * @param singlePnlThresholdPercent
 *   notify admins when a single code+side unrealised PnL changes by this percent
 */
case class PositionsNotifyConfig(
  id: Int,
  checkIntervalMinutes: Int,
  totalPnlThresholdPercent: BigDecimal,
  singlePnlThresholdPercent: BigDecimal,
  isEnabled: Boolean
)
