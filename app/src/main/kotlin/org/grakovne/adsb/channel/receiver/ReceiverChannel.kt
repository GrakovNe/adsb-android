package org.grakovne.adsb.channel.receiver

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

sealed interface ConnectionState {
  data object Idle : ConnectionState

  data class Connecting(
    val host: String,
    val port: Int,
    val attempt: Int,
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

data class ChannelStats(
  val lines: Long = 0,
  val bytes: Long = 0,
  val dumps: Int = 0,
  val parseErrors: Long = 0,
  /** Observations dropped because the ingest backlog saturated its buffer. */
  val dropped: Long = 0,
  val lastDumpAtMs: Long? = null,
)

/**
 * The TCP door into the board's field console. One connection, up to four seats on
 * the board side; everything the receiver prints is tee'd here, and commands like
 * `status` and `dump` are written back as plain lines.
 *
 * Liveness: the board proves it is alive with `SXCLOCK` at least every 60 s, so a
 * read that stays idle for [READ_IDLE_TIMEOUT_MS] means a dead link — the socket
 * times out and the session restarts. Reconnects use exponential backoff with
 * jitter and wake immediately when the phone's network returns; a lost default
 * network closes the socket so a zombie session cannot linger.
 */
@Singleton
class ReceiverChannel
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val preferences: ReceiverPreferences,
    @ApplicationContext private val context: Context,
  ) : RunningComponent {
    private val json =
      Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
      }

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<SxEvent>(extraBufferCapacity = EVENT_BUFFER)
    val events: SharedFlow<SxEvent> = _events.asSharedFlow()

    /**
     * Journal replay (`SXLOG`) lines, separated from the live stream: a dump
     * replays hours of records, and folding them inline would delay every live
     * observation behind the flood — until the first live line lands there is no
     * clock anchor and the UI has no truthful age to show. Best-effort by design:
     * the board journal is the source of truth and the next dump backfills whatever
     * a saturated buffer drops.
     */
    private val _historicalEvents =
      MutableSharedFlow<SxEvent.Observation>(
        extraBufferCapacity = HISTORICAL_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
      )
    val historicalEvents: SharedFlow<SxEvent.Observation> = _historicalEvents.asSharedFlow()

    private val _lastStatus = MutableStateFlow<SxStatus?>(null)
    val lastStatus: StateFlow<SxStatus?> = _lastStatus.asStateFlow()

    private val _stats = MutableStateFlow(ChannelStats())
    val stats: StateFlow<ChannelStats> = _stats.asStateFlow()

    /** Wakes a pending backoff wait the moment the phone gets a network again. */
    private val networkUp = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    @Volatile private var socket: Socket? = null
    private var sessionJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    // Written from Main (connect/disconnect), read from the IO session loop.
    @Volatile private var wantConnected = false

    @Volatile private var sessionHost = preferences.getHost()

    @Volatile private var sessionPort = preferences.getPort()

    @Volatile private var lastBootId: String? = null
    private var redumpedForBoot: String? = null
    private val writeLock = Any()

    override fun onCreate() {
      registerNetworkCallback()
    }

    override fun onDestroy() {
      disconnect()
      val cm = context.getSystemService(ConnectivityManager::class.java)
      networkCallback?.let { callback -> runCatching { cm?.unregisterNetworkCallback(callback) } }
      networkCallback = null
    }

    fun connect(
      host: String,
      port: Int,
    ) {
      val trimmed = host.trim()
      if (trimmed.isEmpty()) return
      // Already holding this exact session: reconnecting would only blip it
      // (activity recreation, sticky restarts).
      val current = _state.value
      if (
        wantConnected &&
        current is ConnectionState.Connected &&
        current.host == trimmed &&
        current.port == port
      ) {
        return
      }
      sessionHost = trimmed
      sessionPort = port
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
      closeSocket() // unblock a readLoop the cancellation alone cannot interrupt
      sessionJob?.cancel()
      sessionJob =
        scope.launch(Dispatchers.IO) {
          var attempt = 0
          while (wantConnected) {
            // Snapshot the target: a superseding connect() must not rename an
            // older session's failures with the new host.
            val attemptHost = sessionHost
            val attemptPort = sessionPort
            _state.value = ConnectionState.Connecting(attemptHost, attemptPort, attempt)
            val failure = runCatching { runSession() }.exceptionOrNull()
            if (!wantConnected) {
              // A disconnect racing the session can leave the state at
              // Connected; the loop exit owns the final reset.
              _state.value = ConnectionState.Idle
              return@launch
            }
            if (failure is CancellationException) return@launch
            if (failure != null) {
              Timber.w(failure, "receiver session on $attemptHost:$attemptPort failed")
              _state.value =
                ConnectionState.Failed(
                  attemptHost,
                  attemptPort,
                  failure.describe(),
                )
            }
            // Any end of a session while we still want one — error or a clean
            // close (the board evicts the oldest seat at four clients) — backs off.
            attempt++
            awaitBackoff(attempt)
          }
        }
    }

    /** Waits out the backoff for [attempt], or returns early when a network appears. */
    private suspend fun awaitBackoff(attempt: Int) {
      if (attempt <= 0) return
      val base = minOf(MAX_BACKOFF_MS, BASE_BACKOFF_MS shl (attempt - 1).coerceAtMost(5))
      val jitter = (Random.nextDouble() * base * JITTER_FRACTION).toLong()
      val waitMs = base + jitter
      withTimeoutOrNull(waitMs) { networkUp.first() }
    }

    private suspend fun runSession() {
      val host = sessionHost
      val port = sessionPort
      val s = Socket()
      socket = s
      if (socket !== s) {
        // Superseded between publish and connect: close our own socket so it
        // cannot leak while a newer session owns the field.
        runCatching { s.close() }
        return
      }
      try {
        s.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        s.tcpNoDelay = true
        s.soTimeout = READ_IDLE_TIMEOUT_MS.toInt()
        if (wantConnected) {
          _state.value = ConnectionState.Connected(host, port, System.currentTimeMillis())
        }
        sendCommand("status")
        sendCommand("dump")
        val statusJob =
          scope.launch(Dispatchers.IO) {
            while (isActive) {
              delay(STATUS_INTERVAL_MS)
              if (wantConnected) sendCommand("status")
            }
          }
        try {
          readLoop(s)
        } finally {
          statusJob.cancel()
        }
      } finally {
        runCatching { s.close() }
        // A newer session may already own the field; only this session's
        // socket may be cleared, or sendCommand would no-op forever.
        if (socket === s) socket = null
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
        if (pending.size() > MAX_LINE_BYTES) {
          // A torn line with no newline in 8 KiB: drop it and start clean.
          pending.reset()
          _stats.update { it.copy(parseErrors = it.parseErrors + 1) }
          emitEvent(SxEvent.ParseError("<torn line dropped>"))
        }
      }
    }

    private fun emitEvent(event: SxEvent) {
      if (!_events.tryEmit(event)) {
        _stats.update { it.copy(dropped = it.dropped + 1) }
      }
    }

    private fun handleLine(line: String) {
      _stats.update { it.copy(lines = it.lines + 1) }
      val receivedAt = System.currentTimeMillis()
      val event = SxLineParser.parse(line, receivedAt, json)
      if (event == null) {
        _stats.update { it.copy(parseErrors = it.parseErrors + 1) }
        emitEvent(SxEvent.ParseError(line))
        return
      }
      when (event) {
        is SxEvent.Status -> {
          noteBoot(event.status.bootId)
          _lastStatus.value = event.status
        }

        is SxEvent.Clock -> {
          noteBoot(event.clock.bootId)
        }

        is SxEvent.Ready -> {
          noteBoot(event.ready.bootId)
        }

        is SxEvent.DumpEnd -> {
          _stats.update { it.copy(dumps = it.dumps + 1, lastDumpAtMs = receivedAt) }
        }

        else -> {
          Unit
        }
      }
      if (event is SxEvent.Observation && SxLineParser.isLog(line)) {
        _historicalEvents.tryEmit(event)
        return
      }
      emitEvent(event)
    }

    /**
     * A boot id the app has not seen before means the board restarted: backfill it.
     * Only authoritative signals feed this — Ready, Status, Clock. Journal records
     * carry the boot they were captured in, which may be an older one; treating
     * those as reboots would replay the journal in a loop.
     */
    private fun noteBoot(bootId: String?) {
      if (bootId.isNullOrEmpty()) return
      val previous = lastBootId
      lastBootId = bootId
      if (previous != null && previous != bootId && redumpedForBoot != bootId) {
        redumpedForBoot = bootId
        Timber.i("receiver rebooted: $previous -> $bootId, requesting journal backfill")
        sendCommand("status")
        sendCommand("dump")
      }
    }

    private fun sendCommand(command: String) {
      val s = socket ?: return
      synchronized(writeLock) {
        runCatching {
          s.outputStream.write((command + "\n").toByteArray(Charsets.UTF_8))
          s.outputStream.flush()
        }.onFailure { Timber.w(it, "command send failed") }
      }
    }

    private fun closeSocket() {
      runCatching { socket?.close() }
      socket = null
    }

    private fun registerNetworkCallback() {
      val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
      val callback =
        object : ConnectivityManager.NetworkCallback() {
          override fun onAvailable(network: Network) {
            networkUp.tryEmit(Unit)
          }

          override fun onLost(network: Network) {
            // The receiver lives on the LAN; without a default network the socket
            // is a zombie. Fail the session fast instead of waiting for the read timeout.
            closeSocket()
          }
        }
      networkCallback = callback
      runCatching { cm.registerDefaultNetworkCallback(callback) }
        .onFailure { Timber.w(it, "network callback registration failed") }
    }

    private companion object {
      const val CHUNK = 8192
      const val MAX_LINE_BYTES = 8192
      const val EVENT_BUFFER = 16_384
      const val HISTORICAL_BUFFER = 16_384
      const val CONNECT_TIMEOUT_MS = 4000
      const val READ_IDLE_TIMEOUT_MS = 150_000L
      const val STATUS_INTERVAL_MS = 60_000L
      const val BASE_BACKOFF_MS = 1000L
      const val MAX_BACKOFF_MS = 30_000L
      const val JITTER_FRACTION = 0.25
      private const val NL = '\n'.code.toByte()
    }
  }

private fun Throwable.describe(): String =
  when (this) {
    is SocketTimeoutException -> "receiver stopped responding"
    is ConnectException, is NoRouteToHostException -> "receiver unreachable"
    else -> message ?: javaClass.simpleName
  }
