package app.rollbook.slate

import androidx.compose.runtime.Composable
import app.rollbook.AppContainer
import app.rollbook.ui.components.Placeholder

@Composable
fun SlateScreen(container: AppContainer, rollId: Long, onDone: () -> Unit) {
    Placeholder("Slate", "The full-screen roll number to photograph as frame 1 arrives in step 4.", actions = listOf("Done" to onDone))
}
