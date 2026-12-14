package org.grakovne.adsb.common

/** Long-lived objects with an explicit start/stop, mirroring how the receiver board boots its tasks. */
interface RunningComponent {
  fun onCreate() {}

  fun onDestroy() {}
}
