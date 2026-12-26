package io.github.tbo47.stillthere.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.tbo47.stillthere.BuildConfig
import io.github.tbo47.stillthere.core.update.AppUpdate
import io.github.tbo47.stillthere.core.update.AvailableUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What the update check keeps from one start of the app to the next. */
interface UpdateMemory {
    /** When GitHub last answered, in milliseconds since 1970; null before its first answer. */
    var answeredAt: Long?

    /** The release it told of then, when that was newer than the app. */
    var found: AvailableUpdate?
}

/**
 * Asks GitHub, at most once a day, whether [repo] has a newer release than the app, and keeps
 * the answer. The rules are in [AppUpdate]; the question and the offer are put by `UpdateHost`.
 *
 * This file is compiled into debug builds and into a release made with `-Pupdate.github=…`,
 * which also fills in [repo]. Every other release gets `src/noUpdateCheck` instead and contains
 * none of this. See IMPLEMENTATION.md, "Update check".
 *
 * @param repo      "owner/name" on GitHub; empty in a build that does not check
 * @param installed the version of the app
 */
class Updates(
    http: OkHttpClient,
    private val memory: UpdateMemory,
    private val repo: String,
    private val installed: String,
    private val apiBase: String = AppUpdate.API_BASE,
) {
    constructor(context: Context, http: OkHttpClient) : this(
        http,
        StoredUpdateMemory(context.getSharedPreferences("update", Context.MODE_PRIVATE)),
        BuildConfig.UPDATE_REPO,
        BuildConfig.VERSION_NAME,
    )

    private val client: OkHttpClient = http.newBuilder().callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS).build()

    // What was found for an older version of the app may be the version it is now.
    private val _available = MutableStateFlow(memory.found?.takeIf { AppUpdate.isNewer(it.version, installed) })

    /** The newer release GitHub last told of, for as long as the app is older than it. */
    val available: StateFlow<AvailableUpdate?> = _available

    private val _offer = MutableStateFlow<AvailableUpdate?>(null)

    /** A newer release that was just found and has not been shown to the user yet. */
    val offer: StateFlow<AvailableUpdate?> = _offer

    /** The user has seen the [offer] and answered it, either way. */
    fun offerSeen() {
        _offer.value = null
    }

    private val checking = Mutex()

    /**
     * Asks GitHub when it is time to; called whenever the app comes on screen. A day counts from
     * an answer, whatever it says: without a connection the next start asks again.
     */
    suspend fun check(now: Long = System.currentTimeMillis()) {
        if (repo.isEmpty()) return
        checking.withLock {
            if (!AppUpdate.due(memory.answeredAt, now)) return
            val answer = withContext(Dispatchers.IO) { ask() } ?: return
            memory.answeredAt = now
            // A refusal (too many questions from this address, say) is no news about releases.
            if (!answer.understood) return
            memory.found = answer.update
            _available.value = answer.update
            _offer.value = answer.update
        }
    }

    /** @property understood false when GitHub answered with an error. */
    private class Answer(val understood: Boolean, val update: AvailableUpdate?)

    /** Null when GitHub cannot be reached. */
    private fun ask(): Answer? {
        val request = Request.Builder()
            .url(AppUpdate.latestReleaseUrl(repo, apiBase))
            .header("Accept", "application/vnd.github+json")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return Answer(understood = false, update = null)
                Answer(understood = true, update = AppUpdate.parse(response.peekBody(MAX_ANSWER_BYTES).string(), installed))
            }
        } catch (e: IOException) {
            null
        }
    }

    companion object {
        const val TIMEOUT_MS = 15_000L

        /** The answer is a few thousand bytes, most of them the notes of the release. */
        const val MAX_ANSWER_BYTES = 1_000_000L
    }
}

private class StoredUpdateMemory(private val prefs: SharedPreferences) : UpdateMemory {
    override var answeredAt: Long?
        get() = if (prefs.contains(ANSWERED_AT)) prefs.getLong(ANSWERED_AT, 0) else null
        set(value) = prefs.edit { if (value == null) remove(ANSWERED_AT) else putLong(ANSWERED_AT, value) }

    override var found: AvailableUpdate?
        get() {
            val version = prefs.getString(VERSION, null) ?: return null
            val url = prefs.getString(URL, null) ?: return null
            return AvailableUpdate(version, url, prefs.getLong(BYTES, 0).takeIf { it > 0 })
        }
        set(value) = prefs.edit {
            if (value == null) {
                remove(VERSION).remove(URL).remove(BYTES)
            } else {
                putString(VERSION, value.version).putString(URL, value.url).putLong(BYTES, value.bytes ?: 0)
            }
        }

    private companion object {
        const val ANSWERED_AT = "answered_at"
        const val VERSION = "version"
        const val URL = "url"
        const val BYTES = "bytes"
    }
}
