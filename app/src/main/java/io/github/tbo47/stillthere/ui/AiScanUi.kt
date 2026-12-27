package io.github.tbo47.stillthere.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.ai.ExtractedPoi
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.hours.TimedRule
import io.github.tbo47.stillthere.data.ai.AiMethod
import io.github.tbo47.stillthere.data.ai.AiPrefs
import io.github.tbo47.stillthere.data.ai.ClaudeClient
import io.github.tbo47.stillthere.data.ai.KeyCheck
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * First-use and settings dialog letting the user choose between on-device Gemini Nano,
 * OCR + AI parsing, or Claude with an API key of their own.
 *
 * For Claude the dialog leads to the page where a key is made, takes the key from the
 * clipboard, and asks Anthropic whether it accepts the key before [onSave] is called: a key
 * that is refused stays in the field with a line that says so.
 *
 * @param checkKey what Anthropic says about a key; see [ClaudeClient.checkKey]
 */
@Composable
fun AiSettingsDialog(
    current: AiPrefs,
    firstUse: Boolean,
    checkKey: suspend (String) -> KeyCheck,
    onSave: (AiMethod, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(current) { mutableStateOf(current.method ?: AiMethod.ON_DEVICE_MULTIMODAL) }
    var apiKey by remember(current) { mutableStateOf(current.claudeApiKey) }
    var showKey by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    // Ends with the dialog: a key still being checked when it is closed is not stored.
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    // The key Anthropic turned down; the line about it goes as soon as the field holds another.
    var refusedKey by remember { mutableStateOf<String?>(null) }
    val refused = selected == AiMethod.CLAUDE && refusedKey == apiKey.trim()

    val canSave = !checking && (selected != AiMethod.CLAUDE || apiKey.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (firstUse) "Choose AI scanner method" else "AI sign & menu scanner") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (firstUse) {
                        "Pick how to extract name, website, phone, and opening hours from a sign or menu photo. You can change this anytime in Settings."
                    } else {
                        "Choose which approach runs when you tap AI on a POI."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                for (method in AiMethod.entries) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = method }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        RadioButton(
                            selected = selected == method,
                            onClick = { selected = method },
                        )
                        Column(Modifier.padding(start = 4.dp, top = 8.dp)) {
                            Text(method.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                method.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (selected == AiMethod.CLAUDE) {
                    Text(
                        "The key comes from the Claude Console, an account of its own that is billed per photo. " +
                            "A subscription in the Claude app does not cover it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { context.openInBrowserTab(ClaudeClient.KEYS_PAGE) }) { Text("Get a key") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val copied = clipboard.getClipEntry()?.clipData
                                        ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                                        ?.toString()?.trim().orEmpty()
                                    if (copied.isNotEmpty()) apiKey = copied
                                }
                            },
                        ) { Text("Paste") }
                    }
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("Anthropic API key") },
                        placeholder = { Text("sk-ant-...") },
                        singleLine = true,
                        isError = refused,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showKey = !showKey }) {
                                Text(if (showKey) "Hide" else "Show")
                            }
                        },
                        supportingText = {
                            Text(
                                if (refused) "Claude does not accept this key. Check that all of it was copied."
                                else "Uses ${ClaudeClient.MODEL}. Stored only on this device."
                            )
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val key = apiKey.trim()
                    if (selected != AiMethod.CLAUDE) {
                        onSave(selected, key)
                    } else {
                        checking = true
                        scope.launch {
                            val answer = checkKey(key)
                            checking = false
                            // Without an answer the key is taken as it is: the first photo will tell.
                            if (answer == KeyCheck.REFUSED) refusedKey = key else onSave(selected, key)
                        }
                    }
                },
                enabled = canSave,
            ) {
                Text(
                    when {
                        checking -> "Checking the key…"
                        firstUse -> "Continue"
                        else -> "Save"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** In a tab of the browser that lies over the app: Back leads to where the user was. */
private fun Context.openInBrowserTab(url: String) {
    try {
        CustomTabsIntent.Builder().build().launchUrl(this, Uri.parse(url))
    } catch (_: ActivityNotFoundException) {
        // No browser on this phone.
    }
}

/**
 * Full-screen CameraX photo capture screen for photographing a storefront sign, door, or menu.
 */
@Composable
fun AiCameraScreen(
    onCaptured: (Bitmap) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasCameraPermission()) }
    var refused by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        refused = !ok
    }
    LaunchedEffect(Unit) { if (!granted) askPermission.launch(Manifest.permission.CAMERA) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (context.hasCameraPermission()) granted = true }

    var torch by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var captureAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    BackHandler(onBack = onClose)

    val view = LocalView.current
    DisposableEffect(view) {
        val bars = context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, view) }
        val wasLight = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (wasLight != null) bars.isAppearanceLightStatusBars = wasLight }
    }

    Surface(color = Color.Black, contentColor = Color.White, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            when {
                failed -> AiCameraNotice("The camera could not be started.")
                granted -> {
                    AiPhotoPreview(
                        torch = torch,
                        onTorchAvailable = { hasTorch = it },
                        onFailure = { failed = true },
                        onReady = { capture -> captureAction = capture },
                        onCaptured = { bitmap ->
                            capturing = false
                            onCaptured(bitmap)
                        },
                        onCaptureError = {
                            capturing = false
                            failed = true
                        },
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 28.dp, start = 24.dp, end = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            "Frame the shop door, opening hours, or menu and tap to capture",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (capturing) Color.Gray else Color.White,
                            border = BorderStroke(4.dp, Color.White.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .size(72.dp)
                                .clickable(enabled = !capturing && captureAction != null) {
                                    capturing = true
                                    captureAction?.invoke()
                                },
                        ) {
                            if (capturing) {
                                Box(contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        color = Color.Black,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                refused -> AiCameraNotice("To scan a sign or menu, the app needs camera permission.") {
                    Button(onClick = { askPermission.launch(Manifest.permission.CAMERA) }) {
                        Text("Allow camera")
                    }
                    TextButton(onClick = { context.openSettings() }) {
                        Text("Open app settings", color = Color.White)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close camera")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onOpenSettings) {
                        Text("AI method", color = Color.White)
                    }
                    if (granted && hasTorch) {
                        FilledIconToggleButton(checked = torch, onCheckedChange = { torch = it }) {
                            Icon(painterResource(R.drawable.ic_flash_on), contentDescription = "Light")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiCameraNotice(text: String, actions: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        actions()
    }
}

@Composable
private fun AiPhotoPreview(
    torch: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    onFailure: () -> Unit,
    onReady: ((() -> Unit) -> Unit),
    onCaptured: (Bitmap) -> Unit,
    onCaptureError: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val fail by rememberUpdatedState(onFailure)
    val torchAvailable by rememberUpdatedState(onTorchAvailable)
    val captured by rememberUpdatedState(onCaptured)
    val captureErr by rememberUpdatedState(onCaptureError)
    val ready by rememberUpdatedState(onReady)

    DisposableEffect(lifecycleOwner) {
        val executor = Executors.newSingleThreadExecutor()
        val mainThread = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false

        val starting = ProcessCameraProvider.getInstance(context)
        starting.addListener({
            if (disposed) return@addListener
            try {
                val cameras = starting.get()
                provider = cameras
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                val lens =
                    if (cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA
                    else CameraSelector.DEFAULT_FRONT_CAMERA
                cameras.unbindAll()
                val bound = cameras.bindToLifecycle(lifecycleOwner, lens, preview, imageCapture)
                camera = bound
                torchAvailable(bound.cameraInfo.hasFlashUnit())
                ready {
                    imageCapture.takePicture(
                        executor,
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bitmap = image.toUprightBitmap()
                                image.close()
                                mainThread.execute {
                                    if (bitmap != null) captured(bitmap) else captureErr()
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                mainThread.execute { captureErr() }
                            }
                        },
                    )
                }
            } catch (_: Exception) {
                fail()
            }
        }, mainThread)

        onDispose {
            disposed = true
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    LaunchedEffect(camera, torch) {
        camera?.takeIf { it.cameraInfo.hasFlashUnit() }?.cameraControl?.enableTorch(torch)
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

@Composable
fun AiProcessingDialog(
    status: String,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Extracting details") },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                Text(status, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
    )
}

@Composable
fun AiReviewDialog(
    poiTitle: String,
    extracted: ExtractedPoi,
    /** For the POI open in the editor: the values go into its form, and there is no editor to open. */
    forEditor: Boolean = false,
    onSaveToPoi: (name: String?, website: String?, phone: String?, openingHours: String?) -> Unit,
    onOpenEditor: (name: String?, website: String?, phone: String?, openingHours: String?) -> Unit,
    onRetake: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(extracted) { mutableStateOf(extracted.name.orEmpty()) }
    var useName by remember(extracted) { mutableStateOf(!extracted.name.isNullOrBlank()) }

    var website by remember(extracted) { mutableStateOf(extracted.website.orEmpty()) }
    var useWebsite by remember(extracted) { mutableStateOf(!extracted.website.isNullOrBlank()) }

    var phone by remember(extracted) { mutableStateOf(extracted.phone.orEmpty()) }
    var usePhone by remember(extracted) { mutableStateOf(!extracted.phone.isNullOrBlank()) }

    var hours by remember(extracted) { mutableStateOf(extracted.openingHours.orEmpty()) }
    var useHours by remember(extracted) { mutableStateOf(!extracted.openingHours.isNullOrBlank()) }

    var showRawText by remember { mutableStateOf(false) }

    val parsedHoursRules = remember(hours) {
        if (hours.isBlank()) emptyList() else OpeningHours.parse(hours)
    }
    // Every rule, not just one: "Mo-Fr 09:00-18:00; 18h-22h le week-end" is not a clean value.
    val hasStructuredHours = parsedHoursRules.isNotEmpty() && parsedHoursRules.all { it is TimedRule }

    val selectedName = name.trim().takeIf { useName && it.isNotEmpty() }
    val selectedWebsite = website.trim().takeIf { useWebsite && it.isNotEmpty() }
    val selectedPhone = phone.trim().takeIf { usePhone && it.isNotEmpty() }
    val selectedHours = hours.trim().takeIf { useHours && it.isNotEmpty() }
    val anySelected = selectedName != null || selectedWebsite != null || selectedPhone != null || selectedHours != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Extracted for $poiTitle") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (extracted.isEmpty) {
                    Text(
                        "No name, website, phone, or opening hours were found. You can still type them below or retake the photo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ExtractedFieldRow(
                    checked = useName,
                    onCheckedChange = { useName = it },
                    label = "Name",
                    value = name,
                    onValueChange = { name = it; if (it.isNotBlank()) useName = true },
                )
                ExtractedFieldRow(
                    checked = useWebsite,
                    onCheckedChange = { useWebsite = it },
                    label = "Website",
                    value = website,
                    onValueChange = { website = it; if (it.isNotBlank()) useWebsite = true },
                )
                ExtractedFieldRow(
                    checked = usePhone,
                    onCheckedChange = { usePhone = it },
                    label = "Phone",
                    value = phone,
                    onValueChange = { phone = it; if (it.isNotBlank()) usePhone = true },
                )
                ExtractedFieldRow(
                    checked = useHours,
                    onCheckedChange = { useHours = it },
                    label = "Opening hours (OSM)",
                    value = hours,
                    onValueChange = { hours = it; if (it.isNotBlank()) useHours = true },
                    supportingText = when {
                        hours.isBlank() -> null
                        hasStructuredHours -> "Parsed cleanly as OpenStreetMap opening_hours."
                        else -> "Could not fully parse as weekday rules; review before saving."
                    },
                )
                if (!extracted.rawText.isNullOrBlank()) {
                    TextButton(onClick = { showRawText = !showRawText }) {
                        Text(if (showRawText) "Hide OCR text" else "Show OCR text")
                    }
                    if (showRawText) {
                        Text(
                            extracted.rawText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onRetake) { Text("Retake") }
                    if (!forEditor) {
                        TextButton(onClick = { onOpenEditor(selectedName, selectedWebsite, selectedPhone, selectedHours) }) {
                            Text("Open in editor")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveToPoi(selectedName, selectedWebsite, selectedPhone, selectedHours) },
                enabled = anySelected,
            ) {
                Text(if (forEditor) "Fill in" else "Save to POI")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ExtractedFieldRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    supportingText: String? = null,
) {
    val focusManager = LocalFocusManager.current
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Checkbox(
            checked = checked,
            // Ticking is not typing: the field that was being typed in is left, which takes the
            // keyboard away. A tap on a field brings it back.
            onCheckedChange = { focusManager.clearFocus(); onCheckedChange(it) },
            modifier = Modifier.padding(top = 6.dp),
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            supportingText = supportingText?.let { msg -> { Text(msg) } },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun AiErrorDialog(
    message: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Could not scan sign") },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(onClick = onRetry) { Text("Retry") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onOpenSettings) { Text("AI settings…") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private fun ImageProxy.toUprightBitmap(): Bitmap? {
    val buffer = planes.firstOrNull()?.buffer ?: return null
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return decoded
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated !== decoded) decoded.recycle()
    return rotated
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun Context.openSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    runCatching { startActivity(intent) }
}
