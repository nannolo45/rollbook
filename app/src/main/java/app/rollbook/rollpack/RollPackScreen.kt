package app.rollbook.rollpack

import androidx.compose.runtime.Composable
import app.rollbook.AppContainer
import app.rollbook.ui.components.Placeholder

@Composable
fun RollPackScreen(container: AppContainer, rollId: Long, onBack: () -> Unit) {
    Placeholder("Roll pack", "Saving the CSV, JSON and ExifTool files arrives in step 6.", actions = listOf("Back" to onBack))
}
