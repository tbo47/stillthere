package io.github.tbo47.stillthere

import android.app.Application
import android.content.Context
import io.github.tbo47.stillthere.data.AppInfo
import io.github.tbo47.stillthere.data.AuthStore
import io.github.tbo47.stillthere.data.LinkResolver
import io.github.tbo47.stillthere.data.LocationSource
import io.github.tbo47.stillthere.data.OsmApi
import io.github.tbo47.stillthere.data.OsmServer
import io.github.tbo47.stillthere.data.PoiStore
import io.github.tbo47.stillthere.data.Repository
import io.github.tbo47.stillthere.data.Updates
import io.github.tbo47.stillthere.data.ai.AiSettings
import io.github.tbo47.stillthere.data.ai.PoiAiExtractor
import io.github.tbo47.stillthere.data.survey.SurveyController
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import java.util.concurrent.TimeUnit

class StillThereApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        container = AppContainer(this)
        // MapLibre fetches the map's style, tiles, fonts and icons itself and would send its own
        // generic User-Agent. The app names itself to the map servers as it does to all others.
        HttpRequestUtil.setOkHttpClient(container.tileHttp)
    }
}

/** The app's long-lived objects, created once and handed to whoever needs them. */
class AppContainer(context: Context) {
    val server: OsmServer = OsmServer.fromBuildConfig()

    private val identify = Interceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("User-Agent", AppInfo.userAgent).build())
    }

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS) // a dense map download takes a while
        .addInterceptor(identify)
        .build()

    /** For all the map downloads; shares the connection pool but keeps the default, shorter timeouts. */
    val tileHttp: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(http.connectionPool)
        .addInterceptor(identify)
        .build()

    val auth = AuthStore(context, http, server)
    val api = OsmApi(http, server) { auth.token }
    val repository = Repository(context, PoiStore(context), api)
    /** Follows the link of a scanned QR code to where it leads. */
    val links = LinkResolver(http)
    val location = LocationSource(context)
    /** The recording of cell towers and Wi-Fi networks while the app is on screen. */
    val survey = SurveyController(context, http, location.satellite)
    val aiSettings = AiSettings(context)
    /** The check for a newer release on GitHub. It only exists in the APK published there. */
    val updates = Updates(context, http)
    fun createAiExtractor(): PoiAiExtractor = PoiAiExtractor(http)
    val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
}
