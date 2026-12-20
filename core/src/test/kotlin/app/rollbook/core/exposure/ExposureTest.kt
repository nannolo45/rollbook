package app.rollbook.core.exposure

import app.rollbook.core.model.StopStep
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EvTest {
    private fun close(expected: Double, actual: Double, tol: Double = 0.01) =
        assertTrue(abs(expected - actual) < tol, "expected $expected, got $actual")

    @Test fun sunny16() {
        // f/16 at 1/125 is EV 15 in APEX (2·log2(16) = 8, log2(128) = 7).
        assertEquals(15.0, Stops.ev(16.0, 1.0 / 125))
    }

    @Test fun captureToEv100() {
        // Phone at f/1.8, 1/100 s, ISO 100: EV100 = log2(1.8² · 100) = 8.34.
        close(8.34, Ev.ev100FromCapture(1.8, 0.01, 100.0))
        // Same exposure at sensor ISO 400 means the scene is two stops darker.
        close(6.34, Ev.ev100FromCapture(1.8, 0.01, 400.0))
        // Calibration adds straight on.
        close(8.67, Ev.ev100FromCapture(1.8, 0.01, 100.0, calibration = 1.0 / 3))
    }

    @Test fun isoShift() {
        assertEquals(14.0, Ev.atIso(12.0, 400))
        assertEquals(12.0, Ev.atIso(12.0, 100))
    }

    @Test fun pushPull() {
        assertEquals(1.0, Ev.pushPullStops(400, 800))
        assertEquals(-1.0, Ev.pushPullStops(400, 200))
        assertEquals(0.0, Ev.pushPullStops(400, 400))
        close(1.0 / 3, Ev.pushPullStops(100, 125))
    }

    @Test fun spotCorrection() {
        assertEquals(0.0, Ev.spotCorrection(118.0, 118.0))
        // sRGB 118 is about 18% linear grey, so pure white is log2(1 / 0.181) ≈ +2.46 EV above it.
        close(2.46, Ev.spotCorrection(255.0, 118.0), 0.02)
        assertTrue(Ev.spotCorrection(30.0, 118.0) < -2.0)
        // Clamped, never infinite.
        assertTrue(Ev.spotCorrection(0.0, 255.0) >= -6.0)
    }
}

class StopsTest {
    @Test fun engravedValuesSnapToTheGrid() {
        assertEquals(5.0, Stops.av(5.6))
        assertEquals(7.0, Stops.av(11.0))
        assertEquals(7.0, Stops.tv(1.0 / 125))
        assertEquals(4.0, Stops.tv(1.0 / 15))
        assertEquals(6.0 + 1.0 / 3, Stops.tv(1.0 / 80))
        // Half-stop f/1.7 stays a half stop, not a third.
        assertEquals(1.5, Stops.av(1.7))
    }

    @Test fun lensApertures() {
        val summicron = Stops.apertures(2.0, 16.0, StopStep.HALF).map { it.label }
        assertEquals(listOf("2", "2.4", "2.8", "3.3", "4", "4.8", "5.6", "6.7", "8", "9.5", "11", "13", "16"), summicron)
        val odd = Stops.apertures(1.7, 16.0, StopStep.FULL).map { it.label }
        assertEquals(listOf("1.7", "2", "2.8", "4", "5.6", "8", "11", "16"), odd)
    }

    @Test fun defaultShutterSpeeds() {
        val labels = Stops.shutterSpeeds(null).map { it.label }
        assertEquals("1\u2033", labels.first())
        assertEquals("1/1000", labels.last())
        assertEquals(11, labels.size)
    }

    @Test fun thirds() {
        assertEquals("0", Stops.formatThirds(0.04))
        assertEquals("+\u2153", Stops.formatThirds(0.33))
        assertEquals("\u2212\u2154", Stops.formatThirds(-0.66))
        assertEquals("+1\u2153", Stops.formatThirds(1.34))
        assertEquals("\u22122", Stops.formatThirds(-2.0))
    }
}

class ExposureSolverTest {
    private val m6Speeds = Stops.shutterSpeeds(listOf(1.0, 0.5, 0.25, 1.0 / 8, 1.0 / 15, 1.0 / 30, 1.0 / 60, 1.0 / 125, 1.0 / 250, 1.0 / 500, 1.0 / 1000))
    private val summicron = Stops.apertures(2.0, 16.0, StopStep.HALF)
    private val solver = ExposureSolver(summicron, m6Speeds)

    @Test fun sunny16AtIso400() {
        // EV100 15 is bright sun. At ISO 400, f/16 wants 1/500.
        val s = solver.solve(15.0, 400, Priority.Aperture(16.0))
        assertEquals("16", s.aperture.label)
        assertEquals("1/500", s.shutter?.label)
        assertEquals(0.0, s.offsetStops, 1e-9)
        assertFalse(s.outOfRange)
    }

    @Test fun snapsToTheNearestSpeedAndReportsTheOffset() {
        // Needs 1/400 at f/8; the M6 has 1/250 and 1/500. 1/500 is a third away, 1/250 two thirds.
        val ev100 = Stops.ev(8.0, 1.0 / 400) - 2.0 // ISO 400
        val s = solver.solve(ev100, 400, Priority.Aperture(8.0))
        assertEquals("1/500", s.shutter?.label)
        assertEquals(-1.0 / 3, s.offsetStops, 1e-6) // a third less exposure than metered
        assertEquals("\u2212\u2153", Stops.formatThirds(s.offsetStops))
    }

    @Test fun shutterPriority() {
        // EV100 12, ISO 400 → EV 14. At 1/250 (TV 8) that's AV 6 → f/8.
        val s = solver.solve(12.0, 400, Priority.Shutter(1.0 / 250))
        assertEquals("8", s.aperture.label)
        assertEquals("1/250", s.shutter?.label)
        assertEquals(0.0, s.offsetStops, 1e-9)
    }

    @Test fun compensationGivesMoreExposure() {
        val s = solver.solve(15.0, 400, Priority.Aperture(16.0), compensation = 1.0)
        assertEquals("1/250", s.shutter?.label)
    }

    @Test fun tooBrightIsFlagged() {
        // EV 19 at ISO 400 is EV 21: f/2 would need 1/128000.
        val s = solver.solve(19.0, 400, Priority.Aperture(2.0))
        assertEquals("1/1000", s.shutter?.label)
        assertTrue(s.outOfRange)
        assertTrue(s.offsetStops > 6.0)
    }

    @Test fun tooDarkForTheLensIsFlagged() {
        val s = solver.solve(2.0, 400, Priority.Shutter(1.0 / 125))
        assertEquals("2", s.aperture.label)
        assertTrue(s.outOfRange)
    }

    @Test fun longExposureGoesToBulbWithReciprocity() {
        // EV100 0 (dim interior), ISO 100, f/4 → 16 s metered. HP5-like p = 1.31 → 16^1.31 ≈ 37.8 s.
        val hp5 = ExposureSolver(summicron, m6Speeds, reciprocityP = 1.31)
        val s = hp5.solve(0.0, 100, Priority.Aperture(4.0))
        assertNull(s.shutter)
        assertTrue(s.reciprocityApplied)
        assertEquals(37.8, s.bulbSeconds!!, 0.5)
    }

    @Test fun longExposureWithoutDataIsMarkedUnknown() {
        val s = solver.solve(0.0, 100, Priority.Aperture(4.0))
        assertTrue(s.reciprocityUnknown)
        assertEquals(16.0, s.bulbSeconds!!, 0.1)
    }
}
