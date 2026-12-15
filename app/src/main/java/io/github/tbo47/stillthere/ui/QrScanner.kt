package io.github.tbo47.stillthere.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.data.QrDecoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The camera, full screen, looking for a QR code. The first code that can be read ends the scan:
 * [onResult] gets its text, once. The camera runs only while this is on screen.
 *
 * The camera permission is asked for here, when it is first needed. Without it the screen says
 * what it is for and how to grant it.
 */
@Composable
fun QrScannerScreen(onResult: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.mayUseCamera()) }
    var refused by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        refused = !ok
    }
    LaunchedEffect(Unit) { if (!granted) askPermission.launch(Manifest.permission.CAMERA) }
    // Coming back from the system settings, where the permission may have been granted.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (context.mayUseCamera()) granted = true }

    var torch by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    // Clock and battery in white for as long as the black screen shows.
    val view = LocalView.current
    DisposableEffect(view) {
        val bars = context.activity()?.window?.let { WindowCompat.getInsetsController(it, view) }
        val wasLight = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (wasLight != null) bars.isAppearanceLightStatusBars = wasLight }
    }

    // A Surface also keeps taps from reaching the editor underneath.
    Surface(color = Color.Black, contentColor = Color.White, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            when {
                failed -> Notice("The camera could not be started.")
                granted -> {
                    CameraPreview(
                        torch = torch,
                        onTorchAvailable = { hasTorch = it },
                        onFailure = { failed = true },
                        onResult = onResult,
                    )
                    Viewfinder()
                    Text(
                        "Point the camera at a QR code",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(32.dp),
                    )
                }
                refused -> Notice("To scan a QR code, the app needs to use the camera.") {
                    // When the system no longer asks, this does nothing and the settings are the way.
                    Button(onClick = { askPermission.launch(Manifest.permission.CAMERA) }) { Text("Allow the camera") }
                    TextButton(onClick = { context.openAppSettings() }) { Text("Open the app's settings", color = Color.White) }
                }
            }

            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close the scanner") }
                if (granted && hasTorch) {
                    FilledIconToggleButton(checked = torch, onCheckedChange = { torch = it }) {
                        Icon(painterResource(R.drawable.ic_flash_on), contentDescription = "Light")
                    }
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String, actions: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        actions()
    }
}

/** A frame to aim with. The code is found anywhere in the picture, not only inside it. */
@Composable
private fun Viewfinder() {
    Canvas(Modifier.fillMaxSize()) {
        val side = minOf(size.width, size.height) * 0.68f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset((size.width - side) / 2, (size.height - side) / 2),
            size = androidx.compose.ui.geometry.Size(side, side),
            cornerRadius = CornerRadius(24.dp.toPx()),
            style = Stroke(width = 3.dp.toPx()),
        )
    }
}

/**
 * The live picture, with every frame also handed to [QrDecoder] on a thread of its own. Frames
 * that arrive while one is still being looked at are dropped.
 */
@Composable
private fun CameraPreview(
    torch: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    onFailure: () -> Unit,
    onResult: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val deliver by rememberUpdatedState(onResult)
    val fail by rememberUpdatedState(onFailure)
    val torchAvailable by rememberUpdatedState(onTorchAvailable)

    DisposableEffect(lifecycleOwner) {
        val analysisThread = Executors.newSingleThreadExecutor()
        val mainThread = ContextCompat.getMainExecutor(context)
        val found = AtomicBoolean(false)
        var provider: ProcessCameraProvider? = null
        var disposed = false

        val starting = ProcessCameraProvider.getInstance(context)
        starting.addListener({
            if (disposed) return@addListener
            try {
                val cameras = starting.get()
                provider = cameras
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(ANALYSIS_SIZE, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                            )
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisThread, QrAnalyzer { text ->
                    if (found.compareAndSet(false, true)) mainThread.execute { deliver(text) }
                })
                val lens =
                    if (cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA
                    else CameraSelector.DEFAULT_FRONT_CAMERA
                cameras.unbindAll()
                val bound = cameras.bindToLifecycle(lifecycleOwner, lens, preview, analysis)
                camera = bound
                torchAvailable(bound.cameraInfo.hasFlashUnit())
            } catch (e: Exception) {
                // No camera, or one that is in use or disabled: the screen says so.
                fail()
            }
        }, mainThread)

        onDispose {
            disposed = true
            provider?.unbindAll()
            analysisThread.shutdown()
        }
    }

    LaunchedEffect(camera, torch) {
        camera?.takeIf { it.cameraInfo.hasFlashUnit() }?.cameraControl?.enableTorch(torch)
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

/**
 * The picture size asked for when looking for codes. The default of 640 x 480 is too coarse for
 * a small code on a far wall; much more only makes each look slower.
 */
private val ANALYSIS_SIZE = Size(1280, 720)

/** Copies the brightness plane out of each camera frame and looks for a QR code in it. */
private class QrAnalyzer(private val onText: (String) -> Unit) : ImageAnalysis.Analyzer {
    private var pixels = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        try {
            val width = image.width
            val height = image.height
            if (pixels.size != width * height) pixels = ByteArray(width * height)
            // Plane 0 of a YUV picture is its brightness, one byte per pixel; a row may be
            // padded to a longer stride.
            val plane = image.planes[0]
            val buffer = plane.buffer
            val stride = plane.rowStride
            if (stride == width) {
                buffer.rewind()
                buffer.get(pixels, 0, minOf(buffer.remaining(), pixels.size))
            } else {
                for (row in 0 until height) {
                    buffer.position(row * stride)
                    buffer.get(pixels, row * width, minOf(width, buffer.remaining()))
                }
            }
            QrDecoder.decode(pixels, width, height)?.let(onText)
        } finally {
            image.close()
        }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun Context.mayUseCamera(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun Context.openAppSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    runCatching { startActivity(intent) }
}
