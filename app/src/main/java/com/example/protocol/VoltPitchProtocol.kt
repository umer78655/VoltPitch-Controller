package com.example.protocol

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import kotlin.math.abs
import kotlin.math.round

enum class QrSlot {
    BOTH,
    PLAYER_1,
    PLAYER_2
}

data class QrPayload(
    val version: Int,
    val server: String,
    val token: String,
    val slot: QrSlot
)

enum class GameMode {
    SINGLE,
    DUAL
}

sealed class QrParseResult {
    data class Valid(val payload: QrPayload) : QrParseResult()
    data class Invalid(val reason: String) : QrParseResult()
}

data class MatchState(
    val phase: String = "WAITING",
    val timeLeft: Float = 0f,
    val scoreP1: Int = 0,
    val scoreP2: Int = 0,
    val boostP1: Float = 100f,
    val boostP2: Float = 100f,
    val powerReadyInP1: Float = 60f,
    val powerReadyInP2: Float = 60f
) {
    fun boostFor(player: Int): Float = if (player == 1) boostP1 else boostP2
    fun powerReadyInFor(player: Int): Float = if (player == 1) powerReadyInP1 else powerReadyInP2
}

sealed class ServerMessage {
    data class Joined(val mode: GameMode, val player: Int) : ServerMessage()
    data class State(val matchState: MatchState) : ServerMessage()
}

data class PlayerInputState(
    val throttle: Float = 0f,
    val steer: Float = 0f,
    val tilt: Float = 0f,
    val jump: Boolean = false,
    val boost: Boolean = false,
    val drift: Boolean = false,
    val power: Boolean = false
) {
    companion object {
        val NEUTRAL = PlayerInputState()
    }
}

object VoltPitchProtocol {
    const val SUPPORTED_VERSION = 2
    private const val MAX_QR_LENGTH = 2048
    private const val MAX_TOKEN_LENGTH = 512
    private const val MAX_SERVER_LENGTH = 512

    fun parseQrPayload(raw: String): QrParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_QR_LENGTH) {
            return QrParseResult.Invalid("Unrecognized QR code format.")
        }
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return QrParseResult.Invalid("QR code is not VoltPitch connection data.")
        }

        val json = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            return QrParseResult.Invalid("Malformed JSON in QR code.")
        }

        val version = strictInt(json, "v")
            ?: return QrParseResult.Invalid("Missing or invalid protocol version.")
        if (version != SUPPORTED_VERSION) {
            return QrParseResult.Invalid("Unsupported VoltPitch QR version.")
        }

        val server = strictString(json, "server")?.trim()
            ?: return QrParseResult.Invalid("Missing game server address.")
        if (server.length > MAX_SERVER_LENGTH || !isValidWssUrl(server)) {
            return QrParseResult.Invalid("Server address must be a valid wss:// URL.")
        }

        val token = strictString(json, "token")?.trim()
            ?: return QrParseResult.Invalid("Missing session token.")
        if (token.isEmpty() || token.length > MAX_TOKEN_LENGTH || token.any { it.code < 0x20 || it.code == 0x7F }) {
            return QrParseResult.Invalid("Session token is invalid.")
        }

        if (!json.has("slot") || json.isNull("slot")) {
            return QrParseResult.Invalid("Missing player slot assignment.")
        }
        val slot = when (val rawSlot = json.opt("slot")) {
            "both" -> QrSlot.BOTH
            is Int -> when (rawSlot) {
                1 -> QrSlot.PLAYER_1
                2 -> QrSlot.PLAYER_2
                else -> return QrParseResult.Invalid("Invalid player slot value.")
            }
            is Long -> when (rawSlot) {
                1L -> QrSlot.PLAYER_1
                2L -> QrSlot.PLAYER_2
                else -> return QrParseResult.Invalid("Invalid player slot value.")
            }
            else -> return QrParseResult.Invalid("Invalid player slot format.")
        }

        return QrParseResult.Valid(
            QrPayload(
                version = version,
                server = server,
                token = token,
                slot = slot
            )
        )
    }

    fun isValidWssUrl(url: String): Boolean {
        if (url.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return false
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            scheme == "wss" && !host.isNullOrBlank() && uri.port in -1..65535
        } catch (_: Exception) {
            false
        }
    }

    fun parseServerMessage(raw: String): ServerMessage? {
        if (raw.isBlank()) return null
        val json = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return null
        }

        val type = strictString(json, "type") ?: return null
        return when (type) {
            "joined" -> parseJoined(json)
            "state" -> parseState(json)
            else -> null
        }
    }

    private fun parseJoined(json: JSONObject): ServerMessage.Joined? {
        val mode = when (strictString(json, "mode")) {
            "single" -> GameMode.SINGLE
            "dual" -> GameMode.DUAL
            else -> return null
        }
        val player = strictInt(json, "player") ?: return null
        if (player != 1 && player != 2) return null
        return ServerMessage.Joined(mode = mode, player = player)
    }

    private fun parseState(json: JSONObject): ServerMessage.State? {
        val phase = strictString(json, "phase")?.take(32) ?: "LIVE"
        val timeLeft = (strictFiniteDouble(json, "timeLeft") ?: 0.0)
            .coerceIn(0.0, 99_999.0)
            .toFloat()

        val scorePair = parseIntPair(json.optJSONArray("score")) ?: (0 to 0)
        val boostPair = parseFloatPair(json.optJSONArray("boost"), min = 0f, max = 100f) ?: (100f to 100f)
        val powerPair = parseFloatPair(json.optJSONArray("powerReadyIn"), min = 0f, max = 600f) ?: (0f to 0f)

        return ServerMessage.State(
            MatchState(
                phase = phase,
                timeLeft = timeLeft,
                scoreP1 = scorePair.first.coerceIn(0, 999),
                scoreP2 = scorePair.second.coerceIn(0, 999),
                boostP1 = boostPair.first,
                boostP2 = boostPair.second,
                powerReadyInP1 = powerPair.first,
                powerReadyInP2 = powerPair.second
            )
        )
    }

    fun buildJoinMessage(token: String, deviceId: String): String {
        val obj = JSONObject()
        obj.put("type", "join")
        obj.put("token", token)
        obj.put("deviceId", deviceId)
        return obj.toString()
    }

    fun buildInputMessage(
        player: Int,
        input: PlayerInputState,
        seq: Long
    ): String {
        val obj = JSONObject()
        obj.put("type", "input")
        obj.put("player", player.coerceIn(1, 2))
        obj.put("throttle", sanitizeAxis(input.throttle))
        obj.put("steer", sanitizeAxis(input.steer))
        obj.put("tilt", sanitizeAxis(input.tilt))
        obj.put("jump", input.jump)
        obj.put("boost", input.boost)
        obj.put("drift", input.drift)
        obj.put("power", input.power)
        obj.put("seq", seq.coerceAtLeast(0L))
        return obj.toString()
    }

    private fun sanitizeAxis(value: Float): Double {
        if (!value.isFinite()) return 0.0
        val clamped = value.coerceIn(-1f, 1f)
        val rounded = round(clamped * 1000.0) / 1000.0
        return if (abs(rounded) < 0.0005) 0.0 else rounded
    }

    private fun strictString(json: JSONObject, key: String): String? {
        if (!json.has(key) || json.isNull(key)) return null
        val value = json.opt(key)
        return value as? String
    }

    private fun strictInt(json: JSONObject, key: String): Int? {
        if (!json.has(key) || json.isNull(key)) return null
        return when (val value = json.opt(key)) {
            is Int -> value
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
            else -> null
        }
    }

    private fun strictFiniteDouble(json: JSONObject, key: String): Double? {
        if (!json.has(key) || json.isNull(key)) return null
        return when (val value = json.opt(key)) {
            is Double -> if (value.isFinite()) value else null
            is Float -> if (value.isFinite()) value.toDouble() else null
            is Int -> value.toDouble()
            is Long -> value.toDouble()
            else -> null
        }
    }

    private fun parseIntPair(array: JSONArray?): Pair<Int, Int>? {
        if (array == null || array.length() < 2) return null
        val first = strictArrayInt(array, 0) ?: return null
        val second = strictArrayInt(array, 1) ?: return null
        return first to second
    }

    private fun parseFloatPair(array: JSONArray?, min: Float, max: Float): Pair<Float, Float>? {
        if (array == null || array.length() < 2) return null
        val first = strictArrayDouble(array, 0)?.toFloat()?.coerceIn(min, max) ?: return null
        val second = strictArrayDouble(array, 1)?.toFloat()?.coerceIn(min, max) ?: return null
        return first to second
    }

    private fun strictArrayInt(array: JSONArray, index: Int): Int? {
        if (array.isNull(index)) return null
        return when (val value = array.opt(index)) {
            is Int -> value
            is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
            is Double -> if (value.isFinite() && value % 1.0 == 0.0 && value in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) value.toInt() else null
            else -> null
        }
    }

    private fun strictArrayDouble(array: JSONArray, index: Int): Double? {
        if (array.isNull(index)) return null
        return when (val value = array.opt(index)) {
            is Double -> if (value.isFinite()) value else null
            is Float -> if (value.isFinite()) value.toDouble() else null
            is Int -> value.toDouble()
            is Long -> value.toDouble()
            else -> null
        }
    }
}
