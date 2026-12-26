package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import android.view.Surface as AndroidSurface
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.NormalizedPoint
import com.example.model.QuadCorners
import com.example.model.ScanMode
import com.example.processing.EdgeDetector
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.SnapBackground
import com.example.ui.theme.SnapGradientBrush
import com.example.ui.theme.SnapOutline
import com.example.ui.theme.SnapPrimary
import com.example.ui.theme.SnapPrimaryContainer
import com.example.ui.theme.SnapPrimaryDeep
import com.example.ui.theme.SnapSecondary
import com.example.ui.theme.SnapSecondaryContainer
import com.example.ui.theme.SnapSecondaryDeep
import com.example.ui.theme.SnapSurface
import com.example.ui.theme.SnapTextMuted
import com.example.ui.theme.SnapTextPrimary
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

@Composable
fun ScannerScreen(
    scanMode: ScanMode,
    hasIdFrontCaptured: Boolean,
    capturedCount: Int,
    initialConfirmCrop: Boolean,
    initialAutoCapture: Boolean,
    onConfirmCropChanged: (Boolean) -> Unit,
    onAutoCaptureChanged: (Boolean) -> Unit,
    onModeChange: (ScanMode) -> Unit,
    onCreateCaptureFile: () -> File,
    onPhotoCaptured: (String, QuadCorners?, Boolean, Boolean) -> Unit,
    onGalleryPicked: (List<android.net.Uri>) -> Unit,
    onContinueToEditor: () -> Unit,
    onBack: () -> Unit,
    onError: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var flashOn by remember { mutableStateOf(false) }
    var autoProcess by remember { mutableStateOf(true) }
    var confirmCrop by remember(initialConfirmCrop) { mutableStateOf(initialConfirmCrop) }
    var autoCapture by remember(initialAutoCapture) { mutableStateOf(initialAutoCapture) }
    var isCapturing by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }

    // Live OpenCV/Kotlin edge detection state
    var liveCorners by remember { mutableStateOf<QuadCorners?>(null) }
    var edgeLocked by remember { mutableStateOf(false) }
    var frameWidth by remember { mutableIntStateOf(0) }
    var frameHeight by remember { mutableIntStateOf(0) }
    val currentScanMode by rememberUpdatedState(scanMode)

    // Auto-capture stability progress (0f..1f)
    var stabilityProgress by remember { mutableFloatStateOf(0f) }
    var lastStableQuad by remember { mutableStateOf<QuadCorners?>(null) }
    var stableSinceMs by remember { mutableStateOf(0L) }

    // Tap-to-focus indicator state
    var focusTapPos by remember { mutableStateOf<Offset?>(null) }
    var focusTriggerId by remember { mutableIntStateOf(0) }

    // Real sensor tilt/level indicator (via DisplayManager rotation)
    var tiltX by remember { mutableFloatStateOf(0f) }
    var tiltY by remember { mutableFloatStateOf(0f) }
    val isLevel = abs(tiltX) < 0.16f && abs(tiltY) < 0.16f

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val displayManager = context.getSystemService(DisplayManager::class.java)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rot = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: AndroidSurface.ROTATION_0
                val rawX = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val rawY = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
                val (rx, ry) = when (rot) {
                    AndroidSurface.ROTATION_90 -> -rawY to rawX
                    AndroidSurface.ROTATION_180 -> -rawX to -rawY
                    AndroidSurface.ROTATION_270 -> rawY to -rawX
                    else -> rawX to rawY
                }
                // Gentle low-pass smoothing
                tiltX = tiltX * 0.78f + rx * 0.22f
                tiltY = tiltY * 0.78f + ry * 0.22f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensorManager != null && sensor != null) {
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            sensorManager?.unregisterListener(listener)
        }
    }

    LaunchedEffect(focusTriggerId) {
        if (focusTapPos != null) {
            delay(1100)
            focusTapPos = null
        }
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val imageAnalysis = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
    }

    fun triggerCapture() {
        if (isCapturing) return
        isCapturing = true
        stabilityProgress = 0f
        stableSinceMs = 0L
        val snapshotCorners = if (scanMode == ScanMode.DOCUMENT && edgeLocked) liveCorners else null
        val snapshotAuto = autoProcess
        val snapshotConfirm = confirmCrop
        val file = onCreateCaptureFile()
        val opts = ImageCapture.OutputFileOptions.Builder(file).build()
        imageCapture.takePicture(
            opts,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    onPhotoCaptured(file.absolutePath, snapshotCorners, snapshotAuto, snapshotConfirm)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    onError("تعذر التقاط الصورة، حاول مرة أخرى")
                }
            }
        )
    }

    val latestAutoCapture by rememberUpdatedState(autoCapture)
    val latestIsCapturing by rememberUpdatedState(isCapturing)

    // Auto-capture countdown loop when paper stays steadily locked for ~1.1s
    LaunchedEffect(edgeLocked, liveCorners, autoCapture, scanMode) {
        if (!autoCapture || !edgeLocked || scanMode != ScanMode.DOCUMENT || isCapturing || liveCorners == null) {
            stabilityProgress = 0f
            stableSinceMs = 0L
            lastStableQuad = null
            return@LaunchedEffect
        }
        val quad = liveCorners ?: return@LaunchedEffect
        val prev = lastStableQuad
        if (prev == null || maxCornerDrift(prev, quad) > 0.032f) {
            lastStableQuad = quad
            stableSinceMs = SystemClock.elapsedRealtime()
            stabilityProgress = 0.08f
        } else {
            val elapsed = SystemClock.elapsedRealtime() - stableSinceMs
            val targetMs = 1100f
            stabilityProgress = (elapsed / targetMs).coerceIn(0f, 1f)
            if (elapsed >= targetMs && latestAutoCapture && !latestIsCapturing) {
                triggerCapture()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) onGalleryPicked(uris)
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(flashOn, camera) {
        camera?.cameraControl?.enableTorch(flashOn)
    }

    LaunchedEffect(scanMode) {
        if (scanMode != ScanMode.DOCUMENT) {
            liveCorners = null
            edgeLocked = false
            stabilityProgress = 0f
        }
    }

    if (!hasCameraPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SnapBackground)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(SnapPrimaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    tint = SnapPrimaryDeep,
                    modifier = Modifier.size(44.dp)
                )
            }
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = SnapTextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.camera_permission_body),
                style = MaterialTheme.typography.bodyLarge,
                color = SnapTextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(28.dp))
            GradientPrimaryButton(
                text = stringResource(R.string.camera_permission_grant),
                icon = Icons.Outlined.CameraAlt,
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                onClick = {
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                shape = RoundedCornerShape(24.dp),
                color = SnapSurface,
                border = BorderStroke(1.dp, SnapOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = SnapPrimaryDeep)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.action_import_gallery), color = SnapTextPrimary)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = Color.Transparent,
                modifier = Modifier.height(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text(stringResource(R.string.action_cancel), color = SnapTextMuted)
                }
            }
        }
        return
    }

    val pulseTransition = rememberInfiniteTransition(label = "scan_brackets")
    val bracketAlpha by pulseTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "alpha"
    )

    // Capture theme-reactive colors before Canvas draw scopes
    val snapPrimary = SnapPrimary
    val snapSecondary = SnapSecondary
    val snapSecondaryDeep = SnapSecondaryDeep
    val snapPrimaryDeep = SnapPrimaryDeep

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1A242F))
    ) {
        val previewView = remember {
            PreviewView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        }

        DisposableEffect(lifecycleOwner) {
            var boundProvider: ProcessCameraProvider? = null
            var isDisposed = false
            val analysisExecutor = Executors.newSingleThreadExecutor()
            val mainExecutor = ContextCompat.getMainExecutor(context)
            var lastAnalyzeMs = 0L
            var missedFrames = 0

            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                try {
                    val now = SystemClock.elapsedRealtime()
                    if (currentScanMode != ScanMode.DOCUMENT || now - lastAnalyzeMs < 140L) {
                        return@setAnalyzer
                    }
                    lastAnalyzeMs = now
                    val rotation = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360
                    val uprightW = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
                    val uprightH = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height
                    val result = EdgeDetector.detectFromImageProxy(imageProxy)
                    if (!isDisposed) {
                        mainExecutor.execute {
                            if (isDisposed || currentScanMode != ScanMode.DOCUMENT) return@execute
                            frameWidth = uprightW
                            frameHeight = uprightH
                            if (result.isDetected && result.confidence >= 0.40f) {
                                missedFrames = 0
                                edgeLocked = true
                                val prev = liveCorners
                                liveCorners = if (prev != null) {
                                    EdgeDetector.smoothCorners(prev, result.corners, alpha = 0.30f)
                                } else {
                                    result.corners
                                }
                            } else {
                                missedFrames += 1
                                if (missedFrames >= 4) {
                                    edgeLocked = false
                                    liveCorners = null
                                }
                            }
                        }
                    }
                } finally {
                    imageProxy.close()
                }
            }

            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                if (isDisposed) return@addListener
                runCatching {
                    val provider = providerFuture.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    provider.unbindAll()
                    camera = runCatching {
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture,
                            imageAnalysis
                        )
                    }.getOrElse {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture
                        )
                    }
                }.onFailure {
                    onError("تعذر فتح الكاميرا على هذا الجهاز، يمكنك الاستيراد من المعرض")
                }
            }, mainExecutor)

            onDispose {
                isDisposed = true
                runCatching { imageAnalysis.clearAnalyzer() }
                runCatching { camera?.cameraControl?.enableTorch(false) }
                runCatching { boundProvider?.unbindAll() }
                analysisExecutor.shutdown()
            }
        }

        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(camera) {
                    detectTapGestures { offset ->
                        val cam = camera ?: return@detectTapGestures
                        focusTapPos = offset
                        focusTriggerId++
                        val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(
                            point,
                            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                        )
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        runCatching { cam.cameraControl.startFocusAndMetering(action) }
                    }
                }
        )

        val lockedColor by animateColorAsState(
            targetValue = if (edgeLocked) snapSecondaryDeep else snapPrimary,
            animationSpec = tween(220),
            label = "edge_color"
        )

        // Live OpenCV quad overlay + Tap-to-focus reticle + guide brackets
        Canvas(modifier = Modifier.fillMaxSize()) {
            val isId = scanMode == ScanMode.ID_CARD
            val quad = if (!isId) liveCorners else null

            if (quad != null && edgeLocked) {
                val tl = mapNormalizedToFillCenter(quad.topLeft, size.width, size.height, frameWidth, frameHeight)
                val tr = mapNormalizedToFillCenter(quad.topRight, size.width, size.height, frameWidth, frameHeight)
                val br = mapNormalizedToFillCenter(quad.bottomRight, size.width, size.height, frameWidth, frameHeight)
                val bl = mapNormalizedToFillCenter(quad.bottomLeft, size.width, size.height, frameWidth, frameHeight)

                val poly = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }
                drawPath(poly, color = snapPrimary.copy(alpha = 0.20f))
                drawPath(
                    poly,
                    color = snapSecondary,
                    style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    poly,
                    color = lockedColor.copy(alpha = 0.85f),
                    style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                listOf(tl, tr, br, bl).forEach { corner ->
                    drawCircle(color = Color.White, radius = 12f, center = corner)
                    drawCircle(color = snapSecondaryDeep, radius = 7f, center = corner)
                }
            } else {
                val frameW = if (isId) size.width * 0.86f else size.width * 0.82f
                val frameH = if (isId) frameW * 0.63f else size.height * 0.54f
                val left = (size.width - frameW) / 2f
                val top = (size.height - frameH) / 2f - 28f

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(left, top),
                    size = Size(frameW, frameH),
                    cornerRadius = CornerRadius(24f, 24f),
                    style = Stroke(width = 2.5f)
                )

                val len = 62f
                val stroke = Stroke(width = 10f, cap = StrokeCap.Round)
                val color = if (isId) snapSecondary.copy(alpha = bracketAlpha) else snapPrimary.copy(alpha = bracketAlpha)

                drawLine(color, Offset(left, top + len), Offset(left, top), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left, top), Offset(left + len, top), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left + frameW - len, top), Offset(left + frameW, top), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left + frameW, top), Offset(left + frameW, top + len), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left, top + frameH - len), Offset(left, top + frameH), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left, top + frameH), Offset(left + len, top + frameH), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left + frameW - len, top + frameH), Offset(left + frameW, top + frameH), strokeWidth = stroke.width, cap = stroke.cap)
                drawLine(color, Offset(left + frameW, top + frameH - len), Offset(left + frameW, top + frameH), strokeWidth = stroke.width, cap = stroke.cap)
            }

            // Tap-to-focus reticle
            focusTapPos?.let { tap ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = 36.dp.toPx(),
                    center = tap,
                    style = Stroke(width = 3f)
                )
                drawCircle(
                    color = snapPrimary,
                    radius = 22.dp.toPx(),
                    center = tap,
                    style = Stroke(width = 2.5f)
                )
            }
        }

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = SnapSurface.copy(alpha = 0.9f),
                shadowElevation = 2.dp
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("scanner_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "رجوع",
                        tint = SnapTextPrimary
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = SnapSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, SnapOutline),
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ModePill(
                        label = stringResource(R.string.mode_document),
                        icon = Icons.Outlined.Description,
                        selected = scanMode == ScanMode.DOCUMENT,
                        onClick = { onModeChange(ScanMode.DOCUMENT) }
                    )
                    ModePill(
                        label = stringResource(R.string.mode_id_card),
                        icon = Icons.Outlined.Badge,
                        selected = scanMode == ScanMode.ID_CARD,
                        onClick = { onModeChange(ScanMode.ID_CARD) }
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (flashOn) SnapPrimaryContainer else SnapSurface.copy(alpha = 0.9f),
                shadowElevation = 2.dp
            ) {
                IconButton(onClick = { flashOn = !flashOn }, modifier = Modifier.testTag("scanner_flash_button")) {
                    Icon(
                        imageVector = if (flashOn) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                        contentDescription = "الفلاش",
                        tint = if (flashOn) SnapPrimaryDeep else SnapTextPrimary
                    )
                }
            }
        }

        // Contextual status pill + spirit-level tilt bubble
        val isLockedDoc = scanMode == ScanMode.DOCUMENT && edgeLocked
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 74.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = when {
                    isLockedDoc -> SnapSecondaryContainer.copy(alpha = 0.96f)
                    scanMode == ScanMode.ID_CARD -> SnapSecondaryContainer.copy(alpha = 0.95f)
                    else -> SnapSurface.copy(alpha = 0.92f)
                },
                border = BorderStroke(
                    1.dp,
                    if (isLockedDoc || scanMode == ScanMode.ID_CARD) SnapSecondary else SnapOutline
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isLockedDoc) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = SnapSecondaryDeep,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = when {
                            scanMode == ScanMode.ID_CARD && !hasIdFrontCaptured ->
                                stringResource(R.string.id_front_prompt)
                            scanMode == ScanMode.ID_CARD && hasIdFrontCaptured ->
                                stringResource(R.string.id_back_prompt)
                            isLockedDoc && autoCapture && stabilityProgress > 0.1f ->
                                stringResource(R.string.scanner_hold_steady)
                            isLockedDoc -> stringResource(R.string.scanner_edge_locked)
                            else -> stringResource(R.string.scanner_edge_searching)
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isLockedDoc) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isLockedDoc || scanMode == ScanMode.ID_CARD) SnapSecondaryDeep else SnapTextPrimary
                    )
                }
            }

            // Compact Spirit-Level Tilt Indicator pill
            Surface(
                shape = CircleShape,
                color = if (isLevel) SnapSecondaryContainer.copy(alpha = 0.9f) else SnapSurface.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, if (isLevel) SnapSecondary else SnapOutline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val bubbleBg = if (isLevel) snapSecondaryDeep else snapPrimary
                    val bubbleStroke = if (isLevel) snapSecondaryDeep else snapPrimaryDeep
                    Canvas(modifier = Modifier.size(18.dp)) {
                        drawCircle(color = bubbleStroke.copy(alpha = 0.35f), style = Stroke(width = 2f))
                        val dx = (-tiltX * 5.dp.toPx()).coerceIn(-5.dp.toPx(), 5.dp.toPx())
                        val dy = (tiltY * 5.dp.toPx()).coerceIn(-5.dp.toPx(), 5.dp.toPx())
                        drawCircle(color = bubbleBg, radius = 3.dp.toPx(), center = center + Offset(dx, dy))
                    }
                    Text(
                        text = if (isLevel) stringResource(R.string.scanner_level_ok) else stringResource(R.string.scanner_tap_to_focus),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isLevel) SnapSecondaryDeep else SnapTextMuted
                    )
                }
            }
        }

        // Bottom Controls Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (scanMode == ScanMode.DOCUMENT) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScannerToggleChip(
                        active = autoProcess,
                        activeColor = SnapPrimaryContainer,
                        activeBorder = SnapPrimary,
                        activeText = SnapPrimaryDeep,
                        icon = Icons.Outlined.AutoFixHigh,
                        label = if (autoProcess) "${stringResource(R.string.scanner_auto_process)}: مفعّلة" else "${stringResource(R.string.scanner_auto_process)}: يدوي",
                        onClick = { autoProcess = !autoProcess },
                        testTag = "scanner_auto_process_toggle"
                    )

                    if (autoProcess) {
                        ScannerToggleChip(
                            active = confirmCrop,
                            activeColor = SnapSecondaryContainer,
                            activeBorder = SnapSecondary,
                            activeText = SnapSecondaryDeep,
                            icon = Icons.Outlined.CenterFocusWeak,
                            label = if (confirmCrop) stringResource(R.string.scanner_confirm_crop) else stringResource(R.string.scanner_skip_crop),
                            onClick = {
                                val next = !confirmCrop
                                confirmCrop = next
                                onConfirmCropChanged(next)
                            },
                            testTag = "scanner_confirm_crop_toggle"
                        )
                    }

                    ScannerToggleChip(
                        active = autoCapture,
                        activeColor = SnapSecondaryContainer,
                        activeBorder = SnapSecondary,
                        activeText = SnapSecondaryDeep,
                        icon = Icons.Outlined.Timer,
                        label = stringResource(R.string.scanner_auto_capture),
                        onClick = {
                            val next = !autoCapture
                            autoCapture = next
                            onAutoCaptureChanged(next)
                        },
                        testTag = "scanner_auto_capture_toggle"
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = SnapSurface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, SnapOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = SnapPrimaryContainer,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("scanner_gallery_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = "استيراد من المعرض",
                                tint = SnapPrimaryDeep,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    // Main Gradient Shutter Button with Auto-Capture Countdown Arc
                    Box(
                        modifier = Modifier.size(84.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (stabilityProgress > 0.02f) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawArc(
                                    color = snapSecondary,
                                    startAngle = -90f,
                                    sweepAngle = stabilityProgress * 360f,
                                    useCenter = false,
                                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .background(SnapGradientBrush)
                                .clickable(enabled = !isCapturing) { triggerCapture() }
                                .padding(6.dp)
                                .testTag("scanner_shutter_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(SnapSurface)
                                    .padding(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(SnapGradientBrush)
                                )
                            }
                        }
                    }

                    if (capturedCount > 0) {
                        Surface(
                            onClick = onContinueToEditor,
                            shape = RoundedCornerShape(18.dp),
                            color = SnapSecondaryContainer,
                            border = BorderStroke(1.dp, SnapSecondary),
                            modifier = Modifier
                                .height(56.dp)
                                .testTag("scanner_continue_button")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "$capturedCount",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = SnapSecondaryDeep
                                )
                                Text(
                                    text = "متابعة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SnapSecondaryDeep
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.size(56.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerToggleChip(
    active: Boolean,
    activeColor: Color,
    activeBorder: Color,
    activeText: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) activeColor.copy(alpha = 0.96f) else SnapSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, if (active) activeBorder else SnapOutline),
        shadowElevation = 2.dp,
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) activeText else SnapTextMuted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (active) activeText else SnapTextMuted
            )
        }
    }
}

private fun maxCornerDrift(a: QuadCorners, b: QuadCorners): Float {
    val pa = a.asList()
    val pb = b.asList()
    var mx = 0f
    for (i in 0..3) {
        val d = hypot(pa[i].x - pb[i].x, pa[i].y - pb[i].y)
        if (d > mx) mx = d
    }
    return mx
}

private fun mapNormalizedToFillCenter(
    pt: NormalizedPoint,
    viewW: Float,
    viewH: Float,
    frameW: Int,
    frameH: Int
): Offset {
    if (frameW <= 0 || frameH <= 0 || viewW <= 0f || viewH <= 0f) {
        return Offset(pt.x * viewW, pt.y * viewH)
    }
    val scale = max(viewW / frameW.toFloat(), viewH / frameH.toFloat())
    val scaledW = frameW * scale
    val scaledH = frameH * scale
    val offsetX = (viewW - scaledW) / 2f
    val offsetY = (viewH - scaledH) / 2f
    return Offset(offsetX + pt.x * scaledW, offsetY + pt.y * scaledH)
}

@Composable
private fun ModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) SnapPrimaryContainer else Color.Transparent,
        modifier = Modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) SnapPrimaryDeep else SnapTextMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) SnapPrimaryDeep else SnapTextMuted
            )
        }
    }
}
