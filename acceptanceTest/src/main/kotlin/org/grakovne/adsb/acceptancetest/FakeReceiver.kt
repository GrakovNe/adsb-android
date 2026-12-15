package org.grakovne.adsb.acceptancetest

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.concurrent.thread

/**
 * A stand-in for the SX1262 board's field console: listens on 127.0.0.1:3333,
 * answers `status` and `dump` exactly like the firmware, and streams live
 * observations built from the decoder's book-example words (ICAO 4840D6 with
 * callsign KLM1023, ICAO 40621D with a 38 000 ft CPR position pair).
 *
 * The board has no wall clock; every timestamp here is monotonic-since-boot and
 * the app is expected to anchor it against the phone clock via SXCLOCK.
 */
class FakeReceiver(
  private val port: Int = 3333,
) {
  val bootId = "e259ca91"

  private var boardNow = 60_000L
  private var block = 0L
  private val journal = mutableListOf<String>()
  private val clients = CopyOnWriteArraySet<Socket>()

  private var server: ServerSocket? = null

  @Volatile private var running = false
  private var emitThread: Thread? = null

  // The book examples: a callsign frame and an even/odd CPR position pair.
  private val words =
    listOf(
      "8D4840D6202CC371C32CE0576098",
      "8D40621D58C382D690C8AC2863A7",
      "8D40621D58C386435CC412692AD6",
    )

  fun start() {
    val s = ServerSocket()
    s.reuseAddress = true
    s.bind(InetSocketAddress("127.0.0.1", port))
    server = s
    running = true

    thread(isDaemon = true, name = "fake-receiver-accept") {
      while (running) {
        val client =
          runCatching { s.accept() }.getOrNull() ?: continue
        clients.add(client)
        thread(isDaemon = true, name = "fake-receiver-client") { serve(client) }
      }
    }

    emitThread =
      thread(isDaemon = true, name = "fake-receiver-emit") {
        var tick = 0
        while (running) {
          Thread.sleep(EMIT_INTERVAL_MS)
          if (!running) break
          boardNow += 900
          if (tick % 5 == 4) {
            // Keep the app's clock anchor fresh, like the board's 60 s heartbeat.
            broadcast(clockLine())
          } else {
            emitWord(words[tick % words.size])
          }
          tick++
        }
      }
  }

  fun close() {
    running = false
    runCatching { server?.close() }
    clients.forEach { runCatching { it.close() } }
    clients.clear()
    emitThread?.join(2_000)
  }

  private fun serve(socket: Socket) {
    socket.tcpNoDelay = true
    // The board greets every new seat with its boot announcement and clock.
    write(socket, readyLine())
    write(socket, clockLine())
    val reader = BufferedReader(InputStreamReader(socket.inputStream))
    try {
      while (running && !socket.isClosed) {
        val line = reader.readLine() ?: break
        when (line.trim()) {
          "status" -> {
            write(socket, statusLine())
            write(socket, clockLine())
          }

          "dump" -> {
            synchronized(journal) { journal.forEach { write(socket, "SXLOG $it") } }
            write(socket, "SXEND")
          }
        }
      }
    } catch (_: Exception) {
      // The app hanging up mid-session is normal.
    } finally {
      runCatching { socket.close() }
      clients.remove(socket)
    }
  }

  private fun emitWord(word: String) {
    block++
    val json =
      """{"boot":"$bootId","block":$block,"uptime_ms":$boardNow,""" +
        """"capture_ms":[${boardNow - 5},$boardNow],"signal_hz":1090000000,""" +
        """"dial_hz":1090000000,"df17":"$word"}"""
    synchronized(journal) { journal.add(json) }
    broadcast("SXOBS $boardNow $json")
  }

  private fun broadcast(line: String) {
    for (client in clients) write(client, line)
  }

  private fun readyLine() = "SXREADY $bootId"

  private fun clockLine() = "SXCLOCK $bootId $boardNow 120 120 0 12 0 0 0"

  private fun statusLine() =
    "SXSTATUS $bootId ready=1 bursts=120 polls=120 queue_peak=2 queue_full=0 " +
      "filtered=5 idle_polls=1 rearm_max_us=0 retries=0 deferred_drops=0 " +
      "log=512 oled=1 dial=1 saved=0 menu=0 scope_cols=0 scope_samples=0 " +
      "rssi_code=0 peak_code=0 scope_hits=0 wave_block=0 zoom=1 decoder_ram=0"

  private fun write(
    socket: Socket,
    line: String,
  ) {
    // The emit thread and the client's command loop both write to this
    // socket; unsynchronised, two lines can interleave mid-write.
    runCatching {
      synchronized(socket) {
        socket.getOutputStream().write((line + "\n").toByteArray(Charsets.UTF_8))
        socket.getOutputStream().flush()
      }
    }
  }

  private companion object {
    const val EMIT_INTERVAL_MS = 1_200L
  }
}