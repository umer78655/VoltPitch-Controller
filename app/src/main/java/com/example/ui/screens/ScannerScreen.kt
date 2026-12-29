package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.components.VoltHaptics
import com.example.ui.theme.AlertRed
import com.example.ui.theme.AlertRedDeep
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.P1Bright
import com.example.ui.theme.P1Primary
import com.example.ui.theme.P2Bright
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

@Composable
fun ScannerScreen(
    invalidQrReason: String?,
    onQrDetected: (String) -> Boolean,
    onScanAgain: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRequested = true
        hasCameraPermission = granted
        if (!granted) {
            val activity = context as? android.app.Activity
            val showRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
            } ?: true
            permanentlyDenied = !showRationale
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequested) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PitchBlack)
    ) {
        if (hasCameraPermission) {
            CameraQrPreview(
                paused = invalidQrReason != null,
                torchEnabled = torchEnabled,
                onCameraReady = { camera ->
                    boundCamera = camera
                    hasTorch = camera.cameraInfo.hasFlashUnit()
                },
                onQrCodeFound = { raw ->
                    val accepted = onQrDetected(raw)
                    if (accepted) {
                        VoltHaptics.scanSuccess(context)
                    }
                    accepted
                }
            )

            // Dark vignette frame overlay with glowing corner brackets & laser
            ScanFrameOverlay(
                isError = invalidQrReason != null,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CameraPermissionDeniedContent(
                permanentlyDenied = permanentlyDenied,
                onRequestPermission = { launcher.launch(Manifest.permission.CAMERA) },
                onOpenSettings = { openAppSettings(context) },
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp)
            )
        }

        // Top controls bar (Back + Title + Torch)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(PitchBlack.copy(alpha = 0.62f))
                    .testTag("scanner_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.scanner_back),
                    tint = TextPrimary
                )
            }

            Text(
                text = stringResource(R.string.scanner_title).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )

            if (hasCameraPermission && hasTorch) {
                IconButton(
                    onClick = {
                        torchEnabled = !torchEnabled
                        boundCamera?.cameraControl?.enableTorch(torchEnabled)
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(PitchBlack.copy(alpha = 0.62f))
                        .testTag("scanner_torch_button")
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = stringResource(R.string.scanner_torch_toggle),
                        tint = if (torchEnabled) P2Bright else TextPrimary
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
        }

        // Bottom hint or Invalid QR code card
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 24.dp)
        ) {
            if (invalidQrReason != null) {
                InvalidQrCard(
                    reason = invalidQrReason,
                    onScanAgain = onScanAgain,
                    modifier = Modifier.widthIn(max = 420.dp)
                )
            } else if (hasCameraPermission) {
                Text(
                    text = stringResource(R.string.scanner_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(PitchBlack.copy(alpha = 0.72f))
                        .border(1.dp, CarbonBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun CameraPermissionDeniedContent(
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(ObsidianBg)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 380.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CarbonSurface)
                .border(1.dp, CarbonBorder, RoundedCornerShape(24.dp))
                .padding(28.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(P1Primary.copy(alpha = 0.18f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = P1Bright,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.scanner_permission_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (permanentlyDenied) {
                    stringResource(R.string.scanner_permission_denied_body)
                } else {
                    stringResource(R.string.scanner_permission_body)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = if (permanentlyDenied) onOpenSettings else onRequestPermission,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = P1Primary, contentColor = TextPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("camera_permission_button")
            ) {
                Text(
                    text = if (permanentlyDenied) {
                        stringResource(R.string.scanner_open_settings).uppercase()
                    } else {
                        stringResource(R.string.scanner_grant_permission).uppercase()
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun InvalidQrCard(
    reason: String,
    onScanAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CarbonSurface.copy(alpha = 0.96f))
            .border(1.5.dp, AlertRed.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
            .padding(20.dp)
            .testTag("invalid_qr_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(AlertRedDeep)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = AlertRed,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = stringResource(R.string.scanner_invalid_title),
                style = MaterialTheme.typography.titleLarge,
                color = AlertRed
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = reason.ifBlank { stringResource(R.string.scanner_invalid_generic) },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onScanAgain,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = P1Primary, contentColor = TextPrimary),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("scan_again_button")
        ) {
            Text(
                text = stringResource(R.string.scanner_scan_again).uppercase(),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun ScanFrameOverlay(
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scan_laser")
    val laserProgress by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    val frameColor = if (isError) AlertRed else P1Bright

    Canvas(modifier = modifier) {
        val boxSide = min(size.width, size.height) * 0.64f
        val left = (size.width - boxSide) / 2f
        val top = (size.height - boxSide) / 2f - size.height * 0.04f
        val right = left + boxSide
        val bottom = top + boxSide
        val cornerRad = 22.dp.toPx()

        val cutoutPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(left, top, right, bottom),
                    cornerRadius = CornerRadius(cornerRad, cornerRad)
                )
            )
        }

        clipPath(cutoutPath, clipOp = ClipOp.Difference) {
            drawRect(color = PitchBlack.copy(alpha = 0.66f))
        }

        // Subtle inner outline
        drawRoundRect(
            color = frameColor.copy(alpha = 0.25f),
            topLeft = Offset(left, top),
            size = Size(boxSide, boxSide),
            cornerRadius = CornerRadius(cornerRad, cornerRad),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
        )

        // Corner brackets
        val bracketLen = boxSide * 0.14f
        val stroke = 4.dp.toPx()
        // Top-left
        drawLine(frameColor, Offset(left, top + bracketLen), Offset(left, top + cornerRad * 0.45f), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(left + cornerRad * 0.45f, top), Offset(left + bracketLen, top), stroke, StrokeCap.Round)
        // Top-right
        drawLine(if (isError) AlertRed else P2Bright, Offset(right, top + bracketLen), Offset(right, top + cornerRad * 0.45f), stroke, StrokeCap.Round)
        drawLine(if (isError) AlertRed else P2Bright, Offset(right - cornerRad * 0.45f, top), Offset(right - bracketLen, top), stroke, StrokeCap.Round)
        // Bottom-left
        drawLine(frameColor, Offset(left, bottom - bracketLen), Offset(left, bottom - cornerRad * 0.45f), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(left + cornerRad * 0.45f, bottom), Offset(left + bracketLen, bottom), stroke, StrokeCap.Round)
        // Bottom-right
        drawLine(if (isError) AlertRed else P2Bright, Offset(right, bottom - bracketLen), Offset(right, bottom - cornerRad * 0.45f), stroke, StrokeCap.Round)
        drawLine(if (isError) AlertRed else P2Bright, Offset(right - cornerRad * 0.45f, bottom), Offset(right - bracketLen, bottom), stroke, StrokeCap.Round)

        // Sweeping laser line when actively scanning
        if (!isError) {
            val y = top + boxSide * laserProgress
            drawLine(
                brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, P1Bright, P2Bright, Color.Transparent),
                    startX = left + 10.dp.toPx(),
                    endX = right - 10.dp.toPx()
                ),
                start = Offset(left + 12.dp.toPx(), y),
                end = Offset(right - 12.dp.toPx(), y),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraQrPreview(
    paused: Boolean,
    torchEnabled: Boolean,
    onCameraReady: (Camera) -> Unit,
    onQrCodeFound: (String) -> Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentPaused by rememberUpdatedState(paused)
    val currentOnQrFound by rememberUpdatedState(onQrCodeFound)

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanBusy = remember { AtomicBoolean(false) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val scanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }
    var cameraInstance by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(torchEnabled, cameraInstance) {
        cameraInstance?.cameraControl?.enableTorch(torchEnabled)
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        cameraProviderFuture.addListener({
            val cameraProvider = try {
                cameraProviderFuture.get()
            } catch (_: Exception) {
                return@addListener
            }

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { useCase ->
                    useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                        if (currentPaused || !scanBusy.compareAndSet(false, true)) {
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        val mediaImage = imageProxy.image
                        if (mediaImage == null) {
                            scanBusy.set(false)
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        val inputImage = InputImage.fromMediaImage(
                            mediaImage,
                            imageProxy.imageInfo.rotationDegrees
                        )
                        scanner.process(inputImage)
                            .addOnSuccessListener { barcodes ->
                                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                if (raw != null && !currentPaused) {
                                    mainExecutor.execute {
                                        currentOnQrFound(raw)
                                    }
                                }
                            }
                            .addOnCompleteListener {
                                scanBusy.set(false)
                                imageProxy.close()
                            }
                    }
                }

            try {
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                cameraInstance = camera
                onCameraReady(camera)
            } catch (_: Exception) {
                // Gracefully keep UI open if camera binding fails
            }
        }, mainExecutor)

        onDispose {
            try {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            } catch (_: Exception) {
            }
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
