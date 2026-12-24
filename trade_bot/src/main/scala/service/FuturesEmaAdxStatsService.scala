package service

import zio.{ ZIO, ZLayer }

import javax.sql.DataSource

/**
 * Collects the latest EMA/ADX snapshot for every symbol listed in data.fut_symbols_snap_ema_adx and appends one row per
 * symbol into data.futures_ema_adx_stats. Intended to be launched as a background fiber after a new LLM advice is
 * saved, so it never blocks the main advice pipeline.
 */
trait FuturesEmaAdxStatsService {
  def collect: ZIO[DataSource, Nothing, Unit]
}

final class FuturesEmaAdxStatsServiceImpl(db: DatabaseService) extends FuturesEmaAdxStatsService {

  override def collect: ZIO[DataSource, Nothing, Unit] =
    (for {
      ids <- db.getFutSymbolsSnapEmaAdx
      _   <- ZIO.logInfo(s"Futures EMA/ADX stats: collecting for ${ids.size} symbol(s)")
      _   <- ZIO.foreachDiscard(ids) { id =>
        db.saveFuturesEmaAdxStat(id).catchAll { e =>
          ZIO.logError(s"Futures EMA/ADX stats: symbol $id failed: ${e.getMessage}")
        }
      }
      _   <- ZIO.logInfo(s"Futures EMA/ADX stats: collection finished for ${ids.size} symbol(s)")
    } yield ()).catchAll { e =>
      ZIO.logError(s"Futures EMA/ADX stats: collection failed: ${e.getMessage}")
    }
}

object FuturesEmaAdxStatsService {
  val live: ZLayer[DatabaseService, Nothing, FuturesEmaAdxStatsService] =
    ZLayer.fromFunction(new FuturesEmaAdxStatsServiceImpl(_))
}
