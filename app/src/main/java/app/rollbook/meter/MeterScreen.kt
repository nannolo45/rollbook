package app.rollbook.meter

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rollbook.AppContainer
import app.rollbook.core.exposure.Priority
import app.rollbook.core.exposure.Stops
import app.rollbook.core.model.RollStatus
import app.rollbook.nav.VolumeKeys
import kotlinx.coroutines.delay
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette
import app.rollbook.ui.components.ActiveRollHeader
import app.rollbook.ui.components.Knurling
import app.rollbook.ui.components.ScaleStrip
import kotlin.math.abs
import kotlin.math.floor

@Composable
fun MeterScreen(container: AppContainer, onOpenRoll: () -> Unit, onLoadRoll: () -> Unit) {
    val vm: MeterViewModel = viewModel(factory = MeterViewModel.factory(container))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = it[Manifest.permission.CAMERA] == true || granted
    }
    val permissions = arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    LaunchedEffect(Unit) { if (!granted) ask.launch(permissions) }

    // Volume-down logs while this screen is showing.
    DisposableEffect(vm) {
        VolumeKeys.onLog = vm::logFrame
        onDispose { VolumeKeys.onLog = null }
    }
    var lastLogged by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(vm) {
        vm.logged.collect { n -> lastLogged = n; delay(2_000); if (lastLogged == n) lastLogged = null }
    }
    var calibrating by remember { mutableStateOf(false) }

    val state = ui ?: return Box(Modifier.fillMaxSize())
    Column(Modifier.fillMaxSize()) {
        ActiveRollHeader(state.setup.line, state.setup.roll?.let { state.setup.nextFrame }, onClick = onOpenRoll)

        // Viewfinder with the spot ring. Tap anywhere to place the spot (and switch to spot mode).
        Box(
            Modifier
                .padding(start = 16.dp, end = 16.dp, top = 14.dp)
                .fillMaxWidth()
                .height(228.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(p.panel),
        ) {
            if (granted) {
                MeterViewfinder(spot = vm::spot, onSample = vm::onSample, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    "The meter reads light through the camera. Tap to allow camera access.",
                    style = Engraving.note, color = p.scale,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp).clickable { ask.launch(permissions) },
                )
            }
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { o -> vm.placeSpot(o.x / size.width, o.y / size.height) }
                },
            ) {
                if (state.controls.mode == MeterMode.SPOT) {
                    val c = Offset(state.controls.spotX * size.width, state.controls.spotY * size.height)
                    drawCircle(p.engraving, radius = 18.dp.toPx(), center = c, style = Stroke(1.5.dp.toPx()))
                    drawCircle(p.index, radius = 2.dp.toPx(), center = c)
                }
            }
        }

        Knurling(Modifier.padding(top = 12.dp))

        // Mode and Hold.
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ModeWord("SPOT", state.controls.mode == MeterMode.SPOT) { vm.setMode(MeterMode.SPOT) }
            ModeWord("AVG", state.controls.mode == MeterMode.AVERAGE) { vm.setMode(MeterMode.AVERAGE) }
            Spacer(Modifier.weight(1f))
            ModeWord("HOLD", state.controls.hold, activeColor = p.index) { vm.toggleHold() }
        }

        // The reading. Long-press to set the phone's calibration offset.
        Reading(state, onCalibrate = { calibrating = true })

        val shutterLocked = state.priority is Priority.Shutter
        val sol = state.solution
        ScaleStrip(
            label = "SHUTTER",
            caption = if (shutterLocked) "\u00B7 LOCKED" else "\u00B7 AUTO",
            values = state.setup.shutterSpeeds,
            working = sol?.shutter,
            preset = if (shutterLocked) sol?.shutter else null,
            onPick = vm::lockShutter,
            modifier = Modifier.padding(top = 10.dp),
        )
        ScaleStrip(
            label = "APERTURE",
            caption = if (shutterLocked) "\u00B7 AUTO" else "\u00B7 LOCKED",
            values = state.setup.apertures,
            working = sol?.aperture,
            preset = if (!shutterLocked) sol?.aperture else null,
            onPick = vm::lockAperture,
            modifier = Modifier.padding(top = 14.dp),
        )

        Compensation(state.controls.compensation, vm::setCompensation)

        Spacer(Modifier.weight(1f))
        LogRow(state, lastLogged, onLog = vm::logFrame, onLoadRoll = onLoadRoll)
    }

    if (calibrating) {
        CalibrationDialog(state.calibration, onSet = vm::setCalibration, onDismiss = { calibrating = false })
    }
}

/** The Log button: the only red control in the app, carrying the number of the frame it will log. */
@Composable
private fun LogRow(state: MeterUi, lastLogged: Int?, onLog: () -> Unit, onLoadRoll: () -> Unit) {
    val p = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val roll = state.setup.roll?.takeIf { it.status == RollStatus.LOADED }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                roll == null -> "Load a roll to log frames"
                lastLogged != null -> "Logged $lastLogged"
                else -> "or press volume down to log"
            },
            style = Engraving.note, color = if (lastLogged != null) p.engraving else p.scale,
            modifier = Modifier.weight(1f).then(if (roll == null) Modifier.clickable(onClick = onLoadRoll) else Modifier),
        )
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(if (roll != null) p.index else p.panel)
                .clickable(enabled = roll != null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLog()
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("LOG", style = Engraving.label.copy(fontSize = 11.sp), color = p.engraving)
                if (roll != null) Text(state.setup.nextFrame.toString(), style = Engraving.big.copy(fontSize = 24.sp), color = p.engraving)
            }
        }
    }
}

@Composable
private fun ModeWord(word: String, active: Boolean, activeColor: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        word,
        style = Engraving.label,
        color = if (active) (activeColor ?: p.engraving) else p.scale,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Reading(state: MeterUi, onCalibrate: () -> Unit) {
    val p = LocalPalette.current
    val sol = state.solution
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = onCalibrate)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            state.ev100?.let { "EV ${evLabel(it)}" } ?: "EV \u2014",
            style = Engraving.big.copy(fontSize = 28.sp), color = p.engraving,
        )
        Text(
            "\u00B1${Stops.formatThirds(state.toleranceStops).drop(1)}",
            style = Engraving.scale, color = p.scale, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
        )
        Spacer(Modifier.weight(1f))
        Text("ISO ${state.setup.iso}", style = Engraving.label, color = p.scale, modifier = Modifier.padding(bottom = 6.dp))
    }
    // One quiet line for anything the photographer should know about the snapped exposure.
    val note = when {
        sol == null -> null
        sol.outOfRange -> "Out of range: ${Stops.formatThirds(sol.offsetStops)} from the reading"
        sol.reciprocityUnknown -> "Past 1 s: no reciprocity data for this film"
        sol.reciprocityApplied -> "Reciprocity applied"
        abs(sol.offsetStops) >= 1.0 / 6 -> "${Stops.formatThirds(sol.offsetStops)} from the reading"
        else -> null
    }
    Text(
        note ?: if (state.calibration != 0.0) "Calibrated ${Stops.formatThirds(state.calibration)}" else " ",
        style = Engraving.label, color = if (sol?.outOfRange == true) p.index else p.scale,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
    )
}

@Composable
private fun Compensation(stops: Double, onSet: (Double) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("COMP", style = Engraving.label, color = p.scale)
        Spacer(Modifier.width(16.dp))
        Text("\u2212", style = Engraving.value, color = p.engraving, modifier = Modifier.clickable { onSet(stops - 1.0 / 3) }.padding(8.dp))
        Text(Stops.formatThirds(stops), style = Engraving.value, color = if (stops == 0.0) p.scale else p.engraving, modifier = Modifier.width(40.dp))
        Text("+", style = Engraving.value, color = p.engraving, modifier = Modifier.clickable { onSet(stops + 1.0 / 3) }.padding(8.dp))
    }
}

@Composable
private fun CalibrationDialog(current: Double, onSet: (Double) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        title = { Text("CALIBRATION", style = Engraving.label, color = p.scale) },
        text = {
            Column {
                Text(
                    "Meter a grey card or an even wall with a reference meter (or a camera's own meter) and with this phone. " +
                        "Set the difference here. Plus means the phone reads too dark.",
                    style = Engraving.scale, color = p.engraving,
                )
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("\u2212", style = Engraving.big, color = p.engraving, modifier = Modifier.clickable { onSet(current - 1.0 / 3) }.padding(12.dp))
                    Text(Stops.formatThirds(current) + " EV", style = Engraving.big, color = p.engraving)
                    Text("+", style = Engraving.big, color = p.engraving, modifier = Modifier.clickable { onSet(current + 1.0 / 3) }.padding(12.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("DONE", style = Engraving.label, color = p.engraving) } },
    )
}

/** "12⅓", "−1⅔", "0" */
fun evLabel(ev: Double): String {
    val thirds = Math.round(ev * 3.0).toInt()
    val sign = if (thirds < 0) "\u2212" else ""
    val whole = floor(abs(thirds) / 3.0).toInt()
    val frac = when (abs(thirds) % 3) { 1 -> "\u2153"; 2 -> "\u2154"; else -> "" }
    return sign + (if (whole == 0 && frac.isNotEmpty()) "" else whole.toString()) + frac
}
