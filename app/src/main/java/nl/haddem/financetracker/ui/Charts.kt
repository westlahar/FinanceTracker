package nl.haddem.financetracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.CategoryColors
import nl.haddem.financetracker.data.formatCents
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ExpensePieChart(
    expensesByCategory: Map<String, Long>,
    categoryColors: Map<String, Int> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val total = expensesByCategory.values.sum()
    if (total <= 0L) {
        Text("Nog geen uitgaven in deze periode")
        return
    }

    val slices = expensesByCategory.entries
        .sortedByDescending { it.value }
        .map { (name, amount) ->
            val argb = categoryColors[name] ?: CategoryColors.defaultForName(name)
            Triple(name, amount, Color(argb))
        }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Uitgaven per categorie",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            var startAngle = -90f
            val diameter = size.minDimension * 0.9f
            val topLeft = Offset(
                (size.width - diameter) / 2f,
                (size.height - diameter) / 2f
            )
            val rect = androidx.compose.ui.geometry.Rect(
                offset = topLeft,
                size = androidx.compose.ui.geometry.Size(diameter, diameter)
            )

            slices.forEach { (_, amount, color) ->
                val sweep = ((amount.toDouble() / total.toDouble()) * 360.0).toFloat()
                drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = rect.topLeft,
                    size = rect.size
                )
                startAngle += sweep
            }
        }

        Spacer(Modifier.height(8.dp))

        slices.forEach { (name, amount, color) ->
            val pct = ((amount.toDouble() / total.toDouble()) * 100).toInt()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(color, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "$pct%  ${formatCents(amount)}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}


data class SavingsPoint(
    val label: String,
    val cumulativeCents: Long
)

/** Cumulatief spaartegoed per maand (oud → nieuw). */
fun buildMonthlySavingsGrowth(
    savings: List<nl.haddem.financetracker.data.Transaction>
): List<SavingsPoint> {
    if (savings.isEmpty()) return emptyList()
    val cal = java.util.Calendar.getInstance()
    val monthFormat = java.text.SimpleDateFormat("MMM yy", java.util.Locale.forLanguageTag("nl-NL"))
    val byMonth = linkedMapOf<String, Pair<Long, Long>>() // key -> (sortKey millis, sum)
    savings.sortedBy { it.date }.forEach { tx ->
        cal.timeInMillis = tx.date
        cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val key = "${cal.get(java.util.Calendar.YEAR)}-${cal.get(java.util.Calendar.MONTH)}"
        val existing = byMonth[key]
        byMonth[key] = if (existing == null) {
            cal.timeInMillis to tx.amount
        } else {
            existing.first to (existing.second + tx.amount)
        }
    }
    var running = 0L
    return byMonth.values.map { (monthStart, amount) ->
        running += amount
        cal.timeInMillis = monthStart
        SavingsPoint(label = monthFormat.format(cal.time), cumulativeCents = running)
    }
}

@Composable
fun SavingsGrowthChart(
    points: List<SavingsPoint>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.22f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val onVariant = MaterialTheme.colorScheme.onSurfaceVariant

    if (points.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(160.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Nog geen data voor een grafiek",
                style = MaterialTheme.typography.bodyMedium,
                color = onVariant
            )
        }
        return
    }

    val maxY = points.maxOf { it.cumulativeCents }.coerceAtLeast(1L)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Spaargroei",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Cumulatief per maand · max ${formatCents(maxY)}",
            style = MaterialTheme.typography.bodySmall,
            color = onVariant
        )
        Spacer(Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val padL = 8.dp.toPx()
            val padR = 8.dp.toPx()
            val padT = 8.dp.toPx()
            val padB = 4.dp.toPx()
            val w = size.width - padL - padR
            val h = size.height - padT - padB

            for (i in 0..3) {
                val y = padT + h * i / 3f
                drawLine(
                    color = gridColor,
                    start = Offset(padL, y),
                    end = Offset(padL + w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            fun xAt(i: Int): Float =
                if (points.size == 1) padL + w / 2f
                else padL + w * i / (points.size - 1).toFloat()

            fun yAt(cents: Long): Float =
                padT + h * (1f - cents.toFloat() / maxY.toFloat())

            val path = androidx.compose.ui.graphics.Path()
            val fill = androidx.compose.ui.graphics.Path()
            points.forEachIndexed { i, p ->
                val x = xAt(i)
                val y = yAt(p.cumulativeCents)
                if (i == 0) {
                    path.moveTo(x, y)
                    fill.moveTo(x, padT + h)
                    fill.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fill.lineTo(x, y)
                }
            }
            fill.lineTo(xAt(points.lastIndex), padT + h)
            fill.close()

            drawPath(fill, color = fillColor)
            drawPath(
                path,
                color = lineColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx())
            )
            points.forEachIndexed { i, p ->
                drawCircle(
                    color = lineColor,
                    radius = 4.dp.toPx(),
                    center = Offset(xAt(i), yAt(p.cumulativeCents))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val labels = when {
                points.size <= 3 -> points.map { it.label }
                else -> listOf(
                    points.first().label,
                    points[points.size / 2].label,
                    points.last().label
                )
            }
            labels.forEach { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = onVariant
                )
            }
        }
    }
}


data class BudgetArcSlice(
    val name: String,
    val amountCents: Long,
    val color: Color
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetIncomeArcChart(
    budgetedIncomeCents: Long,
    expenseBudgets: List<BudgetArcSlice>,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val remainderColor = MaterialTheme.colorScheme.outlineVariant
    val onVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val errorColor = MaterialTheme.colorScheme.error

    val expenseTotal = expenseBudgets.sumOf { it.amountCents }
    val slicesForArc = expenseBudgets.filter { it.amountCents > 0L }
    val remainder = budgetedIncomeCents - expenseTotal

    val legendItems = buildList {
        slicesForArc.forEach { add(it.name to it.color) }
        if (budgetedIncomeCents > 0L && remainder > 0L) {
            add("Nog niet begroot" to remainderColor)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Begrotingsboog",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Boog = geraamd inkomen · kleuren = uitgavencategorieën",
            style = MaterialTheme.typography.bodySmall,
            color = onVariant
        )
        Spacer(modifier = Modifier.height(4.dp))

        if (budgetedIncomeCents <= 0L) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Stel eerst een geraamd inkomen in bij Begroting",
                    style = MaterialTheme.typography.bodyMedium,
                    color = onVariant
                )
            }
            return
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 26.dp.toPx()
                val pad = 8.dp.toPx()
                val diameter = minOf(size.width - pad * 2f, (size.height - 8.dp.toPx()) * 2f) - stroke
                val cx = size.width / 2f
                // Centrum onderaan zodat de BOVENBOOG (180→360) omhoog loopt
                val cy = size.height - 8.dp.toPx()
                val radius = diameter / 2f
                val topLeft = Offset(cx - radius, cy - radius)
                val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)

                // Android-hoeken: 0=rechts, 90=onder, 180=links, 270=boven.
                drawArc(
                    color = trackColor,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Butt)
                )

                var angle = 180f
                var usedFraction = 0f
                var endCapColor = trackColor
                var startCapColor: Color? = null

                slicesForArc.forEach { slice ->
                    val fraction = (slice.amountCents.toFloat() / budgetedIncomeCents.toFloat())
                        .coerceAtMost(1f - usedFraction)
                    if (fraction <= 0f) return@forEach
                    val sweep = 180f * fraction
                    drawArc(
                        color = slice.color,
                        startAngle = angle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Butt)
                    )
                    if (startCapColor == null) startCapColor = slice.color
                    angle += sweep
                    usedFraction += fraction
                    endCapColor = slice.color
                }

                if (remainder > 0L && usedFraction < 1f) {
                    val sweep = 180f * (1f - usedFraction)
                    drawArc(
                        color = remainderColor,
                        startAngle = angle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Butt)
                    )
                    if (startCapColor == null) startCapColor = remainderColor
                    endCapColor = remainderColor
                }

                fun pointOnArc(deg: Float): Offset {
                    val rad = Math.toRadians(deg.toDouble())
                    return Offset(
                        cx + cos(rad).toFloat() * radius,
                        cy + sin(rad).toFloat() * radius
                    )
                }
                val capR = stroke / 2f
                drawCircle(
                    color = startCapColor ?: endCapColor,
                    radius = capR,
                    center = pointOnArc(180f)
                )
                drawCircle(color = endCapColor, radius = capR, center = pointOnArc(0f))
            }

            // Centrale tekst in de holte van de bovenboog
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Geraamd inkomen",
                    style = MaterialTheme.typography.labelMedium,
                    color = onVariant
                )
                Text(
                    text = formatCents(budgetedIncomeCents),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = onSurface
                )
                if (expenseTotal > budgetedIncomeCents) {
                    Text(
                        text = "${formatCents(expenseTotal - budgetedIncomeCents)} boven inkomen",
                        style = MaterialTheme.typography.labelSmall,
                        color = errorColor
                    )
                } else {
                    Text(
                        text = "Ruimte ${formatCents(budgetedIncomeCents - expenseTotal)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = onVariant
                    )
                }
            }
        }

        if (legendItems.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                legendItems.forEach { (name, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(color, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelSmall,
                            color = onVariant
                        )
                    }
                }
            }
        }
    }
}
