package org.grakovne.adsb.viewmodel

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.grakovne.adsb.channel.receiver.ChannelStats
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.directory.AircraftDirectory
import org.grakovne.adsb.directory.AircraftIndex
import org.grakovne.adsb.traffic.Aircraft
import org.grakovne.adsb.traffic.TrafficRepository
import org.grakovne.adsb.traffic.TrafficSnapshot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class TrafficViewModelTest {
  private val repository = mockk<TrafficRepository>(relaxed = true)
  private val channel = mockk<ReceiverChannel>(relaxed = true)
  private val directory = mockk<AircraftDirectory>(relaxed = true)

  private val ryr = Aircraft(icao = "4B18C7", callsign = "RYR9JW", watched = false)
  private val ezy = Aircraft(icao = "EZY7XS", callsign = "EZY7XS", watched = false)
  private val afr = Aircraft(icao = "AFR3GE", callsign = null, watched = true)

  private val traffic = MutableStateFlow(TrafficSnapshot(aircraft = listOf(ryr, ezy, afr)))

  private lateinit var viewModel: TrafficViewModel

  @BeforeEach
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    every { repository.traffic } returns traffic
    every { channel.state } returns MutableStateFlow(ConnectionState.Connected("192.168.1.86", 3333, 0))
    every { channel.stats } returns MutableStateFlow(ChannelStats(lastDumpAtMs = 100L))
    every { directory.index } returns MutableStateFlow(AircraftIndex.EMPTY)
    coEvery { repository.setWatched(any(), any(), any()) } returns Unit
    viewModel = TrafficViewModel(repository, channel, directory)
  }

  @AfterEach
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `empty query shows everything`() {
    assertEquals(
      setOf("4B18C7", "EZY7XS", "AFR3GE"),
      viewModel.visibleAircraft.value
        .map { it.icao }
        .toSet(),
    )
  }

  @Test
  fun `callsign search is case-insensitive substring`() {
    viewModel.setQuery("  ry ")
    assertEquals(listOf("4B18C7"), viewModel.visibleAircraft.value.map { it.icao })
  }

  @Test
  fun `icao search matches partial addresses`() {
    viewModel.setQuery("4b18")
    assertEquals(listOf("4B18C7"), viewModel.visibleAircraft.value.map { it.icao })
  }

  @Test
  fun `watched-only filter keeps only watched aircraft`() {
    viewModel.setWatchedOnly(true)
    assertEquals(listOf("AFR3GE"), viewModel.visibleAircraft.value.map { it.icao })
  }

  @Test
  fun `watched-only combines with search`() {
    viewModel.setWatchedOnly(true)
    viewModel.setQuery("zzz")
    assertTrue(viewModel.visibleAircraft.value.isEmpty())
  }

  @Test
  fun `toggleWatch stores the flipped flag`() {
    viewModel.toggleWatch("4B18C7", "SKA4YZ", watched = false)
    runBlocking { coVerify { repository.setWatched("4B18C7", "SKA4YZ", true) } }
  }

  @Test
  fun `refresh is a no-op while disconnected`() {
    every { channel.state } returns MutableStateFlow(ConnectionState.Idle)
    viewModel.refresh()
    verify(exactly = 0) { channel.requestRefresh() }
    assertFalse(viewModel.refreshing.value)
  }

  @Test
  fun `refresh asks for a dump and clears the spinner once SXEND lands`() {
    val stats = MutableStateFlow(ChannelStats(lastDumpAtMs = 100L))
    every { channel.stats } returns stats
    every { channel.requestRefresh() } answers { stats.value = ChannelStats(lastDumpAtMs = 200L) }

    viewModel.refresh()

    // The wait runs on IO now; the spinner coming down proves requestRefresh
    // happened, so verify only after it has.
    val deadline = System.currentTimeMillis() + 5_000
    while (viewModel.refreshing.value && System.currentTimeMillis() < deadline) {
      Thread.sleep(20)
    }
    assertFalse(viewModel.refreshing.value)
    verify(exactly = 1) { channel.requestRefresh() }
  }

  @Test
  fun `refresh ignores a second pull while one is in flight`() {
    val stats = MutableStateFlow(ChannelStats(lastDumpAtMs = 100L))
    every { channel.stats } returns stats
    // No SXEND will ever land: the wait runs until the 15 s timeout.
    every { channel.requestRefresh() } returns Unit

    viewModel.refresh()
    awaitRequestRefresh()
    viewModel.refresh()

    verify(exactly = 1) { channel.requestRefresh() }
  }

  // The first pull's coroutine runs on IO; wait until it has asked for the
  // dump before asserting how many asks happened.
  private fun awaitRequestRefresh() {
    val deadline = System.currentTimeMillis() + 5_000
    while (System.currentTimeMillis() < deadline) {
      val called = runCatching { verify(exactly = 1) { channel.requestRefresh() } }.isSuccess
      if (called) return
      Thread.sleep(20)
    }
    verify(exactly = 1) { channel.requestRefresh() }
  }
}
