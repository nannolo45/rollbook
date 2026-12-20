package app.rollbook.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmFormat
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.Lens
import app.rollbook.core.model.StopStep
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NewRollChoice(
    val stockId: String? = null,
    val pushStops: Int = 0,
    val cameraId: Long? = null,
    val lensId: Long? = null,
    val frames: Int? = null,
    val query: String = "",
)

data class NewRollUi(
    val number: Int,
    val stocks: List<FilmStock>,
    val cameras: List<Camera>,
    val lenses: List<Lens>,
    val choice: NewRollChoice,
) {
    val stock: FilmStock? get() = stocks.firstOrNull { it.id == choice.stockId }
    val camera: Camera? get() = cameras.firstOrNull { it.id == choice.cameraId }
    val shotIso: Int? get() = stock?.let { shotIso(it.iso, choice.pushStops) }
    val frames: Int get() = choice.frames ?: defaultFrames(camera?.format)
    val matches: List<FilmStock> get() {
        val q = choice.query.trim()
        val list = if (q.isEmpty()) stocks else stocks.filter { "${it.fullName} ${it.iso}".contains(q, ignoreCase = true) }
        // Keep the selected stock in view even when the search would hide it.
        return (listOfNotNull(stock) + list.filter { it.id != choice.stockId }).take(6)
    }
}

/** Standard third-stop ISO values; a pushed or pulled speed snaps to the nearest. */
private val ISO_SCALE = listOf(
    6, 8, 10, 12, 16, 20, 25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600,
    2000, 2500, 3200, 4000, 5000, 6400, 12800,
)

fun shotIso(box: Int, pushStops: Int): Int {
    val target = box * 2.0.pow(pushStops)
    return ISO_SCALE.minBy { abs(ln(it / target)) }
}

fun defaultFrames(format: FilmFormat?): Int = when (format) {
    FilmFormat.F120_645 -> 15
    FilmFormat.F120_66 -> 12
    FilmFormat.F120_67 -> 10
    else -> 36
}

@OptIn(ExperimentalCoroutinesApi::class)
class NewRollViewModel(private val container: AppContainer) : ViewModel() {
    private val choice = MutableStateFlow(NewRollChoice())

    private val number = container.rolls.rolls.flatMapLatest { rolls ->
        container.settings.peekRollNumber(atLeast = (rolls.maxOfOrNull { it.number } ?: 0) + 1)
    }

    val ui: StateFlow<NewRollUi?> = combine(number, container.stocks.all, container.gear.cameras, container.gear.lenses, choice) { n, s, c, l, ch ->
        NewRollUi(n, s, c, l, ch)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Start from the last roll's film and gear: most loads repeat the last one.
        viewModelScope.launch {
            val last = container.rolls.rolls.first().firstOrNull() ?: return@launch
            choice.update {
                if (it.stockId != null) it
                else it.copy(stockId = last.stockId, cameraId = last.cameraId, lensId = last.lensId)
            }
        }
    }

    fun search(q: String) = choice.update { it.copy(query = q) }
    fun pickStock(id: String) = choice.update { it.copy(stockId = id, pushStops = 0) }
    fun push(stops: Int) = choice.update { it.copy(pushStops = stops) }
    fun pickCamera(id: Long?) = choice.update { it.copy(cameraId = id, frames = null) }
    fun pickLens(id: Long?) = choice.update { it.copy(lensId = id) }
    fun frames(n: Int) = choice.update { it.copy(frames = n) }

    fun addCamera(name: String, format: FilmFormat, step: StopStep) = viewModelScope.launch {
        val id = container.gear.add(Camera(0, name.trim(), format = format, stopStep = step))
        pickCamera(id)
    }

    fun addLens(name: String, focal: Int, max: Double, min: Double) = viewModelScope.launch {
        val id = container.gear.add(Lens(0, name.trim(), focal, max, min))
        pickLens(id)
    }

    fun load(onLoaded: (Long) -> Unit) = viewModelScope.launch {
        val u = ui.value ?: return@launch
        val stock = u.stock ?: return@launch
        val roll = container.rolls.loadRoll(
            stock = stock, shotIso = u.shotIso ?: stock.iso, cameraId = u.choice.cameraId, lensId = u.choice.lensId,
            framesTotal = u.frames,
        )
        onLoaded(roll.id)
    }

    companion object {
        fun factory(c: AppContainer) = viewModelFactory { initializer { NewRollViewModel(c) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewRollScreen(container: AppContainer, onCancel: () -> Unit, onLoaded: (rollId: Long) -> Unit) {
    val vm: NewRollViewModel = viewModel(factory = NewRollViewModel.factory(container))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    var addingCamera by remember { mutableStateOf(false) }
    var addingLens by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val state = ui ?: return Box(Modifier.fillMaxSize())

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("CANCEL", style = Engraving.label, color = p.scale, modifier = Modifier.clickable(onClick = onCancel).padding(vertical = 8.dp))
            Spacer(Modifier.weight(1f))
            Text("LOAD A ROLL", style = Engraving.label, color = p.engraving)
        }

        Text(state.number.toString(), style = Engraving.big.copy(fontSize = 96.sp), color = p.edgePrint, modifier = Modifier.padding(top = 12.dp))
        Text("This is roll ${state.number}.", style = Engraving.value, color = p.engraving)
        Text(
            "Write ${state.number} on the canister now, and on the lab envelope later.",
            style = Engraving.note, color = p.scale, modifier = Modifier.padding(top = 4.dp),
        )

        Label("FILM")
        OutlinedTextField(
            value = state.choice.query, onValueChange = vm::search, singleLine = true,
            placeholder = { Text("Search ${state.stocks.size} films", style = Engraving.scale, color = p.scale) },
            textStyle = Engraving.scale, modifier = Modifier.fillMaxWidth(),
        )
        state.matches.forEach { s ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.pickStock(s.id) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.fullName, style = if (s.id == state.choice.stockId) Engraving.value else Engraving.scale, color = p.engraving, modifier = Modifier.weight(1f))
                Text(if (s.id == state.choice.stockId) "SELECTED" else "ISO ${s.iso}", style = Engraving.label, color = if (s.id == state.choice.stockId) p.edgePrint else p.scale)
            }
        }

        state.stock?.let { stock ->
            Label(if (state.choice.pushStops == 0) "SHOOT AT BOX SPEED" else "SHOOT AT ISO ${state.shotIso}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (-2..2).forEach { s ->
                    val sign = when { s > 0 -> " +$s"; s < 0 -> " \u2212${-s}"; else -> "" }
                    Chip("${shotIso(stock.iso, s)}$sign", selected = s == state.choice.pushStops) { vm.push(s) }
                }
            }
        }

        Label("CAMERA")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.cameras.forEach { c -> Chip(c.name, selected = c.id == state.choice.cameraId) { vm.pickCamera(c.id) } }
            Chip("+ ADD", selected = false) { addingCamera = true }
        }

        Label("LENS")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.lenses.forEach { l -> Chip("${l.name}", selected = l.id == state.choice.lensId) { vm.pickLens(l.id) } }
            Chip("+ ADD", selected = false) { addingLens = true }
        }

        Label("FRAMES")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(36, 24, 15, 12, 10) + state.frames).distinct().sortedDescending().forEach { n ->
                Chip(n.toString(), selected = n == state.frames) { vm.frames(n) }
            }
        }

        Text("Next: photograph the slate as frame 1.", style = Engraving.note, color = p.scale, modifier = Modifier.padding(top = 24.dp))

        val ready = state.stock != null && !loading
        Box(
            Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .border(BorderStroke(1.dp, if (ready) p.engraving else p.rule), RoundedCornerShape(4.dp))
                .clickable(enabled = ready) { loading = true; vm.load(onLoaded) }
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (state.stock == null) "PICK A FILM" else "LOAD ROLL ${state.number}",
                style = Engraving.label.copy(fontSize = 14.sp), color = if (ready) p.engraving else p.scale,
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (addingCamera) AddCameraDialog(onAdd = { n, f, s -> vm.addCamera(n, f, s); addingCamera = false }, onDismiss = { addingCamera = false })
    if (addingLens) AddLensDialog(onAdd = { n, fl, mx, mn -> vm.addLens(n, fl, mx, mn); addingLens = false }, onDismiss = { addingLens = false })
}

@Composable
private fun Label(text: String) {
    Text(text, style = Engraving.label, color = LocalPalette.current.scale, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        text,
        style = Engraving.scale,
        color = if (selected) p.engraving else p.scale,
        modifier = Modifier
            .border(BorderStroke(1.dp, if (selected) p.engraving else p.rule), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddCameraDialog(onAdd: (String, FilmFormat, StopStep) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var format by remember { mutableStateOf(FilmFormat.MM35) }
    var step by remember { mutableStateOf(StopStep.HALF) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        title = { Text("ADD CAMERA", style = Engraving.label, color = p.scale) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name, e.g. Leica M6") }, textStyle = Engraving.scale)
                Label("FORMAT")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilmFormat.entries.forEach { f -> Chip(formatLabel(f), selected = f == format) { format = f } }
                }
                Label("APERTURE CLICKS")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StopStep.entries.forEach { s -> Chip(s.name.lowercase(), selected = s == step) { step = s } }
                }
                Text(
                    "Shutter speeds default to 1 s to 1/1000 in full stops.",
                    style = Engraving.note.copy(fontSize = 14.sp), color = p.scale, modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onAdd(name, format, step) }) { Text("ADD", style = Engraving.label, color = p.engraving) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", style = Engraving.label, color = p.scale) } },
    )
}

@Composable
private fun AddLensDialog(onAdd: (String, Int, Double, Double) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var focal by remember { mutableStateOf("") }
    var max by remember { mutableStateOf("") }
    var min by remember { mutableStateOf("16") }
    val f = focal.toIntOrNull()
    val mx = max.replace(',', '.').toDoubleOrNull()
    val mn = min.replace(',', '.').toDoubleOrNull()
    val ok = name.isNotBlank() && f != null && mx != null && mn != null && mx < mn
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        title = { Text("ADD LENS", style = Engraving.label, color = p.scale) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name, e.g. Summicron 35") }, textStyle = Engraving.scale)
                OutlinedTextField(focal, { focal = it }, singleLine = true, label = { Text("Focal length, mm") }, keyboardOptions = num, textStyle = Engraving.scale)
                OutlinedTextField(max, { max = it }, singleLine = true, label = { Text("Widest aperture, e.g. 2") }, keyboardOptions = num, textStyle = Engraving.scale)
                OutlinedTextField(min, { min = it }, singleLine = true, label = { Text("Smallest aperture, e.g. 16") }, keyboardOptions = num, textStyle = Engraving.scale)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (ok) onAdd(name, f!!, mx!!, mn!!) }) {
                Text("ADD", style = Engraving.label, color = if (ok) p.engraving else p.scale)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", style = Engraving.label, color = p.scale) } },
    )
}

fun formatLabel(f: FilmFormat) = when (f) {
    FilmFormat.MM35 -> "35mm"
    FilmFormat.F120_645 -> "6\u00D74.5"
    FilmFormat.F120_66 -> "6\u00D76"
    FilmFormat.F120_67 -> "6\u00D77"
    FilmFormat.DIGITAL -> "digital"
}
