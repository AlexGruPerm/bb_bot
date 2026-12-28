package service

import bybit_model.FuturesClosedDailyStat
import zio.test._
import zio.test.Assertion._

import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

object FtStatPngRendererSpec extends ZIOSpecDefault {

  private val totalRow = FuturesClosedDailyStat(
    day = "TOTAL(2 days)",
    pnl_prof = BigDecimal("5.10"),
    pnl_loss = BigDecimal("-8.67"),
    pnl_sum = BigDecimal("-3.57"),
    cnt_prof = 30L,
    cnt_loss = 29L,
    cnt_sum = 59L,
    pnl_per_order = Some(BigDecimal("-0.06")),
    percent_prof_orders = Some(BigDecimal("50.8")),
    percent_loss_orders = Some(BigDecimal("49.2")),
    avg_pnl_prof_orders = Some(BigDecimal("0.17")),
    avg_pnl_loss_orders = Some(BigDecimal("-0.30")),
    avg_pnl = Some(BigDecimal("-0.06"))
  )

  private val dayRow = totalRow.copy(
    day = "2026-12-28",
    pnl_prof = BigDecimal("1.02"),
    pnl_loss = BigDecimal("-0.63"),
    pnl_sum = BigDecimal("0.39"),
    cnt_prof = 5L,
    cnt_loss = 2L,
    cnt_sum = 7L,
    avg_pnl_prof_orders = Some(BigDecimal("0.20")),
    avg_pnl_loss_orders = None
  )

  def spec: Spec[Any, Any] =
    suite("FtStatPngRendererSpec")(
      test("renders a valid PNG with the table header and rows") {
        val bytes = FtStatPngRenderer.render("Futures closed positions: ALL", List(totalRow, dayRow))
        val image = ImageIO.read(new ByteArrayInputStream(bytes))
        assertTrue(
          bytes.nonEmpty,
          bytes.take(8).sameElements(Array[Byte](0x89.toByte, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)),
          image != null,
          image.getWidth > 500,
          image.getHeight > 100
        )
      },
      test("renders even when only the TOTAL row is passed") {
        val bytes = FtStatPngRenderer.render("Futures closed positions: ALL", List(totalRow))
        val image = ImageIO.read(new ByteArrayInputStream(bytes))
        assertTrue(image != null, image.getWidth > 1000, image.getHeight > 200, image.getHeight < 400)
      }
    )
}
