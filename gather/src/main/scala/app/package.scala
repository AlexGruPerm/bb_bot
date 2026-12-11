import bybit.{ ByBitService, KLineHandler }
import conf.AppConfig
import postgresql.DictChanges
import service.{ DatabaseService, GatherService, PositionsScheduler }
import services.{ CoinService, LogLevelService, PingPongService, SymbolsService }
import zio.http.Client
import zio.{ Queue, Scope }

import javax.sql.DataSource

package object app {
  type CommonGatherEnvConf =
    AppConfig
      with DataSource
      with DatabaseService
      with GatherService
      with ByBitService
      with SymbolsService
      with CoinService
      with PingPongService
      with LogLevelService
      with DictChanges
      with PositionsScheduler
      with Client

  type CommonGatherCoinEnv =
    GatherService with ByBitService with DataSource with CoinService with LogLevelService

  type CommonGatherPpEnv =
    GatherService
      with ByBitService
      with DataSource
      with SymbolsService
      with PingPongService
      with LogLevelService
      with Client

  type ByBitDsSymbols = ByBitService with DataSource with SymbolsService

  type ByBitDsSymbolsPp = ByBitService with DataSource with SymbolsService with PingPongService with Client

  type ByBitDsCoins = ByBitService with DataSource with CoinService

  type CommonGatherEnv =
    GatherService with ByBitService with DataSource with SymbolsService

  type GatherDataSourceEnv = GatherService with DataSource

  type CommonGatherPosEnv = GatherService with ByBitService with DataSource with LogLevelService

}
