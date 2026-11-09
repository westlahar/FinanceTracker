package nl.haddem.financetracker.data

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Lokale schakelaar "Trading 212 actief" in finance_prefs; default aan. */
@RunWith(RobolectricTestRunner::class)
class T212ActiveSettingTest {
    private val repo = FinanceRepository(ApplicationProvider.getApplicationContext())

    @Test fun defaultIsOn() {
        assertTrue(repo.isT212Active())
    }

    @Test fun canTurnOffAndOn() {
        repo.setT212Active(false)
        assertFalse(repo.isT212Active())
        repo.setT212Active(true)
        assertTrue(repo.isT212Active())
    }
}
