package app.rollbook.meter

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rollbook.AppContainer
import app.rollbook.ui.components.ActiveRollHeader
import app.rollbook.ui.components.Placeholder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

data class RollLine(val text: String, val nextFrame: Int)

@OptIn(ExperimentalCoroutinesApi::class)
class MeterViewModel(container: AppContainer) : ViewModel() {
    /** "47 · PORTRA 400 · M6 · 35" for the active roll, and the next frame number. */
    val rollLine: StateFlow<RollLine?> = container.settings.activeRollId.flatMapLatest { id ->
        if (id == null) flowOf(null) else combine(
            container.rolls.roll(id),
            container.rolls.frames(id),
            container.stocks.all,
        ) { roll, frames, stocks ->
            roll ?: return@combine null
            val stock = stocks.firstOrNull { it.id == roll.stockId }
            val camera = roll.cameraId?.let { container.gear.camera(it) }
            val lens = roll.lensId?.let { container.gear.lens(it) }
            val parts = listOfNotNull(
                roll.number.toString(),
                stock?.name?.uppercase(),
                camera?.displayShortName?.uppercase(),
                lens?.focalLengthMm?.toString(),
            )
            RollLine(parts.joinToString(" \u00B7 "), (frames.maxOfOrNull { it.number } ?: 0) + 1)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    companion object {
        fun factory(container: AppContainer) = viewModelFactory { initializer { MeterViewModel(container) } }
    }
}

@Composable
fun MeterScreen(container: AppContainer, onOpenRoll: () -> Unit) {
    val vm: MeterViewModel = viewModel(factory = MeterViewModel.factory(container))
    val line by vm.rollLine.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ActiveRollHeader(line?.text, line?.nextFrame, onClick = onOpenRoll)
        Placeholder("Meter", "Live reading, the aperture and shutter scales and the Log button arrive in step 3.")
    }
}
