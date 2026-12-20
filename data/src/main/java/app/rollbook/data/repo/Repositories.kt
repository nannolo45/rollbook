package app.rollbook.data.repo

import android.content.Context
import androidx.room.withTransaction
import app.rollbook.core.export.RollPack
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.FilmType
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Roll
import app.rollbook.core.model.RollColour
import app.rollbook.core.model.RollStatus
import app.rollbook.data.db.RollbookDatabase
import app.rollbook.data.db.toEntity
import app.rollbook.data.db.toModel
import app.rollbook.core.model.isBlank
import app.rollbook.data.prefs.SettingsStore
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

class StockRepository(private val context: Context, private val db: RollbookDatabase) {
    val all: Flow<List<FilmStock>> = db.stocks().all().map { list -> list.map { it.toModel() } }

    suspend fun byId(id: String): FilmStock? = db.stocks().byId(id)?.toModel()

    /** Loads the bundled list on first run and whenever the asset's list grows. User-added stocks are untouched. */
    suspend fun seedIfNeeded() {
        val json = context.assets.open("film_stocks.json").bufferedReader().use { it.readText() }
        val array = JSONObject(json).getJSONArray("stocks")
        if (db.stocks().builtInCount() >= array.length()) return
        val stocks = (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            FilmStock(
                id = o.getString("id"),
                maker = o.getString("maker"),
                name = o.getString("name"),
                iso = o.getInt("iso"),
                type = FilmType.valueOf(o.getString("type")),
                reciprocityP = if (o.has("reciprocityP")) o.getDouble("reciprocityP") else null,
                colour = RollColour.valueOf(o.getString("colour")),
                builtIn = true,
            )
        }
        db.stocks().upsert(stocks.map { it.toEntity() })
    }
}

class GearRepository(private val db: RollbookDatabase) {
    val cameras: Flow<List<Camera>> = db.gear().cameras().map { l -> l.map { it.toModel() } }
    val lenses: Flow<List<Lens>> = db.gear().lenses().map { l -> l.map { it.toModel() } }
    suspend fun camera(id: Long) = db.gear().camera(id)?.toModel()
    suspend fun lens(id: Long) = db.gear().lens(id)?.toModel()
    suspend fun add(camera: Camera): Long = db.gear().insert(camera.toEntity())
    suspend fun add(lens: Lens): Long = db.gear().insert(lens.toEntity())
}

class RollRepository(
    private val db: RollbookDatabase,
    private val settings: SettingsStore,
) {
    val rolls: Flow<List<Roll>> = db.rolls().all().map { l -> l.map { it.toModel() } }
    fun roll(id: Long): Flow<Roll?> = db.rolls().observe(id).map { it?.toModel() }
    val frameCounts: Flow<Map<Long, Int>> = db.rolls().frameCounts().map { l -> l.associate { it.rollId to it.logged } }
    fun frames(rollId: Long): Flow<List<Frame>> = db.rolls().frames(rollId).map { l -> l.map { it.toModel() } }

    /** Creates a roll with the next never-reused number and makes it the active roll. */
    suspend fun loadRoll(
        stock: FilmStock,
        shotIso: Int,
        cameraId: Long?,
        lensId: Long?,
        framesTotal: Int,
        colour: RollColour = stock.colour,
        now: Instant = Instant.now(),
    ): Roll {
        val number = settings.takeRollNumber(atLeast = (db.rolls().maxNumber() ?: 0) + 1)
        val roll = Roll(
            id = 0, number = number, colour = colour, stockId = stock.id, shotIso = shotIso,
            cameraId = cameraId, lensId = lensId, framesTotal = framesTotal, status = RollStatus.LOADED,
            lab = null, loadedAt = now, finishedAt = null,
        )
        val id = db.rolls().insert(roll.toEntity())
        settings.setActiveRoll(id)
        return roll.copy(id = id)
    }

    /** Logs the next frame on the roll. Returns the frame number written. */
    suspend fun logFrame(rollId: Long, frame: (number: Int) -> Frame): Int = db.withTransaction {
        val next = (db.rolls().lastFrameNumber(rollId) ?: 0) + 1
        db.rolls().insert(frame(next).copy(rollId = rollId, number = next).toEntity())
        next
    }

    suspend fun updateFrame(frame: Frame) = db.rolls().update(frame.toEntity())

    /** "Camera says 17?": moves frames from [fromNumber] on by [by] so the log matches the camera's counter. */
    suspend fun shiftFrames(rollId: Long, fromNumber: Int, by: Int) = db.rolls().shiftFrames(rollId, fromNumber, by)

    /**
     * Where the roll goes when it's finished: a lab (named or not) or home development. It stops being the active
     * roll, so the meter can't log onto it by accident.
     */
    suspend fun finish(rollId: Long, toLab: Boolean, lab: String?, now: Instant = Instant.now()) {
        val roll = db.rolls().byId(rollId) ?: return
        val status = if (toLab) RollStatus.AT_LAB else RollStatus.FINISHED
        db.rolls().update(roll.copy(status = status, lab = lab?.trim()?.takeIf { it.isNotEmpty() }, finishedAt = now))
        if (settings.activeRollId.first() == rollId) settings.setActiveRoll(null)
    }

    sealed interface CountFix {
        data object NothingToDo : CountFix
        data class AddedBlanks(val count: Int) : CountFix
        data class RemovedBlanks(val count: Int) : CountFix
        /** The camera is behind the log by more than the blank frames at the end; a frame was logged twice. */
        data class LogAhead(val by: Int) : CountFix
    }

    /**
     * "Camera says 17?": [cameraNext] is the number on the camera's counter, the frame about to be shot.
     * If the camera is ahead, the frames in between were shot without logging, so they're added as blank frames
     * ("shot, no notes"). If it's behind, blank frames at the end are removed; frames with data are never deleted.
     */
    suspend fun fixCount(rollId: Long, cameraNext: Int, now: Instant = Instant.now()): CountFix = db.withTransaction {
        val frames = db.rolls().framesNow(rollId).map { it.toModel() }
        val appNext = (frames.maxOfOrNull { it.number } ?: 0) + 1
        when {
            cameraNext == appNext -> CountFix.NothingToDo
            cameraNext > appNext -> {
                for (n in appNext until cameraNext) db.rolls().insert(Frame(0, rollId, n, takenAt = now).toEntity())
                CountFix.AddedBlanks(cameraNext - appNext)
            }
            else -> {
                val excess = appNext - cameraNext
                val trailingBlanks = frames.sortedByDescending { it.number }.takeWhile { it.isBlank() }.take(excess)
                trailingBlanks.forEach { db.rolls().delete(it.toEntity()) }
                if (trailingBlanks.size == excess) CountFix.RemovedBlanks(excess) else CountFix.LogAhead(excess - trailingBlanks.size)
            }
        }
    }

    suspend fun deleteFrame(frame: Frame) = db.rolls().delete(frame.toEntity())

    suspend fun rollPack(rollId: Long, zone: ZoneId = ZoneId.systemDefault()): RollPack? {
        val roll = db.rolls().byId(rollId)?.toModel() ?: return null
        val stock = db.stocks().byId(roll.stockId)?.toModel() ?: return null
        val frames = db.rolls().framesNow(rollId).map { it.toModel() }
        val lensIds = (frames.mapNotNull { it.lensId } + listOfNotNull(roll.lensId)).distinct()
        val lenses = db.gear().lenses(lensIds).associate { it.id to it.toModel() }
        val camera = roll.cameraId?.let { db.gear().camera(it)?.toModel() }
        return RollPack(roll, stock, camera, lenses, frames, zone)
    }
}
