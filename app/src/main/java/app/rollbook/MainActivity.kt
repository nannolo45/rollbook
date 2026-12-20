package app.rollbook

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.rollbook.nav.RollbookNavHost
import app.rollbook.nav.VolumeKeys
import app.rollbook.theme.RollbookTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RollbookTheme {
                RollbookNavHost(container = (application as RollbookApp).container)
            }
        }
    }

    /**
     * Volume-down logs a frame while the Meter screen is showing (and nowhere else, so volume works normally
     * everywhere else). Screen-off logging needs a foreground service and isn't in the MVP.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && event.repeatCount == 0) {
            VolumeKeys.onLog?.let { log -> log(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }
}
