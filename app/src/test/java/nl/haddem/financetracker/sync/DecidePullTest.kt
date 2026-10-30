package nl.haddem.financetracker.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class DecidePullTest {
    private val data = CategoryData("Boodschappen", false, 1)
    private fun local(version: Int, dirty: Boolean, d: RecordData = data) =
        LocalRecord(RecordType.CATEGORY, "u", version, false, dirty, d)
    private fun remote(version: Int, d: RecordData? = data, deleted: Boolean = false) =
        RemoteRecord(RecordType.CATEGORY, "u", version, 1, 0, "bot", deleted, d)

    @Test fun newRecordIsApplied() = assertEquals(PullDecision.APPLY, decidePull(null, remote(1), false))
    @Test fun unknownDeleteWithoutDataIsSkipped() =
        assertEquals(PullDecision.SKIP, decidePull(null, remote(2, null, deleted = true), false))
    @Test fun cleanLocalTakesNewerServer() = assertEquals(PullDecision.APPLY, decidePull(local(1, false), remote(2), false))
    @Test fun cleanLocalIgnoresOlderServer() = assertEquals(PullDecision.SKIP, decidePull(local(3, false), remote(2), false))
    @Test fun dirtyLocalOnSameBaseIsKept() = assertEquals(PullDecision.SKIP, decidePull(local(2, true), remote(2), false))

    @Test fun dirtyLocalAndNewerServerIsConflict() = assertEquals(
        PullDecision.CONFLICT,
        decidePull(local(1, true, CategoryData("Andere naam", false, 1)), remote(2), false)
    )

    @Test fun dirtyLocalEqualToServerIsNotAConflict() =
        assertEquals(PullDecision.APPLY, decidePull(local(1, true), remote(2), false))

    @Test fun openConflictIsRefreshedNotApplied() =
        assertEquals(PullDecision.CONFLICT, decidePull(local(1, false), remote(5), true))
}
