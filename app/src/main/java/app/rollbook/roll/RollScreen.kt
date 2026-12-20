package app.rollbook.roll

import androidx.compose.runtime.Composable
import app.rollbook.AppContainer
import app.rollbook.ui.components.Placeholder

@Composable
fun RollScreen(container: AppContainer, onShowSlate: (Long) -> Unit, onRollPack: (Long) -> Unit) {
    Placeholder("Roll", "The edge-print frame strip and the frames you logged arrive in step 5.")
}
