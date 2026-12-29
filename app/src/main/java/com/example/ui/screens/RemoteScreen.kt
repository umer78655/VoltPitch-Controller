package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.protocol.GameMode
import com.example.protocol.PlayerInputState
import com.example.ui.VoltPitchUiState
import com.example.ui.components.BoostControl
import com.example.ui.components.DriftButton
import com.example.ui.components.HudStrip
import com.example.ui.components.JumpButton
import com.example.ui.components.PowerShotButton
import com.example.ui.components.ReconnectingBanner
import com.example.ui.components.VirtualJoystick
import com.example.ui.components.playerPalette
import com.example.ui.theme.AlertRed
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.P1Bright
import com.example.ui.theme.P2Bright
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun RemoteScreen(
    uiState: VoltPitchUiState,
    onJoystickChange: (player: Int, steer: Float, throttle: Float) -> Unit,
    onJumpChange: (player: Int, pressed: Boolean) -> Unit,
    onBoostChange: (player: Int, pressed: Boolean) -> Unit,
    onDriftChange: (player: Int, pressed: Boolean) -> Unit,
    onPowerChange: (player: Int, pressed: Boolean) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDisconnectDialog by remember { mutableStateOf(false) }

    BackHandler {
        showDisconnectDialog = true
    }

    val isSplit = uiState.mode == GameMode.SINGLE

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PitchBlack)
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Shared top HUD Strip
            HudStrip(
                scoreP1 = uiState.matchState.scoreP1,
                scoreP2 = uiState.matchState.scoreP2,
                timeLeftSeconds = uiState.matchState.timeLeft,
                phase = uiState.matchState.phase,
                signalLevel = uiState.signalLevel,
                pingMs = uiState.pingMs,
                isStateStale = uiState.isStateStale,
                compact = isSplit,
                onExitClick = { showDisconnectDialog = true }
            )

            // Main Controller Surface
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isSplit) {
                    SingleSplitRemote(
                        uiState = uiState,
                        onJoystickChange = onJoystickChange,
                        onJumpChange = onJumpChange,
                        onBoostChange = onBoostChange,
                        onDriftChange = onDriftChange,
                        onPowerChange = onPowerChange
                    )
                } else {
                    DualFullRemote(
                        player = uiState.assignedPlayer,
                        input = uiState.inputFor(uiState.assignedPlayer),
                        boostLevel = uiState.matchState.boostFor(uiState.assignedPlayer),
                        powerReadyIn = uiState.matchState.powerReadyInFor(uiState.assignedPlayer),
                        onJoystickChange = onJoystickChange,
                        onJumpChange = onJumpChange,
                        onBoostChange = onBoostChange,
                        onDriftChange = onDriftChange,
                        onPowerChange = onPowerChange
                    )
                }

                // Floating non-blocking Reconnecting banner
                ReconnectingBanner(
                    visible = uiState.isReconnecting,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                )
            }
        }
    }

    if (showDisconnectDialog) {
        AlertDialog(
            onDismissRequest = { showDisconnectDialog = false },
            containerColor = CarbonSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = {
                Text(
                    text = stringResource(R.string.hud_disconnect_title),
                    style = MaterialTheme.typography.headlineMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.hud_disconnect_body),
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectDialog = false
                        onDisconnect()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertRed, contentColor = TextPrimary),
                    modifier = Modifier.testTag("confirm_disconnect_button")
                ) {
                    Text(
                        text = stringResource(R.string.hud_leave).uppercase(),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDisconnectDialog = false },
                    modifier = Modifier.testTag("cancel_disconnect_button")
                ) {
                    Text(
                        text = stringResource(R.string.hud_stay).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary
                    )
                }
            }
        )
    }
}

/**
 * 1 Phone, 2 Players split-screen remote:
 * Left half = Player 1 (Blue), Right half = Player 2 (Orange).
 * Both halves have full independent multi-touch control sets.
 */
@Composable
private fun SingleSplitRemote(
    uiState: VoltPitchUiState,
    onJoystickChange: (player: Int, steer: Float, throttle: Float) -> Unit,
    onJumpChange: (player: Int, pressed: Boolean) -> Unit,
    onBoostChange: (player: Int, pressed: Boolean) -> Unit,
    onDriftChange: (player: Int, pressed: Boolean) -> Unit,
    onPowerChange: (player: Int, pressed: Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag("single_split_remote")
    ) {
        PlayerControlZone(
            player = 1,
            input = uiState.p1Input,
            boostLevel = uiState.matchState.boostP1,
            powerReadyIn = uiState.matchState.powerReadyInP1,
            compact = true,
            onJoystickChange = { steer, throttle -> onJoystickChange(1, steer, throttle) },
            onJumpChange = { onJumpChange(1, it) },
            onBoostChange = { onBoostChange(1, it) },
            onDriftChange = { onDriftChange(1, it) },
            onPowerChange = { onPowerChange(1, it) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("split_half_p1")
        )

        // Glowing center divider
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            P1Bright.copy(alpha = 0.65f),
                            CarbonBorder,
                            P2Bright.copy(alpha = 0.65f)
                        )
                    )
                )
        )

        PlayerControlZone(
            player = 2,
            input = uiState.p2Input,
            boostLevel = uiState.matchState.boostP2,
            powerReadyIn = uiState.matchState.powerReadyInP2,
            compact = true,
            onJoystickChange = { steer, throttle -> onJoystickChange(2, steer, throttle) },
            onJumpChange = { onJumpChange(2, it) },
            onBoostChange = { onBoostChange(2, it) },
            onDriftChange = { onDriftChange(2, it) },
            onPowerChange = { onPowerChange(2, it) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag("split_half_p2")
        )
    }
}

/**
 * 2 Phones, 2 Players full-screen remote for a single car.
 */
@Composable
private fun DualFullRemote(
    player: Int,
    input: PlayerInputState,
    boostLevel: Float,
    powerReadyIn: Float,
    onJoystickChange: (player: Int, steer: Float, throttle: Float) -> Unit,
    onJumpChange: (player: Int, pressed: Boolean) -> Unit,
    onBoostChange: (player: Int, pressed: Boolean) -> Unit,
    onDriftChange: (player: Int, pressed: Boolean) -> Unit,
    onPowerChange: (player: Int, pressed: Boolean) -> Unit
) {
    PlayerControlZone(
        player = player,
        input = input,
        boostLevel = boostLevel,
        powerReadyIn = powerReadyIn,
        compact = false,
        onJoystickChange = { steer, throttle -> onJoystickChange(player, steer, throttle) },
        onJumpChange = { onJumpChange(player, it) },
        onBoostChange = { onBoostChange(player, it) },
        onDriftChange = { onDriftChange(player, it) },
        onPowerChange = { onPowerChange(player, it) },
        modifier = Modifier
            .fillMaxSize()
            .testTag("dual_full_remote_p$player")
    )
}

@Composable
private fun PlayerControlZone(
    player: Int,
    input: PlayerInputState,
    boostLevel: Float,
    powerReadyIn: Float,
    compact: Boolean,
    onJoystickChange: (steer: Float, throttle: Float) -> Unit,
    onJumpChange: (Boolean) -> Unit,
    onBoostChange: (Boolean) -> Unit,
    onDriftChange: (Boolean) -> Unit,
    onPowerChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = playerPalette(player)

    BoxWithConstraints(
        modifier = modifier
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        palette.deep.copy(alpha = 0.55f),
                        ObsidianBg,
                        PitchBlack
                    )
                )
            )
    ) {
        val zoneW = maxWidth
        val zoneH = maxHeight

        val padH = if (compact) 10.dp else 22.dp
        val padV = if (compact) 8.dp else 14.dp

        // Dynamically scale controls cleanly to fit available half-screen or full-screen space
        val joystickSize = if (compact) {
            min(zoneW * 0.42f, zoneH * 0.56f).coerceIn(106.dp, 190.dp)
        } else {
            min(zoneW * 0.34f, zoneH * 0.68f).coerceIn(160.dp, 240.dp)
        }

        val powerSize = if (compact) {
            min(zoneW * 0.21f, zoneH * 0.28f).coerceIn(66.dp, 98.dp)
        } else {
            min(zoneW * 0.16f, zoneH * 0.34f).coerceIn(96.dp, 126.dp)
        }

        val jumpSize = if (compact) {
            min(zoneW * 0.23f, zoneH * 0.33f).coerceIn(72.dp, 108.dp)
        } else {
            min(zoneW * 0.18f, zoneH * 0.38f).coerceIn(106.dp, 138.dp)
        }

        val boostSize = if (compact) {
            min(zoneW * 0.185f, zoneH * 0.26f).coerceIn(58.dp, 86.dp)
        } else {
            min(zoneW * 0.145f, zoneH * 0.30f).coerceIn(82.dp, 108.dp)
        }

        val driftSize = if (compact) {
            min(zoneW * 0.165f, zoneH * 0.23f).coerceIn(52.dp, 76.dp)
        } else {
            min(zoneW * 0.125f, zoneH * 0.26f).coerceIn(72.dp, 94.dp)
        }

        // Top-left: Player badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = padH, top = padV)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.primary.copy(alpha = 0.20f))
                .border(1.dp, palette.primary.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 3.dp else 5.dp)
                .testTag("${palette.tagPrefix}_header_badge")
        ) {
            Box(
                modifier = Modifier
                    .height(if (compact) 8.dp else 10.dp)
                    .width(if (compact) 8.dp else 10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(palette.bright)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(palette.headerRes),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 10.sp else 13.sp,
                    letterSpacing = 1.sp
                ),
                color = TextPrimary,
                maxLines = 1
            )
        }

        // Top-right: Large distinct Power Shot trigger with 60s countdown + ready glow
        PowerShotButton(
            palette = palette,
            powerReadyInSeconds = powerReadyIn,
            pressed = input.power,
            size = powerSize,
            compact = compact,
            onPressChange = onPowerChange,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = padH, top = padV)
        )

        // Bottom-left: Drive / Steer / Air Tilt Joystick
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = padH, bottom = padV)
        ) {
            VirtualJoystick(
                palette = palette,
                size = joystickSize,
                onAxisChange = onJoystickChange
            )
            if (!compact) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.ctrl_drive_steer),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.bright.copy(alpha = 0.7f)
                )
            }
        }

        // Bottom-right: Boost (+ meter), Drift, and Jump action cluster
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 14.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = padH, bottom = padV)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)
            ) {
                BoostControl(
                    palette = palette,
                    boostLevel = boostLevel,
                    pressed = input.boost,
                    buttonSize = boostSize,
                    compact = compact,
                    onPressChange = onBoostChange
                )
                DriftButton(
                    palette = palette,
                    pressed = input.drift,
                    size = driftSize,
                    compact = compact,
                    onPressChange = onDriftChange
                )
            }

            JumpButton(
                palette = palette,
                pressed = input.jump,
                size = jumpSize,
                compact = compact,
                onPressChange = onJumpChange
            )
        }
    }
}
