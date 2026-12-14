package org.grakovne.adsb.channel.receiver

import kotlinx.coroutines.flow.Flow
import org.grakovne.adsb.common.ColorScheme

class ReceiverPreferences(
  private val store: PreferenceStore,
) {
  val hostFlow: Flow<String> =
    store.flow(KEY_HOST) { it.getString(KEY_HOST, DEFAULT_HOST) ?: DEFAULT_HOST }

  val portFlow: Flow<Int> =
    store.flow(KEY_PORT) { it.getInt(KEY_PORT, DEFAULT_PORT) }

  val autoConnectFlow: Flow<Boolean> =
    store.flow(KEY_AUTO_CONNECT) { it.getBoolean(KEY_AUTO_CONNECT, true) }

  val colorSchemeFlow: Flow<ColorScheme> =
    store.flow(KEY_COLOR_SCHEME) {
      it
        .getString(KEY_COLOR_SCHEME, ColorScheme.FOLLOW_SYSTEM.name)
        ?.let { name -> runCatching { ColorScheme.valueOf(name) }.getOrNull() }
        ?: ColorScheme.FOLLOW_SYSTEM
    }

  val materialYouFlow: Flow<Boolean> =
    store.flow(KEY_MATERIAL_YOU) { it.getBoolean(KEY_MATERIAL_YOU, false) }

  fun getHost(): String = store.getString(KEY_HOST, DEFAULT_HOST) ?: DEFAULT_HOST

  fun saveHost(host: String) = store.putString(KEY_HOST, host)

  fun getPort(): Int = store.getInt(KEY_PORT, DEFAULT_PORT)

  fun savePort(port: Int) = store.putInt(KEY_PORT, port)

  fun getAutoConnect(): Boolean = store.getBoolean(KEY_AUTO_CONNECT, true)

  fun saveAutoConnect(enabled: Boolean) = store.putBoolean(KEY_AUTO_CONNECT, enabled)

  fun getColorScheme(): ColorScheme =
    store
      .getString(KEY_COLOR_SCHEME, ColorScheme.FOLLOW_SYSTEM.name)
      ?.let { runCatching { ColorScheme.valueOf(it) }.getOrNull() }
      ?: ColorScheme.FOLLOW_SYSTEM

  fun saveColorScheme(scheme: ColorScheme) = store.putString(KEY_COLOR_SCHEME, scheme.name)

  fun getMaterialYou(): Boolean = store.getBoolean(KEY_MATERIAL_YOU, false)

  fun saveMaterialYou(enabled: Boolean) = store.putBoolean(KEY_MATERIAL_YOU, enabled)

  companion object {
    const val DEFAULT_HOST = "192.168.1.86"
    const val DEFAULT_PORT = 3333
    private const val KEY_HOST = "receiver_host"
    private const val KEY_PORT = "receiver_port"
    private const val KEY_AUTO_CONNECT = "receiver_auto_connect"
    private const val KEY_COLOR_SCHEME = "preferred_color_scheme"
    private const val KEY_MATERIAL_YOU = "material_you_enabled"
  }
}
