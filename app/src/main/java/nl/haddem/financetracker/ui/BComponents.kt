package nl.haddem.financetracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.CategoryColors
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.roundUpLabel
import nl.haddem.financetracker.data.selectableCategories
import nl.haddem.financetracker.ui.theme.LocalFinanceColors

/*
 * Bouwstenen van richting B: kaarten, kopjes, sync-chip, avatars, categoriekeuze en transactieregels.
 */

private val BCardShape = RoundedCornerShape(20.dp)

@Composable
fun BCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = BCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, LocalFinanceColors.current.cardBorder)
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

/** Grote schermtitel met optionele terugknop en acties rechts. */
@Composable
fun ScreenTitle(
    title: String,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 4.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Terug") }
        }
        leading?.invoke()
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        actions()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = LocalFinanceColors.current.faint,
        modifier = modifier.padding(start = 24.dp, top = 16.dp, bottom = 6.dp)
    )
}

/** Klein chipje met de status van de laatste sync. */
/** Laatste sync-poging mislukt (status is geen "Gelukt…" of "Pi bereikbaar…"). */
fun syncFailed(state: SyncUiState): Boolean =
    state.lastStatus.isNotEmpty() && !state.lastStatus.startsWith("Gelukt") &&
        !state.lastStatus.startsWith("Pi bereikbaar")

@Composable
fun SyncStatusChip(state: SyncUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalFinanceColors.current
    val failed = syncFailed(state)
    val (dot, text) = when {
        state.running -> MaterialTheme.colorScheme.primary to "Bezig met synchroniseren…"
        !state.hasToken -> colors.faint to "Sync niet ingesteld"
        failed -> colors.expense to "Sync mislukt · tik voor details"
        state.lastSyncAt > 0 -> colors.income to "Laatste sync: ${relativeTime(state.lastSyncAt)}"
        else -> colors.faint to "Nog niet gesynchroniseerd"
    }
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(colors.chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).background(dot, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CountBadge(count: Int) {
    Text(
        count.toString(),
        color = Color.White,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(LocalFinanceColors.current.expense)
            .padding(horizontal = 7.dp, vertical = 1.dp)
    )
}

@Composable
fun ColorDot(color: Color, size: Int = 8) {
    Box(Modifier.size(size.dp).background(color, RoundedCornerShape((size / 2.5f).dp)))
}

/** Vierkantje met de eerste letter, getint in de categoriekleur. */
@Composable
fun LetterAvatar(text: String, color: Color) {
    Box(
        Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(color.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text.trim().firstOrNull()?.uppercase() ?: "?",
            color = color,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )
    }
}

/** Kleine keuzeschakelaar, bijv. "6 mnd | 1 jaar". */
@Composable
fun <T> SegmentedToggle(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.background).padding(2.dp)
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

/** Kleur van een categorie op naam; "Te categoriseren" is grijs zoals in de oude begrotingsboog. */
fun categoryColor(name: String, colors: Map<String, Int>): Color = when (name) {
    TO_CATEGORIZE_LABEL -> Color(0xFF9E9E9E)
    else -> Color(colors[name] ?: CategoryColors.defaultForName(name))
}

fun categoryColorMap(categories: List<Category>): Map<String, Int> =
    categories.filter { !it.deleted }.associate { it.name to it.colorArgb }

/**
 * Categoriekeuze met dezelfde regels als voorheen: alleen de richting van de transacties,
 * plus altijd "Eigen rekening". Gemengde selectie → uitleg in plaats van een lijst.
 */
@Composable
fun CategoryPickerDialog(
    categories: List<Category>,
    directions: Set<Boolean>,
    onPick: (Category) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Kies categorie",
    header: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                header?.invoke()
                if (directions.size > 1) {
                    Text("Je hebt inkomsten en uitgaven tegelijk gekozen. Kies alleen inkomsten of alleen uitgaven.")
                } else LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(selectableCategories(categories, directions.singleOrNull() ?: false), key = { it.uid }) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ColorDot(Color(c.colorArgb), 10)
                            Spacer(Modifier.width(12.dp))
                            Text(c.name)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } }
    )
}

/** Eén transactieregel in de stijl van richting B. */
@Composable
fun BTransactionRow(
    t: Transaction,
    colors: Map<String, Int>,
    subtitle: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null
) {
    val fc = LocalFinanceColors.current
    val category = displayCategory(t)
    val catColor = if (category == TO_CATEGORIZE_LABEL) fc.expense else categoryColor(category, colors)
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) leading() else LetterAvatar(displayTitle(t), catColor)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(displayTitle(t), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorDot(catColor, 7)
                Spacer(Modifier.width(5.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            roundUpLabel(t)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = fc.income)
            }
            below?.invoke()
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            val amount = formatCents(abs(t.amount))
            Text(
                if (t.isIncome) "+ $amount" else "− $amount",
                fontWeight = FontWeight.SemiBold,
                color = if (t.isIncome) fc.income else MaterialTheme.colorScheme.onSurface
            )
            Text(sourceLabel(t.source), style = MaterialTheme.typography.labelSmall, color = fc.faint)
        }
    }
}

@Composable
fun BDivider() = HorizontalDivider(color = LocalFinanceColors.current.cardBorder)

/** Statistiektegel: groot getal (krimpt als het niet past, nooit afgebroken) met klein label eronder. */
@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        val style = MaterialTheme.typography.titleMedium
        BasicText(
            value,
            Modifier.fillMaxWidth(),
            style = style.copy(fontWeight = FontWeight.Bold, color = valueColor.takeOrElse { LocalContentColor.current }),
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/**
 * Rij statistiektegels. Bij grote systeemletters (≥ 1,5×) komen ze onder elkaar,
 * zodat bedragen leesbaar blijven. [tiles] krijgt de modifier per tegel.
 */
@Composable
fun StatTileRow(modifier: Modifier = Modifier, tiles: @Composable (Modifier) -> Unit) {
    if (LocalDensity.current.fontScale >= 1.5f) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) { tiles(Modifier.fillMaxWidth()) }
    } else {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tiles(Modifier.weight(1f)) }
    }
}
