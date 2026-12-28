package service

import bybit_model.FuturesClosedDailyStat

import java.awt.{ Color, Font, RenderingHints }
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/**
 * Renders the /ftstat report as a PNG table using Java2D. A bundled monospace font (Adwaita Mono) is used so the image
 * does not depend on fonts installed in the runtime container.
 */
object FtStatPngRenderer {

  System.setProperty("java.awt.headless", "true")

  private val Margin      = 16
  private val Padding     = 10
  private val RowHeight   = 28
  private val TitleHeight = 34
  private val Scale       = 2

  private val AvgAllColumn = 12
  private val PnlSumColumn = 3

  private val HeaderFill    = new Color(230, 236, 245)
  private val TotalFill     = new Color(255, 248, 220)
  private val ProfitRowFill = new Color(222, 242, 222)
  private val AltRowFill    = new Color(248, 250, 252)
  private val GridColor     = new Color(210, 216, 224)
  private val HeaderText    = new Color(25, 45, 75)
  private val BodyText      = new Color(35, 35, 35)
  private val Background    = Color.WHITE

  private lazy val RegularBaseFont: Font = loadFont("/fonts/AdwaitaMono-Regular.ttf")
  private lazy val BoldBaseFont: Font    = loadFont("/fonts/AdwaitaMono-Bold.ttf")

  private def loadFont(resource: String): Font = {
    val stream = getClass.getResourceAsStream(resource)
    if (stream == null) throw new IllegalStateException(s"Font resource not found: $resource")
    try Font.createFont(Font.TRUETYPE_FONT, stream)
    finally stream.close()
  }

  private def fmtVal(value: BigDecimal, scale: Int): String =
    value.setScale(scale, BigDecimal.RoundingMode.HALF_UP).toString

  private def fmtOpt(value: Option[BigDecimal], scale: Int, suffix: String): String =
    value.fold("-")(v => fmtVal(v, scale) + suffix)

  private val Headers: List[String] = List(
    "Day",
    "PnlProf",
    "PnlLoss",
    "PnlSum",
    "CntProf",
    "CntLoss",
    "CntSum",
    "Pnl/Ord",
    "%Prof",
    "%Loss",
    "AvgProf",
    "AvgLoss",
    "AvgAll"
  )

  private def rowCells(r: FuturesClosedDailyStat): List[String] =
    List(
      r.day,
      fmtVal(r.pnl_prof, 2),
      fmtVal(r.pnl_loss, 2),
      fmtVal(r.pnl_sum, 2),
      r.cnt_prof.toString,
      r.cnt_loss.toString,
      r.cnt_sum.toString,
      fmtOpt(r.pnl_per_order, 2, ""),
      fmtOpt(r.percent_prof_orders, 1, "%"),
      fmtOpt(r.percent_loss_orders, 1, "%"),
      fmtOpt(r.avg_pnl_prof_orders, 2, ""),
      fmtOpt(r.avg_pnl_loss_orders, 2, ""),
      fmtOpt(r.avg_pnl, 2, "")
    )

  def render(title: String, rows: List[FuturesClosedDailyStat]): Array[Byte] = {
    val titleFont    = BoldBaseFont.deriveFont(Font.BOLD, 16f)
    val headerFont   = BoldBaseFont.deriveFont(Font.BOLD, 13f)
    val bodyFont     = RegularBaseFont.deriveFont(Font.PLAIN, 13f)
    val boldBodyFont = BoldBaseFont.deriveFont(Font.BOLD, 13f)

    val displayRows                                                 = rows.map(rowCells)
    val probe                                                       = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB)
    val probeG                                                      = probe.createGraphics()
    val (titleMetrics, headerMetrics, bodyMetrics, boldBodyMetrics) =
      try {
        val tm  = probeG.getFontMetrics(titleFont)
        val hm  = probeG.getFontMetrics(headerFont)
        val bm  = probeG.getFontMetrics(bodyFont)
        val bbm = probeG.getFontMetrics(boldBodyFont)
        (tm, hm, bm, bbm)
      } finally probeG.dispose()

    val colWidths  = Headers.indices.map { i =>
      val headerWidth = headerMetrics.stringWidth(Headers(i))
      val bodyWidth   = displayRows.foldLeft(0) { (acc, cells) =>
        math.max(acc, math.max(bodyMetrics.stringWidth(cells(i)), boldBodyMetrics.stringWidth(cells(i))))
      }
      math.max(headerWidth, bodyWidth) + Padding * 2
    }
    val tableWidth = colWidths.sum
    val width      = math.max(tableWidth + Margin * 2, titleMetrics.stringWidth(title) + Margin * 2)
    val height     = Margin + TitleHeight + RowHeight * (1 + displayRows.size) + Margin

    val image = new BufferedImage(width * Scale, height * Scale, BufferedImage.TYPE_INT_RGB)
    val g     = image.createGraphics()
    try {
      g.scale(Scale.toDouble, Scale.toDouble)
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      g.setColor(Background)
      g.fillRect(0, 0, width, height)

      g.setFont(titleFont)
      g.setColor(HeaderText)
      g.drawString(title, Margin, Margin + titleMetrics.getAscent)

      val tableTop = Margin + TitleHeight
      val colX     = colWidths.scanLeft(Margin)(_ + _).dropRight(1)

      def drawRowBackground(y: Int, fill: Option[Color]): Unit =
        fill.foreach { color =>
          g.setColor(color)
          g.fillRect(Margin, y, colWidths.sum, RowHeight)
        }

      def drawHeader(y: Int): Unit = {
        drawRowBackground(y, Some(HeaderFill))
        g.setFont(headerFont)
        Headers.zipWithIndex.foreach { case (text, i) =>
          g.setColor(if (i == AvgAllColumn) Color.BLACK else HeaderText)
          val x        =
            if (i == 0) colX(i) + Padding
            else colX(i) + colWidths(i) - Padding - headerMetrics.stringWidth(text)
          val baseline = y + (RowHeight + headerMetrics.getAscent - headerMetrics.getDescent) / 2
          g.drawString(text, x, baseline)
        }
        g.setColor(GridColor)
        g.drawLine(Margin, y, Margin + colWidths.sum, y)
      }

      def drawDataRow(y: Int, cells: List[String], isTotal: Boolean, fill: Option[Color]): Unit = {
        drawRowBackground(y, fill)
        cells.zipWithIndex.foreach { case (text, i) =>
          val (cellFont, cellColor, cellMetrics) =
            if (isTotal && i == PnlSumColumn) (boldBodyFont, Color.RED, boldBodyMetrics)
            else if (i == AvgAllColumn) (boldBodyFont, Color.BLACK, boldBodyMetrics)
            else (bodyFont, BodyText, bodyMetrics)
          g.setFont(cellFont)
          g.setColor(cellColor)
          val x                                  =
            if (i == 0) colX(i) + Padding
            else colX(i) + colWidths(i) - Padding - cellMetrics.stringWidth(text)
          val baseline                           = y + (RowHeight + cellMetrics.getAscent - cellMetrics.getDescent) / 2
          g.drawString(text, x, baseline)
        }
        g.setColor(GridColor)
        g.drawLine(Margin, y, Margin + colWidths.sum, y)
      }

      drawHeader(tableTop)

      var y = tableTop + RowHeight
      rows.zip(displayRows).zipWithIndex.foreach { case ((row, cells), idx) =>
        val isTotal        = row.day.startsWith("TOTAL")
        val avgAllPositive = row.avg_pnl.exists(_ > BigDecimal(0))
        val fill           =
          if (avgAllPositive) Some(ProfitRowFill)
          else if (isTotal) Some(TotalFill)
          else if (idx % 2 == 0) Some(AltRowFill)
          else None
        drawDataRow(y, cells, isTotal, fill)
        y += RowHeight
      }

      g.setColor(GridColor)
      g.drawRect(Margin, tableTop, colWidths.sum, RowHeight * (1 + displayRows.size))
    } finally g.dispose()

    val out = new ByteArrayOutputStream()
    ImageIO.write(image, "png", out)
    out.toByteArray
  }
}
