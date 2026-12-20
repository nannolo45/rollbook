package app.rollbook.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette

/** A screen that's planned but not built yet: its name engraved, and which build step brings it. */
@Composable
fun Placeholder(
    title: String,
    comingIn: String,
    modifier: Modifier = Modifier,
    actions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val p = LocalPalette.current
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.Top) {
        Text(title.uppercase(), style = Engraving.label, color = p.scale)
        Spacer(Modifier.height(12.dp))
        Text(comingIn, style = Engraving.note, color = p.engraving)
        actions.forEach { (label, onClick) ->
            Spacer(Modifier.height(20.dp))
            Text(
                label.uppercase(),
                style = Engraving.label,
                color = p.engraving,
                modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp),
            )
        }
    }
}
