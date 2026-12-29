package model

import app.UserId
import com.bot4s.telegram.models.User

trait Ask {
  def cmd: String
}

final case class GetCommonBalance(user: User) extends Ask {
  override def cmd: String = "/getCommonBalance"
}

final case class GetSymbolsBalance(user: User) extends Ask {
  override def cmd: String = "/getSymbolsBalance"
}

final case class HelpFrom(user: User) extends Ask {
  override def cmd: String = "/help"
}

final case class GetViewDeep(interval: String, deep_bars: Int, user: User) extends Ask {
  override def cmd: String = s"/getViewDeep $interval $deep_bars"
}

final case class GetViewDeepInvalid(args: String, user: User) extends Ask {
  override def cmd: String = s"/getViewDeep $args"
}

/** Sends admin error alerts (from data.common_log) to all active admins. */
final case class SendAdminErrorLog(message: String) extends Ask {
  override def cmd: String = "/sendAdminErrorLog"
}

/** Sends an open positions PnL change notification to all active admins. */
final case class SendPositionsPnlAlert(message: String) extends Ask {
  override def cmd: String = "/sendPositionsPnlAlert"
}

/**
 * Broadcasts an LLM advice: buy/sell go out with the explanation, hold only as a short note plus a /get_hold_descr link
 * (which needs the llm_advice row id). The header line carries the llm prompt id (data.llm_advice.llm_prompt_fm_id)
 * plus the meta parameters of the metrics snapshot it was built from (compare interval / execution period).
 */
final case class LlmFuturesMetricsAdvice(
  adviceId: Int,
  llmPromptFmId: Int,
  compareIntervalMin: Int,
  executeEveryMins: Int,
  advice: String,
  adviceText: String
) extends Ask {
  override def cmd: String = "/llm_fut_metr_advice"
}

/** Returns the explanation (advice_text) of a stored LLM advice by its id, requested by a user. */
final case class GetLlmAdviceDescr(adviceId: Int, user: User) extends Ask {
  override def cmd: String = s"/get_hold_descr $adviceId"
}

/** Invalid /get_hold_descr invocation (bad or missing argument). */
final case class GetLlmAdviceDescrInvalid(args: String, user: User) extends Ask {
  override def cmd: String = s"/get_hold_descr $args"
}

/** Closed futures positions statistics report (/ftstat or /ftstat N, N days back). */
final case class GetFtStat(days: Option[Int], user: User) extends Ask {
  override def cmd: String = days.fold("/ftstat")(d => s"/ftstat $d")
}

/** Closed futures positions statistics report for ALL days plus TOTAL row. */
final case class GetFtStatAll(user: User) extends Ask {
  override def cmd: String = "/ftstat_all"
}

/** Invalid /ftstat invocation (non-integer, out of range or too many arguments). */
final case class GetFtStatInvalid(args: String, user: User) extends Ask {
  override def cmd: String = s"/ftstat $args"
}
