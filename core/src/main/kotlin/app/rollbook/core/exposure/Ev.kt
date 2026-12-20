package app.rollbook.core.exposure

import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

/**
 * Exposure value maths. Conventions used throughout:
 * - AV = 2·log2(N), TV = −log2(t), EV = AV + TV (APEX, so higher EV = brighter scene).
 * - Scene EV is reported at ISO 100 ("EV100"); for a film speed S it shifts by log2(S / 100).
 */
object Ev {

    fun av(fNumber: Double): Double = 2.0 * log2(fNumber)
    fun tv(seconds: Double): Double = -log2(seconds)
    fun fNumberFromAv(av: Double): Double = 2.0.pow(av / 2.0)
    fun secondsFromTv(tv: Double): Double = 2.0.pow(-tv)

    /** EV of a camera setting: what the scene EV must be for this setting to give a normal exposure. */
    fun ofSetting(fNumber: Double, seconds: Double): Double = av(fNumber) + tv(seconds)

    /**
     * Scene EV100 from what the phone's auto-exposure chose.
     * The phone exposes the frame to its own idea of mid-grey; [calibration] (in EV) corrects for the difference
     * between that and a reference meter, and is measured once per phone.
     */
    fun ev100FromCapture(phoneFNumber: Double, exposureSeconds: Double, sensorIso: Double, calibration: Double = 0.0): Double =
        ofSetting(phoneFNumber, exposureSeconds) - log2(sensorIso / 100.0) + calibration

    /** Scene EV for a film shot at [iso]. A faster film needs less light, so the same scene meters at a higher EV. */
    fun atIso(ev100: Double, iso: Int): Double = ev100 + log2(iso / 100.0)

    /** Push/pull in stops for a stock shot at [shotIso], rounded to the nearest third. */
    fun pushPullStops(boxIso: Int, shotIso: Int): Double = roundToThirds(log2(shotIso.toDouble() / boxIso))

    /**
     * EV correction for a spot (or centre-weighted) region, from mean 8-bit luma of the region and of the whole frame.
     *
     * The phone exposes the whole frame to mid-grey, so a spot that's brighter than the frame average needs a higher EV.
     * Luma is gamma-encoded, so it is linearised with the sRGB curve first. This is an approximation: phones apply
     * their own tone curves, so the result drifts for very bright or very dark spots. Clamped to ±6 EV.
     */
    fun spotCorrection(regionLuma: Double, frameLuma: Double): Double {
        val r = srgbToLinear(regionLuma.coerceIn(1.0, 255.0) / 255.0)
        val f = srgbToLinear(frameLuma.coerceIn(1.0, 255.0) / 255.0)
        return (ln(r / f) / ln(2.0)).coerceIn(-6.0, 6.0)
    }

    private fun srgbToLinear(v: Double): Double =
        if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    fun roundToThirds(stops: Double): Double = Math.round(stops * 3.0) / 3.0
}
