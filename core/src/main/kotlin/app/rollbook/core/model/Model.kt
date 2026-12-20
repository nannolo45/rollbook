package app.rollbook.core.model

import java.time.Instant

/** Film or sensor format a camera shoots. */
enum class FilmFormat { MM35, F120_645, F120_66, F120_67, DIGITAL }

/** The smallest step a camera's aperture ring (or shutter dial) clicks in. */
enum class StopStep(val perStop: Int) { FULL(1), HALF(2), THIRD(3) }

enum class FilmType { COLOR_NEG, SLIDE, BW }

/** Where a roll is in its life. The status moves on by itself once its scans are matched. */
enum class RollStatus { LOADED, FINISHED, AT_LAB, SCANNED }

/**
 * Roll colours, picked from a stock's family by default and editable.
 * Hex values live in the app's theme, not here.
 */
enum class RollColour { OCHRE, RED, ORANGE, GREEN, BLUE, VIOLET, GREY, WHITE }

data class Camera(
    val id: Long,
    val name: String,
    /** Short name for folder names and the slate, e.g. "M6" for "Leica M6". Falls back to the last word of [name]. */
    val shortName: String? = null,
    val format: FilmFormat,
    /** Shutter times in seconds the body can set, longest first. Null means the standard 1 s to 1/1000 full stops. */
    val shutterSpeeds: List<Double>? = null,
    val stopStep: StopStep = StopStep.THIRD,
) {
    val displayShortName: String get() = shortName ?: name.trim().substringAfterLast(' ')
}

data class Lens(
    val id: Long,
    val name: String,
    val focalLengthMm: Int,
    val maxAperture: Double,
    val minAperture: Double,
    val mount: String? = null,
)

data class FilmStock(
    val id: String,
    val maker: String,
    val name: String,
    val iso: Int,
    val type: FilmType,
    /** Schwarzschild exponent p for t_corrected = t^p past 1 s. Null when no published data. */
    val reciprocityP: Double? = null,
    val colour: RollColour = RollColour.OCHRE,
    val builtIn: Boolean = true,
) {
    val fullName: String get() = "$maker $name"
}

data class Roll(
    val id: Long,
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

/** A logged frame. Unlogged frames are gaps, not rows. Everything but roll, number and time is optional. */
data class Frame(
    val id: Long,
    val rollId: Long,
    val number: Int,
    val shutterSeconds: Double? = null,
    val aperture: Double? = null,
    val ev100: Double? = null,
    val focusMetres: Double? = null,
    val focalLengthMm: Int? = null,
    val lensId: Long? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val takenAt: Instant,
    val note: String? = null,
    val outingId: Long? = null,
)

/** A frame marked as shot but with nothing recorded: what "Camera says 17?" fills gaps with. */
fun Frame.isBlank(): Boolean =
    shutterSeconds == null && aperture == null && ev100 == null && focusMetres == null && lat == null && note.isNullOrBlank()
