package org.grakovne.adsb.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ConnectionState
import org.grakovne.adsb.channel.receiver.ReceiverChannel
import org.grakovne.adsb.notifications.createStatusChannel
import org.grakovne.adsb.notifications.statusNotification
import org.grakovne.adsb.ui.activity.AppActivity
import javax.inject.Inject

/**
 * Keeps the receiver session alive while the app is backgrounded or the screen
 * is off — the whole point of a field receiver is listening with the phone in
 * your pocket. The persistent notification is the battery-transparent signal:
 * low importance, no sound, and a Stop action that disconnects and ends the
 * service. A sticky restart re-opens the saved connection.
 */
@AndroidEntryPoint
class MonitorService : LifecycleService() {
  @Inject lateinit var channel: ReceiverChannel

  private var stateJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    createStatusChannel(this)
  }

  override fun onStartCommand(
    intent: Intent?,
    flags: Int,
    startId: Int,
  ): Int {
    super.onStartCommand(intent, flags, startId)

    if (intent?.action == ACTION_STOP) {
      channel.disconnect()
      stopSelf()
      return START_NOT_STICKY
    }

    val notification =
      statusNotification(
        this,
        getString(R.string.service_title),
        getString(R.string.service_connecting),
        null,
        openAppPending(),
      )
    val type =
      if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)

    // A sticky restart arrives without an intent: re-open the saved receiver.
    if (intent == null) channel.connectIfConfigured()

    // onStartCommand runs again on every start(); the collector must not stack.
    if (stateJob == null) {
      stateJob =
        lifecycleScope.launch {
          channel.state.collect { state -> updateNotification(state) }
        }
    }
    return START_STICKY
  }

  private fun updateNotification(state: ConnectionState) {
    val (title, text) =
      when (state) {
        is ConnectionState.Connected -> {
          getString(R.string.service_listening_title) to
            getString(R.string.service_listening_text, state.host)
        }

        is ConnectionState.Connecting -> {
          getString(R.string.service_connecting) to
            if (state.attempt > 0) {
              getString(R.string.service_reconnecting_text, state.attempt)
            } else {
              getString(R.string.service_connecting_text, state.host)
            }
        }

        is ConnectionState.Failed -> {
          getString(R.string.service_unreachable_title) to
            getString(R.string.service_unreachable_text, state.message)
        }

        ConnectionState.Idle -> {
          getString(R.string.service_title) to getString(R.string.service_idle_text)
        }
      }
    val notification =
      statusNotification(this, title, text, stopPending(), openAppPending())
    getSystemService(android.app.NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
  }

  private fun stopPending(): PendingIntent =
    PendingIntent.getService(
      this,
      1,
      Intent(this, MonitorService::class.java).apply { action = ACTION_STOP },
      pendingFlags(),
    )

  private fun openAppPending(): PendingIntent =
    PendingIntent.getActivity(
      this,
      0,
      Intent(this, AppActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
      },
      pendingFlags(),
    )

  private fun pendingFlags(): Int =
    PendingIntent.FLAG_UPDATE_CURRENT or
      (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)

  companion object {
    const val NOTIFICATION_ID = 42
    const val ACTION_STOP = "org.grakovne.adsb.action.STOP"

    fun start(context: Context) {
      ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, MonitorService::class.java))
    }
  }
}
