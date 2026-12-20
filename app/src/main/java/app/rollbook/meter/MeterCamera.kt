package app.rollbook.meter

import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rollbook.core.exposure.Ev
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** What the phone's auto-exposure chose for one frame. */
data class PhoneExposure(val fNumber: Double, val seconds: Double, val iso: Double)

/** One reading from the camera: the whole-frame EV100 (before calibration) and the spot's offset from it. */
data class MeterSample(val ev100: Double, val spotOffset: Double)

/**
 * The viewfinder: a CameraX preview with auto-exposure left on. Each capture result tells us the exposure the phone
 * chose; an image analyser averages luma over the frame and over the spot. [spot] is the spot centre in view
 * coordinates, 0..1 on each axis.
 */
@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun MeterViewfinder(
    spot: () -> Pair<Float, Float>,
    onSample: (MeterSample) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnSample by rememberUpdatedState(onSample)
    val latestSpot by rememberUpdatedState(spot)
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner) {
        val exposure = AtomicReference<PhoneExposure?>(null)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null

        providerFuture.addListener({
            val p = providerFuture.get()
            provider = p
            val previewBuilder = Preview.Builder()
            Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult,
                    ) {
                        val t = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return
                        val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return
                        val n = result.get(CaptureResult.LENS_APERTURE) ?: return
                        // Some phones add digital gain on top of sensor ISO; POST_RAW_SENSITIVITY_BOOST is in ISO·100.
                        val boost = (result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100) / 100.0
                        exposure.set(PhoneExposure(n.toDouble(), t / 1e9, iso * boost))
                    }
                },
            )
            val preview = previewBuilder.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(analysisExecutor) { image ->
                image.use {
                    val e = exposure.get() ?: return@use
                    val (sx, sy) = latestSpot()
                    val (frame, region) = lumaMeans(it, sx, sy)
                    val ev = Ev.ev100FromCapture(e.fNumber, e.seconds, e.iso)
                    latestOnSample(MeterSample(ev, Ev.spotCorrection(region, frame)))
                }
            }

            p.unbindAll()
            p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            provider?.unbindAll()
            analysisExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

/**
 * Mean Y (0..255) of the whole frame and of a square spot about 1/12 of the frame wide.
 * Samples every 8th pixel; the meter doesn't need more. The spot is given in upright view coordinates and turned
 * into sensor coordinates with the image's rotation. The preview crops to fill its box, so near the edges the
 * spot and the picture can disagree slightly.
 */
private fun lumaMeans(image: ImageProxy, viewX: Float, viewY: Float): Pair<Double, Double> {
    val plane = image.planes[0]
    val buf = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val w = image.width
    val h = image.height

    val (ix, iy) = when (image.imageInfo.rotationDegrees) {
        90 -> viewY to 1f - viewX
        180 -> 1f - viewX to 1f - viewY
        270 -> 1f - viewY to viewX
        else -> viewX to viewY
    }
    val cx = (ix * w).toInt()
    val cy = (iy * h).toInt()
    val half = maxOf(w, h) / 24

    var frameSum = 0L
    var frameN = 0
    var spotSum = 0L
    var spotN = 0
    val step = 8
    var y = 0
    while (y < h) {
        val row = y * rowStride
        var x = 0
        while (x < w) {
            val v = buf.get(row + x * pixelStride).toInt() and 0xFF
            frameSum += v; frameN++
            if (x in (cx - half)..(cx + half) && y in (cy - half)..(cy + half)) { spotSum += v; spotN++ }
            x += step
        }
        y += step
    }
    val frame = if (frameN > 0) frameSum.toDouble() / frameN else 118.0
    val spot = if (spotN > 0) spotSum.toDouble() / spotN else frame
    return frame to spot
}
