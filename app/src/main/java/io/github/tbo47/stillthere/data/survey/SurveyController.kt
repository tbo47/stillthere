package io.github.tbo47.stillthere.data.survey

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.tbo47.stillthere.SurveyService
import io.github.tbo47.stillthere.core.survey.Report
import io.github.tbo47.stillthere.core.survey.SendOutcome
import io.github.tbo47.stillthere.data.AppInfo
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.time.LocalDate

/**
 * Where the survey stands, for the settings.
 *
 * @property waiting    scans in the queue
 * @property beaconDb   how the last upload to BeaconDB ended, null when there was none since the app started
 * @property openCellId the same for OpenCelliD
 */
data class SurveyStatus(
    val waiting: Int = 0,
    val beaconDb: SendOutcome? = null,
    val openCellId: SendOutcome? = null,
)

/**
 * The background GPS and the survey as the rest of the app sees them: the settings, whether
 * the service runs, starting and stopping it, the queue of scans and sending it.
 */
class SurveyController(private val context: Context, http: OkHttpClient) {
    val settings = SurveySettings(context)
    private val store = SurveyStore(context)
    private val uploader = SurveyUploader(http, store, AppInfo.createdBy, "${Build.MANUFACTURER} ${Build.MODEL}")

    /** The survey is a sideline: a full disk or a broken queue must not take the app down. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, error -> Log.w("Survey", "survey queue", error) }
    )

    /** One at a time: the queue is written and sent from here only. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    private val _running = MutableStateFlow(false)
    /** True while the background service runs. */
    val running: StateFlow<Boolean> = _running

    private val _status = MutableStateFlow(SurveyStatus())
    val status: StateFlow<SurveyStatus> = _status

    private val _wifiToday = MutableStateFlow<Int?>(null)
    /** How many different Wi-Fi networks were recorded today, for the notification; null until it has been read. */
    val wifiToday: StateFlow<Int?> = _wifiToday

    private var lastUploadAt: Long? = null

    private val connectivity: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

    private val _onWifi = MutableStateFlow(false)
    /**
     * True while the phone reaches the internet over Wi-Fi (or a cable) and not over the mobile
     * network. With "Wi-Fi only" nothing is sent while this is false.
     */
    val onWifi: StateFlow<Boolean> = _onWifi

    init {
        try {
            _onWifi.value = isWifi(connectivity?.getNetworkCapabilities(connectivity.activeNetwork))
            // Told about every change of the connection in use, for as long as the app's process lives.
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                    connectionChanged(isWifi(capabilities))

                override fun onLost(network: Network) = connectionChanged(false)
            })
        } catch (error: RuntimeException) {
            // Without the answer the phone counts as not on Wi-Fi: "Wi-Fi only" then sends nothing.
            Log.w("Survey", "connection state", error)
        }
    }

    private fun isWifi(capabilities: NetworkCapabilities?): Boolean =
        capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            // Validated: the internet really answers, this is not the login page of a hotel.
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
            // A VPN lists what it runs over: one over the mobile network is not Wi-Fi.
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)

    /** Called on a thread of the system. Coming onto Wi-Fi is an occasion to send what waited for it. */
    private fun connectionChanged(wifi: Boolean) {
        val was = _onWifi.value
        _onWifi.value = wifi
        if (wifi && !was) scope.launch { uploadIfDue() }
    }

    /**
     * An emulator hears one invented cell tower and one invented Wi-Fi network, wherever its
     * position is set to. They are recorded, so that the app can be tried, and never sent.
     */
    val isEmulator: Boolean =
        Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" ||
            Build.PRODUCT.startsWith("sdk_") || Build.FINGERPRINT.startsWith("generic")

    /**
     * The service needs the precise position: with the approximate one alone there is no
     * satellite fix, and Android hands out neither Wi-Fi networks nor cell towers.
     */
    val canRun: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    val hasNotificationPermission: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Whether Android limits how often an app may scan for Wi-Fi networks (a developer option). */
    val wifiThrottled: Boolean
        get() = try {
            context.getSystemService(WifiManager::class.java)?.isScanThrottleEnabled ?: false
        } catch (_: SecurityException) {
            false
        }

    /** False when neither Wi-Fi nor "Wi-Fi scanning" is on: the phone then hears no networks at all. */
    val wifiCanScan: Boolean
        @Suppress("DEPRECATION") // deprecated without a successor: still the only way to learn of "Wi-Fi scanning"
        get() = context.getSystemService(WifiManager::class.java)?.let { it.isWifiEnabled || it.isScanAlwaysAvailable } ?: false

    /** Whether the developer options, where the limit is switched off, are open on this phone. */
    val developerOptionsOn: Boolean
        get() = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0

    // ---- the service -----------------------------------------------------------------------

    /**
     * The app has been started (not merely brought back to the front): the background GPS is
     * wanted again, even if it was switched off last time. It begins once the app is on screen
     * ([appVisible]), and not before the explanation has been answered.
     */
    fun appStarted() {
        settings.update { it.copy(background = true) }
    }

    /**
     * The app has come on screen: the day counts as a day of use, the service is started if it
     * is wanted, and what waits is sent. Only from here and from [start] is the service ever
     * started, because Android lets an app begin using the position in the background only
     * while it is on screen.
     */
    fun appVisible(today: LocalDate = LocalDate.now()) {
        settings.update { it.copy(useDays = it.useDays.on(today)) }
        ensureRunning()
        uploadIfDue()
    }

    /**
     * Starts the service if the user wants it and it can run. Before the explanation of the
     * survey has been answered it does not start: one thing at a time.
     */
    fun ensureRunning() {
        val prefs = settings.value
        if (prefs.background && prefs.introSeen && canRun) launchService()
    }

    /** The switch: on. False when the precise position is not allowed. */
    fun start(): Boolean {
        if (!canRun) return false
        settings.update { it.copy(background = true) }
        return launchService()
    }

    /** The switch: off. It stays off until it is switched on again or the app is next started. */
    fun stop() {
        settings.update { it.copy(background = false) }
        context.stopService(Intent(context, SurveyService::class.java))
    }

    private fun launchService(): Boolean = try {
        ContextCompat.startForegroundService(context, Intent(context, SurveyService::class.java))
        true
    } catch (_: RuntimeException) {
        // Android refuses when the app is not on screen after all (ForegroundServiceStartNotAllowedException).
        false
    }

    internal fun serviceStarted() {
        _running.value = true
        refreshStatus()
        refreshWifiToday()
    }

    internal fun serviceStopped() {
        _running.value = false
        uploadIfDue(force = true)
    }

    // ---- the queue -------------------------------------------------------------------------

    /** Stores a scan; every few minutes that is also the occasion to send what waits. */
    fun record(report: Report) {
        scope.launch(io) {
            store.add(report)
            _status.update { it.copy(waiting = store.count()) }
            if (report.wifi.isNotEmpty()) _wifiToday.value = store.wifiSeenOn(LocalDate.now(), report.wifi)
        }
        uploadIfDue()
    }

    /** Counts the networks of today again: when the service starts, and when the date changes. */
    fun refreshWifiToday() {
        scope.launch(io) { _wifiToday.value = store.wifiSeenOn(LocalDate.now()) }
    }

    fun refreshStatus() {
        scope.launch(io) { _status.update { it.copy(waiting = store.count()) } }
    }

    /**
     * Sends the queue, at most every [UPLOAD_INTERVAL_MS] unless [force]d. Nothing is scheduled:
     * it is tried when a scan is stored, when the app comes on screen, when the service stops,
     * when the phone comes onto Wi-Fi and when the user uploads to OpenStreetMap, and what could
     * not be sent waits for the next of these.
     * With "Wi-Fi only" it is not even tried while the phone is on the mobile network.
     */
    fun uploadIfDue(force: Boolean = false) {
        if (isEmulator) return
        if (settings.value.wifiOnly && !_onWifi.value) return
        val now = SystemClock.elapsedRealtime()
        val last = lastUploadAt
        if (!force && last != null && now - last < UPLOAD_INTERVAL_MS) return
        lastUploadAt = now
        scope.launch(io) {
            if (store.count() == 0) return@launch
            val summary = uploader.run(settings.value.token)
            if (summary.finished > 0) settings.update { it.copy(sent = it.sent + summary.finished) }
            _status.update {
                it.copy(
                    waiting = store.count(),
                    beaconDb = summary.beaconDb ?: it.beaconDb,
                    // Without a token there is nothing to say about OpenCelliD any more.
                    openCellId = if (settings.value.token.isBlank()) null else summary.openCellId ?: it.openCellId,
                )
            }
        }
    }

    /** The settings changed in a way that matters for sending (a new token): try right away. */
    fun settingsChanged() {
        _status.update { it.copy(openCellId = null) }
        uploadIfDue(force = true)
    }

    companion object {
        /** Scans are sent in bundles: a request every few minutes instead of one per scan. */
        const val UPLOAD_INTERVAL_MS = 5 * 60_000L
    }
}
