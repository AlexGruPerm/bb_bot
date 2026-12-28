package service

import zio.{ ZIO, ZLayer }

import javax.sql.DataSource

/**
 * Collects the latest EMA/ADX/ER snapshot for every symbol listed in data.fut_symbols_snap_tech_anal and appends one
 * row per symbol into data.futures_tech_anal_stats. Intended to be launched as a background fiber after a new LLM
 * advice is saved, so it never blocks the main advice pipeline.
 */
trait FuturesTechAnalStatsService {
  def collect(idLlmAdvice: Int): ZIO[DataSource, Nothing, Unit]
}

final class FuturesTechAnalStatsServiceImpl(db: DatabaseService) extends FuturesTechAnalStatsService {

  override def collect(idLlmAdvice: Int): ZIO[DataSource, Nothing, Unit] =
    (for {
      ids <- db.getFutSymbolsSnapTechAnal
      _   <- ZIO.logInfo(
        s"Futures tech analysis stats: collecting for advice $idLlmAdvice, ${ids.size} symbol(s)"
      )
      _   <- ZIO.foreachDiscard(ids) { id =>
        db.saveFuturesTechAnalStat(id, idLlmAdvice).catchAll { e =>
          ZIO.logError(s"Futures tech analysis stats: advice $idLlmAdvice symbol $id failed: ${e.getMessage}")
        }
      }
      _   <- ZIO.logInfo(
        s"Futures tech analysis stats: collection finished for advice $idLlmAdvice, ${ids.size} symbol(s)"
      )
    } yield ()).catchAll { e =>
      ZIO.logError(s"Futures tech analysis stats: advice $idLlmAdvice collection failed: ${e.getMessage}")
    }
}

object FuturesTechAnalStatsService {
  val live: ZLayer[DatabaseService, Nothing, FuturesTechAnalStatsService] =
    ZLayer.fromFunction(new FuturesTechAnalStatsServiceImpl(_))
}
