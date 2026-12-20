package app.rollbook.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette

/**
 * The strip across the top of the meter: sprocket holes, then the active roll in edge-print ochre,
 * like the numbers printed along the film. [line] is e.g. "47 · PORTRA 400 · M6 · 35"; null when no roll is loaded.
 */
@Composable
fun ActiveRollHeader(line: String?, nextFrame: Int?, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(p.well)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Sprockets(Color(0xFF222223))
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(line ?: "NO ROLL LOADED", style = Engraving.edgePrint, color = p.edgePrint)
            if (nextFrame != null) {
                Text("\u25B8$nextFrame", style = Engraving.edgePrint.copy(fontSize = 16.sp), color = p.edgePrint)
            }
        }
    }
}

@Composable
private fun Sprockets(color: Color) {
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val w = 9.dp.toPx()
        val pitch = 24.dp.toPx()
        var x = 6.dp.toPx()
        while (x < size.width) {
            drawRoundRect(color, Offset(x, 0f), Size(w, size.height), CornerRadius(1.5.dp.toPx()))
            x += pitch
        }
    }
}
