package nl.haddem.financetracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Vaste uid van de afrondingsinstelling op de Pi. */
const val ROUND_UP_SETTING_UID = "00000000-0000-4000-8000-000000000001"
const val DEFAULT_ROUND_UP_STEP = 100L

/** Instelling "T212-uitgaven altijd afronden" (record type "setting"). */
@Entity(tableName = "round_up_setting")
data class RoundUpSetting(
    @PrimaryKey val uid: String = ROUND_UP_SETTING_UID,
    val enabled: Boolean,
    /** Stapgrootte in centen, bijv. 100 = afronden op hele euro's. */
    val step: Long = DEFAULT_ROUND_UP_STEP,
    val savingsCategoryUid: String?,
    val version: Int = 0,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
    val updatedAt: Long = 0,
    val updatedBy: String = ""
)

/**
 * Afronding zoals de Pi die controleert: (step - |amount| % step) % step,
 * 0 als de instelling uit staat of ontbreekt.
 */
fun roundUpAmountFor(amountCents: Long, setting: RoundUpSetting?): Long {
    if (setting == null || !setting.enabled || setting.deleted || setting.step <= 0) return 0
    return roundUpRemainderCents(amountCents, setting.step)
}
