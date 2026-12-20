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
import app.rollbook.data.prefs.SettingsStore
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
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

    suspend fun finish(rollId: Long, lab: String?, now: Instant = Instant.now()) {
        val roll = db.rolls().byId(rollId) ?: return
        val status = if (lab.isNullOrBlank()) RollStatus.FINISHED else RollStatus.AT_LAB
        db.rolls().update(roll.copy(status = status, lab = lab, finishedAt = now))
    }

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
