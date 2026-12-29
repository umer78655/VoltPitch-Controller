package com.example

import com.example.network.SocketListener
import com.example.network.SocketSession
import com.example.network.WebSocketTransport
import com.example.protocol.GameMode
import com.example.ui.AppScreen
import com.example.ui.VoltPitchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoltPitchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeTransport : WebSocketTransport {
        var connectCount = 0
        var lastUrl: String? = null
        var lastListener: SocketListener? = null
        val sentMessages = mutableListOf<String>()

        override fun connect(url: String, listener: SocketListener): SocketSession {
            connectCount++
            lastUrl = url
            lastListener = listener
            return object : SocketSession {
                override fun send(text: String): Boolean {
                    sentMessages.add(text)
                    return true
                }

                override fun close(code: Int, reason: String) = Unit
                override fun cancel() = Unit
            }
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `single mode joins, sends both players at 30Hz, handles pause neutral and reconnect`() = runTest {
        val transport = FakeTransport()
        val vm = VoltPitchViewModel(
            deviceIdProvider = { "phone-fixed-id" },
            transport = transport,
            ioDispatcher = testDispatcher
        )

        val validQr = """{"v":2,"server":"wss://play.voltpitch.example/ws","token":"tok-999","slot":"both"}"""
        assertTrue(vm.onQrScanned(validQr))
        assertEquals(AppScreen.CONNECTING, vm.uiState.value.screen)
        assertEquals(1, transport.connectCount)

        // Simulate open -> sends join with token and saved deviceId
        transport.lastListener!!.onOpen(handshakeRttMs = 38L)
        runCurrent()
        val joinObj = JSONObject(transport.sentMessages.first())
        assertEquals("join", joinObj.getString("type"))
        assertEquals("tok-999", joinObj.getString("token"))
        assertEquals("phone-fixed-id", joinObj.getString("deviceId"))

        // Malformed server frame must be ignored cleanly
        transport.lastListener!!.onMessage("{not valid json")
        runCurrent()
        assertEquals(AppScreen.CONNECTING, vm.uiState.value.screen)

        // Server replies joined in single mode
        transport.lastListener!!.onMessage("""{"type":"joined","mode":"single","player":1}""")
        runCurrent()
        assertEquals(AppScreen.CONNECTED, vm.uiState.value.screen)
        assertEquals(GameMode.SINGLE, vm.uiState.value.mode)

        // Advance past Connected animation -> Remote screen
        advanceTimeBy(VoltPitchViewModel.CONNECTED_ANIMATION_MS + 50L)
        runCurrent()
        assertEquals(AppScreen.REMOTE, vm.uiState.value.screen)

        // Both players should have received input packets
        val initialInputs = transport.sentMessages.drop(1).map { JSONObject(it) }
        assertTrue(initialInputs.any { it.getInt("player") == 1 })
        assertTrue(initialInputs.any { it.getInt("player") == 2 })

        // Verify jump edge sends immediately with pressed=true then pressed=false
        val beforeJump = transport.sentMessages.size
        vm.setJump(1, true)
        val afterJumpDown = JSONObject(transport.sentMessages[beforeJump])
        assertEquals(1, afterJumpDown.getInt("player"))
        assertTrue(afterJumpDown.getBoolean("jump"))

        vm.setJump(1, false)
        val afterJumpUp = JSONObject(transport.sentMessages[beforeJump + 1])
        assertEquals(1, afterJumpUp.getInt("player"))
        assertFalse(afterJumpUp.getBoolean("jump"))

        // Backgrounding immediately stops real input and emits neutral zeros
        vm.updateJoystick(2, steer = 0.9f, throttle = 1.0f)
        vm.setBoost(2, true)
        val beforePause = transport.sentMessages.size
        vm.onAppPaused()
        val pausePackets = transport.sentMessages.drop(beforePause).map { JSONObject(it) }
        assertEquals(2, pausePackets.size)
        pausePackets.forEach { pkt ->
            assertEquals(0.0, pkt.getDouble("throttle"), 0.0001)
            assertEquals(0.0, pkt.getDouble("steer"), 0.0001)
            assertEquals(0.0, pkt.getDouble("tilt"), 0.0001)
            assertFalse(pkt.getBoolean("jump"))
            assertFalse(pkt.getBoolean("boost"))
            assertFalse(pkt.getBoolean("drift"))
            assertFalse(pkt.getBoolean("power"))
        }

        // Unexpected socket drop triggers automatic reconnect without leaving Remote screen
        transport.lastListener!!.onFailure("Connection reset")
        runCurrent()
        assertEquals(AppScreen.REMOTE, vm.uiState.value.screen)
        assertTrue(vm.uiState.value.isReconnecting)

        advanceTimeBy(VoltPitchViewModel.BASE_RECONNECT_MS + 50L)
        runCurrent()
        assertEquals(2, transport.connectCount)
        assertEquals("wss://play.voltpitch.example/ws", transport.lastUrl)

        val beforeRejoin = transport.sentMessages.size
        transport.lastListener!!.onOpen(42L)
        runCurrent()
        val rejoinObj = JSONObject(transport.sentMessages[beforeRejoin])
        assertEquals("join", rejoinObj.getString("type"))
        assertEquals("tok-999", rejoinObj.getString("token"))
        assertEquals("phone-fixed-id", rejoinObj.getString("deviceId"))

        vm.backToHome()
    }
}
