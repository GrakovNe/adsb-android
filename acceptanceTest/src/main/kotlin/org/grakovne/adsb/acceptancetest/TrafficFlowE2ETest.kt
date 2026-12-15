package org.grakovne.adsb.acceptancetest

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.UiAutomatorTestScope
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the real UI of the R8-minified build against [FakeReceiver] on the
 * device loopback: proves Hilt, Room, kotlinx.serialization and Compose all
 * survive minification, and exercises the whole user journey end to end.
 */
@RunWith(AndroidJUnit4::class)
class TrafficFlowE2ETest {
  @Test
  fun connectToReceiver_drivesEveryScreen() =
    withAdsbApp {
      // The startup auto-connect may already hold a session to the default
      // host; point the app at the fake board first.
      openTab("Settings")
      tag("settingsScreen")
      connectToFake()

      // Live SXOBS traffic shows up without any manual dump.
      openTab("Traffic")
      search("40621D")
      tag("aircraftCard_40621D")

      // Detail: the CPR pair resolved to an aircraft; the watch star sticks.
      clickTag("aircraftCard_40621D")
      tag("aircraftScreen")
      clickTag("watchOff")
      tag("watchOn")

      // The callsign aircraft shows its name from the TC4 frame.
      pressBack()
      search("KLM")
      text("KLM1023")

      // Remaining tabs render.
      openTab("Stats")
      tag("statsScreen")
      openTab("Map")
      tag("mapScreen")

      // The watchlist survived, and disconnect/reconnect works.
      openTab("Settings")
      tag("unwatch_40621D")
      clickTag("disconnectButton")
      tag("connectButton")
      clickTag("connectButton")
      tag("disconnectButton")
    }

  @Test
  fun storedTrafficSurvivesRestart() =
    withAdsbApp { receiver ->
      openTab("Settings")
      connectToFake()
      openTab("Traffic")
      search("40621D")
      tag("aircraftCard_40621D")

      // Let the batched persist loop flush before pulling the process.
      Thread.sleep(3_000)

      // The board disappears for good: after the restart nothing but Room
      // can put the aircraft back on screen.
      receiver.close()
      device.executeShellCommand("am force-stop $TARGET_PACKAGE")
      startApp(TARGET_PACKAGE)
      waitForAppToBeVisible(TARGET_PACKAGE)
      tag("trafficScreen")
      search("40621D")
      tag("aircraftCard_40621D")
    }

  private fun UiAutomatorTestScope.connectToFake() {
    if (tagOrNull("disconnectButton") != null) {
      clickTag("disconnectButton")
      tag("connectButton")
    }
    onFreshTag("hostField") { it.setText("127.0.0.1") }
    clickTag("connectButton")
    // Connected: the settings screen swaps in its disconnect button.
    tag("disconnectButton")
  }

  private fun UiAutomatorTestScope.search(query: String) {
    onFreshTag("searchField") { it.setText(query) }
  }
}