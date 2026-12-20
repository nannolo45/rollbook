package app.rollbook.core.exposure

import app.rollbook.core.model.StopStep
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** A value a camera can actually be set to: its engraved value (seconds or f-number) and its label. */
data class Setting(val value: Double, val label: String)

/** Nominal (engraved) shutter speeds and apertures, and snapping to them. */
object Stops {

    /** Full-stop shutter times, 30 s to 1/8000, longest first. */
    val SHUTTER_FULL: List<Setting> = listOf(
        30.0, 15.0, 8.0, 4.0, 2.0, 1.0,
    ).map { Setting(it, secondsLabel(it)) } + listOf(
        2, 4, 8, 15, 30, 60, 125, 250, 500, 1000, 2000, 4000, 8000,
    ).map { Setting(1.0 / it, "1/$it") }

    /** Third-stop shutter times 30 s to 1/8000 as most cameras engrave them. */
    val SHUTTER_THIRDS: List<Setting> = listOf(
        30.0, 25.0, 20.0, 15.0, 13.0, 10.0, 8.0, 6.0, 5.0, 4.0, 3.2, 2.5, 2.0, 1.6, 1.3, 1.0, 0.8, 0.6, 0.5, 0.4, 0.3,
    ).map { Setting(it, secondsLabel(it)) } + listOf(
        4, 5, 6, 8, 10, 13, 15, 20, 25, 30, 40, 50, 60, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800,
        1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000,
    ).map { Setting(1.0 / it, "1/$it") }

    private val APERTURE_FULL = listOf(1.0, 1.4, 2.0, 2.8, 4.0, 5.6, 8.0, 11.0, 16.0, 22.0, 32.0, 45.0, 64.0)
    private val APERTURE_HALF = listOf(
        1.0, 1.2, 1.4, 1.7, 2.0, 2.4, 2.8, 3.3, 4.0, 4.8, 5.6, 6.7, 8.0, 9.5, 11.0, 13.0, 16.0, 19.0, 22.0, 27.0,
        32.0, 38.0, 45.0, 54.0, 64.0,
    )
    private val APERTURE_THIRDS = listOf(
        1.0, 1.1, 1.2, 1.4, 1.6, 1.8, 2.0, 2.2, 2.5, 2.8, 3.2, 3.5, 4.0, 4.5, 5.0, 5.6, 6.3, 7.1, 8.0, 9.0, 10.0,
        11.0, 13.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 29.0, 32.0, 36.0, 40.0, 45.0, 51.0, 57.0, 64.0,
    )

    /**
     * The apertures a lens can be set to, from [maxAperture] (widest) to [minAperture], in [step].
     * The lens's own max aperture is always included even when it's off the scale (f/1.7, f/3.5 on a full-stop ring).
     */
    fun apertures(maxAperture: Double, minAperture: Double, step: StopStep): List<Setting> {
        val nominal = when (step) {
            StopStep.FULL -> APERTURE_FULL
            StopStep.HALF -> APERTURE_HALF
            StopStep.THIRD -> APERTURE_THIRDS
        }
        val inRange = nominal.filter { it > maxAperture + 0.05 && it <= minAperture + 0.05 }
        return (listOf(maxAperture) + inRange).map { Setting(it, apertureLabel(it)) }
    }

    /** Shutter speeds for a camera: its own list if it has one, else the standard 1 s to 1/1000 full stops. */
    fun shutterSpeeds(custom: List<Double>?): List<Setting> =
        custom?.map { t -> SHUTTER_THIRDS.firstOrNull { abs(it.value - t) / t < 0.02 } ?: Setting(t, secondsLabel(t)) }
            ?: SHUTTER_FULL.filter { it.value <= 1.0 + 1e-9 && it.value >= 1.0 / 1000 - 1e-9 }

    /**
     * AV of an engraved aperture. Engraved values are rounded (f/5.6 is really 2^2.5 = 5.657, f/11 is 11.31), so values
     * on the third-stop grid snap to it and a full stop is exactly one EV. Off-grid values (f/1.7, f/3.5) stay exact.
     */
    fun av(fNumber: Double): Double = onThirdGrid(Ev.av(fNumber))

    /** TV of an engraved shutter time: 1/125 is really 2^−7 = 1/128, 1/60 is 1/64. */
    fun tv(seconds: Double): Double = onThirdGrid(Ev.tv(seconds))

    fun ev(fNumber: Double, seconds: Double): Double = av(fNumber) + tv(seconds)

    /** Snaps an APEX value to the nearest third- or half-stop if within 0.1 stop (engraving rounding), else exact. */
    private fun onThirdGrid(apex: Double): Double {
        val third = Math.round(apex * 3.0) / 3.0
        val half = Math.round(apex * 2.0) / 2.0
        val best = if (abs(apex - third) <= abs(apex - half)) third else half
        return if (abs(apex - best) <= 0.1) best else apex
    }

    /** Snaps to the setting whose EV is nearest [target]; ties go to the more exposure (smaller EV) side. */
    fun nearest(settings: List<Setting>, target: Double, ev: (Setting) -> Double): Setting =
        settings.minWith(compareBy<Setting> { abs(ev(it) - target) }.thenBy { ev(it) })

    fun apertureLabel(n: Double): String =
        if (abs(n - Math.round(n)) < 1e-6 && n >= 10) n.roundToInt().toString() else trimZero(n)

    fun secondsLabel(t: Double): String = when {
        t >= 0.3 - 1e-9 -> "${trimZero(t)}\u2033"
        else -> "1/${(1.0 / t).roundToInt()}"
    }

    private fun trimZero(v: Double): String {
        val s = "%.1f".format(java.util.Locale.ROOT, v)
        return if (s.endsWith(".0")) s.dropLast(2) else s
    }

    /** Formats stops in thirds the way the dial does: "0", "+⅓", "−⅔", "+1⅓". */
    fun formatThirds(stops: Double): String {
        val thirds = Math.round(stops * 3.0).toInt()
        if (thirds == 0) return "0"
        val sign = if (thirds > 0) "+" else "\u2212"
        val whole = floor(abs(thirds) / 3.0).toInt()
        val frac = when (abs(thirds) % 3) { 1 -> "\u2153"; 2 -> "\u2154"; else -> "" }
        return sign + (if (whole > 0) whole.toString() else "") + frac
    }
}
