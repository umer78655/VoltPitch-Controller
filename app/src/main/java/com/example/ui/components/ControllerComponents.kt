package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.SignalLevel
import com.example.ui.VoltPitchViewModel
import com.example.ui.theme.AlertRed
import com.example.ui.theme.AlertRedDeep
import com.example.ui.theme.BoostAmber
import com.example.ui.theme.CarbonBorder
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.DisabledBorder
import com.example.ui.theme.DisabledContent
import com.example.ui.theme.DisabledSurface
import com.example.ui.theme.DriftViolet
import com.example.ui.theme.P1Bright
import com.example.ui.theme.P1Deep
import com.example.ui.theme.P1Primary
import com.example.ui.theme.P2Bright
import com.example.ui.theme.P2Deep
import com.example.ui.theme.P2Primary
import com.example.ui.theme.PitchBlack
import com.example.ui.theme.PowerGold
import com.example.ui.theme.PowerGoldGlow
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoltGreen
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val JOYSTICK_DEADZONE = 0.08f
private const val POWER_COOLDOWN_SECONDS = 60f

data class PlayerPalette(
    val primary: Color,
    val bright: Color,
    val deep: Color,
    val tagPrefix: String,
    val headerRes: Int
)

fun playerPalette(player: Int): PlayerPalette = if (player == 1) {
    PlayerPalette(
        primary = P1Primary,
        bright = P1Bright,
        deep = P1Deep,
        tagPrefix = "p1",
        headerRes = R.string.ctrl_p1_header
    )
} else {
    PlayerPalette(
        primary = P2Primary,
        bright = P2Bright,
        deep = P2Deep,
        tagPrefix = "p2",
        headerRes = R.string.ctrl_p2_header
    )
}

/**
 * Multi-touch Virtual Joystick controlling drive throttle (up/down),
 * steering (left/right), and air tilt while airborne from one thumb.
 */
@Composable
fun VirtualJoystick(
    palette: PlayerPalette,
    size: Dp,
    onAxisChange: (steer: Float, throttle: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val currentOnAxisChange by rememberUpdatedState(onAxisChange)

    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    var isEngaged by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            currentOnAxisChange(0f, 0f)
        }
    }

    fun updateFromOffset(pos: Offset) {
        val w = boxSize.width.toFloat()
        val h = boxSize.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val maxRadius = (min(w, h) * 0.36f).coerceAtLeast(1f)
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy)
        val clampedDist = min(dist, maxRadius)
        val angle = atan2(dy, dx)
        val nx = if (dist > 0f) (clampedDist / maxRadius) * cos(angle) else 0f
        val ny = if (dist > 0f) (clampedDist / maxRadius) * sin(angle) else 0f

        knobX = nx
        knobY = ny

        val rawMag = hypot(nx, ny)
        if (rawMag < JOYSTICK_DEADZONE) {
            currentOnAxisChange(0f, 0f)
        } else {
            val scaledMag = ((rawMag - JOYSTICK_DEADZONE) / (1f - JOYSTICK_DEADZONE)).coerceIn(0f, 1f)
            val steer = ((nx / rawMag) * scaledMag).coerceIn(-1f, 1f)
            // Pushing UP on screen (negative dy) = positive throttle / forward pitch
            val throttle = ((-ny / rawMag) * scaledMag).coerceIn(-1f, 1f)
            currentOnAxisChange(steer, throttle)
        }
    }

    val a11yLabel = "${palette.tagPrefix.uppercase()} ${stringResource(R.string.ctrl_drive_steer)}"

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .testTag("${palette.tagPrefix}_joystick")
            .semantics { contentDescription = a11yLabel }
            .onSizeChanged { boxSize = it }
            .pointerInput(palette.tagPrefix) {
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        if (activeId == null) {
                            val down = event.changes.firstOrNull { !it.previousPressed && it.pressed }
                            if (down != null) {
                                activeId = down.id
                                down.consume()
                                isEngaged = true
                                VoltHaptics.press(view, strong = false)
                                updateFromOffset(down.position)
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activeId }
                            if (tracked == null || !tracked.pressed) {
                                tracked?.consume()
                                activeId = null
                                isEngaged = false
                                knobX = 0f
                                knobY = 0f
                                currentOnAxisChange(0f, 0f)
                            } else {
                                tracked.consume()
                                updateFromOffset(tracked.position)
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerRadius = min(this.size.width, this.size.height) * 0.48f
            val travelRadius = min(this.size.width, this.size.height) * 0.36f
            val knobRadius = min(this.size.width, this.size.height) * 0.185f

            // Outer recessed pad
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.deep.copy(alpha = if (isEngaged) 0.72f else 0.42f),
                        CarbonSurface.copy(alpha = 0.94f),
                        PitchBlack.copy(alpha = 0.96f)
                    ),
                    center = center,
                    radius = outerRadius
                ),
                radius = outerRadius,
                center = center
            )

            // Outer ring border
            drawCircle(
                color = if (isEngaged) palette.bright.copy(alpha = 0.9f) else CarbonBorder,
                radius = outerRadius,
                center = center,
                style = Stroke(width = if (isEngaged) 3.dp.toPx() else 2.dp.toPx())
            )

            // Inner crosshair tracks
            val guideColor = palette.primary.copy(alpha = if (isEngaged) 0.32f else 0.18f)
            drawLine(
                color = guideColor,
                start = Offset(center.x - outerRadius * 0.72f, center.y),
                end = Offset(center.x + outerRadius * 0.72f, center.y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = guideColor,
                start = Offset(center.x, center.y - outerRadius * 0.72f),
                end = Offset(center.x, center.y + outerRadius * 0.72f),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Inner travel ring
            drawCircle(
                color = guideColor,
                radius = travelRadius,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )

            // 4-way directional chevrons
            val chevOffset = outerRadius * 0.80f
            val chevSize = outerRadius * 0.085f
            val chevColor = if (isEngaged) palette.bright.copy(alpha = 0.85f) else TextMuted.copy(alpha = 0.55f)
            drawChevron(Offset(center.x, center.y - chevOffset), 0f, chevSize, chevColor)
            drawChevron(Offset(center.x, center.y + chevOffset), 180f, chevSize, chevColor)
            drawChevron(Offset(center.x - chevOffset, center.y), 270f, chevSize, chevColor)
            drawChevron(Offset(center.x + chevOffset, center.y), 90f, chevSize, chevColor)

            // Live stick offset tether
            val knobCenter = Offset(
                center.x + knobX * travelRadius,
                center.y + knobY * travelRadius
            )
            if (isEngaged && hypot(knobX, knobY) > JOYSTICK_DEADZONE) {
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.primary.copy(alpha = 0.15f), palette.bright.copy(alpha = 0.85f)),
                        start = center,
                        end = knobCenter
                    ),
                    start = center,
                    end = knobCenter,
                    strokeWidth = 6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Thumbstick glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.primary.copy(alpha = if (isEngaged) 0.55f else 0.25f),
                        Color.Transparent
                    ),
                    center = knobCenter,
                    radius = knobRadius * 1.65f
                ),
                radius = knobRadius * 1.65f,
                center = knobCenter
            )

            // Thumbstick body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isEngaged) palette.bright else CarbonElevated.copy(alpha = 0.98f),
                        if (isEngaged) palette.primary else CarbonSurface
                    ),
                    center = Offset(knobCenter.x - knobRadius * 0.22f, knobCenter.y - knobRadius * 0.22f),
                    radius = knobRadius * 1.25f
                ),
                radius = knobRadius,
                center = knobCenter
            )
            drawCircle(
                color = if (isEngaged) TextPrimary.copy(alpha = 0.92f) else palette.primary.copy(alpha = 0.72f),
                radius = knobRadius,
                center = knobCenter,
                style = Stroke(width = 2.2.dp.toPx())
            )
            // Center tactile dimple
            drawCircle(
                color = if (isEngaged) PitchBlack.copy(alpha = 0.3f) else palette.bright.copy(alpha = 0.45f),
                radius = knobRadius * 0.28f,
                center = knobCenter
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChevron(
    tip: Offset,
    rotationDeg: Float,
    size: Float,
    color: Color
) {
    val rad = Math.toRadians(rotationDeg.toDouble())
    val sinR = sin(rad).toFloat()
    val cosR = cos(rad).toFloat()

    fun rot(dx: Float, dy: Float): Offset = Offset(
        tip.x + dx * cosR - dy * sinR,
        tip.y + dx * sinR + dy * cosR
    )

    val path = Path().apply {
        val p1 = rot(-size, size * 0.75f)
        val p2 = rot(0f, -size * 0.35f)
        val p3 = rot(size, size * 0.75f)
        moveTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(p3.x, p3.y)
    }
    drawPath(path, color = color, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
}

/**
 * Reusable pointer-ID-locked multi-touch button surface.
 * Fires press/release edge callbacks immediately without interfering with sibling controls.
 */
@Composable
fun MultiTouchGamepadButton(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    brightColor: Color,
    pressed: Boolean,
    enabled: Boolean = true,
    size: Dp,
    compact: Boolean,
    testTag: String,
    contentDescriptionText: String,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val currentOnPressChange by rememberUpdatedState(onPressChange)
    val currentEnabled by rememberUpdatedState(enabled)

    DisposableEffect(enabled) {
        onDispose {
            currentOnPressChange(false)
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 900f),
        label = "btn_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .testTag(testTag)
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(testTag) {
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        if (activeId == null) {
                            val down = event.changes.firstOrNull { !it.previousPressed && it.pressed }
                            if (down != null && currentEnabled) {
                                activeId = down.id
                                down.consume()
                                VoltHaptics.press(view, strong = true)
                                currentOnPressChange(true)
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activeId }
                            if (tracked == null || !tracked.pressed || !currentEnabled) {
                                tracked?.consume()
                                activeId = null
                                VoltHaptics.release(view)
                                currentOnPressChange(false)
                            } else {
                                tracked.consume()
                            }
                        }
                    }
                }
            }
            .clip(CircleShape)
            .background(
                brush = Brush.radialGradient(
                    colors = when {
                        !enabled -> listOf(DisabledSurface, PitchBlack)
                        pressed -> listOf(brightColor.copy(alpha = 0.95f), accentColor)
                        else -> listOf(accentColor.copy(alpha = 0.30f), CarbonSurface)
                    }
                )
            )
            .border(
                width = if (pressed && enabled) 3.dp else 2.dp,
                color = when {
                    !enabled -> DisabledBorder
                    pressed -> TextPrimary
                    else -> accentColor.copy(alpha = 0.85f)
                },
                shape = CircleShape
            )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    !enabled -> DisabledContent
                    pressed -> PitchBlack
                    else -> brightColor
                },
                modifier = Modifier.size(if (compact) 22.dp else 30.dp)
            )
            Spacer(modifier = Modifier.height(if (compact) 1.dp else 2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 10.sp else 13.sp,
                    letterSpacing = 0.8.sp
                ),
                color = when {
                    !enabled -> DisabledContent
                    pressed -> PitchBlack
                    else -> TextPrimary
                },
                maxLines = 1
            )
        }
    }
}

@Composable
fun JumpButton(
    palette: PlayerPalette,
    pressed: Boolean,
    size: Dp,
    compact: Boolean,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    MultiTouchGamepadButton(
        label = stringResource(R.string.ctrl_jump),
        icon = Icons.Rounded.ArrowUpward,
        accentColor = palette.primary,
        brightColor = palette.bright,
        pressed = pressed,
        size = size,
        compact = compact,
        testTag = "${palette.tagPrefix}_jump_button",
        contentDescriptionText = "${palette.tagPrefix.uppercase()} ${stringResource(R.string.ctrl_jump)}",
        onPressChange = onPressChange,
        modifier = modifier
    )
}

@Composable
fun DriftButton(
    palette: PlayerPalette,
    pressed: Boolean,
    size: Dp,
    compact: Boolean,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    MultiTouchGamepadButton(
        label = stringResource(R.string.ctrl_drift),
        icon = Icons.Rounded.TireRepair,
        accentColor = DriftViolet,
        brightColor = Color(0xFFD4C5FF),
        pressed = pressed,
        size = size,
        compact = compact,
        testTag = "${palette.tagPrefix}_drift_button",
        contentDescriptionText = "${palette.tagPrefix.uppercase()} ${stringResource(R.string.ctrl_drift)}",
        onPressChange = onPressChange,
        modifier = modifier
    )
}

/**
 * Boost button paired with a live high-contrast 0-100 meter fed by server updates.
 */
@Composable
fun BoostControl(
    palette: PlayerPalette,
    boostLevel: Float,
    pressed: Boolean,
    buttonSize: Dp,
    compact: Boolean,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedBoost = boostLevel.coerceIn(0f, 100f)
    val animatedBoost by animateFloatAsState(
        targetValue = clampedBoost,
        animationSpec = tween(durationMillis = 80, easing = LinearEasing),
        label = "boost_meter"
    )
    val boostRatio = (animatedBoost / 100f).coerceIn(0f, 1f)
    val boostColor = if (clampedBoost > 20f) BoostAmber else AlertRed

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        // Boost meter pill + readout
        Box(
            modifier = Modifier
                .width(if (compact) 74.dp else 108.dp)
                .height(if (compact) 16.dp else 22.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(PitchBlack.copy(alpha = 0.85f))
                .border(1.dp, boostColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .testTag("${palette.tagPrefix}_boost_meter")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val fillWidth = size.width * boostRatio
                if (fillWidth > 0f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(boostColor.copy(alpha = 0.78f), PowerGold)
                        ),
                        size = Size(fillWidth, size.height),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }
            }
            Text(
                text = "${clampedBoost.roundToInt()}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (compact) 9.sp else 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = if (boostRatio > 0.48f) PitchBlack else TextPrimary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 5.dp else 8.dp))

        MultiTouchGamepadButton(
            label = stringResource(R.string.ctrl_boost),
            icon = Icons.Rounded.LocalFireDepartment,
            accentColor = boostColor,
            brightColor = PowerGold,
            pressed = pressed,
            enabled = true,
            size = buttonSize,
            compact = compact,
            testTag = "${palette.tagPrefix}_boost_button",
            contentDescriptionText = "${palette.tagPrefix.uppercase()} ${stringResource(R.string.ctrl_boost)} ${clampedBoost.roundToInt()} percent",
            onPressChange = onPressChange
        )
    }
}

/**
 * Large, distinct top-right Power Shot button with 60s countdown sweep
 * and satisfying ready glow/pulse burst the moment it becomes available.
 */
@Composable
fun PowerShotButton(
    palette: PlayerPalette,
    powerReadyInSeconds: Float,
    pressed: Boolean,
    size: Dp,
    compact: Boolean,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val currentOnPressChange by rememberUpdatedState(onPressChange)

    val isReady = powerReadyInSeconds <= 0.05f
    val remainingSec = ceil(powerReadyInSeconds.coerceAtLeast(0f)).toInt()
    val progress = (1f - (powerReadyInSeconds / POWER_COOLDOWN_SECONDS)).coerceIn(0f, 1f)

    // Detect transition false -> true for ready burst + double haptic pulse
    var wasReady by remember { mutableStateOf(isReady) }
    var burstActive by remember { mutableStateOf(false) }

    LaunchedEffect(isReady) {
        if (isReady && !wasReady) {
            burstActive = true
            VoltHaptics.powerReadyPulse(context)
            delay(850L)
            burstActive = false
        }
        wasReady = isReady
    }

    val currentReady by rememberUpdatedState(isReady)
    DisposableEffect(isReady) {
        onDispose {
            if (!isReady) {
                currentOnPressChange(false)
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "power_ready_pulse")
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_phase"
    )

    val burstScale by animateFloatAsState(
        targetValue = if (burstActive) 1.14f else if (pressed && isReady) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 620f),
        label = "power_scale"
    )

    val cdLabel = if (isReady) {
        stringResource(R.string.ctrl_power_ready)
    } else {
        stringResource(R.string.ctrl_power_cd, remainingSec)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = burstScale
                scaleY = burstScale
            }
            .testTag("${palette.tagPrefix}_power_button")
            .semantics {
                contentDescription = "${palette.tagPrefix.uppercase()} ${if (isReady) "Power Shot ready" else "Power Shot recharging, $remainingSec seconds"}"
            }
            .pointerInput(palette.tagPrefix) {
                awaitPointerEventScope {
                    var activeId: PointerId? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        if (activeId == null) {
                            val down = event.changes.firstOrNull { !it.previousPressed && it.pressed }
                            if (down != null && currentReady) {
                                activeId = down.id
                                down.consume()
                                VoltHaptics.press(view, strong = true)
                                currentOnPressChange(true)
                            }
                        } else {
                            val tracked = event.changes.firstOrNull { it.id == activeId }
                            if (tracked == null || !tracked.pressed || !currentReady) {
                                tracked?.consume()
                                activeId = null
                                if (currentReady) {
                                    VoltHaptics.release(view)
                                }
                                currentOnPressChange(false)
                            } else {
                                tracked.consume()
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = min(this.size.width, this.size.height) / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Outer glowing halo when ready
            if (isReady) {
                val glowAlpha = 0.24f + pulsePhase * 0.30f + if (burstActive) 0.25f else 0f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PowerGold.copy(alpha = glowAlpha), Color.Transparent),
                        center = center,
                        radius = radius * 1.15f
                    ),
                    radius = radius * 1.15f,
                    center = center
                )
            }

            val bodyRadius = radius * 0.88f

            // Main button fill
            drawCircle(
                brush = Brush.radialGradient(
                    colors = when {
                        !isReady -> listOf(DisabledSurface, PitchBlack)
                        pressed -> listOf(TextPrimary, PowerGold)
                        else -> listOf(PowerGoldGlow, Color(0xFF7A4700))
                    },
                    center = Offset(center.x, center.y - bodyRadius * 0.15f),
                    radius = bodyRadius * 1.2f
                ),
                radius = bodyRadius,
                center = center
            )

            // Cooldown ring track
            val strokeWidth = if (compact) 3.5.dp.toPx() else 5.dp.toPx()
            drawCircle(
                color = if (isReady) PowerGold.copy(alpha = 0.9f) else DisabledBorder,
                radius = bodyRadius,
                center = center,
                style = Stroke(width = strokeWidth)
            )

            // Sweeping cooldown progress arc
            if (!isReady && progress > 0f) {
                drawArc(
                    color = palette.primary.copy(alpha = 0.72f),
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(center.x - bodyRadius, center.y - bodyRadius),
                    size = Size(bodyRadius * 2f, bodyRadius * 2f),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            } else if (isReady) {
                // Pulsing inner rim
                drawCircle(
                    color = TextPrimary.copy(alpha = 0.45f + pulsePhase * 0.45f),
                    radius = bodyRadius * (0.94f + pulsePhase * 0.04f),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (isReady) Icons.Rounded.ElectricBolt else Icons.Rounded.Bolt,
                contentDescription = null,
                tint = when {
                    !isReady -> DisabledContent
                    pressed -> PitchBlack
                    else -> TextPrimary
                },
                modifier = Modifier.size(if (compact) 18.dp else 26.dp)
            )
            Text(
                text = stringResource(R.string.ctrl_power_shot),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (compact) 8.sp else 11.sp,
                    letterSpacing = 0.6.sp
                ),
                color = when {
                    !isReady -> DisabledContent
                    pressed -> PitchBlack
                    else -> TextPrimary
                },
                maxLines = 1
            )
            Text(
                text = cdLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (compact) 9.sp else 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = when {
                    !isReady -> TextSecondary
                    pressed -> PitchBlack
                    else -> PowerGold
                },
                maxLines = 1,
                modifier = Modifier.testTag("${palette.tagPrefix}_power_status")
            )
        }
    }
}

/**
 * Compact top HUD strip showing score, match timer, connection signal/ping, and exit button.
 */
@Composable
fun HudStrip(
    scoreP1: Int,
    scoreP2: Int,
    timeLeftSeconds: Float,
    phase: String,
    signalLevel: SignalLevel,
    pingMs: Long?,
    isStateStale: Boolean,
    compact: Boolean,
    onExitClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val signalColor = when (signalLevel) {
        SignalLevel.EXCELLENT -> VoltGreen
        SignalLevel.GOOD -> VoltGreen.copy(alpha = 0.85f)
        SignalLevel.FAIR -> PowerGold
        SignalLevel.POOR -> AlertRed
        SignalLevel.RECONNECTING -> AlertRed
    }
    val activeBars = when (signalLevel) {
        SignalLevel.EXCELLENT -> 4
        SignalLevel.GOOD -> 3
        SignalLevel.FAIR -> 2
        SignalLevel.POOR -> 1
        SignalLevel.RECONNECTING -> 0
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 48.dp else 54.dp)
            .clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
            .background(PitchBlack.copy(alpha = 0.82f))
            .border(
                width = 1.dp,
                color = CarbonBorder.copy(alpha = 0.7f),
                shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
            )
            .padding(start = 14.dp, end = 4.dp)
            .testTag("hud_strip")
    ) {
        // Left: signal bars + ping readout
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.width(if (compact) 84.dp else 108.dp)
        ) {
            SignalBars(activeBars = activeBars, color = signalColor)
            Spacer(modifier = Modifier.width(6.dp))
            val pingLabel = when {
                isStateStale -> stringResource(R.string.hud_ping_stale)
                pingMs != null -> stringResource(R.string.hud_ping_ms, pingMs)
                else -> stringResource(R.string.hud_live)
            }
            Text(
                text = pingLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = if (compact) 9.sp else 11.sp),
                color = signalColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("hud_ping_text")
            )
        }

        // Center: Scoreboard + match timer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            ScoreBadge(
                label = stringResource(R.string.hud_p1_label),
                score = scoreP1,
                color = P1Primary,
                compact = compact,
                testTag = "hud_score_p1"
            )
            Spacer(modifier = Modifier.width(if (compact) 10.dp else 16.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = VoltPitchViewModel.formatTimer(timeLeftSeconds),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = com.example.ui.theme.JetBrainsMonoFamily,
                        fontSize = if (compact) 15.sp else 18.sp
                    ),
                    color = TextPrimary,
                    modifier = Modifier.testTag("hud_timer")
                )
                if (phase.isNotBlank()) {
                    Text(
                        text = phase.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (compact) 8.sp else 9.sp,
                            letterSpacing = 1.sp
                        ),
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.width(if (compact) 10.dp else 16.dp))
            ScoreBadge(
                label = stringResource(R.string.hud_p2_label),
                score = scoreP2,
                color = P2Primary,
                compact = compact,
                testTag = "hud_score_p2"
            )
        }

        // Right: Disconnect / Exit button (48dp target!)
        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier.width(if (compact) 84.dp else 108.dp)
        ) {
            IconButton(
                onClick = onExitClick,
                modifier = Modifier.testTag("hud_exit_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.hud_disconnect),
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ScoreBadge(
    label: String,
    score: Int,
    color: Color,
    compact: Boolean,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 9.sp else 10.sp
            ),
            color = color
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "$score",
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = if (compact) 16.sp else 20.sp
            ),
            color = TextPrimary,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SignalBars(activeBars: Int, color: Color) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.height(14.dp)
    ) {
        for (i in 1..4) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(i * 0.25f)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(if (i <= activeBars) color else CarbonBorder)
            )
        }
    }
}

@Composable
fun ReconnectingBanner(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "reconnect_spin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing)
        ),
        label = "spin_deg"
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(AlertRedDeep.copy(alpha = 0.94f))
                .border(1.dp, AlertRed.copy(alpha = 0.85f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("reconnecting_banner")
        ) {
            Icon(
                imageVector = Icons.Rounded.Sync,
                contentDescription = null,
                tint = AlertRed,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = rotation }
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.hud_reconnecting),
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp),
                color = TextPrimary
            )
        }
    }
}
