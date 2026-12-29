package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.protocol.GameMode
import com.example.protocol.MatchState
import com.example.protocol.PlayerInputState
import com.example.ui.AppScreen
import com.example.ui.VoltPitchUiState
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.RemoteScreen
import com.example.ui.theme.VoltPitchTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w892dp-h412dp-land")
class VoltPitchControllerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `home screen shows VoltPitch branding, scan CTA, and browser instruction`() {
        composeRule.setContent {
            VoltPitchTheme {
                HomeScreen(onScanQrClick = {})
            }
        }
        composeRule.onNodeWithText("VOLTPITCH").assertIsDisplayed()
        composeRule.onNodeWithTag("scan_qr_button").assertIsDisplayed()
        composeRule.onNodeWithText("Scan the QR code shown on the game screen in your browser.")
            .assertIsDisplayed()
    }

    @Test
    fun `dual mode renders full-screen controls, boost meter, and power shot cooldown to ready`() {
        var powerPressed = false
        var uiState by mutableStateOf(
            VoltPitchUiState(
                screen = AppScreen.REMOTE,
                mode = GameMode.DUAL,
                assignedPlayer = 2,
                isConnected = true,
                pingMs = 28L,
                matchState = MatchState(
                    phase = "LIVE",
                    timeLeft = 185f,
                    scoreP1 = 1,
                    scoreP2 = 3,
                    boostP1 = 40f,
                    boostP2 = 72f,
                    powerReadyInP1 = 50f,
                    powerReadyInP2 = 45f
                )
            )
        )

        composeRule.setContent {
            VoltPitchTheme {
                Box(modifier = Modifier.size(width = 892.dp, height = 412.dp)) {
                    RemoteScreen(
                        uiState = uiState,
                        onJoystickChange = { _, _, _ -> },
                        onJumpChange = { _, _ -> },
                        onBoostChange = { _, _ -> },
                        onDriftChange = { _, _ -> },
                        onPowerChange = { player, pressed ->
                            if (player == 2) powerPressed = pressed
                        },
                        onDisconnect = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("dual_full_remote_p2").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_joystick").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_jump_button").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_boost_button").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_drift_button").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_power_button").assertIsDisplayed()
        composeRule.onNodeWithTag("hud_timer").assertTextEquals("3:05")
        composeRule.onNodeWithTag("hud_score_p2").assertTextEquals("3")
        composeRule.onNodeWithTag("p2_power_status").assertTextEquals("45s")

        // While cooling down, pressing Power Shot must NOT fire
        composeRule.onNodeWithTag("p2_power_button").performTouchInput {
            down(center)
        }
        composeRule.waitForIdle()
        assertFalse("Power shot must be disabled during cooldown", powerPressed)
        composeRule.onNodeWithTag("p2_power_button").performTouchInput {
            up()
        }

        // Server signals Power Shot is ready (0s)
        uiState = uiState.copy(matchState = uiState.matchState.copy(powerReadyInP2 = 0f))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("p2_power_status").assertTextEquals("READY")

        composeRule.onNodeWithTag("p2_power_button").performTouchInput {
            down(center)
        }
        composeRule.waitForIdle()
        assertTrue("Power shot must fire when ready", powerPressed)
    }

    @Test
    fun `single split mode renders both halves and handles simultaneous multi-touch independently`() {
        var p1JumpHeld = false
        var p2BoostHeld = false
        var uiState by mutableStateOf(
            VoltPitchUiState(
                screen = AppScreen.REMOTE,
                mode = GameMode.SINGLE,
                isConnected = true,
                pingMs = 31L,
                matchState = MatchState(
                    phase = "LIVE",
                    timeLeft = 120f,
                    scoreP1 = 2,
                    scoreP2 = 2,
                    boostP1 = 80f,
                    boostP2 = 65f,
                    powerReadyInP1 = 12f,
                    powerReadyInP2 = 0f
                )
            )
        )

        composeRule.setContent {
            VoltPitchTheme {
                Box(modifier = Modifier.size(width = 892.dp, height = 412.dp)) {
                    RemoteScreen(
                        uiState = uiState,
                        onJoystickChange = { _, _, _ -> },
                        onJumpChange = { player, pressed ->
                            if (player == 1) {
                                p1JumpHeld = pressed
                                uiState = uiState.copy(p1Input = uiState.p1Input.copy(jump = pressed))
                            }
                        },
                        onBoostChange = { player, pressed ->
                            if (player == 2) {
                                p2BoostHeld = pressed
                                uiState = uiState.copy(p2Input = uiState.p2Input.copy(boost = pressed))
                            }
                        },
                        onDriftChange = { _, _ -> },
                        onPowerChange = { _, _ -> },
                        onDisconnect = {}
                    )
                }
            }
        }

        // Verify both halves exist simultaneously
        composeRule.onNodeWithTag("single_split_remote").assertIsDisplayed()
        composeRule.onNodeWithTag("split_half_p1").assertIsDisplayed()
        composeRule.onNodeWithTag("split_half_p2").assertIsDisplayed()
        composeRule.onNodeWithTag("p1_joystick").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_joystick").assertIsDisplayed()
        composeRule.onNodeWithTag("p1_jump_button").assertIsDisplayed()
        composeRule.onNodeWithTag("p2_boost_button").assertIsDisplayed()

        // Measure exact screen positions of P1 Jump (left half) and P2 Boost (right half)
        val p1JumpCenter: Offset = composeRule.onNodeWithTag("p1_jump_button")
            .fetchSemanticsNode().boundsInRoot.center
        val p2BoostCenter: Offset = composeRule.onNodeWithTag("p2_boost_button")
            .fetchSemanticsNode().boundsInRoot.center

        // Inject TWO simultaneous pointers with distinct pointerIds
        composeRule.onRoot().performTouchInput {
            down(pointerId = 1, position = p1JumpCenter)
            down(pointerId = 2, position = p2BoostCenter)
        }
        composeRule.waitForIdle()

        assertTrue("P1 Jump must be held during multi-touch", p1JumpHeld)
        assertTrue("P2 Boost must be held simultaneously during multi-touch", p2BoostHeld)

        // Release ONLY pointer 1 (P1 Jump) — P2 Boost must remain held
        composeRule.onRoot().performTouchInput {
            up(pointerId = 1)
        }
        composeRule.waitForIdle()

        assertFalse("P1 Jump must release when finger 1 lifts", p1JumpHeld)
        assertTrue("P2 Boost must stay held when finger 1 lifts", p2BoostHeld)

        // Release pointer 2
        composeRule.onRoot().performTouchInput {
            up(pointerId = 2)
        }
        composeRule.waitForIdle()
        assertFalse("P2 Boost must release when finger 2 lifts", p2BoostHeld)
    }
}
