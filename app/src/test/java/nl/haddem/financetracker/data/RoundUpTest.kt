package nl.haddem.financetracker.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RoundUpTest {
    private val on = RoundUpSetting(enabled = true, step = 100, savingsCategoryUid = "s")

    @Test fun formulaMatchesPi() {
        // (step - |amount| % step) % step
        assertEquals(55L, roundUpAmountFor(1245, on))
        assertEquals(55L, roundUpAmountFor(-1245, on))
        assertEquals(0L, roundUpAmountFor(1200, on))
        assertEquals(99L, roundUpAmountFor(1, on))
        assertEquals(1L, roundUpAmountFor(99, on))
        assertEquals(255L, roundUpAmountFor(1245, on.copy(step = 500)))
        assertEquals(0L, roundUpAmountFor(0, on))
    }

    @Test fun zeroWhenOffOrMissing() {
        assertEquals(0L, roundUpAmountFor(1245, null))
        assertEquals(0L, roundUpAmountFor(1245, on.copy(enabled = false)))
        assertEquals(0L, roundUpAmountFor(1245, on.copy(deleted = true)))
    }

    @Test fun manualCheckboxUsesSameFormula() {
        for (a in listOf(1L, 99L, 100L, 1245L, 98765L)) {
            assertEquals(roundUpAmountFor(a, on), roundUpRemainderCents(a))
        }
    }
}
