package app.rollbook.roll

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rollbook.AppContainer
import app.rollbook.core.exposure.Stops
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Roll
import app.rollbook.core.model.RollStatus
import app.rollbook.core.model.isBlank
import app.rollbook.data.repo.RollRepository.CountFix
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette
import app.rollbook.theme.toColor
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RollUi(
    val roll: Roll,
    val stock: FilmStock?,
    val camera: Camera?,
    val lens: Lens?,
    val frames: List<Frame>,
) {
    val nextFrame: Int get() = (frames.maxOfOrNull { it.number } ?: 0) + 1
}

@OptIn(ExperimentalCoroutinesApi::class)
class RollViewModel(private val container: AppContainer) : ViewModel() {
    val ui: StateFlow<RollUi?> = container.settings.activeRollId.flatMapLatest { id ->
        if (id == null) flowOf(null)
        else combine(container.rolls.roll(id), container.rolls.frames(id), container.stocks.all) { roll, frames, stocks ->
            roll?.let {
                RollUi(
                    roll = it,
                    stock = stocks.firstOrNull { s -> s.id == it.stockId },
                    camera = it.cameraId?.let { c -> container.gear.camera(c) },
                    lens = it.lensId?.let { l -> container.gear.lens(l) },
                    frames = frames,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Message from the last count fix, shown once. */
    val fixMessage = MutableStateFlow<String?>(null)

    fun saveNote(frame: Frame, note: String) = viewModelScope.launch {
        container.rolls.updateFrame(frame.copy(note = note.trim().ifEmpty { null }))
    }

    fun fixCount(cameraNext: Int) = viewModelScope.launch {
        val id = ui.value?.roll?.id ?: return@launch
        fixMessage.value = when (val r = container.rolls.fixCount(id, cameraNext)) {
            CountFix.NothingToDo -> "The log already matches."
            is CountFix.AddedBlanks -> "Added ${r.count} frame${if (r.count == 1) "" else "s"} as shot, no notes."
            is CountFix.RemovedBlanks -> "Removed ${r.count} empty frame${if (r.count == 1) "" else "s"}."
            is CountFix.LogAhead -> "The log is ${r.by} ahead of the camera. A frame may be logged twice: open it and delete it."
        }
    }

    fun deleteFrame(frame: Frame) = viewModelScope.launch { container.rolls.deleteFrame(frame) }

    fun finish(toLab: Boolean, lab: String) = viewModelScope.launch {
        val id = ui.value?.roll?.id ?: return@launch
        container.rolls.finish(id, toLab, lab)
    }

    companion object {
        fun factory(c: AppContainer) = viewModelFactory { initializer { RollViewModel(c) } }
    }
}

@Composable
fun RollScreen(container: AppContainer, onShowSlate: (Long) -> Unit, onRollPack: (Long) -> Unit, onLibrary: () -> Unit) {
    val vm: RollViewModel = viewModel(factory = RollViewModel.factory(container))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val message by vm.fixMessage.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    var editing by remember { mutableStateOf<Frame?>(null) }
    var fixing by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }

    val state = ui
    if (state == null) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("ROLL", style = Engraving.label, color = p.scale)
            Text(
                "No roll is active. Pick one in the Library or load a new one.",
                style = Engraving.note, color = p.engraving, modifier = Modifier.padding(top = 12.dp).clickable(onClick = onLibrary),
            )
        }
        return
    }

    val loaded = state.roll.status == RollStatus.LOADED
    LazyColumn(Modifier.fillMaxSize()) {
        item { Header(state) }
        item { EdgePrint(state) }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend("logged", filled = true)
                Legend("shot, no notes", filled = false)
            }
        }
        if (loaded) item {
            Text(
                "Camera counter says something else? Fix the count",
                style = Engraving.note.copy(fontSize = 15.sp), color = p.scale,
                modifier = Modifier.clickable { fixing = true }.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        message?.let { m -> item { Text(m, style = Engraving.label, color = p.edgePrint, modifier = Modifier.padding(horizontal = 16.dp)) } }

        // Frames by day, newest first, with runs of empty frames folded into one line.
        val zone = ZoneId.systemDefault()
        state.frames.sortedByDescending { it.number }.groupBy { it.takenAt.atZone(zone).toLocalDate() }.forEach { (day, frames) ->
            item(key = "day-$day") { DayTitle(day) }
            foldBlanks(frames).forEach { entry ->
                when (entry) {
                    is Entry.One -> item(key = entry.frame.id) { FrameRow(entry.frame) { editing = entry.frame } }
                    is Entry.Blanks -> item(key = "blank-${entry.from}") { BlankRow(entry) }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (loaded) Action("FINISH ROLL", Modifier.weight(1f)) { finishing = true }
                Action("SHOW SLATE", Modifier.weight(1f)) { onShowSlate(state.roll.id) }
                Action("ROLL PACK", Modifier.weight(1f)) { onRollPack(state.roll.id) }
            }
        }
    }

    editing?.let { f ->
        FrameDialog(
            f,
            onSave = { vm.saveNote(f, it); editing = null },
            onDelete = { vm.deleteFrame(f); editing = null },
            onDismiss = { editing = null },
        )
    }
    if (fixing) CountDialog(state.nextFrame, onSet = { vm.fixCount(it); fixing = false }, onDismiss = { fixing = false })
    if (finishing) FinishDialog(state.roll.number, onFinish = { lab, name -> vm.finish(lab, name); finishing = false }, onDismiss = { finishing = false })
}

@Composable
private fun Header(s: RollUi) {
    val p = LocalPalette.current
    val pushed = s.stock?.let { s.roll.shotIso != it.iso } == true
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.roll.number.toString(), style = Engraving.big.copy(fontSize = 56.sp), color = p.edgePrint)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(10.dp).background(s.roll.colour.toColor(), CircleShape))
            Spacer(Modifier.width(12.dp))
            Text(s.stock?.name ?: s.roll.stockId, style = Engraving.big.copy(fontSize = 24.sp), color = p.engraving)
        }
        val gear = listOfNotNull(s.camera?.name, s.lens?.name, if (pushed) "shot at ${s.roll.shotIso}" else "box speed")
        Text(gear.joinToString(" \u00B7 "), style = Engraving.scale, color = p.scale)
        val since = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(s.roll.loadedAt.atZone(ZoneId.systemDefault())).uppercase()
        val where = when (s.roll.status) {
            RollStatus.LOADED -> "IN CAMERA SINCE $since"
            RollStatus.FINISHED -> "FINISHED, DEVELOPING AT HOME"
            RollStatus.AT_LAB -> "AT THE LAB" + (s.roll.lab?.let { " \u00B7 ${it.uppercase()}" } ?: "")
            RollStatus.SCANNED -> "SCANNED"
        }
        Text("$where \u00B7 ${s.frames.size} OF ${s.roll.framesTotal}", style = Engraving.label, color = p.scale, modifier = Modifier.padding(top = 6.dp))
    }
}

/** The film strip: one cell per frame with its edge-print number. Logged frames filled, blank ones outlined. */
@Composable
private fun EdgePrint(s: RollUi) {
    val p = LocalPalette.current
    val byNumber = s.frames.associateBy { it.number }
    val total = maxOf(s.roll.framesTotal, s.nextFrame - 1)
    Row(Modifier.horizontalScroll(rememberScrollState()).background(p.well).padding(horizontal = 12.dp, vertical = 8.dp)) {
        (1..total).forEach { n ->
            val f = byNumber[n]
            val next = n == s.nextFrame && s.roll.status == RollStatus.LOADED
            Column(Modifier.width(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(n.toString(), style = Engraving.edgePrint.copy(fontSize = 10.sp, letterSpacing = 0.sp), color = if (f != null || next) p.edgePrint else p.rule)
                Canvas(Modifier.padding(top = 3.dp).size(18.dp, 14.dp)) {
                    when {
                        f != null && !f.isBlank() -> drawRoundRect(p.edgePrint, cornerRadius = CornerRadius(2.dp.toPx()))
                        f != null -> drawRoundRect(p.edgePrint, cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(1.dp.toPx()))
                        next -> drawRoundRect(p.engraving, cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                        else -> drawRoundRect(p.panel, Offset.Zero, Size(size.width, size.height), CornerRadius(2.dp.toPx()))
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(text: String, filled: Boolean) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp, 8.dp)) {
            if (filled) drawRoundRect(p.edgePrint, cornerRadius = CornerRadius(1.dp.toPx()))
            else drawRoundRect(p.edgePrint, cornerRadius = CornerRadius(1.dp.toPx()), style = Stroke(1.dp.toPx()))
        }
        Text(text, style = Engraving.label.copy(letterSpacing = 0.04.sp), color = p.scale, modifier = Modifier.padding(start = 6.dp))
    }
}

private sealed interface Entry {
    data class One(val frame: Frame) : Entry
    data class Blanks(val from: Int, val to: Int) : Entry
}

/** Folds runs of blank frames (newest first) into "6–8 · 3 frames, no notes". */
private fun foldBlanks(frames: List<Frame>): List<Entry> {
    val out = mutableListOf<Entry>()
    var run = mutableListOf<Frame>()
    fun flush() {
        if (run.isNotEmpty()) out += Entry.Blanks(run.minOf { it.number }, run.maxOf { it.number })
        run = mutableListOf()
    }
    frames.forEach { f -> if (f.isBlank()) run += f else { flush(); out += Entry.One(f) } }
    flush()
    return out
}

@Composable
private fun DayTitle(day: LocalDate) {
    val p = LocalPalette.current
    val label = if (day == LocalDate.now()) "TODAY" else DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).format(day).uppercase()
    Text(label, style = Engraving.label, color = p.scale, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 4.dp))
}

@Composable
private fun FrameRow(f: Frame, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("\u25B8${f.number}", style = Engraving.edgePrint.copy(fontSize = 15.sp), color = p.edgePrint, modifier = Modifier.width(48.dp))
        Column(Modifier.weight(1f)) {
            f.note?.let { Text(it, style = Engraving.note, color = p.engraving) }
            val exposure = listOfNotNull(
                f.shutterSeconds?.let { if (it > 1.0) "${Math.round(it)}\u2033" else Stops.secondsLabel(it) },
                f.aperture?.let { "f/${Stops.apertureLabel(it)}" },
            ).joinToString(" \u00B7 ")
            if (exposure.isNotEmpty()) Text(exposure, style = Engraving.scale, color = p.scale)
            if (f.note == null && exposure.isEmpty()) Text("no notes", style = Engraving.scale, color = p.scale)
        }
    }
}

@Composable
private fun BlankRow(b: Entry.Blanks) {
    val p = LocalPalette.current
    val n = b.to - b.from + 1
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(if (n == 1) "${b.from}" else "${b.from}\u2013${b.to}", style = Engraving.edgePrint.copy(fontSize = 15.sp), color = p.scale, modifier = Modifier.width(48.dp))
        Text(if (n == 1) "1 frame, no notes" else "$n frames, no notes", style = Engraving.scale, color = p.scale)
    }
}

@Composable
private fun Action(text: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier
            .border(BorderStroke(1.dp, p.rule), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Engraving.label, color = p.engraving) }
}

@Composable
private fun FrameDialog(f: Frame, onSave: (String) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var note by remember { mutableStateOf(f.note.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        title = { Text("FRAME ${f.number}", style = Engraving.label, color = p.scale) },
        text = {
            OutlinedTextField(note, { note = it }, label = { Text("Note") }, textStyle = Engraving.note, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(note) }) { Text("SAVE", style = Engraving.label, color = p.engraving) } },
        dismissButton = { TextButton(onClick = onDelete) { Text("DELETE FRAME", style = Engraving.label, color = p.scale) } },
    )
}

@Composable
private fun CountDialog(appNext: Int, onSet: (Int) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var text by remember { mutableStateOf(appNext.toString()) }
    val n = text.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        title = { Text("CAMERA SAYS", style = Engraving.label, color = p.scale) },
        text = {
            Column {
                Text("The number on the camera's frame counter. The log says $appNext is next.", style = Engraving.scale, color = p.engraving)
                OutlinedTextField(
                    text, { text = it.filter(Char::isDigit).take(3) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = Engraving.big, modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (n != null && n >= 1) onSet(n) }) { Text("FIX", style = Engraving.label, color = p.engraving) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", style = Engraving.label, color = p.scale) } },
    )
}

/** Finishing asks one thing: where the roll goes. */
@Composable
private fun FinishDialog(number: Int, onFinish: (toLab: Boolean, lab: String) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var lab by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        title = { Text("FINISH ROLL $number", style = Engraving.label, color = p.scale) },
        text = {
            Column {
                Text("Where does it go? Write $number on the cassette and the lab envelope.", style = Engraving.scale, color = p.engraving)
                OutlinedTextField(lab, { lab = it }, singleLine = true, label = { Text("Lab (optional)") }, modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onFinish(true, lab) }) { Text("TO THE LAB", style = Engraving.label, color = p.engraving) } },
        dismissButton = { TextButton(onClick = { onFinish(false, "") }) { Text("HOME", style = Engraving.label, color = p.engraving) } },
    )
}
