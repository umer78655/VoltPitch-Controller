package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.network.OkHttpWebSocketTransport
import com.example.network.SocketListener
import com.example.network.SocketSession
import com.example.network.WebSocketTransport
import com.example.protocol.GameMode
import com.example.protocol.MatchState
import com.example.protocol.PlayerInputState
import com.example.protocol.QrParseResult
import com.example.protocol.QrPayload
import com.example.protocol.ServerMessage
import com.example.protocol.VoltPitchProtocol
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToLong

enum class AppScreen {
    HOME,
    SCANNER,
    CONNECTING,
    CONNECTED,
    REMOTE,
    CONNECTION_FAILED
}

enum class SignalLevel {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    RECONNECTING
}

data class VoltPitchUiState(
    val screen: AppScreen = AppScreen.HOME,
    val qrInvalidReason: String? = null,
    val connectionError: String? = null,
    val mode: GameMode = GameMode.DUAL,
    val assignedPlayer: Int = 1,
    val matchState: MatchState = MatchState(),
    val isConnected: Boolean = false,
    val isReconnecting: Boolean = false,
    val reconnectAttempt: Int = 0,
    val pingMs: Long? = null,
    val isStateStale: Boolean = false,
    val isBackgrounded: Boolean = false,
    val p1Input: PlayerInputState = PlayerInputState.NEUTRAL,
    val p2Input: PlayerInputState = PlayerInputState.NEUTRAL
) {
    val signalLevel: SignalLevel
        get() = when {
            isReconnecting || !isConnected -> SignalLevel.RECONNECTING
            isStateStale -> SignalLevel.POOR
            pingMs == null -> SignalLevel.GOOD
            pingMs <= 60L -> SignalLevel.EXCELLENT
            pingMs <= 130L -> SignalLevel.GOOD
            pingMs <= 250L -> SignalLevel.FAIR
            else -> SignalLevel.POOR
        }

    fun inputFor(player: Int): PlayerInputState = if (player == 1) p1Input else p2Input
}

class VoltPitchViewModel(
    private val deviceIdProvider: () -> String,
    private val transport: WebSocketTransport = OkHttpWebSocketTransport(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : ViewModel() {

    private val _uiState = MutableStateFlow(VoltPitchUiState())
    val uiState: StateFlow<VoltPitchUiState> = _uiState.asStateFlow()

    private var activePayload: QrPayload? = null
    private var deviceId: String? = null
    private var socketSession: SocketSession? = null
    private var socketOpen = false
    private var joined = false
    private var hasJoinedOnce = false
    private var userRequestedDisconnect = false
    private var connectionAttemptId = 0

    private val seqCounter = AtomicLong(0L)
    private var lastStateReceivedMs: Long = 0L

    private var inputLoopJob: Job? = null
    private var reconnectJob: Job? = null
    private var connectedTransitionJob: Job? = null
    private var joinTimeoutJob: Job? = null

    private var p1InputRef: PlayerInputState = PlayerInputState.NEUTRAL
    private var p2InputRef: PlayerInputState = PlayerInputState.NEUTRAL
    private var isBackgroundedRef: Boolean = false

    fun openScanner() {
        _uiState.update {
            it.copy(
                screen = AppScreen.SCANNER,
                qrInvalidReason = null,
                connectionError = null
            )
        }
    }

    fun backToHome() {
        disconnectInternal()
        _uiState.value = VoltPitchUiState(screen = AppScreen.HOME)
    }

    fun clearInvalidQr() {
        _uiState.update { it.copy(qrInvalidReason = null) }
    }

    fun onQrScanned(raw: String): Boolean {
        return when (val result = VoltPitchProtocol.parseQrPayload(raw)) {
            is QrParseResult.Valid -> {
                activePayload = result.payload
                deviceId = deviceId ?: deviceIdProvider()
                userRequestedDisconnect = false
                hasJoinedOnce = false
                _uiState.update {
                    it.copy(
                        screen = AppScreen.CONNECTING,
                        qrInvalidReason = null,
                        connectionError = null,
                        isReconnecting = false,
                        reconnectAttempt = 0
                    )
                }
                startConnection()
                true
            }
            is QrParseResult.Invalid -> {
                _uiState.update { it.copy(qrInvalidReason = result.reason) }
                false
            }
        }
    }

    fun retryConnection() {
        if (activePayload == null) {
            openScanner()
            return
        }
        userRequestedDisconnect = false
        hasJoinedOnce = false
        _uiState.update {
            it.copy(
                screen = AppScreen.CONNECTING,
                connectionError = null,
                isReconnecting = false,
                reconnectAttempt = 0
            )
        }
        startConnection()
    }

    fun updateJoystick(player: Int, steer: Float, throttle: Float) {
        val clampedSteer = if (steer.isFinite()) steer.coerceIn(-1f, 1f) else 0f
        val clampedThrottle = if (throttle.isFinite()) throttle.coerceIn(-1f, 1f) else 0f
        val current = currentInput(player)
        // Same joystick vertical axis drives air tilt while airborne
        val updated = current.copy(
            steer = clampedSteer,
            throttle = clampedThrottle,
            tilt = clampedThrottle
        )
        setInput(player, updated, forceImmediateSend = false)
    }

    fun setJump(player: Int, pressed: Boolean) {
        val current = currentInput(player)
        if (current.jump == pressed) return
        setInput(player, current.copy(jump = pressed), forceImmediateSend = true)
    }

    fun setBoost(player: Int, pressed: Boolean) {
        val current = currentInput(player)
        if (current.boost == pressed) return
        setInput(player, current.copy(boost = pressed), forceImmediateSend = true)
    }

    fun setDrift(player: Int, pressed: Boolean) {
        val current = currentInput(player)
        if (current.drift == pressed) return
        setInput(player, current.copy(drift = pressed), forceImmediateSend = true)
    }

    fun setPower(player: Int, pressed: Boolean) {
        val current = currentInput(player)
        if (current.power == pressed) return
        setInput(player, current.copy(power = pressed), forceImmediateSend = true)
    }

    fun onAppPaused() {
        isBackgroundedRef = true
        p1InputRef = PlayerInputState.NEUTRAL
        p2InputRef = PlayerInputState.NEUTRAL
        _uiState.update {
            it.copy(
                isBackgrounded = true,
                p1Input = PlayerInputState.NEUTRAL,
                p2Input = PlayerInputState.NEUTRAL
            )
        }
        sendImmediateNeutralForAll()
    }

    fun onAppResumed() {
        isBackgroundedRef = false
        _uiState.update { it.copy(isBackgrounded = false) }
    }

    fun enterRemoteDirectForPreviewOrTest(mode: GameMode, assignedPlayer: Int) {
        hasJoinedOnce = true
        joined = true
        socketOpen = true
        _uiState.update {
            it.copy(
                screen = AppScreen.REMOTE,
                mode = mode,
                assignedPlayer = assignedPlayer.coerceIn(1, 2),
                isConnected = true,
                isReconnecting = false
            )
        }
    }

    private fun startConnection() {
        val payload = activePayload ?: return
        val id = deviceId ?: deviceIdProvider().also { deviceId = it }

        reconnectJob?.cancel()
        joinTimeoutJob?.cancel()
        inputLoopJob?.cancel()
        socketSession?.cancel()
        socketSession = null
        socketOpen = false
        joined = false

        val attemptId = ++connectionAttemptId

        val listener = object : SocketListener {
            override fun onOpen(handshakeRttMs: Long) {
                viewModelScope.launch(ioDispatcher) {
                    if (attemptId != connectionAttemptId || userRequestedDisconnect) return@launch
                    socketOpen = true
                    _uiState.update { it.copy(pingMs = handshakeRttMs) }
                    val joinJson = VoltPitchProtocol.buildJoinMessage(payload.token, id)
                    socketSession?.send(joinJson)
                    startJoinTimeout(attemptId)
                }
            }

            override fun onMessage(text: String) {
                val parsed = VoltPitchProtocol.parseServerMessage(text) ?: return
                viewModelScope.launch(ioDispatcher) {
                    if (attemptId != connectionAttemptId || userRequestedDisconnect) return@launch
                    handleServerMessage(parsed)
                }
            }

            override fun onClosed(code: Int, reason: String) {
                viewModelScope.launch(ioDispatcher) {
                    if (attemptId != connectionAttemptId || userRequestedDisconnect) return@launch
                    handleSocketDrop(reason.ifBlank { "Connection closed" })
                }
            }

            override fun onFailure(errorMessage: String) {
                viewModelScope.launch(ioDispatcher) {
                    if (attemptId != connectionAttemptId || userRequestedDisconnect) return@launch
                    handleSocketDrop(errorMessage)
                }
            }
        }

        socketSession = try {
            transport.connect(payload.server, listener)
        } catch (e: Exception) {
            handleSocketDrop(e.message ?: "Unable to connect to game server")
            null
        }
    }

    private fun startJoinTimeout(attemptId: Int) {
        joinTimeoutJob?.cancel()
        joinTimeoutJob = viewModelScope.launch(ioDispatcher) {
            delay(JOIN_TIMEOUT_MS)
            if (attemptId == connectionAttemptId && !joined && !userRequestedDisconnect) {
                socketSession?.cancel()
                handleSocketDrop("Server did not confirm join in time.")
            }
        }
    }

    private fun handleServerMessage(message: ServerMessage) {
        when (message) {
            is ServerMessage.Joined -> {
                joinTimeoutJob?.cancel()
                val wasFirstJoin = !hasJoinedOnce
                joined = true
                hasJoinedOnce = true
                lastStateReceivedMs = clockMs()
                _uiState.update {
                    it.copy(
                        mode = message.mode,
                        assignedPlayer = message.player,
                        isConnected = true,
                        isReconnecting = false,
                        reconnectAttempt = 0,
                        isStateStale = false,
                        connectionError = null,
                        screen = if (wasFirstJoin) AppScreen.CONNECTED else it.screen
                    )
                }
                startInputLoop()
                if (wasFirstJoin) {
                    connectedTransitionJob?.cancel()
                    connectedTransitionJob = viewModelScope.launch(ioDispatcher) {
                        delay(CONNECTED_ANIMATION_MS)
                        _uiState.update { state ->
                            if (state.screen == AppScreen.CONNECTED) {
                                state.copy(screen = AppScreen.REMOTE)
                            } else {
                                state
                            }
                        }
                    }
                }
            }

            is ServerMessage.State -> {
                lastStateReceivedMs = clockMs()
                _uiState.update {
                    it.copy(
                        matchState = message.matchState,
                        isStateStale = false
                    )
                }
            }
        }
    }

    private fun handleSocketDrop(reason: String) {
        joinTimeoutJob?.cancel()
        inputLoopJob?.cancel()
        socketOpen = false
        joined = false
        socketSession = null

        if (userRequestedDisconnect) return

        if (hasJoinedOnce) {
            val nextAttempt = _uiState.value.reconnectAttempt + 1
            _uiState.update {
                it.copy(
                    isConnected = false,
                    isReconnecting = true,
                    reconnectAttempt = nextAttempt
                )
            }
            scheduleReconnect(nextAttempt)
        } else {
            _uiState.update {
                it.copy(
                    screen = AppScreen.CONNECTION_FAILED,
                    isConnected = false,
                    isReconnecting = false,
                    connectionError = reason
                )
            }
        }
    }

    private fun scheduleReconnect(attempt: Int) {
        reconnectJob?.cancel()
        val backoffMs = (BASE_RECONNECT_MS * (1L shl (attempt - 1).coerceAtMost(3)))
            .coerceAtMost(MAX_RECONNECT_MS)
        reconnectJob = viewModelScope.launch(ioDispatcher) {
            delay(backoffMs)
            if (!userRequestedDisconnect && activePayload != null) {
                startConnection()
            }
        }
    }

    private fun startInputLoop() {
        inputLoopJob?.cancel()
        inputLoopJob = viewModelScope.launch(ioDispatcher) {
            while (isActive && socketOpen && joined && !userRequestedDisconnect) {
                val now = clockMs()
                if (lastStateReceivedMs > 0L) {
                    val stale = (now - lastStateReceivedMs) > STALE_STATE_THRESHOLD_MS
                    if (_uiState.value.isStateStale != stale) {
                        _uiState.update { it.copy(isStateStale = stale) }
                    }
                }
                sendCurrentFrame()
                delay(INPUT_INTERVAL_MS)
            }
        }
    }

    private fun controlledPlayers(): List<Int> {
        val state = _uiState.value
        return if (state.mode == GameMode.SINGLE) {
            listOf(1, 2)
        } else {
            listOf(state.assignedPlayer)
        }
    }

    private fun sendCurrentFrame() {
        val session = socketSession ?: return
        if (!socketOpen || !joined) return
        for (player in controlledPlayers()) {
            val input = if (isBackgroundedRef) PlayerInputState.NEUTRAL else currentInput(player)
            val json = VoltPitchProtocol.buildInputMessage(
                player = player,
                input = input,
                seq = seqCounter.incrementAndGet()
            )
            session.send(json)
        }
    }

    private fun sendImmediateNeutralForAll() {
        val session = socketSession ?: return
        if (!socketOpen || !joined) return
        for (player in controlledPlayers()) {
            val json = VoltPitchProtocol.buildInputMessage(
                player = player,
                input = PlayerInputState.NEUTRAL,
                seq = seqCounter.incrementAndGet()
            )
            session.send(json)
        }
    }

    private fun sendImmediatePlayer(player: Int) {
        val session = socketSession ?: return
        if (!socketOpen || !joined || isBackgroundedRef) return
        if (player !in controlledPlayers()) return
        val json = VoltPitchProtocol.buildInputMessage(
            player = player,
            input = currentInput(player),
            seq = seqCounter.incrementAndGet()
        )
        session.send(json)
    }

    private fun currentInput(player: Int): PlayerInputState =
        if (player == 1) p1InputRef else p2InputRef

    private fun setInput(player: Int, updated: PlayerInputState, forceImmediateSend: Boolean) {
        if (isBackgroundedRef) return
        if (player == 1) {
            p1InputRef = updated
            _uiState.update { it.copy(p1Input = updated) }
        } else {
            p2InputRef = updated
            _uiState.update { it.copy(p2Input = updated) }
        }
        if (forceImmediateSend) {
            sendImmediatePlayer(player)
        }
    }

    private fun disconnectInternal() {
        userRequestedDisconnect = true
        connectionAttemptId++
        reconnectJob?.cancel()
        joinTimeoutJob?.cancel()
        inputLoopJob?.cancel()
        connectedTransitionJob?.cancel()
        if (socketOpen && joined) {
            sendImmediateNeutralForAll()
        }
        socketSession?.close(1000, "User disconnected")
        socketSession = null
        socketOpen = false
        joined = false
        hasJoinedOnce = false
        activePayload = null
        p1InputRef = PlayerInputState.NEUTRAL
        p2InputRef = PlayerInputState.NEUTRAL
    }

    override fun onCleared() {
        disconnectInternal()
        super.onCleared()
    }

    companion object {
        const val INPUT_INTERVAL_MS = 33L // ~30 Hz
        const val CONNECTED_ANIMATION_MS = 1050L
        const val JOIN_TIMEOUT_MS = 7000L
        const val BASE_RECONNECT_MS = 1000L
        const val MAX_RECONNECT_MS = 5000L
        const val STALE_STATE_THRESHOLD_MS = 2500L

        fun formatTimer(seconds: Float): String {
            val total = seconds.coerceAtLeast(0f).roundToLong()
            val mins = total / 60L
            val secs = total % 60L
            return "%d:%02d".format(java.util.Locale.US, mins, secs)
        }

        fun factory(deviceIdProvider: () -> String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return VoltPitchViewModel(deviceIdProvider = deviceIdProvider) as T
                }
            }
    }
}
