package org.grakovne.adsb.viewmodel

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.common.ColorScheme
import org.grakovne.adsb.persistence.entity.PositionEntity
import org.grakovne.adsb.traffic.TrafficRepository
import org.grakovne.adsb.traffic.TrafficSnapshot
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class MapViewModelTest {
  private val repository = mockk<TrafficRepository>()
  private val preferences = mockk<ReceiverPreferences>()
  private lateinit var viewModel: MapViewModel

  @BeforeEach
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    every { repository.traffic } returns MutableStateFlow(TrafficSnapshot())
    every { preferences.colorSchemeFlow } returns MutableStateFlow(ColorScheme.FOLLOW_SYSTEM)
    every { preferences.getColorScheme() } returns ColorScheme.FOLLOW_SYSTEM
    viewModel = MapViewModel(repository, preferences)
  }

  @AfterEach
  fun tearDown() {
    kotlinx.coroutines.Dispatchers.resetMain()
  }

  @Test
  fun `nothing selected means no trail`() =
    runTest {
      every { repository.observePositionTrail(any()) } returns flowOf(emptyList())
      assertNull(viewModel.selectedIcao.first())
      assertEquals(emptyList<PositionEntity>(), viewModel.selectedTrail.first())
    }

  @Test
  fun `selecting an icao streams its trail`() =
    runTest {
      val trail =
        listOf(
          PositionEntity("ABC123", 1, 0, 52.0, 13.0),
          PositionEntity("ABC123", 2, 0, 52.1, 13.1),
        )
      every { repository.observePositionTrail("ABC123") } returns flowOf(trail)

      viewModel.select("ABC123")

      assertEquals("ABC123", viewModel.selectedIcao.first())
      assertEquals(trail, viewModel.selectedTrail.first())
    }

  @Test
  fun `selecting null stops the trail`() =
    runTest {
      every { repository.observePositionTrail(any()) } returns flowOf(emptyList())
      viewModel.select("ABC123")
      viewModel.select(null)
      assertNull(viewModel.selectedIcao.first())
      assertEquals(emptyList<PositionEntity>(), viewModel.selectedTrail.first())
    }
}
