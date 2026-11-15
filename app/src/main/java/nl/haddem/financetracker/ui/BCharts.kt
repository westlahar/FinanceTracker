package nl.haddem.financetracker.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.ui.theme.LocalFinanceColors

/*
 * Grafieken van richting B, getekend met Compose Canvas (geen grafiekbibliotheek).
 */

/** Ruimte (px) voor de y-as: breedste label (0, ½, max) plus een kleine marge, zodat "10k" nooit wordt afgeknipt. */
internal fun axisWidthPx(axisMax: Long, measure: (String) -> Int, gapPx: Float): Float =
    listOf(0L, axisMax / 2, axisMax).maxOf { measure(compactEuros(it)) } + gapPx

@Composable
private fun rememberAxisWidth(axisMax: Long, measurer: androidx.compose.ui.text.TextMeasurer, style: TextStyle): Float {
    val density = LocalDensity.current
    return remember(axisMax, style, density) {
        axisWidthPx(axisMax, { measurer.measure(it, style).size.width }, with(density) { 6.dp.toPx() })
    }
}

/** Lijnen op 0, ½ en max met korte labels links. */
private fun DrawScope.drawGrid(
    axisMax: Long,
    chartLeft: Float,
    chartHeight: Float,
    gridColor: Color,
    measurer: androidx.compose.ui.text.TextMeasurer,
    labelStyle: TextStyle
) {
    listOf(0L, axisMax / 2, axisMax).forEach { v ->
        val y = chartHeight - chartHeight * v / axisMax.toFloat()
        drawLine(
            gridColor, Offset(chartLeft, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        )
        val layout = measurer.measure(compactEuros(v), labelStyle)
        drawText(layout, topLeft = Offset(0f, (y - layout.size.height / 2f).coerceIn(0f, chartHeight - layout.size.height)))
    }
}

/** Staafhoogte in px op schaal; een bedrag boven nul is altijd minstens [minPx] hoog, zodat kleine bedragen zichtbaar blijven. */
internal fun barHeightPx(cents: Long, axisMax: Long, scaleHeight: Float, minPx: Float): Float =
    if (cents <= 0L || axisMax <= 0L) 0f else maxOf(scaleHeight * cents / axisMax.toFloat(), minPx)

/**
 * Ruimte onder de nullijn: op dezelfde schaal als boven, maar minstens [minZonePx]
 * (minimale staaf plus label), of 0 zonder negatieve bedragen.
 */
internal fun negativeZonePx(totalHeight: Float, axisMax: Long, negMax: Long, minZonePx: Float): Float =
    if (negMax <= 0L) 0f else maxOf(totalHeight * negMax / (axisMax + negMax).toFloat(), minZonePx)

/** Label onder een negatieve staaf: 6500 → "−€65", 120000 → "−€1,2k". */
internal fun negativeLabel(cents: Long): String = "−€" + compactEuros(cents)

/**
 * Staafgrafiek per salarisperiode. De gekozen periode is helder, de rest gedimd.
 * Tik op een staaf om naar die periode te gaan.
 */
@Composable
fun PeriodBarChart(
    totals: List<PeriodTotal>,
    selectedOffset: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    budgetCents: Long? = null,
    selectedTag: String? = null,
    color: Color? = null,
    /** Optioneel per staaf een bedrag onder de nullijn (bijv. opnames), in [negativeColor]. */
    negative: List<Long> = emptyList(),
    negativeColor: Color = LocalFinanceColors.current.expense
) {
    val fc = LocalFinanceColors.current
    val primary = color ?: MaterialTheme.colorScheme.primary
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = fc.faint)
    val budgetStyle = TextStyle(fontSize = 10.sp, color = fc.warning)
    val axisMax = niceAxisMax(maxOf(totals.maxOfOrNull { it.cents } ?: 0L, budgetCents ?: 0L))
    val negMax = negative.take(totals.size).maxOrNull()?.coerceAtLeast(0L) ?: 0L
    val negStyle = TextStyle(fontSize = 10.sp, color = negativeColor, fontWeight = FontWeight.SemiBold)
    val axisWidth = rememberAxisWidth(axisMax, measurer, labelStyle)
    val negDescription = totals.zip(negative).filter { it.second > 0L }
        .joinToString { (t, v) -> "${t.period.monthLabel()} ${negativeLabel(v)}" }
    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(130.dp)
                .then(if (negDescription.isNotEmpty()) Modifier.semantics { contentDescription = "Opnames: $negDescription" } else Modifier)
                .pointerInput(totals, axisWidth) {
                    detectTapGestures { pos ->
                        val left = axisWidth
                        val slot = (size.width - left) / totals.size
                        val i = ((pos.x - left) / slot).toInt()
                        totals.getOrNull(i)?.let { onSelect(it.offset) }
                    }
                }
        ) {
            val left = axisWidth
            val minBar = 6.dp.toPx()
            val gap = 2.dp.toPx()
            val negLabelH = measurer.measure("−€0", negStyle).size.height
            // Onder de nullijn: zelfde schaal als boven, maar altijd ruimte voor een minimale staaf plus label.
            val zone = negativeZonePx(size.height, axisMax, negMax, gap + minBar + gap + negLabelH + gap)
            val h = size.height - zone
            drawGrid(axisMax, left, h, fc.cardBorder, measurer, labelStyle)
            val slot = (size.width - left) / totals.size
            val barW = slot * 0.62f
            negative.forEachIndexed { i, v ->
                if (v <= 0L || i >= totals.size) return@forEachIndexed
                val selected = totals[i].offset == selectedOffset
                val x = left + slot * i + (slot - barW) / 2f
                val barH = barHeightPx(v, axisMax, h, minBar).coerceAtMost(zone - 3 * gap - negLabelH)
                drawRoundRect(
                    negativeColor.copy(alpha = if (selected) 1f else 0.6f),
                    topLeft = Offset(x, h + gap),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(minOf(8.dp.toPx(), barH / 2f))
                )
                val layout = measurer.measure(negativeLabel(v), negStyle)
                drawText(layout, topLeft = Offset(x + barW / 2 - layout.size.width / 2, h + gap + barH + gap))
            }
            totals.forEachIndexed { i, t ->
                val barH = barHeightPx(t.cents, axisMax, h, minBar)
                val x = left + slot * i + (slot - barW) / 2f
                val selected = t.offset == selectedOffset
                val color = when {
                    budgetCents != null -> when (budgetLevel(t.cents, budgetCents)) {
                        BudgetLevel.OVER -> fc.expense
                        else -> fc.income
                    }
                    else -> primary
                }.copy(alpha = if (selected) 1f else 0.38f)
                if (barH > 0f) {
                    drawRoundRect(
                        brush = if (selected && budgetCents == null) Brush.verticalGradient(listOf(color, color.copy(alpha = 0.7f)))
                        else Brush.verticalGradient(listOf(color, color)),
                        topLeft = Offset(x, h - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(minOf(8.dp.toPx(), barH / 2f))
                    )
                }
                if (selected && selectedTag != null) {
                    val layout = measurer.measure(selectedTag, labelStyle)
                    drawText(
                        layout,
                        topLeft = Offset(x + barW / 2 - layout.size.width / 2, (h - barH - layout.size.height - 2.dp.toPx()).coerceAtLeast(0f))
                    )
                }
            }
            if (budgetCents != null && budgetCents > 0L) {
                val y = h - h * budgetCents / axisMax.toFloat()
                drawLine(
                    fc.warning, Offset(left, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))
                )
                val text = "budget ${formatCents(budgetCents)}"
                val layout = measurer.measure(text, budgetStyle)
                drawText(layout, topLeft = Offset(size.width - layout.size.width, (y - layout.size.height - 2.dp.toPx()).coerceAtLeast(0f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = with(LocalDensity.current) { axisWidth.toDp() }, top = 4.dp)) {
            totals.forEach { t ->
                val selected = t.offset == selectedOffset
                // Maandlabels krimpen als de kolom te smal is (12 staven of grote letters).
                val style = MaterialTheme.typography.labelMedium
                BasicText(
                    t.period.monthLabel(),
                    style = style.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1, softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                    modifier = Modifier.weight(1f).padding(horizontal = 1.dp).clickable { onSelect(t.offset) }
                )
            }
        }
    }
}

/**
 * Cumulatieve uitgaven per dag: deze periode (groen, met vulling) tegenover de vorige (gestippeld).
 * [currentUntil] = laatste dag die al voorbij is (vandaag), of null voor een afgesloten periode.
 */
@Composable
fun CumulativeChart(
    current: List<Long>,
    previous: List<Long>,
    currentUntil: Int?,
    modifier: Modifier = Modifier,
    xLabels: @Composable RowScope.() -> Unit = {}
) {
    val fc = LocalFinanceColors.current
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = fc.faint)
    val shownCurrent = if (currentUntil != null) current.take(currentUntil + 1) else current
    val axisMax = niceAxisMax(maxOf(shownCurrent.maxOrNull() ?: 0L, previous.maxOrNull() ?: 0L))
    val axisWidth = rememberAxisWidth(axisMax, measurer, labelStyle)
    val days = maxOf(current.size, previous.size, 2)
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val left = axisWidth
            val h = size.height
            drawGrid(axisMax, left, h, fc.cardBorder, measurer, labelStyle)
            val dx = (size.width - left) / (days - 1)
            fun point(i: Int, v: Long) = Offset(left + dx * i, h - h * v / axisMax.toFloat())

            if (previous.isNotEmpty()) {
                val path = Path().apply {
                    previous.forEachIndexed { i, v -> point(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                }
                drawPath(
                    path, fc.faint, style = Stroke(
                        width = 2.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                    )
                )
            }
            if (shownCurrent.isNotEmpty()) {
                val line = Path().apply {
                    shownCurrent.forEachIndexed { i, v -> point(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                }
                val last = point(shownCurrent.lastIndex, shownCurrent.last())
                val fill = Path().apply {
                    addPath(line)
                    lineTo(last.x, h)
                    lineTo(left, h)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(fc.income.copy(alpha = 0.35f), Color.Transparent)))
                drawPath(line, fc.income, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(fc.income, radius = 4.dp.toPx(), center = last)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = with(LocalDensity.current) { axisWidth.toDp() }, top = 4.dp),
            content = xLabels
        )
    }
}

/** Legenda-item: kort streepje met label. */
@Composable
fun LegendItem(color: Color, label: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 14.dp, height = 3.dp)) {
            drawLine(
                color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4f, 3f)) else null
            )
        }
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Horizontale balk (0..1) met afgeronde hoeken. */
@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Int = 8) {
    Box(
        modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(height.dp))
            .background(LocalFinanceColors.current.track)
    ) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                .clip(RoundedCornerShape(height.dp)).background(color)
        )
    }
}

/** Categorieën als horizontale balken, gesorteerd op bedrag (grootste = volle breedte). */
@Composable
fun CategoryBars(
    items: List<CategoryAmount>,
    colors: Map<String, Int>,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val max = items.maxOfOrNull { it.cents }?.coerceAtLeast(1L) ?: 1L
    Column(modifier) {
        items.forEach { item ->
            val color = categoryColor(item.name, colors)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onClick(item.name) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ColorDot(color)
                Spacer(Modifier.width(8.dp))
                Text(
                    item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(112.dp)
                )
                ProgressBar(item.cents.toFloat() / max, color, Modifier.weight(1f))
                Text(
                    formatCents(item.cents),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = 76.dp).padding(start = 8.dp).wrapContentWidth(Alignment.End)
                )
            }
        }
    }
}

/** Ring met percentage van het budget in het midden. */
@Composable
fun BudgetRing(fraction: Float?, color: Color, modifier: Modifier = Modifier) {
    val track = LocalFinanceColors.current.track
    Box(modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 12.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (fraction != null && fraction > 0f) {
                drawArc(
                    color, -90f, 360f * fraction.coerceAtMost(1f), false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
        // Tekst krimpt mee zodat hij binnen de ring blijft, ook bij grote systeemletters.
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val big = MaterialTheme.typography.titleLarge
            val small = MaterialTheme.typography.labelSmall
            BasicText(
                if (fraction != null) "${(fraction * 100).toInt()}%" else "—",
                style = big.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = big.fontSize, stepSize = 1.sp)
            )
            BasicText(
                if (fraction != null) "van budget" else "geen budget",
                style = small.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = small.fontSize, stepSize = 0.5.sp)
            )
        }
    }
}
