package io.github.tbo47.stillthere.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import io.github.tbo47.stillthere.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * OpenStreetMap login: OAuth 2 authorization-code flow with PKCE, as a public client (no client
 * secret). The token is kept in the app's private preferences; OSM tokens do not expire.
 *
 * Flow: [beginLogin] gives the URL to open in a browser -> the user approves -> the browser is
 * redirected to `stillthere://oauth?code=...&state=...`, which Android hands to the activity ->
 * [finishLogin] swaps the code for a token.
 */
class AuthStore(
    context: Context,
    private val http: OkHttpClient,
    private val server: OsmServer,
) {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)

    private val _userName = MutableStateFlow(prefs.getString(KEY_USER, null))
    /** Display name of the logged-in OSM user, or null when logged out. */
    val userName: StateFlow<String?> = _userName

    val token: String? get() = prefs.getString(KEY_TOKEN, null)
    val isLoggedIn: Boolean get() = token != null

    /** False until an OAuth client id has been put into local.properties (see IMPLEMENTATION.md). */
    val isConfigured: Boolean get() = BuildConfig.OSM_CLIENT_ID.isNotBlank()

    /** Starts a login and returns the page the user has to visit. */
    fun beginLogin(): Uri {
        // The verifier and state must survive the app being killed while the browser is open.
        val verifier = randomToken(48)
        val state = randomToken(16)
        prefs.edit {
            putString(KEY_VERIFIER, verifier)
            putString(KEY_STATE, state)
        }
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        return Uri.parse(server.authorizeUrl).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", BuildConfig.OSM_CLIENT_ID)
            .appendQueryParameter("redirect_uri", AppInfo.OAUTH_REDIRECT_URI)
            .appendQueryParameter("scope", AppInfo.OAUTH_SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    /** True if [uri] is the redirect that ends a login. */
    fun isRedirect(uri: Uri?): Boolean =
        uri != null && uri.toString().startsWith(AppInfo.OAUTH_REDIRECT_URI)

    /**
     * Completes the login with the redirect [uri]. Blocking; call from a background thread.
     * @return the user's display name
     * @throws IOException with a readable message when the login did not go through
     */
    fun finishLogin(uri: Uri, api: OsmApi): String {
        uri.getQueryParameter("error")?.let { error ->
            throw IOException(uri.getQueryParameter("error_description") ?: error)
        }
        val code = uri.getQueryParameter("code") ?: throw IOException("No authorization code received")
        val verifier = prefs.getString(KEY_VERIFIER, null)
        val state = prefs.getString(KEY_STATE, null)
        if (verifier == null || state == null || state != uri.getQueryParameter("state")) {
            throw IOException("This login link does not belong to a login started here")
        }

        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", AppInfo.OAUTH_REDIRECT_URI)
            .add("client_id", BuildConfig.OSM_CLIENT_ID)
            .add("code_verifier", verifier)
            .build()
        val request = Request.Builder().url(server.tokenUrl).post(body).build()
        val accessToken = http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Login failed (HTTP ${response.code}): ${text.take(200)}")
            Json.parseToJsonElement(text).jsonObject["access_token"]?.jsonPrimitive?.content
                ?: throw IOException("Login failed: no access token in the answer")
        }

        prefs.edit {
            putString(KEY_TOKEN, accessToken)
            remove(KEY_VERIFIER)
            remove(KEY_STATE)
        }
        val user = runCatching { api.userDetails().displayName }.getOrDefault("OSM user")
        prefs.edit { putString(KEY_USER, user) }
        _userName.value = user
        return user
    }

    fun logout() {
        prefs.edit {
            remove(KEY_TOKEN)
            remove(KEY_USER)
        }
        _userName.value = null
    }

    private fun randomToken(bytes: Int): String =
        base64Url(ByteArray(bytes).also { SecureRandom().nextBytes(it) })

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private companion object {
        const val KEY_TOKEN = "token"
        const val KEY_USER = "user"
        const val KEY_VERIFIER = "pkce_verifier"
        const val KEY_STATE = "oauth_state"
    }
}
