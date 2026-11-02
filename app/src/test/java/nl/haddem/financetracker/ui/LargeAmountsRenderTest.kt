package nl.haddem.financetracker.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.ui.theme.FinanceTrackerTheme
import nl.haddem.financetracker.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Grote bedragen en grote systeemletters: het bedrag bovenaan en de tegels blijven op één regel
 * (krimpen in plaats van afbreken). PNG's in build/screenshots voor visuele controle.
 */
abstract class LargeAmountsRenderBase(private val tag: String) {
    @get:Rule val rule = createComposeRule()

    private val today = LocalDate.now()
    private fun daysAgo(d: Long) = today.minusDays(d).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val food = Category(name = "Boodschappen", isIncome = false, colorArgb = 0xFF34E0A1.toInt())
    private val salary = Category(name = "Salaris", isIncome = true, colorArgb = 0xFF7C8CFF.toInt())
    private val spent = 12_345_678L // € 123.456,78
    private val ledger = buildList {
        add(Transaction(amount = spent, isIncome = false, category = food.name, categoryUid = food.uid, date = daysAgo(0)))
        for (m in 1L..6L) add(Transaction(amount = 9_876_543L, isIncome = false, category = food.name, categoryUid = food.uid, date = daysAgo(m * 31)))
        add(Transaction(amount = 98_765_432L, isIncome = true, category = salary.name, categoryUid = salary.uid, date = daysAgo(0)))
        add(Transaction(amount = 4_321_099L, isIncome = false, category = nl.haddem.financetracker.data.SAVINGS_CATEGORY_NAME, date = daysAgo(0)))
    }
    private val sync = SyncUiState("http://pi", true, true, false, System.currentTimeMillis() - 23 * 60_000, "Gelukt")

    private fun save(name: String) {
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name-$tag.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Elke tekst die [text] bevat staat op één regel en past in zijn breedte. */
    private fun assertSingleLineFits(text: String) {
        val nodes = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("'$text' niet gevonden", nodes.isNotEmpty())
        nodes.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val layout = results.single()
            assertEquals("'$text' loopt over meer regels", 1, layout.lineCount)
            // Eind van de regel moet binnen de getekende breedte vallen (didOverflowWidth is hier onbetrouwbaar:
            // de paragraaf krijgt de volle beschikbare breedte, ook als de tekst korter is).
            assertTrue(
                "'${layout.layoutInput.text}' is afgeknipt (eind ${layout.getLineRight(0)} > ${layout.size.width})",
                layout.getLineRight(0) <= layout.size.width + 0.5f
            )
        }
    }

    @Test fun dashboardHeadlineAndTiles() {
        rule.setContent {
            FinanceTrackerTheme(ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    DashboardScreen(
                        transactions = ledger, categories = listOf(food, salary), budgets = emptyList(), salaryDay = 25,
                        periodOffset = 0, onPeriodOffsetChange = {}, syncState = sync, onSyncChipClick = {},
                        toCategorize = emptyList(), onOpenToCategorize = {}, onCategorize = { _, _ -> },
                        onOpenCategory = {}, onOpenBudgets = {}
                    )
                }
            }
        }
        save("overzicht-groot")
        assertSingleLineFits("123.456")
        assertSingleLineFits(formatCents(98_765_432L))
        assertSingleLineFits(formatCents(4_321_099L))
    }

    @Test fun categoryDetailHeadline() {
        rule.setContent {
            FinanceTrackerTheme(ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    CategoryDetailScreen(
                        name = food.name, isIncome = false, ledger = ledger, transactions = ledger,
                        categories = listOf(food, salary),
                        budgets = listOf(Budget(categoryUid = food.uid, categoryName = food.name, isIncome = false, amount = 15_000_000L)),
                        salaryDay = 25, periodOffset = 0, onPeriodOffsetChange = {}, syncState = sync, onSyncChipClick = {},
                        onSetBudget = {}, onEditTransaction = {}, onBack = {}
                    )
                }
            }
        }
        save("categoriedetail-groot")
        assertSingleLineFits("123.456")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1400dp-xhdpi", fontScale = 1.0f)
class LargeAmountsRenderTest : LargeAmountsRenderBase("font1")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h2200dp-xhdpi", fontScale = 2.0f)
class LargeAmountsFontScale2RenderTest : LargeAmountsRenderBase("font2")
