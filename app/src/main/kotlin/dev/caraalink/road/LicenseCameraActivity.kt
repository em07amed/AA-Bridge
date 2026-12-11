package dev.caraalink.road

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import dev.caraalink.R
import dev.caraalink.ui.theme.Dash
import java.io.File
import java.io.FileOutputStream

/**
 * Camera with a frame the size of the licence card. The photo is cropped to the frame (plus a
 * small margin) and written to cache/scan/licence.jpg; the result is RESULT_OK when it is there.
 */
class LicenseCameraActivity : ComponentActivity() {
    private var capture: ImageCapture? = null
    private var camera: Camera? = null
    private var previewView: PreviewView? = null

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else { Toast.makeText(this, R.string.license_cam_denied, Toast.LENGTH_LONG).show(); finish() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Screen() }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else askCamera.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val view = previewView ?: return@addListener
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
            capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
            provider.unbindAll()
            camera = runCatching { provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture) }.getOrNull()
        }, ContextCompat.getMainExecutor(this))
    }

    @Composable
    private fun Screen() {
        var busy by remember { mutableStateOf(false) }
        var torch by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx -> PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; previewView = this } },
                modifier = Modifier.fillMaxSize(),
            )
            // Dim everything outside the card frame; green corners on it.
            Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                val r = frame(size.width, size.height)
                drawRect(Color.Black.copy(alpha = 0.6f))
                drawRoundRect(Color.Transparent, r.topLeft, r.size, CornerRadius(18.dp.toPx()), blendMode = BlendMode.Clear)
                val len = 34.dp.toPx()
                val w = 5.dp.toPx()
                val g = Dash.Teal
                val (l, t) = r.topLeft
                val rt = l + r.size.width
                val b = t + r.size.height
                for ((p, dx, dy) in listOf(Triple(Offset(l, t), 1f, 1f), Triple(Offset(rt, t), -1f, 1f), Triple(Offset(l, b), 1f, -1f), Triple(Offset(rt, b), -1f, -1f))) {
                    drawLine(g, p, Offset(p.x + dx * len, p.y), w, StrokeCap.Round)
                    drawLine(g, p, Offset(p.x, p.y + dy * len), w, StrokeCap.Round)
                }
            }
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(R.string.license_cam_hint), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { finish() }) { Text(stringResource(android.R.string.cancel), color = Color.White) }
                    Box(
                        Modifier.size(76.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).padding(8.dp).clip(CircleShape)
                            .background(if (busy) Dash.Muted else Dash.Teal)
                            .clickable(enabled = !busy) { busy = true; shoot { busy = false } },
                    )
                    TextButton(onClick = { torch = !torch; camera?.cameraControl?.enableTorch(torch) }) {
                        Text(if (torch) "🔦 ✓" else "🔦", color = Color.White, fontSize = 20.sp)
                    }
                }
            }
        }
    }

    /** The card frame on a [w] × [h] screen: 90% of the narrow side wide, the ID-1 card's 85.6 × 54 shape. */
    private fun frame(w: Float, h: Float): androidx.compose.ui.geometry.Rect {
        val fw = minOf(w, h * 1.4f) * 0.9f
        val fh = fw / CARD_RATIO
        return androidx.compose.ui.geometry.Rect(Offset((w - fw) / 2, (h - fh) / 2), Size(fw, fh))
    }

    private fun shoot(done: () -> Unit) {
        val cap = capture ?: return done()
        val dir = File(cacheDir, "scan").apply { mkdirs() }
        val raw = File(dir, "raw.jpg")
        cap.takePicture(
            ImageCapture.OutputFileOptions.Builder(raw).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    Thread {
                        val ok = runCatching { cropToFrame(raw, File(dir, "licence.jpg")) }.isSuccess
                        raw.delete()
                        runOnUiThread {
                            done()
                            if (ok) { setResult(Activity.RESULT_OK); finish() }
                            else Toast.makeText(this@LicenseCameraActivity, R.string.license_not_found, Toast.LENGTH_LONG).show()
                        }
                    }.start()
                }

                override fun onError(e: ImageCaptureException) {
                    done()
                    Toast.makeText(this@LicenseCameraActivity, e.message, Toast.LENGTH_LONG).show()
                }
            },
        )
    }

    /** The photo, upright, cut to what was inside the frame on screen (with a 6% margin). */
    private fun cropToFrame(src: File, dst: File) {
        val view = previewView!!
        var bmp = BitmapFactory.decodeFile(src.path)
        val turn = when (ExifInterface(src.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (turn != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
        // FILL_CENTER: the photo is scaled to cover the view and centred.
        val vw = view.width.toFloat()
        val vh = view.height.toFloat()
        val scale = maxOf(vw / bmp.width, vh / bmp.height)
        val offX = (bmp.width * scale - vw) / 2
        val offY = (bmp.height * scale - vh) / 2
        val f = frame(vw, vh)
        val mx = f.width * 0.06f
        val my = f.height * 0.06f
        fun x(v: Float) = ((v + offX) / scale).toInt().coerceIn(0, bmp.width)
        fun y(v: Float) = ((v + offY) / scale).toInt().coerceIn(0, bmp.height)
        val left = x(f.left - mx)
        val top = y(f.top - my)
        val right = x(f.right + mx)
        val bottom = y(f.bottom + my)
        val cut = Bitmap.createBitmap(bmp, left, top, (right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1))
        FileOutputStream(dst).use { cut.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    companion object {
        /** ID-1 card: 85.6 × 54 mm. */
        const val CARD_RATIO = 85.6f / 54f
    }
}
