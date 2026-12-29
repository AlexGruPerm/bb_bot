package telegram

import bybit_model.{ DbUser, UsersInsert }
import com.bot4s.telegram.api.declarative.{ CommandFilterMagnet, Commands }
import com.bot4s.telegram.methods.{ ParseMode, SendMessage }
import com.bot4s.telegram.models.{ Message, User }
import model.{
  Ask,
  GetCommonBalance,
  GetFtStat,
  GetFtStatAll,
  GetFtStatInvalid,
  GetLlmAdviceDescr,
  GetLlmAdviceDescrInvalid,
  GetSymbolsBalance,
  GetViewDeep,
  GetViewDeepInvalid,
  HelpFrom
}
import service.{ DatabaseService, UsersService }
import zio.{ Queue, Task, UIO, ZEnvironment, ZIO }

import java.io.IOException
import java.sql.Timestamp
import javax.sql.DataSource

trait TelegramCommands {
  self: Commands[Task] =>

  def getAskQueue: Queue[Ask]
  def getDB: DatabaseService
  def usersService: UsersService
  def getDataSource: DataSource

  private val AccessDeniedMsg = "Доступ к боту запрещён. Обратитесь к администратору."
  private val AdminOnlyMsg    = "Данная команда доступна только администратору."

  private val HoldDescrCmdRegex = """get_hold_descr_(\d+)""".r

  private def putToQueue(ask: Ask): UIO[Boolean] =
    getAskQueue.offer(ask)

  private def sendToUser(tgUserId: Long, text: String): Task[Unit] =
    request(SendMessage(tgUserId, text, Some(ParseMode.HTML))).ignore.unit

  private def logCommand(idUser: Int, cmd: String): Task[Unit] =
    getDB
      .saveTgCommandLog(idUser, cmd)
      .provideEnvironment(ZEnvironment(getDataSource))
      .tapError(e => ZIO.logError(s"Failed to log command [$cmd] for user id=$idUser: ${e.getMessage}"))
      .ignore

  private def toUsersInsert(tgUser: User): UsersInsert =
    UsersInsert(
      user_id = tgUser.id,
      is_bot = tgUser.isBot,
      first_name = tgUser.firstName,
      last_name = tgUser.lastName,
      username = tgUser.username,
      language_code = tgUser.languageCode,
      is_premium = tgUser.isPremium,
      added_to_attachment_menu = tgUser.addedToAttachmentMenu,
      can_join_groups = tgUser.canJoinGroups,
      can_read_all_group_messages = tgUser.canReadAllGroupMessages,
      supports_inline_queries = tgUser.supportsInlineQueries
    )

  private def ensureUser(tgUser: User): UIO[Option[DbUser]] =
    usersService.findUser(tgUser.id).flatMap {
      case Some(u) => ZIO.succeed(Some(u))
      case None    =>
        getDB
          .upsertUser(toUsersInsert(tgUser))
          .provideEnvironment(ZEnvironment(getDataSource))
          .tapError(e => ZIO.logError(s"Failed to upsert tg user ${tgUser.id}: ${e.getMessage}"))
          .foldZIO(
            _ => usersService.findUser(tgUser.id),
            _ => usersService.refreshUsers *> usersService.findUser(tgUser.id)
          )
    }

  private def processCommand[A](cmd: String, requiresAdmin: Boolean)(
    action: Task[A]
  )(implicit msg: Message): Task[Unit] =
    msg.from match {
      case None         =>
        ZIO.logError(s"Command [$cmd] received without 'from' user")
      case Some(tgUser) =>
        for {
          userOpt <- ensureUser(tgUser)
          _       <- userOpt match {
            case Some(u) => logCommand(u.id, cmd)
            case None    => ZIO.logInfo(s"User tgId=${tgUser.id} not found in data.users, command [$cmd] not logged")
          }
          _       <- userOpt match {
            case None                                                              => sendToUser(tgUser.id, AccessDeniedMsg)
            case Some(u) if !u.isActive(new Timestamp(System.currentTimeMillis())) =>
              sendToUser(tgUser.id, AccessDeniedMsg)
            case Some(u) if requiresAdmin && !u.is_admin                           => sendToUser(tgUser.id, AdminOnlyMsg)
            case Some(_)                                                           => action.unit
          }
        } yield ()
    }

  onCommand("/getCommonBalance") { implicit msg =>
    processCommand(cmd = "/getCommonBalance", requiresAdmin = true) {
      msg.from match {
        case Some(u) => putToQueue(GetCommonBalance(u))
        case None    => ZIO.unit
      }
    }
  }

  onCommand("/getSymbolsBalance") { implicit msg =>
    processCommand(cmd = "/getSymbolsBalance", requiresAdmin = true) {
      msg.from match {
        case Some(u) => putToQueue(GetSymbolsBalance(u))
        case None    => ZIO.unit
      }
    }
  }

  onCommand("/getBalance") { implicit msg =>
    processCommand(cmd = "/getBalance", requiresAdmin = true) {
      msg.from match {
        case Some(u) => putToQueue(GetCommonBalance(u)) *> putToQueue(GetSymbolsBalance(u))
        case None    => ZIO.unit
      }
    }
  }

  private val MaxFtStatDays = 60

  /** /ftstat has no arguments (all-time TOTAL), or exactly one integer day count in 1..60. */
  private def parseFtStatDays(args: Seq[String]): Either[String, Option[Int]] =
    args match {
      case Seq()    => Right(None)
      case Seq(arg) =>
        scala.util.Try(arg.toInt).toOption match {
          case Some(days) if days >= 1 && days <= MaxFtStatDays => Right(Some(days))
          case _                                                => Left(arg)
        }
      case _        => Left(args.mkString(" "))
    }

  onCommand("/ftstat") { implicit msg =>
    withArgs { case args =>
      parseFtStatDays(args) match {
        case Right(days)   =>
          processCommand(cmd = days.fold("/ftstat")(d => s"/ftstat $d"), requiresAdmin = false) {
            msg.from match {
              case Some(u) => putToQueue(GetFtStat(days, u))
              case None    => ZIO.unit
            }
          }
        case Left(badArgs) =>
          processCommand(cmd = s"/ftstat $badArgs", requiresAdmin = false) {
            msg.from match {
              case Some(u) => putToQueue(GetFtStatInvalid(badArgs, u))
              case None    => ZIO.unit
            }
          }
      }
    }
  }

  onCommand("/ftstat_all") { implicit msg =>
    withArgs {
      case Seq() =>
        processCommand(cmd = "/ftstat_all", requiresAdmin = false) {
          msg.from match {
            case Some(u) => putToQueue(GetFtStatAll(u))
            case None    => ZIO.unit
          }
        }
      case args  =>
        processCommand(cmd = s"/ftstat_all ${args.mkString(" ")}", requiresAdmin = false) {
          msg.from match {
            case Some(u) => putToQueue(GetFtStatInvalid(args.mkString(" "), u))
            case None    => ZIO.unit
          }
        }
    }
  }

  onCommand("/help") { implicit msg =>
    onCommandLog(msg) *>
      processCommand(cmd = "/help", requiresAdmin = false) {
        msg.from match {
          case Some(u) => putToQueue(HelpFrom(u))
          case None    => ZIO.unit
        }
      }
  }

  onCommand("/getViewDeep_15_10") { implicit msg =>
    processCommand(cmd = "/getViewDeep_15_10", requiresAdmin = false) {
      msg.from match {
        case Some(u) => putToQueue(GetViewDeep("15", 10, u))
        case None    => ZIO.unit
      }
    }
  }

  onCommand("/getViewDeep" | "/getviewdeep" | "/gvd") { implicit msg =>
    withArgs {
      case Seq(param1, param2) =>
        val interval: String = param1
        val deepBars: Int    = param2.toInt
        processCommand(cmd = s"/getViewDeep $param1 $param2", requiresAdmin = false) {
          msg.from match {
            case Some(u) => putToQueue(GetViewDeep(interval, deepBars, u))
            case None    => ZIO.unit
          }
        }
      case args                =>
        processCommand(cmd = "/getViewDeep", requiresAdmin = false) {
          msg.from match {
            case Some(u) => putToQueue(GetViewDeepInvalid(args.mkString, u))
            case None    => ZIO.unit
          }
        }
    }
  }

  // Matches /get_hold_descr_<id> with the id embedded in the command token, e.g. "/get_hold_descr_127".
  onCommand(CommandFilterMagnet { c =>
    HoldDescrCmdRegex.findFirstMatchIn(c.cmd).isDefined
  }) { implicit msg =>
    val cmdToken = command(msg).map(_.cmd).getOrElse("")
    HoldDescrCmdRegex.findFirstMatchIn(cmdToken).map(_.group(1)) match {
      case Some(idStr) =>
        processCommand(cmd = s"/get_hold_descr_$idStr", requiresAdmin = false) {
          msg.from match {
            case Some(u) => putToQueue(GetLlmAdviceDescr(idStr.toInt, u))
            case None    => ZIO.unit
          }
        }
      case None        =>
        processCommand(cmd = "/get_hold_descr", requiresAdmin = false) {
          msg.from match {
            case Some(u) => putToQueue(GetLlmAdviceDescrInvalid(cmdToken, u))
            case None    => ZIO.unit
          }
        }
    }
  }

  onCommand("/start") { implicit msg =>
    processCommand(cmd = "/start", requiresAdmin = false) {
      for {
        _ <- onCommandLog(msg)
        _ <- msg.from.fold(ZIO.logInfo("User is empty")) { u: User =>
          ZIO.logInfo(s" lastName=${u.lastName.getOrElse(" ")} username= ${u.username.getOrElse(" ")}")
        }
        r <- reply("start command!").ignore
      } yield r
    }
  }

  private def onCommandLog(msg: Message): ZIO[Any, IOException, Unit] =
    for {
      _          <- ZIO.logInfo(" Command ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ ")
      userId      = msg.from.map(u => u.id).getOrElse(" ")
      chatId      = msg.chat.id
      userSurname = msg.from.map(u => u.lastName.getOrElse(" ")).getOrElse(" ")
      userLogin   = msg.from.map(u => u.username.getOrElse(" ")).getOrElse(" ")
      msgId       = msg.messageId
      info        = s"msg[$msgId] User[$userId]: $userSurname - $userLogin chat_id = $chatId"
      _          <- ZIO.logInfo(info)
      _          <- ZIO.logInfo(" ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~ ")
    } yield ()

}
