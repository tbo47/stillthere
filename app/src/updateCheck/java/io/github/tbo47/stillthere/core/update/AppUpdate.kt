package io.github.tbo47.stillthere.core.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A release of the app on GitHub that is newer than the one installed.
 * @property version as on the tag, without its "v": "0.4"
 * @property url     what the browser is sent to: the APK of the release, or its page when it has none
 * @property bytes   the size of the APK, null when the release has none
 */
data class AvailableUpdate(val version: String, val url: String, val bytes: Long?)

/**
 * The rules of the update check. Only the APK published on GitHub has it: nothing else would
 * tell its user about a new version, whereas the Play Store updates what it installed, and
 * forbids an app to do so itself. See IMPLEMENTATION.md, "Update check".
 */
object AppUpdate {
    /** GitHub is asked again once its last answer is this old. */
    const val CHECK_EVERY_MS = 24L * 60 * 60 * 1000

    const val API_BASE = "https://api.github.com"

    /** Where the files and pages of a release are: nothing else is opened. */
    private const val DOWNLOAD_BASE = "https://github.com/"

    /** The address that tells the latest release of [repo], which is "owner/name". */
    fun latestReleaseUrl(repo: String, apiBase: String = API_BASE): String = "$apiBase/repos/$repo/releases/latest"

    /**
     * @param answeredAt when GitHub last answered, null when it never has
     * @param now        both in milliseconds since 1970
     */
    fun due(answeredAt: Long?, now: Long): Boolean =
        // An answer from the future: the clock was wrong then or is now, and waiting for it to
        // catch up could take for ever.
        answeredAt == null || now < answeredAt || now - answeredAt >= CHECK_EVERY_MS

    /**
     * Whether [candidate] is a later version than [installed]. Both are numbers with dots
     * between them, with or without a "v" in front; "0.10" is later than "0.9", and "1.0" is
     * the same as "1". Anything else ("0.4-beta") is never later, and nothing is later than it.
     */
    fun isNewer(candidate: String, installed: String): Boolean {
        val new = numbers(candidate) ?: return false
        val old = numbers(installed) ?: return false
        for (i in 0 until maxOf(new.size, old.size)) {
            val a = new.getOrElse(i) { 0 }
            val b = old.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun numbers(version: String): List<Int>? =
        bare(version).split('.').map { part ->
            if (part.length !in 1..9 || part.any { it !in '0'..'9' }) return null
            part.toInt()
        }

    private fun bare(version: String): String = version.trim().removePrefix("v").removePrefix("V")

    /**
     * What GitHub's answer about the latest release means for an app of version [installed]:
     * the update to offer, or null when the release is not newer, is a draft or a pre-release,
     * or the answer is not understood.
     */
    fun parse(json: String, installed: String): AvailableUpdate? {
        val release = try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (e: IllegalArgumentException) { // what the parser throws at something that is not JSON
            null
        } ?: return null
        if (release.flag("draft") || release.flag("prerelease")) return null
        val tag = release.text("tag_name") ?: return null
        if (!isNewer(tag, installed)) return null

        val apk = (release["assets"] as? JsonArray).orEmpty()
            .filterIsInstance<JsonObject>()
            .firstOrNull { it.text("name").orEmpty().endsWith(".apk", ignoreCase = true) && it.link("browser_download_url") != null }
        val url = apk?.link("browser_download_url") ?: release.link("html_url") ?: return null
        return AvailableUpdate(bare(tag), url, apk?.count("size"))
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.link(key: String): String? = text(key)?.takeIf { it.startsWith(DOWNLOAD_BASE) }

    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    private fun JsonObject.count(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }
}
