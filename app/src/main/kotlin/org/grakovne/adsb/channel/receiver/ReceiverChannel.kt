package org.grakovne.adsb.channel.receiver

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ConnectionState {
  data object Idle : ConnectionState

  data class Connecting(
    val host: String,
    val port: Int,
  ) : ConnectionState

  data class Connected(
    val host: String,
    val port: Int,
    val sinceMs: Long,
  ) : ConnectionState

  data class Failed(
    val host: String,
    val port: Int,
    val message: String,
  ) : ConnectionState
}

sealed interface SxEvent {
  data class Log(
    val record: SxLogRecord,
    val raw: String,
    val receivedAtMs: Long,
  ) : SxEvent

  data class Status(
    val status: SxStatus,
  ) : SxEvent

  data class Diag(
    val text: String,
    val receivedAtMs: Long,
  ) : SxEvent

  data class ParseError(
    val raw: String,
  ) : SxEvent

  data object DumpEnd : SxEvent
}

data class ChannelStats(
  val lines: Long = 0,
  val bytes: Long = 0,
  val dumps: Int = 0,
  val lastDumpAtMs: Long? = null,
)

/**
 * The TCP door into the board's field console. One connection, up to four seats on
 * the board side; everything the receiver prints is tee'd here, and commands like
 * `status` and `dump` are written back as plain lines. A dropped link is re-opened
 * every five seconds while the user still wants to be connected.
 */
@Singleton
class ReceiverChannel
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val preferences: ReceiverPreferences,
  ) : RunningComponent {
    private val json =
      Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
      }

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<SxEvent>(extraBufferCapacity = 8192)
    val events: SharedFlow<SxEvent> = _events.asSharedFlow()

    private val _lastStatus = MutableStateFlow<SxStatus?>(null)
    val lastStatus: StateFlow<SxStatus?> = _lastStatus.asStateFlow()

    private val _stats = MutableStateFlow(ChannelStats())
    val stats: StateFlow<ChannelStats> = _stats.asStateFlow()

    @Volatile private var socket: Socket? = null
    private var sessionJob: Job? = null
    private var wantConnected = false
    private var sessionHost = preferences.getHost()
    private var sessionPort = preferences.getPort()

    fun connect(
      host: String,
      port: Int,
    ) {
      sessionHost = host.trim()
      sessionPort = port
      if (sessionHost.isEmpty()) return
      wantConnected = true
      startSession()
    }

    fun disconnect() {
      wantConnected = false
      sessionJob?.cancel()
      sessionJob = null
      closeSocket()
      _state.value = ConnectionState.Idle
    }

    /** Re-open the saved receiver when the user left auto-connect on. */
    fun connectIfConfigured() {
      if (!preferences.getAutoConnect()) return
      connect(preferences.getHost(), preferences.getPort())
    }

    /** Ask the board for a fresh status line and journal dump. */
    fun requestRefresh() {
      if (_state.value !is ConnectionState.Connected) return
      sendCommand("status")
      sendCommand("dump")
    }

    private fun startSession() {
      sessionJob?.cancel()
      sessionJob =
        scope.launch(Dispatchers.IO) {
          while (wantConnected) {
            _state.value = ConnectionState.Connecting(sessionHost, sessionPort)
            val failure = runCatching { runSession() }.exceptionOrNull()
            if (!wantConnected) return@launch
            if (failure != null) {
              Timber.w(failure, "receiver session on $sessionHost:$sessionPort failed")
              _state.value =
                ConnectionState.Failed(
                  sessionHost,
                  sessionPort,
                  failure.message ?: failure.javaClass.simpleName,
                )
            }
            delay(RECONNECT_DELAY_MS)
          }
        }
    }

    private suspend fun runSession() {
      val s = Socket()
      socket = s
      try {
        s.connect(InetSocketAddress(sessionHost, sessionPort), CONNECT_TIMEOUT_MS)
        s.tcpNoDelay = true
        _state.value = ConnectionState.Connected(sessionHost, sessionPort, System.currentTimeMillis())
        sendCommand("status")
        sendCommand("dump")
        val refreshJob =
          scope.launch(Dispatchers.IO) {
            while (isActive) {
              delay(REFRESH_INTERVAL_MS)
              if (wantConnected) {
                sendCommand("status")
                sendCommand("dump")
              }
            }
          }
        try {
          readLoop(s)
        } finally {
          refreshJob.cancel()
        }
      } finally {
        runCatching { s.close() }
        socket = null
      }
    }

    private suspend fun readLoop(s: Socket) {
      val input = s.inputStream
      val buffer = ByteArray(CHUNK)
      val pending = ByteArrayOutputStream()
      while (currentCoroutineContext().isActive) {
        val n = input.read(buffer) // blocking, unblocked by closing the socket
        if (n < 0) break // the board closed its side
        _stats.update { it.copy(bytes = it.bytes + n) }
        pending.write(buffer, 0, n)
        val data = pending.toByteArray()
        var start = 0
        for (i in data.indices) {
          if (data[i] == NL) {
            val line = String(data, start, i - start, Charsets.UTF_8).trimEnd('\r')
            start = i + 1
            if (line.isNotEmpty()) handleLine(line)
          }
        }
        pending.reset()
        pending.write(data, start, data.size - start)
        if (pending.size() > MAX_LINE_BYTES) pending.reset() // a torn line, drop it
      }
    }

    private fun handleLine(line: String) {
      _stats.update { it.copy(lines = it.lines + 1) }
      val receivedAt = System.currentTimeMillis()
      when {
        SxLineParser.isLog(line) -> {
          val payload = SxLineParser.logPayload(line)
          runCatching { json.decodeFromString<SxLogRecord>(payload) }
            .onSuccess { _events.tryEmit(SxEvent.Log(it, line, receivedAt)) }
            .onFailure {
              Timber.w(it, "unparseable SXLOG line")
              _events.tryEmit(SxEvent.ParseError(line))
            }
        }

        line.startsWith("SXSTATUS ") -> {
          SxLineParser.parseStatus(line, receivedAt)?.let {
            _lastStatus.value = it
            _events.tryEmit(SxEvent.Status(it))
          }
        }

        SxLineParser.isEnd(line) -> {
          _stats.update { it.copy(dumps = it.dumps + 1, lastDumpAtMs = receivedAt) }
          _events.tryEmit(SxEvent.DumpEnd)
        }

        else -> {
          _events.tryEmit(SxEvent.Diag(line, receivedAt))
        }
      }
    }

    private fun sendCommand(command: String) {
      val s = socket ?: return
      runCatching {
        s.outputStream.write((command + "\n").toByteArray(Charsets.UTF_8))
        s.outputStream.flush()
      }.onFailure { Timber.w(it, "command send failed") }
    }

    private fun closeSocket() {
      runCatching { socket?.close() }
      socket = null
    }

    override fun onDestroy() {
      disconnect()
    }

    private companion object {
      const val CHUNK = 8192
      const val MAX_LINE_BYTES = 8192
      const val CONNECT_TIMEOUT_MS = 4000
      const val RECONNECT_DELAY_MS = 5_000L
      const val REFRESH_INTERVAL_MS = 60_000L
      private const val NL = '\n'.code.toByte()
    }
  }
