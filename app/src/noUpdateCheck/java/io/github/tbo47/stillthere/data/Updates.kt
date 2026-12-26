package io.github.tbo47.stillthere.data

import android.content.Context
import okhttp3.OkHttpClient

/**
 * Stands in for the update check in a release that is not for GitHub, such as the bundle for
 * the Play Store: it does nothing, so that such a release contains none of the check. The real
 * one is in `src/updateCheck`. See IMPLEMENTATION.md, "Update check".
 */
@Suppress("UNUSED_PARAMETER")
class Updates(context: Context, http: OkHttpClient)
