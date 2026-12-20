package app.rollbook.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.Roll
import app.rollbook.core.model.RollStatus
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette
import app.rollbook.theme.toColor
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RollRow(val roll: Roll, val stock: FilmStock?, val camera: Camera?, val logged: Int)

data class LibraryUi(val inCamera: List<RollRow>, val atLab: List<RollRow>, val scanned: List<RollRow>, val activeId: Long?)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    val ui: StateFlow<LibraryUi?> = combine(
        container.rolls.rolls,
        container.stocks.all,
        container.gear.cameras,
        container.rolls.frameCounts,
        container.settings.activeRollId,
    ) { rolls, stocks, cameras, counts, active ->
        val rows = rolls.map { r ->
            RollRow(r, stocks.firstOrNull { it.id == r.stockId }, cameras.firstOrNull { it.id == r.cameraId }, counts[r.id] ?: 0)
        }
        LibraryUi(
            inCamera = rows.filter { it.roll.status == RollStatus.LOADED },
            atLab = rows.filter { it.roll.status == RollStatus.FINISHED || it.roll.status == RollStatus.AT_LAB },
            scanned = rows.filter { it.roll.status == RollStatus.SCANNED },
            activeId = active,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(rollId: Long) = viewModelScope.launch { container.settings.setActiveRoll(rollId) }

    companion object {
        fun factory(c: AppContainer) = viewModelFactory { initializer { LibraryViewModel(c) } }
    }
}

@Composable
fun LibraryScreen(container: AppContainer, onNewRoll: () -> Unit, onOpenRoll: () -> Unit) {
    val vm: LibraryViewModel = viewModel(factory = LibraryViewModel.factory(container))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val p = LocalPalette.current
    val state = ui ?: return Box(Modifier.fillMaxSize())

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp)) {
        item {
            Text(
                "LOAD A ROLL",
                style = Engraving.label, color = p.engraving,
                modifier = Modifier.clickable(onClick = onNewRoll).padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        section("IN A CAMERA", state.inCamera, state.activeId, onOpen = { vm.open(it); onOpenRoll() }) { "${it.logged}/${it.roll.framesTotal}" + (it.camera?.let { c -> " \u00B7 ${c.displayShortName}" } ?: "") }
        section("AT THE LAB", state.atLab, state.activeId, onOpen = { vm.open(it); onOpenRoll() }) { row ->
            row.roll.lab?.takeIf { it.isNotBlank() } ?: ("since " + (row.roll.finishedAt?.let { DAY.format(it.atZone(ZoneId.systemDefault())) } ?: "\u2014"))
        }
        section("SCANNED", state.scanned, state.activeId, onOpen = { vm.open(it); onOpenRoll() }) { "scanned" }
        if (state.inCamera.isEmpty() && state.atLab.isEmpty() && state.scanned.isEmpty()) {
            item {
                Text(
                    "No rolls yet. Load one, write its number on the canister, and photograph the slate as frame 1.",
                    style = Engraving.note, color = p.scale, modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String,
    rows: List<RollRow>,
    activeId: Long?,
    onOpen: (Long) -> Unit,
    meta: (RollRow) -> String,
) {
    if (rows.isEmpty()) return
    item { SectionTitle(title) }
    items(rows, key = { it.roll.id }) { RollRowView(it, it.roll.id == activeId, meta(it), onOpen) }
}

@Composable
private fun SectionTitle(title: String) {
    val p = LocalPalette.current
    Text(title, style = Engraving.label, color = p.scale, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp))
}

@Composable
private fun RollRowView(row: RollRow, active: Boolean, meta: String, onOpen: (Long) -> Unit) {
    val p = LocalPalette.current
    val stock = row.stock
    val pushed = stock != null && row.roll.shotIso != stock.iso
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(row.roll.id) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.roll.number.toString(),
            style = Engraving.big.copy(fontSize = 26.sp), color = p.edgePrint, modifier = Modifier.width(56.dp),
        )
        Box(Modifier.size(8.dp).background(row.roll.colour.toColor(), CircleShape))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (stock?.name ?: row.roll.stockId) + if (pushed) " @ ${row.roll.shotIso}" else "",
                style = Engraving.value, color = p.engraving,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            )
        }
        Text(meta, style = Engraving.label, color = p.scale)
    }
}
