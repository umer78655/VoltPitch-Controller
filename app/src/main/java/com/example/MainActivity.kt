package com.example

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.DeviceIdStore
import com.example.ui.AppScreen
import com.example.ui.VoltPitchViewModel
import com.example.ui.screens.ConnectedAnimationScreen
import com.example.ui.screens.ConnectingScreen
import com.example.ui.screens.ConnectionFailedScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RemoteScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.VoltPitchTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val deviceIdStore = DeviceIdStore(applicationContext)

        setContent {
            VoltPitchTheme {
                val vm: VoltPitchViewModel = viewModel(
                    factory = VoltPitchViewModel.factory {
                        deviceIdStore.getOrCreateDeviceId()
                    }
                )
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                // Background safety: send neutral zeros when paused, resume real input on return
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_PAUSE -> vm.onAppPaused()
                            Lifecycle.Event.ON_RESUME -> vm.onAppResumed()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                // Lock landscape + keep screen on + immersive bars strictly on Connected/Remote screens
                val lockLandscape = uiState.screen == AppScreen.CONNECTED || uiState.screen == AppScreen.REMOTE
                LaunchedEffect(lockLandscape) {
                    applyRemoteWindowMode(lockLandscape)
                }

                Crossfade(
                    targetState = uiState.screen,
                    animationSpec = tween(durationMillis = 220),
                    label = "screen_transition",
                    modifier = Modifier.fillMaxSize()
                ) { screen ->
                    when (screen) {
                        AppScreen.HOME -> {
                            HomeScreen(
                                onScanQrClick = vm::openScanner
                            )
                        }
                        AppScreen.SCANNER -> {
                            ScannerScreen(
                                invalidQrReason = uiState.qrInvalidReason,
                                onQrDetected = vm::onQrScanned,
                                onScanAgain = vm::clearInvalidQr,
                                onBack = vm::backToHome
                            )
                        }
                        AppScreen.CONNECTING -> {
                            ConnectingScreen(
                                onCancel = vm::backToHome
                            )
                        }
                        AppScreen.CONNECTED -> {
                            ConnectedAnimationScreen(
                                mode = uiState.mode,
                                assignedPlayer = uiState.assignedPlayer
                            )
                        }
                        AppScreen.REMOTE -> {
                            RemoteScreen(
                                uiState = uiState,
                                onJoystickChange = vm::updateJoystick,
                                onJumpChange = vm::setJump,
                                onBoostChange = vm::setBoost,
                                onDriftChange = vm::setDrift,
                                onPowerChange = vm::setPower,
                                onDisconnect = vm::backToHome
                            )
                        }
                        AppScreen.CONNECTION_FAILED -> {
                            ConnectionFailedScreen(
                                errorMessage = uiState.connectionError ?: "Could not reach game server.",
                                onRetry = vm::retryConnection,
                                onScanAgain = vm::openScanner
                            )
                        }
                    }
                }
            }
        }
    }

    private fun applyRemoteWindowMode(enabled: Boolean) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
