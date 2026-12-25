package com.example.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview as CameraPreview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.GcamConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// GcamCapturedPhoto is defined in CameraViewModel.kt (same package) so the
// capture list can live in ViewModel state and survive configuration changes.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val configs by viewModel.allConfigs.collectAsStateWithLifecycle()

    // --- Camera permission (manual; no auto-request before the rationale UI) ---
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    val requestPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        if (!granted) permissionDeniedOnce = true
    }
    // Re-check on resume (e.g. after returning from system Settings).
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cameraGranted =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Hoisted so the shutter (and flash toggling) can reach the bound use case.
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    LaunchedEffect(imageCapture, uiState.isFlashOn) {
        imageCapture?.flashMode =
            if (uiState.isFlashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
    }

    var selectedPhotoDetails by remember { mutableStateOf<GcamCapturedPhoto?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var pasteTextContent by remember { mutableStateOf("") }
    var showPresetDetailsDialog by remember { mutableStateOf<GcamConfig?>(null) }

    LaunchedEffect(uiState.showConfigManager) {
        if (uiState.showConfigManager) {
            viewModel.loadDiscoverableConfigs(context)
        }
    }

    // Close/clear the import dialog only after the ViewModel reports success,
    // so a validation error keeps the user's pasted text intact.
    LaunchedEffect(uiState.lastImportSuccessAt) {
        if (uiState.lastImportSuccessAt > 0L) {
            pasteTextContent = ""
            showImportDialog = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF090A0F))
    ) {
        if (cameraGranted) {
            // Real Viewfinder background
            CameraViewfinderContainer(
                uiState = uiState,
                onImageCaptureReady = { imageCapture = it },
                onCameraError = { message -> viewModel.showErrorMessage(message) },
                modifier = Modifier.fillMaxSize()
            )

            // Dynamic filter preview overlays to match selected config styles
            ViewfinderFilterOverlay(activeConfig = uiState.activeConfig)

            // Screen grid lines if enabled or standard aesthetic camera grid
            CameraGridOverlay()

            // Safe Area Edge Padding
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(16.dp)
            ) {
                // Top settings capsule (Quick Settings)
                GlassQuickSettingsCapsule(
                    uiState = uiState,
                    onToggleFlash = { viewModel.toggleFlash() },
                    onToggleHdr = { viewModel.toggleHdr() },
                    onOpenConfigs = { viewModel.showConfigManager(true) },
                    onOpenAdvanced = { viewModel.showAdvancedSettings(true) },
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Shutter, modes, config selector (Bottom panel)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Quick Config Chip Indicator
                    uiState.activeConfig?.let { config ->
                        GlassConfigIndicator(
                            config = config,
                            onClicked = { viewModel.showConfigManager(true) }
                        )
                    }

                    // Captured photos strip (state lives in the ViewModel)
                    if (uiState.capturedPhotos.isNotEmpty()) {
                        CapturedPhotosStrip(
                            photos = uiState.capturedPhotos,
                            onPhotoClicked = { selectedPhotoDetails = it }
                        )
                    }

                    // Mode Selector Row
                    ModeSelectorRow(
                        selectedMode = uiState.selectedMode,
                        onModeSelected = { viewModel.setMode(it) }
                    )

                    // Shutter Row with Options
                    ShutterControlRow(
                        uiState = uiState,
                        onCaptureClicked = {
                            if (!uiState.isProcessing) {
                                if (uiState.selectedMode == CameraMode.VIDEO) {
                                    viewModel.showErrorMessage("Video recording is not supported yet - switch to PHOTO or PRO GCAM to take a picture.")
                                } else {
                                    val capture = imageCapture
                                    if (capture == null) {
                                        viewModel.showErrorMessage("Camera is still starting. Please try again in a moment.")
                                    } else {
                                        val config = uiState.effectiveConfig
                                            ?: GcamConfig(name = "Standard Lens", description = "Standard processing")
                                        val style = when {
                                            config.colorProfile.contains("Leica", true) -> "Leica Vibrant"
                                            config.colorProfile.contains("Astro", true) -> "Night Sight"
                                            config.colorProfile.contains("Cinematic", true) -> "Cinematic Soft"
                                            else -> "Pixel Sharp"
                                        }
                                        takePhoto(
                                            context = context,
                                            imageCapture = capture,
                                            onStarted = { viewModel.onCaptureStarted() },
                                            onSaved = { savedUri ->
                                                viewModel.onCaptureFinished()
                                                viewModel.addCapturedPhoto(
                                                    GcamCapturedPhoto(
                                                        id = System.currentTimeMillis().toString(),
                                                        configName = config.name,
                                                        model = config.model,
                                                        iso = config.iso,
                                                        exposureTime = config.exposureTime,
                                                        sharpness = config.sharpness,
                                                        saturation = config.saturationMultiplier,
                                                        hdrFrames = config.hdrFrames,
                                                        timestamp = System.currentTimeMillis(),
                                                        photoStyle = style,
                                                        uri = savedUri
                                                    )
                                                )
                                            },
                                            onError = { message -> viewModel.onCaptureError(message) }
                                        )
                                    }
                                }
                            }
                        },
                        onOpenConfigs = { viewModel.showConfigManager(true) },
                        onOpenAdvanced = { viewModel.showAdvancedSettings(true) }
                    )
                }
            }

            // Floating Config Manager (Glassmorphic Bottom/Center Overlay Sheet)
            AnimatedVisibility(
                visible = uiState.showConfigManager,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                GlassConfigManagerOverlay(
                    configs = configs,
                    activeConfig = uiState.activeConfig,
                    discoverableConfigs = uiState.discoverableConfigs,
                    isLoadingDiscoverableConfigs = uiState.isLoadingDiscoverableConfigs,
                    onClose = { viewModel.showConfigManager(false) },
                    onSelectConfig = { viewModel.selectConfig(it) },
                    onImportClicked = { showImportDialog = true },
                    onDeleteConfig = { viewModel.deleteConfig(it) },
                    onViewInfo = { showPresetDetailsDialog = it },
                    onImportDiscoverableConfig = { viewModel.importDiscoverableConfig(it) }
                )
            }

            // Floating Advanced Adjustments Panel (Glassmorphic Left/Right Overlay Sheet)
            AnimatedVisibility(
                visible = uiState.showAdvancedSettings,
                enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                GlassAdvancedSettingsOverlay(
                    uiState = uiState,
                    onClose = { viewModel.showAdvancedSettings(false) },
                    onIsoChanged = { viewModel.setManualIso(it) },
                    onExposureChanged = { viewModel.setManualExposure(it) },
                    onFocusChanged = { viewModel.setManualFocus(it) },
                    onSharpnessChanged = { viewModel.setManualSharpness(it) },
                    onSaturationChanged = { viewModel.setManualSaturation(it) }
                )
            }

            // Multi-Frame Capture Processing Modal Overlay
            AnimatedVisibility(
                visible = uiState.isProcessing,
                enter = fadeIn() + scaleIn(initialScale = 0.9f),
                exit = fadeOut() + scaleOut(targetScale = 0.9f)
            ) {
                GcamProcessingDialog(
                    message = uiState.processingMessage,
                    progress = uiState.processingProgress,
                    hdrFrames = uiState.activeConfig?.hdrFrames ?: 12
                )
            }

            // Error or Toast bar
            uiState.errorMessage?.let { error ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = 100.dp, start = 24.dp, end = 24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xE6E50914))
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Error, contentDescription = "Error", tint = Color.White)
                        Text(
                            text = error,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.clearErrorMessage() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color.White)
                        }
                    }
                }
            }

        } else {
            // Permission Request UI (Polished Glass slate)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    cornerRadius = 24.dp
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(Color(0x15FFFFFF))
                                .border(1.dp, Color(0x33FFFFFF), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoCamera,
                                contentDescription = "Camera Required",
                                tint = Color(0xFF00E5FF),
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        Text(
                            text = "Access Camera Frame",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "To overlay raw Libpatcher controls, view configurations in real-time, and parse Custom .gcamx settings, the application requires local camera stream authorizations.",
                            fontSize = 14.sp,
                            color = Color(0xCCFFFFFF),
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Button(
                            onClick = {
                                requestPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E5FF),
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("authorize_camera_button")
                        ) {
                            Text(
                                "Authorize Camera Feed",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (permissionDeniedOnce) {
                            Text(
                                text = "Camera access was denied. If Android stopped asking, enable it manually in system settings.",
                                fontSize = 12.sp,
                                color = Color(0x99FFFFFF),
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("open_settings_button")
                            ) {
                                Text("Open App Settings", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // Selected Photo Fullscreen Details Overlay Dialog
        selectedPhotoDetails?.let { photo ->
            Dialog(onDismissRequest = { selectedPhotoDetails = null }) {
                GcamPhotoViewerDialog(
                    photo = photo,
                    onClose = { selectedPhotoDetails = null }
                )
            }
        }

        // Preset Details Dialog
        showPresetDetailsDialog?.let { config ->
            Dialog(onDismissRequest = { showPresetDetailsDialog = null }) {
                GcamConfigDetailsDialog(
                    config = config,
                    onClose = { showPresetDetailsDialog = null }
                )
            }
        }

        // Import Custom .gcamx Dialog Box (Pasting/Uploading JSON code)
        if (showImportDialog) {
            Dialog(onDismissRequest = { showImportDialog = false }) {
                GcamImportDialog(
                    pasteTextContent = pasteTextContent,
                    onTextChanged = { pasteTextContent = it },
                    onCancel = { showImportDialog = false },
                    onImport = { viewModel.importConfigFromJson(pasteTextContent) },
                    errorMessage = uiState.errorMessage
                )
            }
        }
    }
}

// Fullscreen Camera Viewfinder
@Composable
fun CameraViewfinderContainer(
    uiState: CameraUiState,
    onImageCaptureReady: (ImageCapture?) -> Unit = {},
    onCameraError: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val latestOnReady = rememberUpdatedState(onImageCaptureReady)
    val latestOnError = rememberUpdatedState(onCameraError)

    DisposableEffect(lifecycleOwner, cameraProviderFuture) {
        onDispose {
            if (cameraProviderFuture.isDone) {
                runCatching { cameraProviderFuture.get().unbindAll() }
            }
            latestOnReady.value(null)
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val executor = ContextCompat.getMainExecutor(ctx)
            cameraProviderFuture.addListener({
                try {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = CameraPreview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    val selectors = listOf(
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    )
                    var bound = false
                    var lastError: Exception? = null
                    for (selector in selectors) {
                        try {
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                preview,
                                capture
                            )
                            bound = true
                            break
                        } catch (e: Exception) {
                            lastError = e
                            Log.w("GlassCameraView", "Binding with $selector failed, trying next", e)
                        }
                    }
                    if (bound) {
                        latestOnReady.value(capture)
                    } else {
                        Log.e("GlassCameraView", "Binding failed on all cameras", lastError)
                        latestOnReady.value(null)
                        latestOnError.value("No usable camera found on this device.")
                    }
                } catch (e: Exception) {
                    Log.e("GlassCameraView", "Camera provider failed", e)
                    latestOnReady.value(null)
                    latestOnError.value("Camera failed to start: ${e.message}")
                }
            }, executor)
            previewView
        },
        modifier = modifier
    )
}

/**
 * Takes a real photo with [imageCapture] and saves it to
 * Pictures/GlassCam (MediaStore on API 29+, app-specific Pictures before).
 */
private fun takePhoto(
    context: Context,
    imageCapture: ImageCapture,
    onStarted: () -> Unit,
    onSaved: (String?) -> Unit,
    onError: (String) -> Unit
) {
    onStarted()
    val timestamp = System.currentTimeMillis()
    val fileName = "glasscam_$timestamp.jpg"

    var legacyFile: File? = null
    val outputOptions: ImageCapture.OutputFileOptions =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GlassCam")
            }
            ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ).build()
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            File(dir, fileName).also { legacyFile = it }
            ImageCapture.OutputFileOptions.Builder(File(dir, fileName)).build()
        }

    imageCapture.takePicture(
        outputOptions,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val savedUri = output.savedUri?.toString()
                    ?: legacyFile?.let { Uri.fromFile(it).toString() }
                onSaved(savedUri)
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e("GlassCameraView", "Capture failed", exception)
                onError("Photo capture failed: ${exception.message}")
            }
        }
    )
}

/** Loads (down-sampled) bitmaps for captured photos; null while loading/on failure. */
@Composable
private fun rememberCapturedBitmap(uriString: String?, requestedSize: Int): Bitmap? {
    val context = LocalContext.current
    var bitmap by remember(uriString, requestedSize) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uriString, requestedSize) {
        bitmap = if (uriString.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeSampledBitmap(context, uriString, requestedSize) }
        }
    }
    return bitmap
}

private fun decodeSampledBitmap(context: Context, uriString: String, requestedSize: Int): Bitmap? {
    return try {
        val uri = Uri.parse(uriString)
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= requestedSize &&
            bounds.outHeight / (sampleSize * 2) >= requestedSize
        ) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        Log.w("GlassCameraView", "Could not decode captured photo", e)
        null
    }
}

// Viewfinder tint/filter simulation overlay
@Composable
fun ViewfinderFilterOverlay(activeConfig: GcamConfig?) {
    if (activeConfig == null) return

    val tintColor = when {
        activeConfig.colorProfile.contains("Leica", true) -> Color(0x15FF3B30) // Subtle Leica warmth/redness tint
        activeConfig.colorProfile.contains("Astro", true) -> Color(0x200055FF) // Cool Astro blues
        activeConfig.colorProfile.contains("Cinematic", true) -> Color(0x1FDD9933) // Cinematic amber
        else -> Color(0x0500FFCC) // Default slight neutral cool tint
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(tintColor, Color(0x30000000)),
                    center = Offset.Unspecified,
                    radius = 2000f
                )
            )
    )
}

// Static Grid lines
@Composable
fun CameraGridOverlay() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        
        // 3x3 Grid lines with beautiful dashed translucent lines
        val strokeWidth = 1.dp.toPx()
        val gridColor = Color(0x25FFFFFF)
        
        // Vertical lines
        drawLine(
            color = gridColor,
            start = Offset(width / 3f, 0f),
            end = Offset(width / 3f, height),
            strokeWidth = strokeWidth
        )
        drawLine(
            color = gridColor,
            start = Offset(width * 2f / 3f, 0f),
            end = Offset(width * 2f / 3f, height),
            strokeWidth = strokeWidth
        )
        
        // Horizontal lines
        drawLine(
            color = gridColor,
            start = Offset(0f, height / 3f),
            end = Offset(width, height / 3f),
            strokeWidth = strokeWidth
        )
        drawLine(
            color = gridColor,
            start = Offset(0f, height * 2f / 3f),
            end = Offset(width, height * 2f / 3f),
            strokeWidth = strokeWidth
        )
    }
}

// Top settings capsule bar (Quick Settings Capsule)
@Composable
fun GlassQuickSettingsCapsule(
    uiState: CameraUiState,
    onToggleFlash: () -> Unit,
    onToggleHdr: () -> Unit,
    onOpenConfigs: () -> Unit,
    onOpenAdvanced: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(Color(0x5012131C))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0x35FFFFFF), Color(0x0CFFFFFF))
                ),
                shape = RoundedCornerShape(32.dp)
            )
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Flash Toggle
            IconButton(
                onClick = onToggleFlash,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (uiState.isFlashOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = "Toggle Flash",
                    tint = if (uiState.isFlashOn) Color(0xFFFFD700) else Color(0xB3FFFFFF),
                    modifier = Modifier.size(18.dp)
                )
            }

            // Separator
            Box(modifier = Modifier.size(1.dp, 16.dp).background(Color(0x2BFFFFFF)))

            // HDR Status
            IconButton(
                onClick = onToggleHdr,
                modifier = Modifier.size(36.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.isHdrOn) Icons.Default.HdrOn else Icons.Default.HdrOff,
                        contentDescription = "Toggle HDR",
                        tint = if (uiState.isHdrOn) Color(0xFF00E5FF) else Color(0xB3FFFFFF),
                        modifier = Modifier.size(18.dp)
                    )
                    if (uiState.isHdrOn) {
                        Text(
                            text = "+",
                            color = Color(0xFF00E5FF),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Separator
            Box(modifier = Modifier.size(1.dp, 16.dp).background(Color(0x2BFFFFFF)))

            // Config manager icon shortcut
            IconButton(
                onClick = onOpenConfigs,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SettingsInputComponent,
                    contentDescription = "Open Config Manager",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Separator
            Box(modifier = Modifier.size(1.dp, 16.dp).background(Color(0x2BFFFFFF)))

            // Advanced slider icon shortcut
            IconButton(
                onClick = onOpenAdvanced,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Open Manual Tuning",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// Quick Active Config Indicator badge
@Composable
fun GlassConfigIndicator(
    config: GcamConfig,
    onClicked: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x750A0B10))
            .border(1.dp, Color(0x20FFFFFF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClicked)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Camera,
                contentDescription = "Config Indicator",
                tint = if (config.isPreset) Color(0xFF00E5FF) else Color(0xFFFFD700),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "${config.name} (${config.model})",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = "Expand",
                tint = Color(0x80FFFFFF),
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

// Simulated Captured photo list strip
@Composable
fun CapturedPhotosStrip(
    photos: List<GcamCapturedPhoto>,
    onPhotoClicked: (GcamCapturedPhoto) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(photos, key = { it.id }) { photo ->
            val thumbnail = rememberCapturedBitmap(photo.uri, 200)
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x33FFFFFF))
                    .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(8.dp))
                    .clickable { onPhotoClicked(photo) }
            ) {
                // Generate a beautiful procedural glass-morphic camera placeholder based on Style
                val styleGradient = when (photo.photoStyle) {
                    "Leica Vibrant" -> Brush.verticalGradient(listOf(Color(0xFFFF3333), Color(0xFF550000)))
                    "Night Sight" -> Brush.verticalGradient(listOf(Color(0xFF0066FF), Color(0xFF001133)))
                    "Cinematic Soft" -> Brush.verticalGradient(listOf(Color(0xFFFFAA00), Color(0xFF331100)))
                    else -> Brush.verticalGradient(listOf(Color(0xFF00FFCC), Color(0xFF003322)))
                }
                
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(styleGradient)
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Photo,
                            contentDescription = "Simulated Photo",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = photo.exposureTime,
                            fontSize = 8.sp,
                            color = Color(0xCCFFFFFF),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Captured photo",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}

// Custom horizontal camera modes slider
@Composable
fun ModeSelectorRow(
    selectedMode: CameraMode,
    onModeSelected: (CameraMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMode.values().forEach { mode ->
            val isSelected = selectedMode == mode
            val modeName = when (mode) {
                CameraMode.PHOTO -> "PHOTO"
                CameraMode.PORTRAIT -> "PORTRAIT"
                CameraMode.VIDEO -> "VIDEO"
                CameraMode.PRO_GCAM -> "PRO GCAM"
            }
            
            Text(
                text = modeName,
                color = if (isSelected) Color(0xFF00E5FF) else Color(0x66FFFFFF),
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                letterSpacing = 1.sp,
                modifier = Modifier
                    .semantics { selected = isSelected }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = modeName,
                        role = Role.RadioButton,
                        onClick = { onModeSelected(mode) }
                    )
                    .padding(8.dp)
                    .testTag("mode_${mode.name.lowercase()}")
            )
        }
    }
}

// Bottom Shutter control row
@Composable
fun ShutterControlRow(
    uiState: CameraUiState,
    onCaptureClicked: () -> Unit,
    onOpenConfigs: () -> Unit,
    onOpenAdvanced: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp, start = 32.dp, end = 32.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Shortcut: Config Manager trigger
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(Color(0x3012131A))
                .border(1.dp, Color(0x20FFFFFF), CircleShape)
                .clickable(onClickLabel = "Open config manager", role = Role.Button) { onOpenConfigs() }
                .testTag("config_manager_shutter_shortcut"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = "Loaded Configs",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }

        // Center: Shutter trigger button
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Color(0x10FFFFFF))
                .border(2.dp, Color(0x40FFFFFF), CircleShape)
                .padding(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFFE2EAF4)),
                        )
                    )
                    .clickable(onClickLabel = "Take photo", role = Role.Button) { onCaptureClicked() }
                    .testTag("shutter_button"),
                contentAlignment = Alignment.Center
            ) {
                // Inner shutter core
                Icon(
                    imageVector = Icons.Default.Camera,
                    contentDescription = "Capture Shutter Icon",
                    tint = Color(0xFF1A1C24),
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        // Right Shortcut: Advanced settings slider trigger
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(Color(0x3012131A))
                .border(1.dp, Color(0x20FFFFFF), CircleShape)
                .clickable(onClickLabel = "Open manual tuning", role = Role.Button) { onOpenAdvanced() }
                .testTag("advanced_settings_shutter_shortcut"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "Settings Tuning",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// Config manager floating overlay
@Composable
fun GlassConfigManagerOverlay(
    configs: List<GcamConfig>,
    activeConfig: GcamConfig?,
    discoverableConfigs: List<GcamConfig>,
    isLoadingDiscoverableConfigs: Boolean = false,
    onClose: () -> Unit,
    onSelectConfig: (GcamConfig) -> Unit,
    onImportClicked: () -> Unit,
    onDeleteConfig: (GcamConfig) -> Unit,
    onViewInfo: (GcamConfig) -> Unit,
    onImportDiscoverableConfig: (GcamConfig) -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) } // 0 = Active, 1 = Discover .gcamx

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x7F04050A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            ),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.75f)
                .clickable(enabled = false, onClick = {}), // Prevent closing when tapping card itself
            cornerRadius = 24.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Configs",
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Gcam Configs Manager",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color(0x20FFFFFF), CircleShape)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }

                // Segmented Tab Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x10FFFFFF))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val tabs = listOf("Active Profiles", "Discover .gcamx")
                    tabs.forEachIndexed { index, label ->
                        val isSelected = selectedTab == index
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0x25FFFFFF) else Color.Transparent)
                                .clickable { selectedTab = index }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) Color.White else Color(0x99FFFFFF),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (selectedTab == 0) {
                    // TAB 1: ACTIVE INSTALLED PROFILES
                    Text(
                        text = "Select an existing premium preset or load a custom .gcamx configuration profile containing specific Libpatcher multipliers, color curves, and frame merge limits.",
                        fontSize = 11.sp,
                        color = Color(0xA8FFFFFF),
                        lineHeight = 16.sp
                    )

                    // Import trigger button
                    Button(
                        onClick = onImportClicked,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .testTag("import_gcamx_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0x1AFFFFFF),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0x20FFFFFF))
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Import", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste / Import Custom .gcamx", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    // Scrollable configurations list
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(configs) { config ->
                            val isSelected = activeConfig?.id == config.id
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) Color(0x1F00E5FF) else Color(0x0AFFFFFF))
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color(0xFF00E5FF) else Color(0x10FFFFFF),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onSelectConfig(config) }
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = config.name,
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (config.isPreset) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x2200E5FF))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        "PRESET",
                                                        color = Color(0xFF00E5FF),
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = config.description,
                                            color = Color(0xB3FFFFFF),
                                            fontSize = 11.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            lineHeight = 15.sp
                                        )
                                    }
                                    
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        // Settings View Shortcut
                                        IconButton(
                                            onClick = { onViewInfo(config) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Info,
                                                contentDescription = "Details",
                                                tint = Color(0x90FFFFFF),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        // Delete if custom config
                                        if (!config.isPreset) {
                                            IconButton(
                                                onClick = { onDeleteConfig(config) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.DeleteOutline,
                                                    contentDescription = "Delete",
                                                    tint = Color(0xFFE50914),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // TAB 2: DISCOVER EXTERNAL GCAMX FILES
                    Text(
                        text = "The following camera profiles are discoverable external .gcamx config files physically located on this device's storage assets. Tap 'Import File' to load them into your local database.",
                        fontSize = 11.sp,
                        color = Color(0xA8FFFFFF),
                        lineHeight = 16.sp
                    )

                    if (discoverableConfigs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isLoadingDiscoverableConfigs) "Scanning assets for configuration files..." else "No bundled .gcamx files found.",
                                color = Color(0x66FFFFFF),
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(discoverableConfigs) { fileConfig ->
                                val isAlreadyImported = configs.any { it.name == fileConfig.name }
                                val isActive = activeConfig?.name == fileConfig.name

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isActive) Color(0x1F00E5FF) else Color(0x0AFFFFFF))
                                        .border(
                                            width = 1.dp,
                                            color = if (isActive) Color(0xFF00E5FF) else Color(0x10FFFFFF),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .padding(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = fileConfig.name,
                                                    color = Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x15FFFFFF))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        ".GCAMX FILE",
                                                        color = Color(0xCCFFFFFF),
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = fileConfig.description,
                                                color = Color(0xB3FFFFFF),
                                                fontSize = 11.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                lineHeight = 15.sp
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            
                                            // Tech spec badges
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x1000E5FF))
                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        "HDR+ ${fileConfig.hdrFrames}f",
                                                        color = Color(0xFF00E5FF),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x0FFFFFFF))
                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        "Sharp: ${fileConfig.sharpness}x",
                                                        color = Color(0xCCFFFFFF),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(0x0FFFFFFF))
                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        fileConfig.colorProfile,
                                                        color = Color(0xCCFFFFFF),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        if (isAlreadyImported) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0x1A00E5FF))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Imported",
                                                    tint = Color(0xFF00E5FF),
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = "Loaded",
                                                    color = Color(0xFF00E5FF),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        } else {
                                            Button(
                                                onClick = { onImportDiscoverableConfig(fileConfig) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color(0xFF00E5FF),
                                                    contentColor = Color.Black
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("Import File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Glassmorphic slider component
@Composable
fun GlassSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueDisplay: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color(0xCCFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(valueDisplay, color = Color(0xFF00E5FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                activeTrackColor = Color(0xFF00E5FF),
                inactiveTrackColor = Color(0x25FFFFFF),
                thumbColor = Color.White
            ),
            modifier = Modifier.height(24.dp)
        )
    }
}

// Glass advanced parameters sheet
@Composable
fun GlassAdvancedSettingsOverlay(
    uiState: CameraUiState,
    onClose: () -> Unit,
    onIsoChanged: (Int) -> Unit,
    onExposureChanged: (String) -> Unit,
    onFocusChanged: (Float) -> Unit,
    onSharpnessChanged: (Float) -> Unit,
    onSaturationChanged: (Float) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x7F04050A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .fillMaxHeight(0.9f)
                .clickable(enabled = false, onClick = {}),
            cornerRadius = 24.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Tuning",
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Manual Libpatcher",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color(0x20FFFFFF), CircleShape)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }

                Text(
                    text = "Override the active `.gcamx` configuration variables directly. Real-time changes simulate lens processing multipliers.",
                    fontSize = 11.sp,
                    color = Color(0x80FFFFFF),
                    lineHeight = 16.sp
                )

                Divider(color = Color(0x15FFFFFF), thickness = 1.dp)

                // Scrollable Settings Block
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // 1. ISO slider
                    GlassSlider(
                        label = "Sensor Sensitivity (ISO)",
                        value = uiState.manualIso.toFloat(),
                        onValueChange = { onIsoChanged(it.toInt()) },
                        valueRange = 0f..6400f,
                        valueDisplay = if (uiState.manualIso == 0) "Auto" else "ISO ${uiState.manualIso}"
                    )

                    // 2. Exposure time representations
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Shutter Exposure Speed", color = Color(0xCCFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("Auto", "1/500s", "1/125s", "1/30s", "1.0s").forEach { exp ->
                                val isSelected = uiState.manualExposure == exp
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) Color(0x3300E5FF) else Color(0x0AFFFFFF))
                                        .border(1.dp, if (isSelected) Color(0xFF00E5FF) else Color(0x15FFFFFF), RoundedCornerShape(8.dp))
                                        .clickable { onExposureChanged(exp) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(exp, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // 3. Focus Distance slider
                    GlassSlider(
                        label = "Lens Focus Distance",
                        value = uiState.manualFocus,
                        onValueChange = onFocusChanged,
                        valueRange = 0.0f..1.0f,
                        valueDisplay = when (uiState.manualFocus) {
                            1.0f -> "Infinity (Auto)"
                            0.0f -> "Macro (0.0cm)"
                            else -> String.format(Locale.US, "%.2f m", uiState.manualFocus * 5)
                        }
                    )

                    Divider(color = Color(0x15FFFFFF), thickness = 1.dp)
                    Text("GCam Libpatcher Overrides", color = Color(0xFF00E5FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)

                    // 4. Sharpness multiplier
                    GlassSlider(
                        label = "Sharpness Micro-Contrast",
                        value = uiState.manualSharpness,
                        onValueChange = onSharpnessChanged,
                        valueRange = 0.5f..2.0f,
                        valueDisplay = String.format(Locale.US, "%.2fx", uiState.manualSharpness)
                    )

                    // 5. Saturation Multiplier
                    GlassSlider(
                        label = "Chroma Saturation Index",
                        value = uiState.manualSaturation,
                        onValueChange = onSaturationChanged,
                        valueRange = 0.5f..2.0f,
                        valueDisplay = String.format(Locale.US, "%.2fx", uiState.manualSaturation)
                    )
                }

                // Reset config parameters button
                Button(
                    onClick = {
                        uiState.activeConfig?.let {
                            onIsoChanged(it.iso)
                            onExposureChanged(it.exposureTime)
                            onFocusChanged(it.focusDistance)
                            onSharpnessChanged(it.sharpness)
                            onSaturationChanged(it.saturationMultiplier)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0x1E00E5FF), contentColor = Color(0xFF00E5FF)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Revert Manual Edits to Active Config", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// Processing dialog (Multi-frame engine simulation)
@Composable
fun GcamProcessingDialog(
    message: String,
    progress: Float,
    hdrFrames: Int
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99030408))
            .clickable(enabled = false, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .wrapContentHeight(),
            cornerRadius = 24.dp
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                // Circular loading spinner with pulsing effect
                Box(
                    modifier = Modifier.size(90.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        progress = progress,
                        modifier = Modifier.size(80.dp),
                        color = Color(0xFF00E5FF),
                        strokeWidth = 4.dp,
                        trackColor = Color(0x1AFFFFFF)
                    )
                    
                    Icon(
                        imageVector = Icons.Default.Cyclone,
                        contentDescription = "GCam HDR+ Engine",
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier
                            .size(36.dp)
                            .rotate(progress * 360f)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Gcam HDR+ Processing",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        "Integrating $hdrFrames sequential Raw frames into 1 perfect exposure.",
                        fontSize = 11.sp,
                        color = Color(0x80FFFFFF),
                        textAlign = TextAlign.Center
                    )
                }

                // Dynamic progress logs
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x10FFFFFF))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = message,
                        color = Color(0xCCFFFFFF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center
                    )
                }

                // Progress Bar representation
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = Color(0xFF00E5FF),
                    trackColor = Color(0x15FFFFFF)
                )
            }
        }
    }
}

// Config details dialog
@Composable
fun GcamConfigDetailsDialog(
    config: GcamConfig,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .wrapContentHeight()
                .clickable(enabled = false, onClick = {}),
            cornerRadius = 24.dp
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Info, contentDescription = "Info", tint = Color(0xFF00E5FF), modifier = Modifier.size(24.dp))
                        Text(config.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(32.dp).background(Color(0x20FFFFFF), CircleShape)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }

                Text(config.description, color = Color(0xCCFFFFFF), fontSize = 12.sp, lineHeight = 18.sp)

                Divider(color = Color(0x15FFFFFF))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Technical Libpatcher Parameters", color = Color(0x80FFFFFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    
                    val params = listOf(
                        "Camera Sensor Model" to config.model,
                        "Color Profile Space" to config.colorProfile,
                        "Base ISO Target" to if (config.iso == 0) "Auto" else config.iso.toString(),
                        "Exposure Shutter" to config.exposureTime,
                        "Sharpness Multiplier" to "${config.sharpness}x",
                        "Chroma Noise Filter" to "${config.noiseReduction}x",
                        "Saturation Level" to "${config.saturationMultiplier}x",
                        "Contrast Multiplier" to "${config.contrastMultiplier}x",
                        "HDR Frame Count" to "${config.hdrFrames} frames"
                    )

                    params.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = Color(0x80FFFFFF), fontSize = 11.sp)
                            Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

// Fullscreen photo viewer dialogue with EXIF details parsed
@Composable
fun GcamPhotoViewerDialog(
    photo: GcamCapturedPhoto,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.85f)
                .clickable(enabled = false, onClick = {}),
            cornerRadius = 24.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Capture Details", color = Color(0x80FFFFFF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(photo.configName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(32.dp).background(Color(0x20FFFFFF), CircleShape)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }

                // Procedural image preview block reflecting style
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, Color(0x20FFFFFF), RoundedCornerShape(12.dp))
                ) {
                    val styleGradient = when (photo.photoStyle) {
                        "Leica Vibrant" -> Brush.verticalGradient(listOf(Color(0xFFFF3333), Color(0xFF1F0000)))
                        "Night Sight" -> Brush.verticalGradient(listOf(Color(0xFF0055FF), Color(0xFF000511)))
                        "Cinematic Soft" -> Brush.verticalGradient(listOf(Color(0xFFFFAA00), Color(0xFF1A0A00)))
                        else -> Brush.verticalGradient(listOf(Color(0xFF00FFCC), Color(0xFF001A10)))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(styleGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Camera,
                                contentDescription = "Simulated Capture",
                                tint = Color.White,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                "${photo.photoStyle} capture",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "Saved to Pictures/GlassCam",
                                color = Color(0x80FFFFFF),
                                fontSize = 10.sp
                            )
                        }
                        
                        // Leica/Watermark aesthetic tag at bottom
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0x900A0B10))
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = photo.model.uppercase(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Box(modifier = Modifier.size(4.dp).background(Color.Red, CircleShape))
                                Text(
                                    text = "HDR+ MERGED (LMC)",
                                    color = Color(0xFF00E5FF),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                    val viewerBitmap = rememberCapturedBitmap(photo.uri, 1200)
                    if (viewerBitmap != null) {
                        Image(
                            bitmap = viewerBitmap.asImageBitmap(),
                            contentDescription = "Captured photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                }

                // Gcam EXIF parsed card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x10FFFFFF))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "GCAM LIBPATCHER METADATA (EXIF)",
                            color = Color(0xFF00E5FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        
                        val exifData = listOf(
                            "Hardware Sensor" to photo.model,
                            "Exposure ISO" to if (photo.iso == 0) "ISO Auto" else "ISO ${photo.iso}",
                            "Shutter Speed" to photo.exposureTime,
                            "Merged RAW Frames" to "${photo.hdrFrames} frames",
                            "Libpatcher Sharpness" to "${photo.sharpness}x",
                            "Libpatcher Saturation" to "${photo.saturation}x",
                            "Integration Time" to "${(photo.timestamp % 10000)}ms"
                        )

                        exifData.forEach { (label, valStr) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, color = Color(0x80FFFFFF), fontSize = 11.sp)
                                Text(valStr, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Custom Glass Import Dialog Box (Pastes JSON text)
@Composable
fun GcamImportDialog(
    pasteTextContent: String,
    onTextChanged: (String) -> Unit,
    onCancel: () -> Unit,
    onImport: () -> Unit,
    errorMessage: String? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onCancel),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight()
                .clickable(enabled = false, onClick = {}),
            cornerRadius = 24.dp
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Input, contentDescription = "Import", tint = Color(0xFF00E5FF), modifier = Modifier.size(24.dp))
                        Text("Paste .gcamx Profile", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(32.dp).background(Color(0x20FFFFFF), CircleShape)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }

                Text(
                    text = "Input or paste a GlassCam .gcamx profile in JSON format (see README for the schema). Invalid values are rejected with an explanation below - your text is kept so you can fix it.",
                    color = Color(0x80FFFFFF),
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF6B6B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 15.sp
                    )
                }

                // Paste field text box
                OutlinedTextField(
                    value = pasteTextContent,
                    onValueChange = onTextChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .testTag("gcamx_paste_field"),
                    textStyle = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color.White),
                    placeholder = {
                        Text(
                            text = """{
  "name": "LMC Cinematic V3",
  "description": "Cinema warm grading profile.",
  "model": "Sony IMX989",
  "colorProfile": "Cinematic Soft",
  "iso": 200,
  "exposureTime": "1/125s",
  "sharpness": 1.25,
  "noiseReduction": 1.35,
  "saturationMultiplier": 1.15,
  "contrastMultiplier": 1.0,
  "hdrFrames": 16
}""",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0x4DFFFFFF)
                        )
                    },
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedPlaceholderColor = Color(0x4DFFFFFF),
                        unfocusedPlaceholderColor = Color(0x4DFFFFFF),
                        focusedIndicatorColor = Color(0xFF00E5FF),
                        unfocusedIndicatorColor = Color(0x33FFFFFF),
                        cursorColor = Color(0xFF00E5FF),
                        focusedContainerColor = Color(0x0AFFFFFF),
                        unfocusedContainerColor = Color(0x0AFFFFFF)
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                // Actions row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x15FFFFFF), contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = onImport,
                        enabled = pasteTextContent.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("submit_import_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00E5FF),
                            contentColor = Color.Black,
                            disabledContainerColor = Color(0x3300E5FF),
                            disabledContentColor = Color(0x4DFFFFFF)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Import & Apply", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// Glass Card reusable layout
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(0xD90E1119)) // Beautiful frosted-dark base
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0x33FFFFFF), Color(0x05FFFFFF))
                ),
                shape = RoundedCornerShape(cornerRadius)
            )
            .padding(20.dp),
        content = content
    )
}
