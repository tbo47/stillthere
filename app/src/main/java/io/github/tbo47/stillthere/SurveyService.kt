package io.github.tbo47.stillthere

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.github.tbo47.stillthere.data.survey.SurveyCollector
import io.github.tbo47.stillthere.data.survey.SurveyController
import io.github.tbo47.stillthere.data.survey.SurveyPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the satellite receiver running while the app is not on screen, and records cell towers
 * and Wi-Fi networks along the way if the user asked for that.
 *
 * It is a foreground service of the type "location", which is what lets an app that may use the
 * position "while in use" go on using it after it left the screen – provided the service was
 * started while the app was on screen. That is why it is never restarted by the system
 * (`START_NOT_STICKY`): a restart would come from the background and be refused. The app starts
 * it again the next time it is opened.
 *
 * The service does little itself. It holds on to the app's [io.github.tbo47.stillthere.data.LocationSource],
 * so that the position updates do not stop with the screen, and passes every satellite fix to a
 * [SurveyCollector].
 */
class SurveyService : Service() {
    private lateinit var container: AppContainer
    private val survey: SurveyController get() = container.survey

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collector: SurveyCollector? = null
    private var begun = false

    /**
     * Midnight, or a clock or time zone that was changed: the count of networks starts again.
     * Android announces midnight when the phone is next awake, so this wakes nothing up and the
     * old number is gone before anybody can look at it.
     */
    private val dayReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = survey.refreshWifiToday()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        container = (application as StillThereApp).container
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // "Stop" in the notification: the same as the switch in the app.
            survey.settings.update { it.copy(background = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(
                NOTIFICATION_ID,
                notification(survey.settings.value, survey.wifiToday.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (_: RuntimeException) {
            // The position is no longer allowed, or the app is not on screen after all.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!begun) {
            begun = true
            begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        container.location.hold(HOLDER)
        val collector = SurveyCollector(this, survey::record).also { it.start() }
        this.collector = collector
        registerReceiver(dayReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        scope.launch {
            combine(survey.settings.state, survey.wifiToday, ::Pair).collect { (prefs, wifiToday) ->
                if (!prefs.background) {
                    stopSelf()
                    return@collect
                }
                collector.wifiOn = prefs.wifi
                collector.cellsOn = prefs.cells
                // The text says what is being recorded, and how many networks were seen today.
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(prefs, wifiToday))
            }
        }
        scope.launch {
            container.location.satellite.collect { fix -> if (fix != null) collector.onFix(fix) }
        }
        survey.serviceStarted()
    }

    override fun onDestroy() {
        scope.cancel()
        if (begun) {
            collector?.stop()
            unregisterReceiver(dayReceiver)
            container.location.release(HOLDER)
            survey.serviceStopped()
        }
        super.onDestroy()
    }

    private fun notification(prefs: SurveyPrefs, wifiToday: Int?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        // Low importance: it is shown, without sound and without popping up.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Background GPS and survey", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, SurveyService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val text = notificationText(prefs, wifiToday)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_survey)
            .setContentTitle("The GPS is kept running")
            .setContentText(text)
            // Opened up, the notification shows the whole text instead of its first line.
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val ACTION_STOP = "io.github.tbo47.stillthere.STOP_SURVEY"
        private const val CHANNEL = "survey"
        private const val NOTIFICATION_ID = 1
        private const val HOLDER = "survey"

        /**
         * What the notification says under its title. The number of networks comes first: folded
         * up, the notification has room for one line only.
         */
        fun notificationText(prefs: SurveyPrefs, wifiToday: Int?): String {
            val recording = when {
                prefs.wifi && prefs.cells -> "Recording cell towers and Wi-Fi networks along the way."
                prefs.cells -> "Recording cell towers along the way."
                prefs.wifi -> "Recording Wi-Fi networks along the way."
                else -> "So that your position is exact when you look again."
            }
            if (!prefs.wifi || wifiToday == null) return recording
            val networks = if (wifiToday == 1) "1 Wi-Fi network" else "$wifiToday Wi-Fi networks"
            return "$networks seen today. $recording"
        }
    }
}
