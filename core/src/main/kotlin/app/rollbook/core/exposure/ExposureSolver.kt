package app.rollbook.core.exposure

import kotlin.math.pow

/** What the user has locked on the meter; the other value is computed. */
sealed interface Priority {
    data class Aperture(val fNumber: Double) : Priority
    data class Shutter(val seconds: Double) : Priority
}

/**
 * Schwarzschild reciprocity: past 1 s film needs more time than the meter says, t_set = t_metered^p.
 * Only applied when the stock has a published or user-entered exponent; we don't guess one.
 */
object Reciprocity {
    fun corrected(meteredSeconds: Double, p: Double): Double =
        if (meteredSeconds <= 1.0) meteredSeconds else meteredSeconds.pow(p)

    /** Inverse: the exposure a set time actually delivers. */
    fun effective(setSeconds: Double, p: Double): Double =
        if (setSeconds <= 1.0) setSeconds else setSeconds.pow(1.0 / p)
}

data class Solution(
    val aperture: Setting,
    /** Null when the time is longer than the camera's longest speed: use B for [bulbSeconds]. */
    val shutter: Setting?,
    val bulbSeconds: Double? = null,
    /** How far the snapped setting is from the meter, in stops: + means more exposure than metered. */
    val offsetStops: Double,
    /** The meter wants a value the camera or lens can't reach; [offsetStops] shows by how much. */
    val outOfRange: Boolean = false,
    val reciprocityApplied: Boolean = false,
    /** Exposure is past 1 s and the stock has no reciprocity data. */
    val reciprocityUnknown: Boolean = false,
)

/**
 * Turns a reading into settings the camera can actually make.
 *
 * @param apertures the lens's settable apertures, widest first ([Stops.apertures]).
 * @param shutterSpeeds the camera's settable speeds, longest first ([Stops.shutterSpeeds]).
 */
class ExposureSolver(
    private val apertures: List<Setting>,
    private val shutterSpeeds: List<Setting>,
    private val reciprocityP: Double? = null,
) {
    init {
        require(apertures.isNotEmpty() && shutterSpeeds.isNotEmpty())
    }

    /**
     * @param ev100 scene EV at ISO 100, calibration already applied.
     * @param iso the speed the roll is shot at.
     * @param compensation exposure compensation in stops; +1 gives one stop more exposure.
     */
    fun solve(ev100: Double, iso: Int, priority: Priority, compensation: Double = 0.0): Solution {
        val targetEv = Ev.atIso(ev100, iso) - compensation
        return when (priority) {
            is Priority.Aperture -> solveShutter(targetEv, priority.fNumber)
            is Priority.Shutter -> solveAperture(targetEv, priority.seconds)
        }
    }

    private fun solveShutter(targetEv: Double, fNumber: Double): Solution {
        val aperture = Stops.nearest(apertures, Stops.av(fNumber)) { Stops.av(it.value) }
        val metered = Ev.secondsFromTv(targetEv - Stops.av(aperture.value))
        val p = reciprocityP
        val wanted = if (p != null) Reciprocity.corrected(metered, p) else metered
        val longest = shutterSpeeds.first()
        val fastest = shutterSpeeds.last()
        if (wanted > longest.value * 1.12) {
            return Solution(
                aperture = aperture, shutter = null, bulbSeconds = wanted, offsetStops = 0.0,
                reciprocityApplied = p != null && metered > 1.0,
                reciprocityUnknown = p == null && metered > 1.0,
            )
        }
        val shutter = Stops.nearest(shutterSpeeds, Ev.tv(wanted)) { Stops.tv(it.value) }
        return Solution(
            aperture = aperture,
            shutter = shutter,
            offsetStops = Ev.tv(wanted) - Stops.tv(shutter.value),
            outOfRange = wanted < fastest.value / 1.12,
            reciprocityApplied = p != null && metered > 1.0,
            reciprocityUnknown = p == null && metered > 1.0,
        )
    }

    private fun solveAperture(targetEv: Double, seconds: Double): Solution {
        val shutter = Stops.nearest(shutterSpeeds, Stops.tv(seconds)) { Stops.tv(it.value) }
        val p = reciprocityP
        val long = shutter.value > 1.0
        val effectiveTv = if (p != null && long) Ev.tv(Reciprocity.effective(shutter.value, p)) else Stops.tv(shutter.value)
        val wantedAv = targetEv - effectiveTv
        val aperture = Stops.nearest(apertures, wantedAv) { Stops.av(it.value) }
        val offset = Stops.av(aperture.value) - wantedAv
        val widest = Stops.av(apertures.first().value)
        val narrowest = Stops.av(apertures.last().value)
        return Solution(
            aperture = aperture,
            shutter = shutter,
            offsetStops = -offset,
            outOfRange = wantedAv < widest - 1.0 / 6 || wantedAv > narrowest + 1.0 / 6,
            reciprocityApplied = p != null && long,
            reciprocityUnknown = p == null && long,
        )
    }
}
