package io.github.tbo47.stillthere.data.survey

import android.content.Context
import android.location.Location
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import io.github.tbo47.stillthere.core.survey.Report
import io.github.tbo47.stillthere.core.survey.SendOutcome
import io.github.tbo47.stillthere.core.survey.WifiSeen
import io.github.tbo47.stillthere.data.AppInfo
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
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
 * @property wifiToday  how many different Wi-Fi networks were recorded today
 */
data class SurveyStatus(
    val waiting: Int = 0,
    val beaconDb: SendOutcome? = null,
    val openCellId: SendOutcome? = null,
    val wifiToday: Int = 0,
)

/**
 * The survey as the rest of the app sees it: the settings, recording while the app is on
 * screen, the queue of scans and sending it.
 *
 * @param satellite the fixes of the satellite receiver, which come only while the app is on screen
 */
class SurveyController(private val context: Context, http: OkHttpClient, satellite: StateFlow<Location?>) {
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

    /** The app is on screen, and nothing lies over it that has to be settled first. */
    private val visible = MutableStateFlow(false)

    private val _status = MutableStateFlow(SurveyStatus())
    val status: StateFlow<SurveyStatus> = _status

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
        scope.launch {
            val collector = SurveyCollector(context, ::record)
            combine(visible, settings.state) { onScreen, prefs ->
                if (onScreen && prefs.recording) prefs.wifi to prefs.cells else null
            }.distinctUntilChanged().collectLatest { kinds ->
                val (wifi, cells) = kinds ?: return@collectLatest
                collector.start(wifi, cells)
                try {
                    satellite.filterNotNull().collect(collector::onFix)
                } finally {
                    collector.stop()
                }
            }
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

    // ---- recording -------------------------------------------------------------------------

    /** The app has been started (not merely brought back to the front): a pause is over. */
    fun appStarted() {
        settings.update { it.copy(paused = false) }
    }

    /**
     * The app has come on screen: the day counts as a day of use, recording goes on if it is
     * wanted, and what waits is sent.
     */
    fun appVisible(today: LocalDate = LocalDate.now()) {
        settings.update { it.copy(useDays = it.useDays.on(today)) }
        visible.value = true
        uploadIfDue()
    }

    /** The app has left the screen, and with that nothing more is recorded. */
    fun appHidden() {
        visible.value = false
    }

    /** The button on the map: no recording until it is tapped again or the app is next started. */
    fun pause() {
        settings.update { it.copy(paused = true) }
        uploadIfDue(force = true)
    }

    fun resume() {
        settings.update { it.copy(paused = false) }
    }

    // ---- the queue -------------------------------------------------------------------------

    /** Stores a scan; every few minutes that is also the occasion to send what waits. */
    fun record(report: Report) {
        scope.launch(io) {
            store.add(report)
            refresh(report.wifi)
        }
        uploadIfDue()
    }

    /** Counts again what waits and what was seen today: when the settings are opened. */
    fun refreshStatus() {
        scope.launch(io) { refresh() }
    }

    /** @param seen networks that have just been recorded and count for today */
    private fun refresh(seen: List<WifiSeen> = emptyList()) {
        val waiting = store.count()
        val wifiToday = store.wifiSeenOn(LocalDate.now(), seen)
        _status.update { it.copy(waiting = waiting, wifiToday = wifiToday) }
    }

    /**
     * Sends the queue, at most every [UPLOAD_INTERVAL_MS] unless [force]d. Nothing is scheduled:
     * it is tried when a scan is stored, when the app comes on screen, when the recording is
     * paused, when the phone comes onto Wi-Fi and when the user uploads to OpenStreetMap, and what
     * could not be sent waits for the next of these.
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
