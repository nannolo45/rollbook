package app.rollbook.meter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rollbook.AppContainer
import app.rollbook.core.exposure.ExposureSolver
import app.rollbook.core.exposure.Priority
import app.rollbook.core.exposure.Setting
import app.rollbook.core.exposure.Solution
import app.rollbook.core.exposure.Stops
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Roll
import app.rollbook.core.model.RollStatus
import java.time.Instant
import app.rollbook.core.model.StopStep
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MeterMode { AVERAGE, SPOT }

/** The active roll and its gear, or sensible defaults when no roll is loaded. */
data class MeterSetup(
    val roll: Roll?,
    val stock: FilmStock?,
    val camera: Camera?,
    val lens: Lens?,
    val nextFrame: Int,
) {
    val iso: Int get() = roll?.shotIso ?: DEFAULT_ISO
    val apertures: List<Setting> get() = lens?.let {
        Stops.apertures(it.maxAperture, it.minAperture, camera?.stopStep ?: StopStep.THIRD)
    } ?: Stops.apertures(2.0, 16.0, StopStep.THIRD)
    val shutterSpeeds: List<Setting> get() = Stops.shutterSpeeds(camera?.shutterSpeeds)

    /** "47 · PORTRA 400 · M6 · 35" */
    val line: String? get() = roll?.let { r ->
        listOfNotNull(
            r.number.toString(),
            stock?.name?.uppercase(),
            camera?.displayShortName?.uppercase(),
            lens?.focalLengthMm?.toString(),
        ).joinToString(" \u00B7 ")
    }

    companion object { const val DEFAULT_ISO = 400 }
}

data class MeterControls(
    val mode: MeterMode = MeterMode.AVERAGE,
    val spotX: Float = 0.5f,
    val spotY: Float = 0.5f,
    val hold: Boolean = false,
    /** Null = aperture priority at the setting nearest f/8 on the current lens. */
    val priority: Priority? = null,
    val compensation: Double = 0.0,
)

data class MeterUi(
    val setup: MeterSetup,
    val controls: MeterControls,
    val calibration: Double,
    /** Scene EV100 with calibration and spot applied; null until the camera has reported. */
    val ev100: Double?,
    val priority: Priority,
    val solution: Solution?,
) {
    /** Fixed until the Find X3 Neo has been compared with a reference meter; then the measured spread. */
    val toleranceStops: Double get() = 1.0 / 3
}

@OptIn(ExperimentalCoroutinesApi::class)
class MeterViewModel(private val container: AppContainer) : ViewModel() {

    private val controls = MutableStateFlow(MeterControls())
    private val sample = MutableStateFlow<MeterSample?>(null)

    private val setup = container.settings.activeRollId.flatMapLatest { id ->
        if (id == null) flowOf(MeterSetup(null, null, null, null, 1))
        else combine(container.rolls.roll(id), container.rolls.frames(id), container.stocks.all) { roll, frames, stocks ->
            MeterSetup(
                roll = roll,
                stock = roll?.let { r -> stocks.firstOrNull { it.id == r.stockId } },
                camera = roll?.cameraId?.let { container.gear.camera(it) },
                lens = roll?.lensId?.let { container.gear.lens(it) },
                nextFrame = (frames.maxOfOrNull { it.number } ?: 0) + 1,
            )
        }
    }

    val ui: StateFlow<MeterUi?> = combine(setup, controls, sample, container.settings.calibrationEv) { s, c, smp, cal ->
        val ev = smp?.let { it.ev100 + cal + if (c.mode == MeterMode.SPOT) it.spotOffset else 0.0 }
        val priority = c.priority ?: Priority.Aperture(nearest(s.apertures, 8.0).value)
        val solution = ev?.let {
            ExposureSolver(s.apertures, s.shutterSpeeds, s.stock?.reciprocityP).solve(it, s.iso, priority, c.compensation)
        }
        MeterUi(s, c, cal, ev, priority, solution)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Spot position for the analyser thread. */
    fun spot(): Pair<Float, Float> = controls.value.let { it.spotX to it.spotY }

    /** Called from the camera thread. Smoothed over about 300 ms so the scales don't jitter; ignored on Hold. */
    fun onSample(s: MeterSample) {
        if (controls.value.hold) return
        sample.update { prev ->
            if (prev == null || abs(prev.ev100 - s.ev100) > 2.0) s
            else MeterSample(prev.ev100 + ALPHA * (s.ev100 - prev.ev100), prev.spotOffset + ALPHA * (s.spotOffset - prev.spotOffset))
        }
    }

    fun setMode(mode: MeterMode) = controls.update { it.copy(mode = mode) }
    fun placeSpot(x: Float, y: Float) = controls.update {
        it.copy(spotX = x.coerceIn(0.05f, 0.95f), spotY = y.coerceIn(0.05f, 0.95f), mode = MeterMode.SPOT)
    }
    fun toggleHold() = controls.update { it.copy(hold = !it.hold) }
    fun lockAperture(s: Setting) = controls.update { it.copy(priority = Priority.Aperture(s.value)) }
    fun lockShutter(s: Setting) = controls.update { it.copy(priority = Priority.Shutter(s.value)) }
    fun setCompensation(stops: Double) = controls.update { it.copy(compensation = stops.coerceIn(-3.0, 3.0)) }
    private val _logged = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    /** Frame numbers as they're logged, for the brief "Logged 14" confirmation. */
    val logged: SharedFlow<Int> = _logged

    /**
     * Keeps the current reading as the next frame: exposure, EV, focal length, place and time.
     * Does nothing without a loaded roll; extra frames past the roll's length are allowed (the counter decides).
     */
    fun logFrame() {
        val u = ui.value ?: return
        val roll = u.setup.roll?.takeIf { it.status == RollStatus.LOADED } ?: return
        val sol = u.solution
        viewModelScope.launch {
            val loc = container.locator.lastKnown()
            val n = container.rolls.logFrame(roll.id) { n ->
                Frame(
                    id = 0, rollId = roll.id, number = n,
                    shutterSeconds = sol?.shutter?.value ?: sol?.bulbSeconds,
                    aperture = sol?.aperture?.value,
                    ev100 = u.ev100?.let { it - u.calibration },
                    focalLengthMm = u.setup.lens?.focalLengthMm,
                    lat = loc?.latitude, lon = loc?.longitude,
                    takenAt = Instant.now(),
                )
            }
            _logged.emit(n)
        }
    }

    fun setCalibration(ev: Double) = viewModelScope.launch { container.settings.setCalibration(ev.coerceIn(-3.0, 3.0)) }

    private fun nearest(list: List<Setting>, n: Double) = list.minBy { abs(Stops.av(it.value) - Stops.av(n)) }

    companion object {
        private const val ALPHA = 0.12
        fun factory(container: AppContainer) = viewModelFactory { initializer { MeterViewModel(container) } }
    }
}

/** Exposure line for display: "1/250 · f/8", or "B 38″ · f/4" past the camera's longest speed. */
fun Solution.label(): String {
    val t = shutter?.label ?: "B ${Math.round(bulbSeconds ?: 0.0)}\u2033"
    return "$t \u00B7 f/${aperture.label}"
}
