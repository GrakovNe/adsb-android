package org.grakovne.adsb.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 17 (API 37) blocks every LAN socket — raw TCP included — until the user
 * grants ACCESS_LOCAL_NETWORK at runtime. Below 37 the INTERNET permission still
 * implies LAN access, so the check short-circuits to "granted".
 */
object LocalNetworkAccess {
  /** First API level where the protection is enforced. */
  private const val ENFORCED_FROM = 37

  val permission: String = Manifest.permission.ACCESS_LOCAL_NETWORK

  fun isRequired(): Boolean = Build.VERSION.SDK_INT >= ENFORCED_FROM

  fun isGranted(context: Context): Boolean =
    !isRequired() ||
      context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
