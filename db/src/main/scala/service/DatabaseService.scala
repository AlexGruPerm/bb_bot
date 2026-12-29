package service

import bybit_model.Types.{ AdviceId, IntervalIntMins, SymbolId }
import bybit_model.{
  AdminAlert,
  AdviceToUser,
  ApiRespWalletBalance,
  Coin,
  CommonWalletBalance,
  CurrentCandle,
  DbUser,
  ErrorLog,
  FuturesClosedDailyStat,
  FuturesDataResult,
  FuturesHeavySymbolRow,
  FuturesMetrics,
  FuturesMetricsLlmRow,
  FuturesMetricsMeta,
  FuturesPositionClosedInsert,
  FuturesPositionInsert,
  FuturesPositionsConfig,
  KLine,
  KLineTopic,
  LlmAdviceLast,
  LlmAdviceTradeLogInsert,
  LlmPrompt,
  LogLevel,
  OpenInterestResult,
  OrderBookResult,
  OrderItemInfoInsert,
  PositionsNotifyConfig,
  RefSymbolsIntervals,
  Symbol,
  SymbolAdviceProc,
  SymbolFuturesInfoInsert,
  SymbolsAdviceProc,
  SymbolsBalance,
  TgCommandLog,
  TradeAdviceOrder,
  TradeAdviceSelect,
  TradeConfig,
  UsersInsert,
  ViewDeepLine
}
import conf._
import postgresql.{ PostgresDatasource, PostgresqlService }
import zio.{ Ref, ZIO, ZLayer }

import java.sql.SQLException
import javax.sql.DataSource

trait DatabaseService {
  def isAvailiable: ZIO[DataSource, SQLException, Boolean]
  def getSymbols: ZIO[DataSource, SQLException, Set[Symbol]]
  def getCoins: ZIO[DataSource, SQLException, Set[Coin]]
  def getLogLevels: ZIO[DataSource, SQLException, Set[LogLevel]]
  def refSymbolsIntervals(symbols: Set[SymbolId]): ZIO[DataSource, SQLException, Set[RefSymbolsIntervals]]
  def saveOrderBook(symbol: Symbol, orderBook: OrderBookResult): ZIO[DataSource, SQLException, Unit]
  def saveOpenInterest(symbol: Symbol, orderBook: OpenInterestResult): ZIO[DataSource, SQLException, Unit]
  def saveFuturesData(futuresData: FuturesDataResult): ZIO[DataSource, SQLException, Unit]
  def getFuturesMetrics: ZIO[DataSource, SQLException, List[FuturesMetrics]]
  def getFuturesMetricsMeta: ZIO[DataSource, SQLException, List[FuturesMetricsMeta]]
  def executeFuturesMetricsAnalysis(
    metric: FuturesMetrics,
    meta: FuturesMetricsMeta
  ): ZIO[DataSource, SQLException, Unit]
  def getLlmPrompts: ZIO[DataSource, SQLException, List[LlmPrompt]]

  /** Returns the futures metrics meta configuration (data.futures_metrics_meta) by its id, if it exists. */
  def getFuturesMetricsMetaById(id: Int): ZIO[DataSource, SQLException, Option[FuturesMetricsMeta]]
  def getFuturesMetricsLlmSnapshot(metaId: Int): ZIO[DataSource, SQLException, List[FuturesMetricsLlmRow]]

  /**
   * The heaviest `topN` futures (by OI) of each recent snapshot, with price now and one hour ago. `rn` aligns with
   * getFuturesMetricsLlmSnapshot so the two blocks can be shown together to the LLM.
   */
  def getFuturesHeavySymbols(
    metaId: Int,
    topN: Int
  ): ZIO[DataSource, SQLException, List[FuturesHeavySymbolRow]]

  /** Inserts one append-only snapshot row per open position (only positions with size > 0 are stored). */
  def saveFuturesPositions(positions: List[FuturesPositionInsert]): ZIO[DataSource, SQLException, Unit]

  /**
   * Inserts closed positions, ignoring duplicates on (id_symbol_futures, order_id, updated_time). Symbols missing in
   * data.symbol_futures are added first, so the FK never rejects a fresh Bybit symbol.
   */
  def saveFuturesPositionsClosed(items: List[FuturesPositionClosedInsert]): ZIO[DataSource, SQLException, Unit]

  /**
   * Finds the llm_advice_trade_log id for a closed position: same symbol, opposite position side (closed side is the
   * closing order side) and open timestamp close to createdTimeMs.
   */
  def findTradeLogIdForClosedPosition(
    symbol: String,
    positionSide: String,
    createdTimeMs: Long
  ): ZIO[DataSource, SQLException, Option[Long]]

  /** Resolves a data.symbol_futures id by symbol code, inserting the code when it is not in the dictionary yet. */
  def resolveSymbolFuturesId(code: String): ZIO[DataSource, SQLException, Int]

  /**
   * Upserts Bybit instrument metadata into data.symbol_futures_info. Missing symbols are added to data.symbol_futures
   * first, so the FK never rejects a fresh Bybit listing.
   */
  def saveSymbolFuturesInfo(items: List[SymbolFuturesInfoInsert]): ZIO[DataSource, SQLException, Unit]

  /** Online configuration of the futures positions collector (data.futures_positions_config, single row). */
  def getFuturesPositionsConfig: ZIO[DataSource, SQLException, Option[FuturesPositionsConfig]]

  /** Online configuration of the open positions PnL notifier (data.positions_notify_config, single row). */
  def getPositionsNotifyConfig: ZIO[DataSource, SQLException, Option[PositionsNotifyConfig]]
  def insertLlmAdvice(promptId: Int, advice: String, adviceText: String): ZIO[DataSource, SQLException, Int]
  def insertLlmAdviceSourceResponse(
    llmAdviceId: Option[Int],
    request: String,
    response: String
  ): ZIO[DataSource, SQLException, Unit]
  def markLlmAdviceSent(id: Int): ZIO[DataSource, SQLException, Unit]
  def saveBar(
    kline: KLine,
    ref: Ref[Map[KLineTopic, CurrentCandle]],
    symbol: Symbol
  ): ZIO[DataSource, SQLException, Unit]
  def saveWalletBalance(coins: Set[Coin], walletBalance: ApiRespWalletBalance): ZIO[DataSource, SQLException, Unit]
  def getMaxWalletBalanceId: ZIO[DataSource, SQLException, Long]
  def getCommonWalletBalance(maxWalletBalanceId: Long): ZIO[DataSource, SQLException, CommonWalletBalance]
  def getSymbolsBalance(maxWalletBalanceId: Long): ZIO[DataSource, SQLException, List[SymbolsBalance]]
  // def getTradeAdvice(symbol: Symbol): ZIO[DataSource, SQLException, Option[TradeAdviceSelect]]
  // def saveTradeAdviceOrder(order: TradeAdviceOrder): ZIO[DataSource, SQLException, Unit]
  def saveOrderHistory(order: OrderItemInfoInsert): ZIO[DataSource, SQLException, Unit]
  def saveLogInDb(err: ErrorLog): ZIO[DataSource, SQLException, Unit]
  def getAdminAlerts: ZIO[DataSource, SQLException, List[AdminAlert]]
  def markAdminAlertsSent(ids: List[Long]): ZIO[DataSource, SQLException, Unit]
  def executeReglamentCleanup: ZIO[DataSource, SQLException, Unit]
  def getAdviceIntervals: ZIO[DataSource, SQLException, List[IntervalIntMins]]
  def getSymbolAdviceProcs(mins: Int): ZIO[DataSource, SQLException, List[SymbolAdviceProc]]
  def getAndSaveAdvice(sap: SymbolsAdviceProc): ZIO[DataSource, SQLException, List[AdviceId]]
  def getAllAdvice(): ZIO[DataSource, SQLException, List[AdviceToUser]]
  def getViewDeep(interval: String, deep_bars: Int): ZIO[DataSource, SQLException, List[ViewDeepLine]]

  /** Active users only: rows with `ts_db_end` set are deactivated and excluded. */
  def getUsers: ZIO[DataSource, SQLException, List[DbUser]]
  def upsertUser(user: UsersInsert): ZIO[DataSource, SQLException, Unit]
  def deactivateUser(tgUserId: Long, reason: String): ZIO[DataSource, SQLException, Unit]
  def saveTgCommandLog(idUser: Int, command: String): ZIO[DataSource, SQLException, Unit]
  def getLlmAdviceText(id: Int): ZIO[DataSource, SQLException, Option[String]]

  /** Single-row automatic futures trading configuration (data.trade_config). */
  def getTradeConfig: ZIO[DataSource, SQLException, Option[TradeConfig]]

  /** Latest advice of the given LLM prompt (data.llm_advice ORDER BY id DESC LIMIT 1). */
  def getLastLlmAdvice(promptId: Int): ZIO[DataSource, SQLException, Option[LlmAdviceLast]]

  /** Whether the LLM prompt is currently enabled (data.llm_prompts_futures_metrics.is_enabled). */
  def isLlmPromptEnabled(promptId: Int): ZIO[DataSource, SQLException, Boolean]

  /**
   * Latest saved price of a futures symbol from data.futures_data (prefers mark_price, falls back to last_price), only
   * when the row is not older than `maxAgeMinutes`.
   */
  def getLastFuturesPrice(symbol: String, maxAgeMinutes: Int): ZIO[DataSource, SQLException, Option[BigDecimal]]

  /** Whether a trade attempt was already logged for this llm_advice row. */
  def hasLlmAdviceTradeLog(idLlmAdvice: Int): ZIO[DataSource, SQLException, Boolean]

  /** Appends one trade attempt to data.llm_advice_trade_log. */
  def insertLlmAdviceTradeLog(row: LlmAdviceTradeLogInsert): ZIO[DataSource, SQLException, Unit]

  /**
   * Id of the latest LLM advice (data.llm_advice.id) that successfully opened a position on the given symbol/side,
   * resolved through data.llm_advice_trade_log.
   */
  def getLastLlmAdviceIdForPosition(symbol: String, side: String): ZIO[DataSource, SQLException, Option[Int]]

  /** Symbols to snapshot technical analysis stats for (data.fut_symbols_snap_tech_anal). */
  def getFutSymbolsSnapTechAnal: ZIO[DataSource, SQLException, List[Int]]

  /** Saves one latest EMA/ADX/ER snapshot row for the given symbol linked to the LLM advice. */
  def saveFuturesTechAnalStat(idSymbol: Int, idLlmAdvice: Int): ZIO[DataSource, SQLException, Unit]

  /**
   * Closed positions report for /ftstat. daysBack = 0: TOTAL row only over all data after 2026-12-21 15:00; daysBack =
   * -1: TOTAL + daily rows over all data; daysBack = 1..60: TOTAL + daily rows for the last daysBack calendar days
   * (still bounded by the same hard start date).
   */
  def getFuturesClosedDailyStats(daysBack: Int): ZIO[DataSource, SQLException, List[FuturesClosedDailyStat]]
}

object DatabaseService {

  private val postgresLive: ZLayer[DataSource, SQLException, DatabaseService] =
    ZLayer.succeed(new PostgresqlService)

  val layer: ZLayer[AppConfig, SQLException, DatabaseService] =
    ZLayer.service[AppConfig].flatMap { env =>
      env.get.db.dbType match {
        case Postgresql =>
          (ZLayer.succeed(env.get.db) >>> PostgresDatasource.live) >>> postgresLive
        // case Oracle => ZLayer.fail(new SQLException("Oracle not implemented"))
        // case Clickhouse => ZLayer.fail(new SQLException("ClickHouse not implemented"))
        case Unknown    =>
          ZLayer.fail(new SQLException(s"Unknown database type (from driver): ${env.get.db.driver}"))
      }
    }

}
