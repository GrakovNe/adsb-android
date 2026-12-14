package org.grakovne.adsb.channel.receiver

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Thin SharedPreferences wrapper that also exposes changes as a flow. */
class PreferenceStore(
  private val context: Context,
) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences("pocket_adsb", Context.MODE_PRIVATE)

  fun getString(
    key: String,
    default: String?,
  ): String? = prefs.getString(key, default)

  fun putString(
    key: String,
    value: String,
  ) {
    prefs.edit().putString(key, value).apply()
  }

  fun getBoolean(
    key: String,
    default: Boolean,
  ): Boolean = prefs.getBoolean(key, default)

  fun putBoolean(
    key: String,
    value: Boolean,
  ) {
    prefs.edit().putBoolean(key, value).apply()
  }

  fun getInt(
    key: String,
    default: Int,
  ): Int = prefs.getInt(key, default)

  fun putInt(
    key: String,
    value: Int,
  ) {
    prefs.edit().putInt(key, value).apply()
  }

  /** Emits the current value and every change to [key]; [read] maps prefs to the value type. */
  fun <T> flow(
    key: String,
    read: (SharedPreferences) -> T,
  ): Flow<T> =
    callbackFlow {
      val listener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
          if (changed == null || changed == key) trySend(read(prefs))
        }
      prefs.registerOnSharedPreferenceChangeListener(listener)
      trySend(read(prefs))
      awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
