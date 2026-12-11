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
  LlmPrompt,
  LogLevel,
  OpenInterestResult,
  OrderBookResult,
  OrderItemInfoInsert,
  PositionsNotifyConfig,
  RefSymbolsIntervals,
  Symbol,
  SymbolAdviceProc,
  SymbolsAdviceProc,
  SymbolsBalance,
  TgCommandLog,
  TradeAdviceOrder,
  TradeAdviceSelect,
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

  /** Resolves a data.symbol_futures id by symbol code, inserting the code when it is not in the dictionary yet. */
  def resolveSymbolFuturesId(code: String): ZIO[DataSource, SQLException, Int]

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
