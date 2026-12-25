package io.github.tbo47.stillthere.core.ai

import io.github.tbo47.stillthere.core.hours.OhRule
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.hours.SignHours
import io.github.tbo47.stillthere.core.hours.WeekdayRule
import io.github.tbo47.stillthere.core.links.LinkChoice
import io.github.tbo47.stillthere.core.links.LinkKind
import io.github.tbo47.stillthere.core.links.Links
import io.github.tbo47.stillthere.core.links.QrContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Structured POI details extracted from a shop door sign, storefront, or menu photo.
 */
data class ExtractedPoi(
    val name: String? = null,
    val website: String? = null,
    val phone: String? = null,
    val openingHours: String? = null,
    val rawText: String? = null,
) {
    val isEmpty: Boolean
        get() = name == null && website == null && phone == null && openingHours == null

    /**
     * Parses [openingHours] with the app's [OpeningHours] parser; returns null if missing or
     * if none of the parsed rules could be understood as structured [WeekdayRule]s.
     */
    fun parsedWeekdayRules(): List<OhRule>? {
        val raw = openingHours ?: return null
        val rules = OpeningHours.parse(raw)
        if (rules.isEmpty() || rules.none { it is WeekdayRule }) return null
        return rules
    }
}

/** Shared prompts and normalization helpers for AI-based sign/menu extraction. */
object PoiExtractionPrompt {
    /**
     * How to write the hours, in both prompts: the syntax of the OpenStreetMap wiki, spelled out
     * where the models went wrong ("11h-13h/14h-19h", "12h-15h; 18h-22h", "Week End").
     * [SignHours] repairs what they still get wrong.
     */
    const val OPENING_HOURS_RULE = """- opening_hours: The opening hours in OpenStreetMap opening_hours syntax; null if none are visible.
  - Days are the English codes Mo, Tu, We, Th, Fr, Sa, Su, and PH for public holidays, whatever the language of the sign: French "Lu-Ve" is "Mo-Fr", "week-end" is "Sa-Su", "tous les jours" is "Mo-Su". A range is "Mo-Fr", a list "Mo,We,Fr".
  - Times are 24-hour "hh:mm-hh:mm", always with a colon and two digits: "11h-13h" is "11:00-13:00", "9h30" is "09:30", "2pm" is "14:00". Never write "h", "am" or "pm".
  - Two time ranges on the same days (a lunch break) are joined by a comma in one rule: "Mo-Sa 11:00-13:00,14:00-19:00". Never put "/", "and" or ";" between them.
  - Rules for different days are separated by "; " and every rule starts with its days: "Mo-Fr 12:00-15:00,18:00-22:00; Sa-Su 18:00-22:00".
  - A closed day is "Su off". Open day and night, every day, is "24/7"."""

    const val IMAGE_PROMPT = """
## Task
Inspect the photo of a shop front door, storefront sign, or restaurant menu and extract OpenStreetMap POI details.

## Rules
- name: The business or venue name if clearly visible; otherwise null.
- website: Official website URL (include https:// if omitted on the sign) or social handle URL if printed; otherwise null.
- phone: Contact telephone number as printed (keep country/area code if present); otherwise null.
$OPENING_HOURS_RULE
- Never guess or invent information not visible in the image.
"""

    const val JSON_OUTPUT_INSTRUCTION = """
Respond ONLY with a single JSON object with exact keys:
{"name": string|null, "website": string|null, "phone": string|null, "opening_hours": string|null}
"""

    fun ocrPrompt(ocrText: String, forJson: Boolean = false): String = buildString {
        appendLine("## Task")
        appendLine("Extract OpenStreetMap POI details from the OCR text read from a shop sign, front door, or menu.")
        appendLine()
        appendLine("## Rules")
        appendLine("- name: Business or venue name if clearly present; otherwise null.")
        appendLine("- website: Website URL (include https:// if omitted) if present; otherwise null.")
        appendLine("- phone: Contact telephone number if present; otherwise null.")
        appendLine(OPENING_HOURS_RULE)
        appendLine("- Never invent fields not supported by the text.")
        if (forJson) {
            appendLine()
            appendLine(JSON_OUTPUT_INSTRUCTION.trim())
        }
        appendLine()
        appendLine("## Sign Text")
        appendLine("<sign_text>")
        appendLine(ocrText.trim())
        appendLine("</sign_text>")
    }
}

object PoiExtractionNormalizer {
    private val PLACEHOLDER_VALUES = setOf("null", "none", "n/a", "na", "unknown", "-", "—")

    fun normalize(
        name: String? = null,
        website: String? = null,
        phone: String? = null,
        openingHours: String? = null,
        rawText: String? = null,
    ): ExtractedPoi = ExtractedPoi(
        name = cleanText(name),
        website = cleanWebsite(website),
        phone = cleanPhone(phone),
        openingHours = cleanOpeningHours(openingHours),
        rawText = rawText?.trim()?.takeIf { it.isNotEmpty() },
    )

    fun cleanText(value: String?): String? {
        val trimmed = value?.trim()?.replace(Regex("\\s+"), " ") ?: return null
        if (trimmed.isEmpty() || trimmed.lowercase() in PLACEHOLDER_VALUES) return null
        return trimmed
    }

    fun cleanWebsite(value: String?): String? {
        val text = cleanText(value) ?: return null
        val cleaned = text.trimEnd('.', ',', ';', ')')
        return when (val content = Links.read(cleaned)) {
            is QrContent.Link -> content.url
            else -> cleaned.takeIf { '.' in it && ' ' !in it }?.let {
                if (it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)) it
                else "https://$it"
            }
        }
    }

    fun cleanPhone(value: String?): String? {
        val text = cleanText(value) ?: return null
        val digits = text.count(Char::isDigit)
        if (digits < 5) return null
        return text
    }

    /**
     * The hours as `opening_hours` syntax: the sign's day names as `Mo`…`Su`, its times as
     * `hh:mm`, the ranges of one day joined by a comma ([SignHours]).
     */
    fun cleanOpeningHours(value: String?): String? {
        if (cleanText(value) == null) return null
        return SignHours.toOpeningHours(value.orEmpty()).takeIf { it.isNotEmpty() }
    }
}

/** Parses JSON output returned by Claude or a non-typed prompt fallback. */
object PoiScanJsonParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String, rawText: String? = null): ExtractedPoi? {
        val jsonSlice = extractJsonObject(text) ?: return null
        val obj: JsonObject = runCatching { json.parseToJsonElement(jsonSlice).jsonObject }.getOrNull() ?: return null
        fun str(vararg keys: String): String? {
            for (k in keys) {
                val el = obj[k] ?: continue
                if (el is JsonNull) return null
                if (el is JsonPrimitive && el.isString) return el.content
            }
            return null
        }
        return PoiExtractionNormalizer.normalize(
            name = str("name"),
            website = str("website", "url"),
            phone = str("phone", "telephone"),
            openingHours = str("opening_hours", "openingHours", "hours"),
            rawText = rawText,
        )
    }

    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }
}

/**
 * Deterministic fallback parser for OCR text when Gemini Nano is unavailable on a device.
 * Extracts obvious URLs, phone numbers, and candidate opening-hours text.
 */
object OcrFallbackParser {
    private val URL_REGEX = Regex(
        """\b((?:https?://)?(?:www\.)?[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+(?:/[^\s,)]*)?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val EMAIL_CHECK = Regex("""^\S+@\S+$""")
    private val PHONE_REGEX = Regex("""(?:\+|00)?[\d][\d\s().-]{5,}\d""")
    private val HOURS_HINT = Regex(
        """\b(?:Mo|Tu|We|Th|Fr|Sa|Su|Mon|Tue|Wed|Thu|Fri|Sat|Sun|Lun|Mar|Mer|Jeu|Ven|Sam|Dim|Open|Hours)\b.*\d{1,2}[:h.]\d{2}""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(ocrText: String): ExtractedPoi {
        val lines = ocrText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val website = URL_REGEX.findAll(ocrText)
            .map { it.groupValues[1] }
            .firstOrNull { candidate ->
                !EMAIL_CHECK.matches(candidate) &&
                    !candidate.all { it.isDigit() || it == '.' } &&
                    candidate.substringAfterLast('.').substringBefore('/').length >= 2
            }
        val phone = PHONE_REGEX.findAll(ocrText)
            .map { it.value.trim() }
            .firstOrNull { candidate ->
                val digits = candidate.count(Char::isDigit)
                digits in 7..15 && ':' !in candidate
            }
        val hoursLines = lines.filter { HOURS_HINT.containsMatchIn(it) }
        val hours = hoursLines.takeIf { it.isNotEmpty() }?.joinToString("; ")
        val firstNameCandidate = lines.firstOrNull { line ->
            line.length in 2..50 &&
                !HOURS_HINT.containsMatchIn(line) &&
                (website == null || !line.contains(website)) &&
                (phone == null || !line.contains(phone)) &&
                line.any(Char::isLetter)
        }
        return PoiExtractionNormalizer.normalize(
            name = firstNameCandidate,
            website = website,
            phone = phone,
            openingHours = hours,
            rawText = ocrText,
        )
    }
}

/** Applies confirmed extracted fields onto an existing POI tag map using OSM conventions. */
object PoiTagApplier {
    const val PHONE_KEY = "phone"
    const val CONTACT_PHONE_KEY = "contact:phone"

    fun apply(
        existingTags: Map<String, String>,
        name: String?,
        website: String?,
        phone: String?,
        openingHours: String?,
    ): Map<String, String> {
        var result = existingTags
        PoiExtractionNormalizer.cleanText(name)?.let {
            result = result + ("name" to it)
        }
        PoiExtractionNormalizer.cleanWebsite(website)?.let { url ->
            val choice = resolveLinkChoice(url, result)
            result = Links.apply(result, choice)
        }
        PoiExtractionNormalizer.cleanPhone(phone)?.let { number ->
            val key = if (CONTACT_PHONE_KEY in result && PHONE_KEY !in result) CONTACT_PHONE_KEY else PHONE_KEY
            result = result + (key to number)
        }
        PoiExtractionNormalizer.cleanOpeningHours(openingHours)?.let { hours ->
            result = result + (OpeningHours.KEY to hours)
        }
        return result
    }

    private fun resolveLinkChoice(url: String, tags: Map<String, String>): LinkChoice {
        val proposal = Links.propose(listOf(url), tags)
        return proposal.choices.getOrElse(proposal.suggested) {
            LinkChoice(LinkKind.WEBSITE, url)
        }
    }
}
