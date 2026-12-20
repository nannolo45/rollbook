package app.rollbook.library

import androidx.compose.runtime.Composable
import app.rollbook.AppContainer
import app.rollbook.ui.components.Placeholder

@Composable
fun LibraryScreen(container: AppContainer, onNewRoll: () -> Unit, onOpenRoll: () -> Unit) {
    Placeholder(
        "Library",
        "Rolls in the camera, at the lab and scanned arrive in step 4.",
        actions = listOf("Load a roll" to onNewRoll),
    )
}

@Composable
fun NewRollScreen(container: AppContainer, onCancel: () -> Unit, onLoaded: (rollId: Long) -> Unit) {
    Placeholder(
        "Load a roll",
        "Film, shot ISO, camera and lens, and the roll number to write on the canister arrive in step 4.",
        actions = listOf("Cancel" to onCancel),
    )
}
