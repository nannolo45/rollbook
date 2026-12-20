package app.rollbook.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Small device-local settings: the meter calibration, the active roll and the roll-number counter. */
class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    /** Per-phone meter offset in EV, set once against a reference meter. */
    val calibrationEv: Flow<Double> = store.data.map { it[CALIBRATION] ?: 0.0 }
    val activeRollId: Flow<Long?> = store.data.map { it[ACTIVE_ROLL] }

    /** Folder the roll packs are saved to (a Storage Access Framework tree URI), picked once. */
    val exportFolder: Flow<String?> = store.data.map { it[EXPORT_FOLDER] }
    suspend fun setExportFolder(uri: String) { store.edit { it[EXPORT_FOLDER] = uri } }

    suspend fun setCalibration(ev: Double) { store.edit { it[CALIBRATION] = ev } }
    suspend fun setActiveRoll(id: Long?) {
        store.edit { if (id == null) it.remove(ACTIVE_ROLL) else it[ACTIVE_ROLL] = id }
    }

    /**
     * Hands out the next roll number. The counter only goes up, so a deleted roll's number is never handed out
     * again; [atLeast] keeps it ahead of anything already in the database (after a restore, say).
     */
    suspend fun takeRollNumber(atLeast: Int): Int {
        var taken = 0
        store.edit {
            val next = maxOf(it[NEXT_ROLL] ?: 1, atLeast)
            taken = next
            it[NEXT_ROLL] = next + 1
        }
        return taken
    }

    /** The number [takeRollNumber] would hand out, for showing "This is roll 47" before the roll is saved. */
    fun peekRollNumber(atLeast: Int): Flow<Int> = store.data.map { maxOf(it[NEXT_ROLL] ?: 1, atLeast) }

    private companion object {
        val CALIBRATION = doublePreferencesKey("calibration_ev")
        val ACTIVE_ROLL = longPreferencesKey("active_roll_id")
        val NEXT_ROLL = intPreferencesKey("next_roll_number")
        val EXPORT_FOLDER = stringPreferencesKey("export_folder")
    }
}
