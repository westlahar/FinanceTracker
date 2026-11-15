package nl.haddem.financetracker.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Kleine bedragen (zoals een opname van €65 op een as tot 5k) blijven zichtbaar. */
class BarChartTest {
    private val min = 12f // 6dp bij xhdpi

    @Test fun smallValueGetsMinimumHeight() {
        assertEquals(min, barHeightPx(6_500, 500_000, 200f, min))
        assertEquals(min, barHeightPx(1, 500_000, 200f, min))
    }

    @Test fun zeroStaysZeroAndLargeIsProportional() {
        assertEquals(0f, barHeightPx(0, 500_000, 200f, min))
        assertEquals(0f, barHeightPx(-100, 500_000, 200f, min))
        assertEquals(100f, barHeightPx(250_000, 500_000, 200f, min))
    }

    @Test fun negativeZoneHasRoomForMinimumBar() {
        assertEquals(0f, negativeZonePx(260f, 500_000, 0, 20f))
        assertEquals(20f, negativeZonePx(260f, 500_000, 6_500, 20f))
        assertEquals(130f, negativeZonePx(260f, 100_000, 100_000, 20f))
    }

    @Test fun screenReaderAmountIsCompact() {
        assertEquals("−€65", negativeLabel(6_500))
        assertEquals("−€1,2k", negativeLabel(120_000))
    }
}
