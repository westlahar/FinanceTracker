package nl.haddem.financetracker.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.RULE_ACTIVE
import nl.haddem.financetracker.data.RULE_PROPOSED
import nl.haddem.financetracker.data.Rule
import nl.haddem.financetracker.data.SOURCE_T212
import nl.haddem.financetracker.data.STATUS_TO_CATEGORIZE
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.ui.theme.FinanceTrackerTheme
import nl.haddem.financetracker.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule as JUnitRule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Rendert de nieuwe schermen met nepdata (Robolectric, native graphics), controleert de belangrijkste
 * teksten en bewaart een PNG in build/screenshots voor een visuele controle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1500dp-xhdpi")
class ScreensRenderTest {
    @get:JUnitRule val rule = createComposeRule()

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now()
    private fun daysAgo(d: Long, hour: Int = 12) = today.minusDays(d).atTime(hour, 15).atZone(zone).toInstant().toEpochMilli()

    private val food = Category(name = "Boodschappen", isIncome = false, colorArgb = 0xFF34E0A1.toInt())
    private val eatOut = Category(name = "Uit eten", isIncome = false, colorArgb = 0xFFFF5C7A.toInt())
    private val salary = Category(name = "Salaris", isIncome = true, colorArgb = 0xFF7C8CFF.toInt())
    private val own = Category(name = "Eigen rekening", isIncome = false)
    private val categories = listOf(food, eatOut, salary, own)

    private val transactions = buildList {
        for (d in 0L..200L step 3) add(Transaction(amount = 2000 + d * 13, isIncome = false, category = food.name, categoryUid = food.uid, date = daysAgo(d), merchant = "Jumbo", source = "rabo"))
        for (d in 1L..200L step 7) add(Transaction(amount = 3500, isIncome = false, category = eatOut.name, categoryUid = eatOut.uid, date = daysAgo(d, 19), merchant = "Pizzeria", source = SOURCE_T212, roundUpAmount = 50))
        for (m in 0L..6L) add(Transaction(amount = 300000, isIncome = true, category = salary.name, categoryUid = salary.uid, date = daysAgo(m * 30 + 2)))
        add(Transaction(amount = 50000, isIncome = false, category = own.name, categoryUid = own.uid, date = daysAgo(1), source = "rabo"))
    }
    private val inbox = listOf(
        Transaction(amount = 745, isIncome = false, category = "", status = STATUS_TO_CATEGORIZE, merchant = "Albert Heijn", source = SOURCE_T212, suggestedCategoryUid = food.uid, date = daysAgo(0, 8)),
        Transaction(amount = 1299, isIncome = false, category = "", status = STATUS_TO_CATEGORIZE, merchant = "Bol.com", source = "rabo", date = daysAgo(1))
    )
    private val budgets = listOf(
        Budget(categoryUid = food.uid, categoryName = food.name, isIncome = false, amount = 25000),
        Budget(categoryUid = eatOut.uid, categoryName = eatOut.name, isIncome = false, amount = 8000)
    )
    private val sync = SyncUiState("http://pi.local:8080", true, true, false, System.currentTimeMillis() - 5 * 60_000, "Gelukt: 3 verstuurd")

    private fun show(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            FinanceTrackerTheme(ThemeMode.DARK) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        rule.waitForIdle()
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun dashboard() {
        show("1-overzicht") {
            DashboardScreen(
                transactions = expandForTest(transactions + inbox), categories = categories, budgets = budgets, salaryDay = 25,
                periodOffset = 0, onPeriodOffsetChange = {}, syncState = sync, onSyncChipClick = {},
                toCategorize = inbox, onOpenToCategorize = {}, onCategorize = { _, _ -> },
                onOpenCategory = {}, onOpenBudgets = {}
            )
        }
        rule.onNodeWithText("Uitgaven per maand").assertExists()
        rule.onNodeWithText("Cumulatief", substring = true).assertExists()
        rule.onAllNodesWithText("Albert Heijn").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
    }

    @Test fun transactionsFilterByAccount() {
        show("2-transacties") {
            TransactionListScreen(
                transactions = transactions, categories = categories, salaryDay = 25, periodOffset = 0,
                onPeriodOffsetChange = {}, syncState = sync, onSyncChipClick = {}, onEdit = {}, onDelete = {}
            )
        }
        rule.onNodeWithText("Alle", substring = true).assertExists()
        rule.onAllNodesWithText("Trading 212", substring = true)[0].performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithText("Jumbo").fetchSemanticsNodes().size)
    }

    @Test fun categorizeInboxBulkSelect() {
        var categorized: List<String>? = null
        show("3-categoriseren") {
            ToCategorizeScreen(
                transactions = inbox, categories = categories,
                rules = listOf(
                    Rule(categoryUid = food.uid, merchant = "Jumbo", state = RULE_ACTIVE),
                    Rule(categoryUid = eatOut.uid, merchant = "Pizzeria", state = RULE_PROPOSED)
                ),
                syncState = sync, onSyncChipClick = {},
                onCategorize = { uids, _, _ -> categorized = uids }, onConfirmAllSuggestions = {},
                onRuleState = { _, _ -> }, onRuleCategory = { _, _ -> }, onBack = {}
            )
        }
        rule.onNodeWithText("Onthoud dit", substring = true).assertExists()
        rule.onNodeWithText("Actieve regels", substring = true, ignoreCase = true).assertExists()
        rule.onNodeWithText("Alles selecteren").performClick()
        rule.onNodeWithText("Categorie voor 2 geselecteerd").assertExists()
        rule.onNodeWithText("Kiezen").performClick()
        rule.onNodeWithText("Uit eten").performClick()
        rule.waitForIdle()
        assertEquals(inbox.map { it.uid }.toSet(), categorized?.toSet())
    }

    @Test fun budgetsAndCategoryDetail() {
        show("4-budgetten") {
            BudgetsOverviewScreen(
                transactions = expandForTest(transactions), categories = categories, budgets = budgets, salaryDay = 25,
                periodOffset = 0, onPeriodOffsetChange = {}, syncState = sync, onSyncChipClick = {},
                onOpenCategory = { _, _ -> }, onOpenToCategorize = {}, onEditBudgets = {}
            )
        }
        rule.onNodeWithText("Werkelijk vs begroot").assertExists()
        assertEquals(0, rule.onAllNodesWithText("Eigen rekening").fetchSemanticsNodes().size)
    }

    @Test fun categoryDetail() {
        show("5-categoriedetail") {
            CategoryDetailScreen(
                name = food.name, isIncome = false, ledger = expandForTest(transactions), transactions = transactions,
                categories = categories, budgets = budgets, salaryDay = 25, periodOffset = 0, onPeriodOffsetChange = {},
                syncState = sync, onSyncChipClick = {}, onSetBudget = {}, onEditTransaction = {}, onBack = {}
            )
        }
        rule.onNodeWithText("Trend").assertExists()
        rule.onNodeWithText("gem. per dag").assertExists()
    }

    @Test fun settings() {
        show("6-instellingen") {
            SettingsScreen(
                salaryDay = 25, onSalaryDayChange = {}, themeMode = ThemeMode.DARK, onThemeModeChange = {},
                onOpenBudget = {}, onOpenCategories = {}, syncState = sync, conflictCount = 1, pendingCount = 3,
                onOpenSync = {}, onOpenConflicts = {}, onSyncNow = {}, roundUpEnabled = true, onRoundUpChange = {},
                toCategorizeCount = 2, onOpenToCategorize = {}, onPickT212Csv = {}
            )
        }
        rule.onNodeWithText("Nu synchroniseren").assertExists()
        rule.onNodeWithText("Conflicten (1)").assertExists()
        rule.onNodeWithText("wachtend").assertExists()
    }

    @Test fun savingsMirrorsDashboard() {
        val sav = Category(name = "Sparen & Beleggen", isIncome = false, colorArgb = 0xFF26A69A.toInt())
        val saving = buildList {
            for (m in 0L..5L) add(Transaction(amount = 60000, isIncome = false, category = sav.name, categoryUid = sav.uid, date = daysAgo(m * 30 + 1), merchant = "Huis", source = "rabo"))
            for (m in 0L..5L) add(Transaction(amount = 25000, isIncome = false, category = sav.name, categoryUid = sav.uid, date = daysAgo(m * 30 + 2), merchant = "Vrij Spaargeld", source = "rabo"))
            add(Transaction(amount = 30000, isIncome = true, category = sav.name, categoryUid = sav.uid, date = daysAgo(0), merchant = "H. Westland", source = "rabo"))
            add(Transaction(amount = 95000, isIncome = true, category = sav.name, categoryUid = sav.uid, date = daysAgo(60), merchant = "Huis", source = "rabo"))
        }
        show("6-sparen") {
            SavingsScreen(
                transactions = expandForTest(transactions + saving), categories = categories + sav,
                salaryDay = 25, periodOffset = 0, onPeriodOffsetChange = {}
            )
        }
        rule.onNodeWithText("Gespaard in", substring = true).assertExists()
        rule.onNodeWithText("Inleg per maand").assertExists()
        rule.onNodeWithText("Spaargroei").assertExists()
        rule.onNodeWithText("Opgenomen").assertExists()
        rule.onNodeWithText("Per spaarpot").assertExists()
        assertTrue(rule.onAllNodesWithText("Huis").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Overig sparen").assertExists()
        rule.onNodeWithText("bruto ingelegd", substring = true).assertExists()
        rule.onNodeWithText("in ${nl.haddem.financetracker.data.formatCents(360000)} · uit ${nl.haddem.financetracker.data.formatCents(95000)}").assertExists()
    }

    @Test fun smallWithdrawalBarIsVisibleAndDescribed() {
        val totals = (-5..0).map { o ->
            PeriodTotal(o, salaryPeriod(25, o, today), listOf(0L, 0L, 0L, 160_000L, 330_000L, 41_511L)[o + 5])
        }
        show("sparen-kleine-opname") {
            BCard {
                PeriodBarChart(
                    totals, 0, {}, color = nl.haddem.financetracker.ui.theme.AccentGreen,
                    negative = listOf(0L, 0L, 0L, 0L, 0L, 6_500L)
                )
            }
        }
        // Geen zichtbaar label meer; het bedrag staat alleen in de beschrijving voor schermlezers.
        rule.onNodeWithContentDescription("−€65", substring = true).assertExists()
    }

    private fun expandForTest(list: List<Transaction>) =
        nl.haddem.financetracker.data.expandForTotals(list, null, own)
}
