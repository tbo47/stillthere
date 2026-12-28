package io.github.tbo47.stillthere.core.links

import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.TagDiff
import java.util.Locale

/** The places on a POI where a link can be stored. */
enum class LinkKind(
    /** How the user sees it. */
    val label: String,
    /** The key links of this kind are written to. */
    val key: String,
    /** A second key in use for the same thing. It is written to only on an object that has it. */
    val otherKey: String?,
) {
    WEBSITE("Website", "website", "contact:website"),
    MENU("Menu", "website:menu", null),
    FACEBOOK("Facebook", "contact:facebook", "facebook"),
    INSTAGRAM("Instagram", "contact:instagram", "instagram"),
    TWITTER("X (Twitter)", "contact:twitter", "twitter"),
    TIKTOK("TikTok", "contact:tiktok", "tiktok"),
    YOUTUBE("YouTube", "contact:youtube", "youtube"),
    LINKEDIN("LinkedIn", "contact:linkedin", "linkedin"),
    TELEGRAM("Telegram", "contact:telegram", "telegram"),
    WHATSAPP("WhatsApp", "contact:whatsapp", "whatsapp"),
}

/** What a scanned QR code turned out to hold. */
sealed interface QrContent {
    /** A web address, tidied (see [Links.read]). */
    data class Link(val url: String) : QrContent

    /** The access data of a Wi-Fi network: nothing for the map, and not something to display. */
    data object Wifi : QrContent

    /** Anything else, as the text it is. */
    data class Other(val text: String) : QrContent
}

/** One way of storing a link: as which kind, and with which tag value. */
data class LinkChoice(val kind: LinkKind, val value: String)

/** What the app offers to do with a scanned or pasted link. */
data class LinkProposal(
    /** The link the choices are about, as an address a browser can open. */
    val url: String,
    /**
     * What the QR code or the clipboard itself holds, when that only forwards to [url] on
     * another site (a link shortener, a QR service). Null when it holds [url] itself.
     */
    val shortLink: String?,
    /** One choice for a social-network profile; otherwise website and, where it fits, menu. */
    val choices: List<LinkChoice>,
    /** Index of the choice to pre-select. */
    val suggested: Int,
)

/** A link tag that is on the object. */
data class StoredLink(val kind: LinkKind, val key: String, val value: String)

/**
 * Links on a POI - website, menu, social networks - and what to make of the content of a QR
 * code or of the clipboard.
 */
object Links {
    /** The `amenity` values for which a link can be stored as the menu. */
    val MENU_AMENITIES = setOf("restaurant", "fast_food", "cafe", "food_court", "bar", "pub", "biergarten", "ice_cream")

    /** Words in an address that suggest it leads to a menu rather than a home page. */
    private val MENU_WORDS = listOf("menu", "carte", "karte", "carta", "cardapio")

    private val BARE_ADDRESS = Regex("^(?:[\\p{L}\\p{N}-]+\\.)+\\p{L}{2,}(?:[/?#]\\S*)?$")
    private val URL_LABEL = Regex("^(?:URL|URLTO):", RegexOption.IGNORE_CASE)
    private val SCHEME_AND_WWW = Regex("^https?://(?:www\\.)?", RegexOption.IGNORE_CASE)
    private val HAS_SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)
    private val ADDRESS_IN_TEXT = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private const val SENTENCE_END = ".,;:!?\"'”’»>"

    private val INSTAGRAM_NAME = Regex("^[A-Za-z0-9._]{1,30}$")
    private val TWITTER_NAME = Regex("^[A-Za-z0-9_]{1,15}$")
    private val TELEGRAM_NAME = Regex("^[A-Za-z][A-Za-z0-9_]{3,}$")
    private val HANDLE = Regex("^@?[A-Za-z0-9._-]+$")

    // First path segments that are pages of the network itself, not somebody's profile.
    private val INSTAGRAM_PAGES = setOf(
        "p", "reel", "reels", "tv", "explore", "stories", "accounts", "direct", "about", "developer",
        "legal", "share", "invites", "challenge",
    )
    private val FACEBOOK_PAGES = setOf(
        "sharer", "sharer.php", "share", "share.php", "dialog", "login", "login.php", "watch", "events",
        "photo", "photo.php", "photos", "story.php", "permalink.php", "hashtag", "marketplace", "plugins",
        "l.php", "reel", "stories", "help", "policies", "privacy", "settings", "gaming", "messages",
        "recover", "checkpoint", "tr",
    )
    private val TWITTER_PAGES = setOf(
        "i", "intent", "share", "search", "hashtag", "home", "explore", "settings", "login", "signup",
        "messages", "notifications", "compose", "tos", "privacy",
    )
    private val TELEGRAM_PAGES = setOf("joinchat", "share", "addstickers", "proxy", "socks", "login")

    /**
     * Sorts out the text of a QR code. A web address may come with or without `https://`, in
     * capitals, or after a `URL:` label; tracking parameters are cut off (see [TRACKING_PARAMS]).
     */
    fun read(text: String): QrContent {
        val trimmed = text.trim()
        if (trimmed.startsWith("WIFI:", ignoreCase = true)) return QrContent.Wifi
        val candidate = trimmed.replaceFirst(URL_LABEL, "").trim()
        val url = WebUrl.parse(candidate)
            ?: (if (BARE_ADDRESS.matches(candidate)) WebUrl.parse("https://$candidate") else null)
            ?: return QrContent.Other(trimmed)
        return QrContent.Link(clean(url).toString())
    }

    /**
     * The web address in a text taken from the clipboard, tidied like a scanned one, or null
     * when there is none. The text is the address alone, in any form [read] takes, or words
     * with an address among them, as "Share" writes it in many apps ("Le Troquet on Example:
     * https://example.com/troquet."): then the first address that starts with `http://` or
     * `https://` counts, without the punctuation that ends the sentence.
     */
    fun pasted(text: String): String? {
        (read(text) as? QrContent.Link)?.let { return it.url }
        return ADDRESS_IN_TEXT.findAll(text)
            .firstNotNullOfOrNull { WebUrl.parse(withoutClosing(it.value)) }
            ?.let { clean(it).toString() }
    }

    /** [word] without the full stop, the quotation mark or the bracket of the sentence around it. */
    private fun withoutClosing(word: String): String {
        var end = word.length
        while (end > 0) {
            val last = word[end - 1]
            // A bracket that was opened inside the address belongs to it: /wiki/Bistro_(restaurant)
            val closes = last in SENTENCE_END || (last == ')' && '(' !in word) || (last == ']' && '[' !in word)
            if (!closes) break
            end--
        }
        return word.substring(0, end)
    }

    /**
     * What to offer for a scanned or pasted link.
     *
     * @param chain the scanned link, followed by every address it was redirected to, in order;
     *              just the scanned link when redirects were not followed
     * @param tags  the object's current tags
     */
    fun propose(chain: List<String>, tags: Map<String, String>): LinkProposal {
        val urls = chain.mapNotNull(WebUrl::parse)
        val scanned = urls.firstOrNull()?.let(::clean)?.toString() ?: chain.first()
        val entry = entryIndex(urls)
        val landed = settle(chain)
        val shortLink = scanned.takeIf { entry > 0 }
        val onTheSite = urls.drop(entry)

        // A profile on a social network has its own key and its own tidy form. That form is not
        // always an address (an Instagram name, a WhatsApp number), but the proposal's link is.
        onTheSite.firstNotNullOfOrNull(::profile)?.let {
            return LinkProposal(openUrl(it.kind, it.value) ?: it.value, shortLink, listOf(it), 0)
        }

        val choices = buildList {
            add(LinkChoice(LinkKind.WEBSITE, landed))
            if (servesMenu(tags)) add(LinkChoice(LinkKind.MENU, landed))
        }
        val suggested = if (choices.size > 1 && onTheSite.any(::looksLikeMenu)) 1 else 0
        return LinkProposal(landed, shortLink, choices, suggested)
    }

    /**
     * The address to store for a chain of redirects: the first one on the site where the chain
     * ends. A redirect to another site means the earlier address was only a forwarder; what a
     * site does within itself (to a language version, a login page, the current menu file) is
     * its own business, and the address that was printed stays valid for longer.
     *
     * One exception: when the site only moves the address from `http` to `https`, `https` is
     * stored.
     */
    fun settle(chain: List<String>): String {
        val urls = chain.mapNotNull(WebUrl::parse)
        if (urls.size != chain.size || urls.isEmpty()) return chain.first()
        val entry = entryIndex(urls)
        var url = urls[entry]
        val next = urls.getOrNull(entry + 1)
        if (url.scheme == "http" && next != null && next.scheme == "https" && next.host == url.host) {
            url = url.copy(scheme = "https")
        }
        return clean(url).toString()
    }

    /** Index of the first address after the last change of site. */
    private fun entryIndex(urls: List<WebUrl>): Int {
        var entry = 0
        for (i in 1 until urls.size) if (urls[i].site != urls[i - 1].site) entry = i
        return entry
    }

    /** True for places that hand out a menu, open or closed. */
    fun servesMenu(tags: Map<String, String>): Boolean {
        val main = PoiKind.mainKey(tags) ?: return false
        return PoiKind.clearPrefix(main) == "amenity" && tags[main] in MENU_AMENITIES
    }

    /**
     * The key a link of this kind goes to on this object: the usual one, unless the object
     * carries the other spelling and not the usual one (`contact:website` instead of `website`).
     */
    fun keyFor(kind: LinkKind, tags: Map<String, String>): String {
        val other = kind.otherKey ?: return kind.key
        return if (kind.key !in tags && other in tags) other else kind.key
    }

    fun apply(tags: Map<String, String>, choice: LinkChoice): Map<String, String> =
        tags + (keyFor(choice.kind, tags) to choice.value)

    /** False for a value that is longer than a tag may be. */
    fun fits(value: String): Boolean = value.length <= TagDiff.MAX_LENGTH

    /** The link tags the object has, in the order of [LinkKind]. */
    fun present(tags: Map<String, String>): List<StoredLink> = buildList {
        for (kind in LinkKind.entries) {
            for (key in listOfNotNull(kind.key, kind.otherKey)) {
                tags[key]?.let { add(StoredLink(kind, key, it)) }
            }
        }
    }

    /** A link as shown in a narrow row: without `https://`, `www.` and a closing slash. */
    fun display(value: String): String = value.trim().replaceFirst(SCHEME_AND_WWW, "").removeSuffix("/")

    /**
     * The address to open for a stored value, or null when the value is not something a browser
     * can open. Older data often holds only an account name; for the networks where the app
     * knows how, that is turned into the profile address.
     */
    fun openUrl(kind: LinkKind, value: String): String? {
        val v = value.trim()
        if (HAS_SCHEME.containsMatchIn(v)) return v.takeIf { WebUrl.parse(it) != null }
        if (kind == LinkKind.WHATSAPP) {
            val digits = v.filter(Char::isDigit)
            return if (digits.length >= 7) "https://wa.me/$digits" else null
        }
        // An account name comes before an address without https://: "le.bistro" on Instagram
        // is a name, although it looks like a domain.
        val name = v.removePrefix("@")
        val profile = if (!HANDLE.matches(v)) null else when (kind) {
            LinkKind.FACEBOOK -> "https://www.facebook.com/$name"
            LinkKind.INSTAGRAM -> "https://www.instagram.com/$name"
            LinkKind.TWITTER -> "https://x.com/$name"
            LinkKind.TIKTOK -> "https://www.tiktok.com/@$name"
            LinkKind.TELEGRAM -> "https://t.me/$name"
            else -> null
        }
        return profile ?: if (BARE_ADDRESS.matches(v)) "https://$v" else null
    }

    private fun clean(url: WebUrl): WebUrl {
        val kept = url.query?.split('&')?.filter { it.isNotEmpty() && !isTracking(it.substringBefore('=')) }
        return url.copy(
            query = kept?.takeIf { it.isNotEmpty() }?.joinToString("&"),
            fragment = url.fragment?.takeIf { it.isNotEmpty() },
        )
    }

    private fun isTracking(parameter: String): Boolean =
        parameter in TRACKING_PARAMS || parameter.lowercase(Locale.ROOT).startsWith("utm_")

    private fun looksLikeMenu(url: WebUrl): Boolean {
        val path = url.path.lowercase(Locale.ROOT)
        return path.endsWith(".pdf") || MENU_WORDS.any { it in url.host || it in path }
    }

    /** The profile an address on a social network points to, if it is one. */
    private fun profile(url: WebUrl): LinkChoice? {
        val segments = url.segments
        val first = segments.firstOrNull() ?: return null
        val page = first.lowercase(Locale.ROOT)
        fun second(): String? = segments.getOrNull(1)
        return when {
            // The account name alone, not the address: `contact:instagram=le_troquet`.
            url.isOn("instagram.com") ->
                if (page in INSTAGRAM_PAGES || !INSTAGRAM_NAME.matches(first)) null
                else LinkChoice(LinkKind.INSTAGRAM, first)

            url.isOn("facebook.com") -> facebook(url, segments)

            url.isOn("x.com") || url.isOn("twitter.com") ->
                if (page in TWITTER_PAGES || !TWITTER_NAME.matches(first)) null
                else LinkChoice(LinkKind.TWITTER, "https://${if (url.isOn("x.com")) "x.com" else "twitter.com"}/$first")

            url.isOn("tiktok.com") ->
                if (first.startsWith("@") && first.length > 1) LinkChoice(LinkKind.TIKTOK, "https://www.tiktok.com/$first")
                else null

            url.isOn("youtube.com") -> when {
                first.startsWith("@") && first.length > 1 -> LinkChoice(LinkKind.YOUTUBE, "https://www.youtube.com/$first")
                page in setOf("channel", "c", "user") ->
                    second()?.let { LinkChoice(LinkKind.YOUTUBE, "https://www.youtube.com/$page/$it") }
                else -> null
            }

            url.isOn("linkedin.com") ->
                if (page in setOf("company", "school", "in")) {
                    second()?.let { LinkChoice(LinkKind.LINKEDIN, "https://www.linkedin.com/$page/$it") }
                } else null

            url.isOn("t.me") || url.isOn("telegram.me") ->
                if (page in TELEGRAM_PAGES || !TELEGRAM_NAME.matches(first)) null
                else LinkChoice(LinkKind.TELEGRAM, "https://t.me/$first")

            url.isOn("wa.me") -> phone(first)
            url.isOn("whatsapp.com") -> if (page == "send") url.param("phone")?.let(::phone) else null
            else -> null
        }
    }

    private fun facebook(url: WebUrl, segments: List<String>): LinkChoice? {
        val first = segments.first()
        val page = first.lowercase(Locale.ROOT)
        val path = when {
            page == "profile.php" -> {
                val id = url.param("id")?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: return null
                "profile.php?id=$id"
            }
            page in FACEBOOK_PAGES -> return null
            page == "groups" || page == "p" -> if (segments.size >= 2) "$page/${segments[1]}" else return null
            page == "people" || page == "pages" ->
                if (segments.size >= 3) "$page/${segments[1]}/${segments[2]}" else return null
            else -> first
        }
        return LinkChoice(LinkKind.FACEBOOK, "https://www.facebook.com/$path")
    }

    /** `33612345678`, `+33612345678` or `%2B33612345678` as a WhatsApp number. */
    private fun phone(text: String): LinkChoice? {
        val number = text.replace("%2B", "", ignoreCase = true).removePrefix("+")
        if (number.length < 7 || !number.all(Char::isDigit)) return null
        return LinkChoice(LinkKind.WHATSAPP, "+$number")
    }
}

/** A web address in its parts. Only `http` and `https`, and no address that carries a password. */
internal data class WebUrl(
    /** `http` or `https`, lower case. */
    val scheme: String,
    /** Lower case. */
    val host: String,
    /** `:8080`, or empty. */
    val port: String,
    /** Empty, or starting with `/`. */
    val path: String,
    /** Without the `?`; null when there is none. */
    val query: String?,
    /** Without the `#`; null when there is none. */
    val fragment: String?,
) {
    val segments: List<String> get() = path.split('/').filter { it.isNotEmpty() }

    /** The host without a leading `www.`: two addresses with the same one are the same site. */
    val site: String get() = host.removePrefix("www.")

    fun isOn(domain: String): Boolean = host == domain || host.endsWith(".$domain")

    /** The raw value of a query parameter. */
    fun param(name: String): String? =
        query?.split('&')?.firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")

    override fun toString(): String = buildString {
        append(scheme).append("://").append(host).append(port).append(path)
        query?.let { append('?').append(it) }
        fragment?.let { append('#').append(it) }
    }

    companion object {
        private val PATTERN =
            Regex("^(https?)://([^/?#\\s]+)([^?#\\s]*)(?:\\?([^#\\s]*))?(?:#(\\S*))?$", RegexOption.IGNORE_CASE)
        private val AUTHORITY = Regex("^((?:[\\p{L}\\p{N}-]+\\.)*[\\p{L}\\p{N}-]+)(:\\d{1,5})?$")

        fun parse(text: String): WebUrl? {
            val match = PATTERN.matchEntire(text.trim()) ?: return null
            val (scheme, authority, path) = match.destructured
            val parts = AUTHORITY.matchEntire(authority) ?: return null // also refuses user:password@host
            return WebUrl(
                scheme = scheme.lowercase(Locale.ROOT),
                host = parts.groupValues[1].lowercase(Locale.ROOT),
                port = parts.groupValues[2],
                path = path,
                query = match.groups[4]?.value,
                fragment = match.groups[5]?.value,
            )
        }
    }
}
