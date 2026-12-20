package app.rollbook.slate

import android.app.Activity
import android.view.WindowManager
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rollbook.AppContainer
import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Roll
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette
import app.rollbook.theme.toColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private data class SlateData(val roll: Roll, val stock: FilmStock?, val camera: Camera?, val lens: Lens?, val hasFrames: Boolean)

/**
 * The slate: the roll's identity in big type, photographed as frame 1 so the negative names itself on the scanner.
 * Big digits rather than a QR code, which would be too small at a rangefinder's closest focus.
 * The screen goes to full brightness and stays on while it's showing.
 */
@Composable
fun SlateScreen(container: AppContainer, rollId: Long, onDone: () -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<SlateData?>(null) }

    LaunchedEffect(rollId) {
        val roll = container.rolls.roll(rollId).first() ?: return@LaunchedEffect
        data = SlateData(
            roll = roll,
            stock = container.stocks.byId(roll.stockId),
            camera = roll.cameraId?.let { container.gear.camera(it) },
            lens = roll.lensId?.let { container.gear.lens(it) },
            hasFrames = container.rolls.frames(rollId).first().isNotEmpty(),
        )
    }
    FullBrightness()

    val d = data ?: return Box(Modifier.fillMaxSize().background(p.body))
    Column(Modifier.fillMaxSize().background(p.body).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).background(d.roll.colour.toColor(), CircleShape))
            Spacer(Modifier.width(10.dp))
            Text("ROLL", style = Engraving.label.copy(fontSize = 16.sp), color = p.scale)
        }
        Text(
            d.roll.number.toString(),
            style = Engraving.big.copy(fontSize = 200.sp, lineHeight = 200.sp),
            color = p.engraving,
        )
        SlateLine("FILM", (d.stock?.name ?: d.roll.stockId).uppercase())
        SlateLine("SHOT AT", "ISO ${d.roll.shotIso}")
        val gear = listOfNotNull(d.camera?.displayShortName, d.lens?.focalLengthMm?.toString()).joinToString(" \u00B7 ")
        if (gear.isNotEmpty()) SlateLine("CAMERA", gear.uppercase())
        SlateLine("LOADED", DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(d.roll.loadedAt.atZone(ZoneId.systemDefault())).uppercase())

        Spacer(Modifier.weight(1f))
        Text(
            "Photograph this as frame 1 from about 1 m. It stays on the negative, so the strip names itself on the scanner.",
            style = Engraving.note, color = p.scale,
        )
        Text(
            if (d.hasFrames) "DONE" else "DONE \u00B7 LOG FRAME 1",
            style = Engraving.label.copy(fontSize = 14.sp), color = p.engraving,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    scope.launch {
                        if (!d.hasFrames) {
                            container.rolls.logFrame(rollId) { n -> Frame(0, rollId, n, takenAt = Instant.now(), note = "Slate") }
                        }
                        onDone()
                    }
                }
                .padding(vertical = 20.dp),
        )
    }
}

@Composable
private fun SlateLine(label: String, value: String) {
    val p = LocalPalette.current
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(label, style = Engraving.label.copy(fontSize = 14.sp), color = p.scale, modifier = Modifier.width(96.dp))
        Text(value, style = Engraving.big.copy(fontSize = 30.sp), color = p.engraving)
    }
}

@Composable
private fun FullBrightness() {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val before = window.attributes.screenBrightness
        window.attributes = window.attributes.apply { screenBrightness = 1f }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window.attributes = window.attributes.apply { screenBrightness = before }
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
