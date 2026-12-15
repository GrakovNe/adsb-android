package org.grakovne.adsb.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.grakovne.adsb.R
import org.grakovne.adsb.channel.receiver.ReceiverPreferences
import org.grakovne.adsb.common.AppScope
import org.grakovne.adsb.common.RunningComponent
import org.grakovne.adsb.traffic.TrafficRepository
import org.grakovne.adsb.ui.activity.AppActivity
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns watch hits into notifications. The rules live in [WatchRules] (pure and
 * unit-tested); this class only adapts them to the system: one replaceable
 * notification per watched aircraft, tapped through to that aircraft's detail
 * screen. Posting is skipped silently while POST_NOTIFICATIONS is denied.
 */
@Singleton
class WatchNotifier
  @Inject
  constructor(
    @AppScope private val scope: CoroutineScope,
    private val repository: TrafficRepository,
    private val preferences: ReceiverPreferences,
    @ApplicationContext private val context: Context,
  ) : RunningComponent {
    private val states = HashMap<String, WatchState>()
    private var job: Job? = null

    override fun onCreate() {
      if (job != null) return
      createChannel()
      job =
        scope.launch {
          repository.watchHits.collect { hit -> handle(hit) }
        }
    }

    override fun onDestroy() {
      job?.cancel()
      job = null
    }

    private fun handle(hit: org.grakovne.adsb.traffic.WatchHit) {
      val now = System.currentTimeMillis()
      val previous = states[hit.icao]
      val decision =
        WatchRules.decide(
          hit = hit,
          previous = previous,
          masterEnabled = preferences.getWatchNotifications(),
          detectionEnabled = preferences.getNotifyOnDetection(),
          altitudeChangeEnabled = preferences.getNotifyOnAltitudeChange(),
          nowMs = now,
        )
      states[hit.icao] = WatchRules.nextState(hit, previous, now)

      val name = hit.callsign?.takeIf { it.isNotBlank() } ?: hit.icao
      when (decision) {
        WatchDecision.Ignore -> {
          Unit
        }

        WatchDecision.Detected -> {
          val body =
            hit.altitudeFt
              ?.let { context.getString(R.string.notify_detected_body_alt, it) }
              ?: context.getString(R.string.notify_detected_body)
          post(name, context.getString(R.string.notify_detected_title, name), body, hit.icao)
        }

        is WatchDecision.AltitudeChanged -> {
          val climbing = decision.toFt > decision.fromFt
          val res =
            if (climbing) R.string.notify_climbed_title else R.string.notify_descended_title
          post(
            name,
            context.getString(res, name, decision.toFt),
            context.getString(R.string.notify_altitude_body, decision.fromFt, decision.toFt),
            hit.icao,
          )
        }
      }
    }

    private fun post(
      name: String,
      title: String,
      body: String,
      icao: String,
    ) {
      if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED
      ) {
        Timber.d("notification suppressed: POST_NOTIFICATIONS denied")
        return
      }
      val pendingFlags =
        PendingIntent.FLAG_UPDATE_CURRENT or
          (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
      val pending =
        PendingIntent.getActivity(
          context,
          icao.hashCode(),
          Intent(context, AppActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AppActivity.EXTRA_ICAO, icao)
          },
          pendingFlags,
        )
      val notification =
        NotificationCompat
          .Builder(context, CHANNEL_WATCHED)
          .setSmallIcon(android.R.drawable.ic_menu_compass)
          .setContentTitle(title)
          .setContentText(body)
          .setStyle(NotificationCompat.BigTextStyle().bigText(body))
          .setContentIntent(pending)
          .setAutoCancel(true)
          .setPriority(NotificationCompat.PRIORITY_DEFAULT)
          .build()
      runCatching {
        NotificationManagerCompat.from(context).notify(icao.hashCode(), notification)
      }.onFailure { Timber.w(it, "could not post watched-flight notification") }
    }

    private fun createChannel() {
      if (Build.VERSION.SDK_INT < 26) return
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val channel =
        NotificationChannel(
          CHANNEL_WATCHED,
          context.getString(R.string.notify_channel_watched_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = context.getString(R.string.notify_channel_watched_desc)
        }
      manager.createNotificationChannel(channel)
    }

    companion object {
      const val CHANNEL_WATCHED = "watched_flights"
      const val CHANNEL_STATUS = "receiver_status"
    }
  }

/** Builds the foreground service's status notification. */
internal fun statusNotification(
  context: Context,
  title: String,
  text: String,
  stopPending: PendingIntent?,
  contentPending: PendingIntent? = null,
): Notification =
  NotificationCompat
    .Builder(context, WatchNotifier.CHANNEL_STATUS)
    .setSmallIcon(android.R.drawable.ic_menu_compass)
    .setContentTitle(title)
    .setContentText(text)
    .setOngoing(true)
    .setSilent(true)
    .setPriority(NotificationCompat.PRIORITY_LOW)
    .apply {
      contentPending?.let { setContentIntent(it) }
      stopPending?.let {
        addAction(
          NotificationCompat.Action(
            android.R.drawable.ic_menu_close_clear_cancel,
            context.getString(R.string.service_stop),
            it,
          ),
        )
      }
    }.build()

/** The status channel: low importance, no sound — this one just stays visible. */
internal fun createStatusChannel(context: Context) {
  if (Build.VERSION.SDK_INT < 26) return
  val manager = context.getSystemService(NotificationManager::class.java) ?: return
  val channel =
    NotificationChannel(
      WatchNotifier.CHANNEL_STATUS,
      context.getString(R.string.service_channel_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = context.getString(R.string.service_channel_desc)
      setShowBadge(false)
    }
  manager.createNotificationChannel(channel)
}
