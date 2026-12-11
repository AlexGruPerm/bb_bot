package service

import bybit.ByBitService
import bybit_model.PositionsNotifyConfig
import model.SendPositionsPnlAlert
import postgresql.{ DictChanges, DictEvent }
import zio.http.Client
import zio.{ durationInt, Fiber, Ref, Schedule, ZIO, ZLayer }

import java.sql.SQLException
import javax.sql.DataSource

/**
 * Watches the unrealised PnL of the currently open Bybit positions and notifies admins on significant changes.
 *
 * Open positions are fetched via Bybit `/v5/position/list` and held in a `Ref[Map[String, PositionSnapshot]]` keyed by
 * `symbol:side`. Every `check_interval_minutes` the positions are re-fetched; when the new snapshot is non-empty it is
 * stored (full replace) after comparing against the previous snapshot:
 *   - if the total unrealised PnL changed by >= `total_pnl_threshold_percent`, admins are notified;
 *   - if a single `symbol:side` unrealised PnL changed by >= `single_pnl_threshold_percent`, admins are notified.
 *
 * Any change of data.positions_notify_config (bb_dict_changed notification) reloads the configuration: the running
 * effect is interrupted and restarted with the new period and thresholds. The positions Ref is kept across reloads so
 * the previous snapshot baseline survives a config change. When is_enabled is false the effect stays stopped until the
 * next notification.
 */
trait PositionsNotifyScheduler {
  def start: ZIO[DataSource with Client, Nothing, Unit]
}

object PositionsNotifyScheduler {

  /** One open position snapshot held in the Ref, keyed by "symbol:side". */
  final case class PositionSnapshot(symbol: String, side: String, unrealisedPnl: BigDecimal)

  val live: ZLayer[
    DatabaseService with DictChanges with AskQueueService with ByBitService,
    Nothing,
    PositionsNotifyScheduler
  ] =
    ZLayer.fromFunction(new PositionsNotifySchedulerLive(_, _, _, _))
}

final class PositionsNotifySchedulerLive(
  db: DatabaseService,
  dc: DictChanges,
  ask: AskQueueService,
  bybit: ByBitService
) extends PositionsNotifyScheduler {

  import PositionsNotifyScheduler.PositionSnapshot

  private val changeTables = Set("positions_notify_config")

  private def key(symbol: String, side: String): String = s"$symbol:$side"

  private def loadConfig: ZIO[DataSource, SQLException, Option[PositionsNotifyConfig]] =
    db.getPositionsNotifyConfig

  /** Fetches open positions (size > 0) from Bybit and maps them to `symbol:side` -> snapshot. */
  private def fetchOpenPositions: ZIO[Client, Throwable, Map[String, PositionSnapshot]] =
    ZIO
      .scoped(bybit.getPositions())
      .map { resp =>
        resp
          .result
          .list
          .filter(p => p.size.exists(_ > 0))
          .map(p => PositionSnapshot(p.symbol, p.side, p.unrealisedPnl.getOrElse(BigDecimal(0))))
          .map(snapshot => key(snapshot.symbol, snapshot.side) -> snapshot)
          .toMap
      }

  private def totalPnl(positions: Map[String, PositionSnapshot]): BigDecimal =
    positions.values.map(_.unrealisedPnl).sum

  /** Relative change (percent) of `curr` against `prev`; None when `prev` is zero (cannot be expressed). */
  private def pctChange(prev: BigDecimal, curr: BigDecimal): Option[BigDecimal] =
    if (prev == 0) None else Some((curr - prev) / prev.abs * 100)

  private def fmt(d: BigDecimal): String = d.setScale(2, BigDecimal.RoundingMode.HALF_UP).toString

  private def signedPct(chg: BigDecimal): String = {
    val sign = if (chg >= 0) "+" else ""
    s"$sign${chg.setScale(2, BigDecimal.RoundingMode.HALF_UP)}%"
  }

  private def notifyAdmins(message: String): ZIO[Any, Nothing, Unit] =
    ZIO.logInfo(s"Positions PnL alert: $message") *> ask.askQ.offer(SendPositionsPnlAlert(message)).unit

  private def checkTotalPnl(
    prev: Map[String, PositionSnapshot],
    curr: Map[String, PositionSnapshot],
    config: PositionsNotifyConfig
  ): ZIO[Any, Nothing, Unit] = {
    val prevTotal = totalPnl(prev)
    val currTotal = totalPnl(curr)
    pctChange(prevTotal, currTotal) match {
      case Some(chg) if chg.abs >= config.totalPnlThresholdPercent =>
        notifyAdmins(
          s"Total unrealised PnL changed ${signedPct(chg)}: ${fmt(prevTotal)} -> ${fmt(currTotal)}"
        )
      case _                                                       => ZIO.unit
    }
  }

  private def checkPerPosition(
    prev: Map[String, PositionSnapshot],
    curr: Map[String, PositionSnapshot],
    config: PositionsNotifyConfig
  ): ZIO[Any, Nothing, Unit] =
    ZIO.foreachDiscard(curr.toSeq) { case (k, newPos) =>
      prev.get(k) match {
        case Some(oldPos) =>
          pctChange(oldPos.unrealisedPnl, newPos.unrealisedPnl) match {
            case Some(chg) if chg.abs >= config.singlePnlThresholdPercent =>
              notifyAdmins(
                s"Position ${newPos.symbol} ${newPos.side} unrealised PnL changed ${signedPct(chg)}: " +
                  s"${fmt(oldPos.unrealisedPnl)} -> ${fmt(newPos.unrealisedPnl)}"
              )
            case _                                                        => ZIO.unit
          }
        case None         => ZIO.unit
      }
    }

  /**
   * One poll: compare against the previous snapshot, notify admins on threshold crossings, then fully replace the Ref.
   * The very first run starts from an empty Ref, so it only populates the baseline without sending anything.
   */
  private def checkAndUpdate(
    positionsRef: Ref[Map[String, PositionSnapshot]],
    config: PositionsNotifyConfig
  ): ZIO[DataSource with Client, Nothing, Unit] = {
    val effect = for {
      prev <- positionsRef.get
      curr <- fetchOpenPositions
      _    <- ZIO.when(curr.nonEmpty) {
        for {
          _ <- checkTotalPnl(prev, curr, config)
          _ <- checkPerPosition(prev, curr, config)
          _ <- positionsRef.set(curr)
        } yield ()
      }
    } yield ()
    effect.catchAll(e => ZIO.logError(s"Positions PnL check failed: ${e.getMessage}"))
  }

  private def scheduled(
    config: PositionsNotifyConfig,
    positionsRef: Ref[Map[String, PositionSnapshot]]
  ): ZIO[DataSource with Client, Nothing, Unit] =
    checkAndUpdate(positionsRef, config)
      .repeat(Schedule.spaced(config.checkIntervalMinutes.minutes))
      .unit

  private def stopRunning(running: Ref[Set[Fiber.Runtime[Any, Unit]]]): ZIO[Any, Nothing, Unit] =
    running.get.flatMap(fs => ZIO.foreachDiscard(fs)(_.interrupt)).ignore *> running.set(Set.empty)

  private def restart(
    running: Ref[Set[Fiber.Runtime[Any, Unit]]],
    positionsRef: Ref[Map[String, PositionSnapshot]]
  ): ZIO[DataSource with Client, Nothing, Unit] =
    for {
      _      <- ZIO.logInfo("(Re)loading positions PnL notifier configuration")
      config <- loadConfig.catchAll { e =>
        ZIO.logError(s"Cannot load positions_notify_config: ${e.getMessage}").as(None)
      }
      _      <- stopRunning(running)
      _      <- config match {
        case Some(c) if c.isEnabled =>
          for {
            fiber <- scheduled(c, positionsRef).forkDaemon
            _     <- running.set(Set(fiber))
            _     <- ZIO.logInfo(
              s"Positions PnL notifier: every ${c.checkIntervalMinutes}m, " +
                s"total threshold ${c.totalPnlThresholdPercent}%, single threshold ${c.singlePnlThresholdPercent}%"
            )
          } yield ()
        case Some(_)                =>
          ZIO.logInfo("Positions PnL notifier: disabled by config (is_enabled = false)")
        case None                   =>
          ZIO.logWarning("Positions PnL notifier: data.positions_notify_config is empty, not started")
      }
    } yield ()

  private def reloadOnChange(
    running: Ref[Set[Fiber.Runtime[Any, Unit]]],
    positionsRef: Ref[Map[String, PositionSnapshot]]
  ): ZIO[DataSource with Client, Nothing, Unit] =
    dc.events
      .collect {
        case DictEvent.TableChanged(table) if changeTables.contains(table) => ()
        case DictEvent.Resync                                              => ()
      }
      .groupedWithin(Int.MaxValue, 3.seconds)
      .foreach(chunk => if (chunk.isEmpty) ZIO.unit else restart(running, positionsRef))

  override def start: ZIO[DataSource with Client, Nothing, Unit] =
    for {
      _            <- ZIO.logInfo("Starting positions PnL notifier")
      running      <- Ref.make[Set[Fiber.Runtime[Any, Unit]]](Set.empty)
      positionsRef <- Ref.make[Map[String, PositionSnapshot]](Map.empty)
      _            <- restart(running, positionsRef)
      _            <- reloadOnChange(running, positionsRef).forkDaemon
    } yield ()
}
