package io.github.tbo47.stillthere.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Finds out where a link leads. QR codes on tables and shop windows often hold the address of
 * a link shortener or of the service that made the code; what belongs on the map is the address
 * behind it. What is done with the result is decided by `Links.settle`.
 *
 * Only headers are asked for (`HEAD`), nothing is downloaded, no cookies are kept, and nothing
 * but `http` and `https` is followed.
 *
 * A plain `http` address is asked over `https` first, and when that answers, the `https` address
 * joins the chain as if the server had redirected to it. Many printed codes still say `http://`
 * although the site moved to `https` long ago, and a phone refuses unencrypted requests anyway
 * (Android without `usesCleartextTraffic`, iOS with App Transport Security), so without this such
 * a code could not be followed at all.
 *
 * Blocking; call from a background thread.
 */
class LinkResolver(http: OkHttpClient) {
    private val client: OkHttpClient = http.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(HOP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    /**
     * @return [url] followed by every address it was sent on to, in order. Just [url] when it
     *         does not redirect, cannot be reached, or is no web address.
     */
    fun follow(url: String): List<String> {
        var current = Step(url.toHttpUrlOrNull() ?: return listOf(url), null)
        val chain = arrayListOf(url)
        val seen = hashSetOf(current.url)
        repeat(MAX_REDIRECTS) {
            val next = step(current) ?: return chain
            if (!seen.add(next.url)) return chain // going in circles
            chain.add(next.url.toString())
            current = next
        }
        return chain
    }

    /** An address of the chain, with what it answered when it has been asked already. */
    private class Step(val url: HttpUrl, val answer: Answer?)

    /** @property served false for an error page. */
    private class Answer(val served: Boolean, val redirect: HttpUrl?)

    /** The address after [from], or null when [from] is where the chain ends. */
    private fun step(from: Step): Step? {
        if (from.answer == null) {
            val https = secured(from.url)
            val answer = https?.let(::ask)
            // Kept with its answer, so that it is not asked a second time.
            if (https != null && answer != null && answer.served) return Step(https, answer)
        }
        val redirect = (from.answer ?: ask(from.url))?.redirect ?: return null
        return Step(redirect, null)
    }

    /** What the server says about [url]; null when it cannot be reached. */
    private fun ask(url: HttpUrl): Answer? =
        try {
            client.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                Answer(
                    served = response.code < 400,
                    // 300 and 304 carry no new address.
                    redirect = if (response.code in REDIRECT_CODES) response.header("Location")?.let(url::resolve) else null,
                )
            }
        } catch (e: IOException) {
            null
        }

    companion object {
        /** How many redirects are followed. */
        const val MAX_REDIRECTS = 4

        /** A link that takes longer than this to answer is taken as it is. */
        const val HOP_TIMEOUT_MS = 2500L

        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        /**
         * The `https` address to try for a plain `http` one; null when there is none to try.
         * An address that names its own port is left alone: `https` would not be on that port.
         */
        internal fun secured(url: HttpUrl): HttpUrl? =
            if (url.scheme == "http" && url.port == 80) url.newBuilder().scheme("https").build() else null
    }
}
