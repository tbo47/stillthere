package io.github.tbo47.stillthere.data

import io.github.tbo47.stillthere.BuildConfig

/** Which OpenStreetMap installation the app talks to. Chosen at build time (`osm.server`). */
data class OsmServer(
    /** Base of the editing API, without trailing slash. */
    val apiBase: String,
    /** Base of the website, which hosts the OAuth2 endpoints and the object pages. */
    val webBase: String,
) {
    val authorizeUrl get() = "$webBase/oauth2/authorize"
    val tokenUrl get() = "$webBase/oauth2/token"

    companion object {
        val LIVE = OsmServer("https://api.openstreetmap.org", "https://www.openstreetmap.org")

        /** Sandbox with its own accounts and (almost empty) database, for testing uploads. */
        val DEV = OsmServer(
            "https://master.apis.dev.openstreetmap.org",
            "https://master.apis.dev.openstreetmap.org",
        )

        fun fromBuildConfig(): OsmServer = if (BuildConfig.OSM_SERVER == "dev") DEV else LIVE
    }
}

object AppInfo {
    const val NAME = "StillThere"
    val userAgent: String get() = "$NAME/${BuildConfig.VERSION_NAME} (Android POI survey app)"
    val createdBy: String get() = "$NAME ${BuildConfig.VERSION_NAME}"

    const val OAUTH_REDIRECT_URI = "stillthere://oauth"
    const val OAUTH_SCOPES = "read_prefs write_api"
}
