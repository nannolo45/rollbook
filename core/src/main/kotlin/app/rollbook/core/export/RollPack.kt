package app.rollbook.core.export

import app.rollbook.core.exposure.Stops
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Roll
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Everything the three export files need, in one place, so they can't disagree.
 * [lenses] holds the roll's lens plus any lens a frame overrides it with.
 */
data class RollPack(
    val roll: Roll,
    val stock: FilmStock,
    val camera: Camera?,
    val lenses: Map<Long, Lens>,
    val frames: List<Frame>,
    /** Time zone the photos were taken in; EXIF dates are local time. */
    val zone: ZoneId,
) {
    val lens: Lens? get() = roll.lensId?.let { lenses[it] }
    fun lensFor(frame: Frame): Lens? = (frame.lensId ?: roll.lensId)?.let { lenses[it] }
    fun frame(number: Int): Frame? = frames.firstOrNull { it.number == number }

    /** "047" */
    val paddedNumber: String get() = "%03d".format(roll.number)

    /** Folder to scan into, e.g. 047_Portra400_M6_2026-12. */
    val folderName: String
        get() = buildList {
            add(paddedNumber)
            add(compact(stock.name))
            camera?.let { add(compact(it.displayShortName)) }
            add(DateTimeFormatter.ofPattern("yyyy-MM").format(roll.loadedAt.atZone(zone)))
        }.joinToString("_")

    /** Keywords darktable shows as nested tags, e.g. film|Kodak Portra 400. */
    fun keywords(): List<String> = buildList {
        add("film|${stock.fullName}")
        camera?.let { add("camera|${it.name}") }
        add("roll|$paddedNumber")
    }

    private fun compact(s: String): String = s.filter { it.isLetterOrDigit() }
}

internal object Format {
    fun shutter(seconds: Double): String =
        if (seconds >= 0.3 - 1e-9) num(seconds) else "1/${Math.round(1.0 / seconds)}"

    fun aperture(n: Double): String = Stops.apertureLabel(n)

    fun num(v: Double, maxDecimals: Int = 1): String {
        val s = "%.${maxDecimals}f".format(Locale.ROOT, v).trimEnd('0').trimEnd('.')
        return if (s == "-0") "0" else s
    }

    fun coord(v: Double): String = "%.6f".format(Locale.ROOT, v)
    fun coordAbs(v: Double): String = "%.6f".format(Locale.ROOT, abs(v))

    /** Notes are single-line in every export. */
    fun oneLine(s: String): String = s.replace(Regex("\\s*[\\r\\n]+\\s*"), " ").trim()
}
