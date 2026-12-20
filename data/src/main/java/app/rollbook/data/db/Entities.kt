package app.rollbook.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmFormat
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.FilmType
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Roll
import app.rollbook.core.model.RollColour
import app.rollbook.core.model.RollStatus
import app.rollbook.core.model.StopStep
import java.time.Instant

@Entity(tableName = "camera")
data class CameraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val shortName: String?,
    val format: FilmFormat,
    /** Seconds, longest first. Null = standard 1 s to 1/1000. */
    val shutterSpeeds: List<Double>?,
    val stopStep: StopStep,
)

@Entity(tableName = "lens")
data class LensEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val focalLengthMm: Int,
    val maxAperture: Double,
    val minAperture: Double,
    val mount: String?,
)

@Entity(tableName = "film_stock")
data class FilmStockEntity(
    @PrimaryKey val id: String,
    val maker: String,
    val name: String,
    val iso: Int,
    val type: FilmType,
    val reciprocityP: Double?,
    val colour: RollColour,
    val builtIn: Boolean,
)

@Entity(tableName = "roll", indices = [Index(value = ["number"], unique = true)])
data class RollEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: Int,
    val colour: RollColour,
    val stockId: String,
    val shotIso: Int,
    val cameraId: Long?,
    val lensId: Long?,
    val framesTotal: Int,
    val status: RollStatus,
    val lab: String?,
    val loadedAt: Instant,
    val finishedAt: Instant?,
)

@Entity(
    tableName = "frame",
    foreignKeys = [
        ForeignKey(entity = RollEntity::class, parentColumns = ["id"], childColumns = ["rollId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["rollId", "number"], unique = true)],
)
data class FrameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rollId: Long,
    val number: Int,
    val shutterSeconds: Double?,
    val aperture: Double?,
    val ev100: Double?,
    val focusMetres: Double?,
    val focalLengthMm: Int?,
    val lensId: Long?,
    val lat: Double?,
    val lon: Double?,
    val takenAt: Instant,
    val note: String?,
    val outingId: Long?,
)

fun CameraEntity.toModel() = Camera(id, name, shortName, format, shutterSpeeds, stopStep)
fun Camera.toEntity() = CameraEntity(id, name, shortName, format, shutterSpeeds, stopStep)
fun LensEntity.toModel() = Lens(id, name, focalLengthMm, maxAperture, minAperture, mount)
fun Lens.toEntity() = LensEntity(id, name, focalLengthMm, maxAperture, minAperture, mount)
fun FilmStockEntity.toModel() = FilmStock(id, maker, name, iso, type, reciprocityP, colour, builtIn)
fun FilmStock.toEntity() = FilmStockEntity(id, maker, name, iso, type, reciprocityP, colour, builtIn)

fun RollEntity.toModel() =
    Roll(id, number, colour, stockId, shotIso, cameraId, lensId, framesTotal, status, lab, loadedAt, finishedAt)

fun Roll.toEntity() =
    RollEntity(id, number, colour, stockId, shotIso, cameraId, lensId, framesTotal, status, lab, loadedAt, finishedAt)

fun FrameEntity.toModel() = Frame(
    id, rollId, number, shutterSeconds, aperture, ev100, focusMetres, focalLengthMm, lensId, lat, lon, takenAt, note, outingId,
)

fun Frame.toEntity() = FrameEntity(
    id, rollId, number, shutterSeconds, aperture, ev100, focusMetres, focalLengthMm, lensId, lat, lon, takenAt, note, outingId,
)
