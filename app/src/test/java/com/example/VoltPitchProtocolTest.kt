package com.example

import com.example.protocol.GameMode
import com.example.protocol.PlayerInputState
import com.example.protocol.QrParseResult
import com.example.protocol.QrSlot
import com.example.protocol.ServerMessage
import com.example.protocol.VoltPitchProtocol
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoltPitchProtocolTest {

    @Test
    fun `parseQrPayload accepts valid both, slot 1, and slot 2`() {
        val both = VoltPitchProtocol.parseQrPayload(
            """{"v":2,"server":"wss://game.voltpitch.example/ws","token":"abc-123","slot":"both"}"""
        )
        assertTrue(both is QrParseResult.Valid)
        val bothPayload = (both as QrParseResult.Valid).payload
        assertEquals(2, bothPayload.version)
        assertEquals("wss://game.voltpitch.example/ws", bothPayload.server)
        assertEquals("abc-123", bothPayload.token)
        assertEquals(QrSlot.BOTH, bothPayload.slot)

        val p1 = VoltPitchProtocol.parseQrPayload(
            """{"v":2,"server":"wss://game.voltpitch.example:8443/ws","token":"tok1","slot":1}"""
        )
        assertEquals(QrSlot.PLAYER_1, (p1 as QrParseResult.Valid).payload.slot)

        val p2 = VoltPitchProtocol.parseQrPayload(
            """{"v":2,"server":"wss://game.voltpitch.example/ws","token":"tok2","slot":2}"""
        )
        assertEquals(QrSlot.PLAYER_2, (p2 as QrParseResult.Valid).payload.slot)
    }

    @Test
    fun `parseQrPayload rejects wrong format, insecure scheme, bad version, or bad slot`() {
        val invalidSamples = listOf(
            "",
            "https://voltpitch.example",
            "[]",
            "{not json}",
            """{"v":1,"server":"wss://host/ws","token":"abc","slot":"both"}""",
            """{"v":"2","server":"wss://host/ws","token":"abc","slot":"both"}""",
            """{"v":2,"server":"ws://host/ws","token":"abc","slot":"both"}""",
            """{"v":2,"server":"http://host/ws","token":"abc","slot":"both"}""",
            """{"v":2,"server":"wss://","token":"abc","slot":"both"}""",
            """{"v":2,"server":"wss://host/ws","token":"","slot":"both"}""",
            """{"v":2,"server":"wss://host/ws","token":"abc","slot":"1"}""",
            """{"v":2,"server":"wss://host/ws","token":"abc","slot":3}""",
            """{"v":2,"server":"wss://host/ws","token":"abc","slot":0}""",
            """{"v":2,"server":"wss://host/ws","token":"abc"}"""
        )

        for (sample in invalidSamples) {
            val res = VoltPitchProtocol.parseQrPayload(sample)
            assertTrue("Expected invalid for sample: $sample", res is QrParseResult.Invalid)
        }
    }

    @Test
    fun `parseServerMessage handles joined, state, and ignores malformed messages`() {
        val joined = VoltPitchProtocol.parseServerMessage(
            """{"type":"joined","mode":"single","player":1}"""
        )
        assertEquals(ServerMessage.Joined(GameMode.SINGLE, 1), joined)

        val joinedDual = VoltPitchProtocol.parseServerMessage(
            """{"type":"joined","mode":"dual","player":2}"""
        )
        assertEquals(ServerMessage.Joined(GameMode.DUAL, 2), joinedDual)

        val stateMsg = VoltPitchProtocol.parseServerMessage(
            """{"type":"state","phase":"LIVE","timeLeft":142.5,"score":[3,2],"boost":[78.5,12],"powerReadyIn":[0,43.2]}"""
        ) as? ServerMessage.State
        assertNotNull(stateMsg)
        assertEquals("LIVE", stateMsg!!.matchState.phase)
        assertEquals(142.5f, stateMsg.matchState.timeLeft, 0.01f)
        assertEquals(3, stateMsg.matchState.scoreP1)
        assertEquals(2, stateMsg.matchState.scoreP2)
        assertEquals(78.5f, stateMsg.matchState.boostP1, 0.01f)
        assertEquals(12f, stateMsg.matchState.boostP2, 0.01f)
        assertEquals(0f, stateMsg.matchState.powerReadyInP1, 0.01f)
        assertEquals(43.2f, stateMsg.matchState.powerReadyInP2, 0.01f)

        // Malformed / unexpected messages must safely return null
        val junk = listOf(
            "",
            "broken",
            "{}",
            """{"type":"unknown"}""",
            """{"type":"joined","mode":"triple","player":1}""",
            """{"type":"joined","mode":"dual","player":9}""",
            """{"type":123}"""
        )
        for (item in junk) {
            assertNull("Expected null for: $item", VoltPitchProtocol.parseServerMessage(item))
        }
    }

    @Test
    fun `buildJoinMessage and buildInputMessage emit exact keys and clamped axes`() {
        val joinJson = JSONObject(VoltPitchProtocol.buildJoinMessage("secret", "dev-uuid"))
        assertEquals("join", joinJson.getString("type"))
        assertEquals("secret", joinJson.getString("token"))
        assertEquals("dev-uuid", joinJson.getString("deviceId"))

        val inputJson = JSONObject(
            VoltPitchProtocol.buildInputMessage(
                player = 2,
                input = PlayerInputState(
                    throttle = 1.8f,
                    steer = Float.NaN,
                    tilt = -1.4f,
                    jump = true,
                    boost = false,
                    drift = true,
                    power = false
                ),
                seq = 42L
            )
        )
        assertEquals("input", inputJson.getString("type"))
        assertEquals(2, inputJson.getInt("player"))
        assertEquals(1.0, inputJson.getDouble("throttle"), 0.001)
        assertEquals(0.0, inputJson.getDouble("steer"), 0.001)
        assertEquals(-1.0, inputJson.getDouble("tilt"), 0.001)
        assertTrue(inputJson.getBoolean("jump"))
        assertFalse(inputJson.getBoolean("boost"))
        assertTrue(inputJson.getBoolean("drift"))
        assertFalse(inputJson.getBoolean("power"))
        assertEquals(42L, inputJson.getLong("seq"))
    }
}
