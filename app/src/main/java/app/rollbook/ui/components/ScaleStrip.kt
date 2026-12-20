package app.rollbook.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rollbook.core.exposure.Setting
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette

/**
 * A lens-ring scale: engraved values in a row that slides so the working value sits under the red index.
 * A white dot marks the preset (locked) value, as on the Helios preset ring. Tapping a value calls [onPick].
 */
@Composable
fun ScaleStrip(
    label: String,
    caption: String,
    values: List<Setting>,
    working: Setting?,
    preset: Setting?,
    onPick: (Setting) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val cell = 56.dp
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val index = values.indexOfFirst { it == working }.coerceAtLeast(0)

    LaunchedEffect(index, values.size) {
        scroll.animateScrollTo(with(density) { (cell * index).roundToPx() })
    }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(label, style = Engraving.label, color = p.scale)
            Text(caption, style = Engraving.label, color = p.scale, modifier = Modifier.padding(start = 8.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            // The red index, fixed at the centre.
            Canvas(Modifier.align(Alignment.TopCenter).width(10.dp).height(6.dp)) {
                val path = Path().apply {
                    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close()
                }
                drawPath(path, p.index)
            }
            BoxWithEdges(cell) { edge ->
                Row(Modifier.horizontalScroll(scroll).padding(top = 10.dp, start = edge, end = edge)) {
                    values.forEach { v ->
                        val isWorking = v == working
                        Column(
                            Modifier
                                .width(cell)
                                .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(v) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                v.label,
                                style = if (isWorking) Engraving.value else Engraving.scale,
                                color = if (isWorking) p.engraving else p.scale,
                                textAlign = TextAlign.Center,
                                fontWeight = if (isWorking) FontWeight.Bold else FontWeight.Normal,
                            )
                            Canvas(Modifier.padding(top = 4.dp).width(5.dp).height(5.dp)) {
                                if (v == preset) drawCircle(p.engraving)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Gives the row half a screen of padding at each end so the first and last values can reach the centre. */
@Composable
private fun BoxWithEdges(cell: androidx.compose.ui.unit.Dp, content: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        content((maxWidth - cell) / 2)
    }
}
