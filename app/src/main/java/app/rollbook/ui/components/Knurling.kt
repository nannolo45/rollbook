package app.rollbook.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.rollbook.theme.LocalPalette

/** The ridged band of the focus ring, separating the viewfinder from the scales. */
@Composable
fun Knurling(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(modifier.fillMaxWidth().height(10.dp)) {
        drawRect(p.well)
        val pitch = 4.dp.toPx()
        var x = pitch / 2
        while (x < size.width) {
            drawLine(Color(0xFF2C2C2E), Offset(x, 1.dp.toPx()), Offset(x, size.height - 1.dp.toPx()), strokeWidth = 1.5.dp.toPx())
            x += pitch
        }
    }
}
