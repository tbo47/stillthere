package io.github.tbo47.stillthere.core.hours

import java.text.Normalizer

/**
 * Turns opening hours as a sign prints them, or as an AI model hands them back, into
 * `opening_hours` syntax: `Mo-Sa 11h-13h/14h-19h` becomes `Mo-Sa 11:00-13:00,14:00-19:00`.
 *
 * The models are asked for the syntax of the OpenStreetMap wiki and mostly keep to it, but they
 * also copy what is printed: `11h30`, `9.30`, `5pm`, a `/` or "et" between the morning and the
 * afternoon, "Week End", "du lundi au vendredi". The wiki accepts none of that: a time is
 * `hh:mm` with two digits each, the ranges of one day are joined by a comma, and every rule names
 * its days.
 *
 * The value is cut at `;` and line breaks. A part made only of days, times and the words that
 * join them is read and written again by [OpeningHours.format]; any other part (months, a
 * comment, `sunrise`, a word this file does not know) is kept as written, so a value that is
 * already right and says more than the editor understands comes through unharmed.
 */
object SignHours {

    fun toOpeningHours(text: String): String {
        val english = DayNames.toEnglish(text.replace(DASHES, "-"))
        val parts = ArrayList<Part>()
        for (segment in splitSegments(english)) {
            val items = parseSegment(segment)
            if (items == null) parts.add(Verbatim(segment)) else parts.addAll(items)
        }
        return format(merge(parts))
    }

    // ---- What a value is made of ---------------------------------------------------------------

    private sealed interface Part

    /** A part that was not understood, kept as written. */
    private data class Verbatim(val text: String) : Part

    /**
     * A part that was understood. [days] is null when it names no day. [continues] is true when
     * it follows the item before it without a `;` ("Mo-Fr 9h-12h, Sa 9h-13h").
     */
    private data class Item(
        val days: Set<Int>?,
        val publicHolidays: Boolean = false,
        val spans: List<TimeSpan> = emptyList(),
        val closed: Boolean = false,
        val continues: Boolean = false,
    ) : Part {
        val daysOnly: Boolean get() = spans.isEmpty() && !closed
    }

    private sealed interface Token

    /** One day (`Mo`), several ("week-end") or public holidays; only one day can end a range. */
    private data class DayToken(val days: Set<Int>, val publicHolidays: Boolean = false) : Token

    /** A time of day. [meridiem] is 'a' or 'p' for "9am", "5 p.m."; [midnight] for the word. */
    private data class TimeToken(
        val hour: Int,
        val minute: Int = 0,
        val meridiem: Char? = null,
        val midnight: Boolean = false,
    ) : Token

    /** A whole range in one word: "24h/24". */
    private data class SpanToken(val span: TimeSpan) : Token

    /** Between two days or two times: `-`, "to", "à", "bis". */
    private data object Dash : Token

    /** Between two days or two ranges: `,`, `/`, `&`, `+`, "et", "and". */
    private data object Comma : Token

    private data object Off : Token

    // ---- Reading -------------------------------------------------------------------------------

    private val DASHES = Regex("[‐‑‒–—―−]")
    private val SPACES = Regex("\\s+")
    private val MARKS = Regex("\\p{Mn}+")

    private val ALL_DAY = TimeSpan(0, OpeningHours.MINUTES_PER_DAY)
    private val WEEKEND = setOf(5, 6)

    /** Not followed by a letter or a digit: "a" is not the start of "and", "9" not of "930". */
    private const val END = "(?![\\p{L}\\d])"
    private const val MERIDIEM = "([ap])\\.?m\\.?$END"

    private class Rule(pattern: String, ignoreCase: Boolean = true, val tokens: (MatchResult) -> List<Token>) {
        val regex = if (ignoreCase) Regex(pattern, RegexOption.IGNORE_CASE) else Regex(pattern)
    }

    private fun one(pattern: String, ignoreCase: Boolean = true, token: (MatchResult) -> Token) =
        Rule(pattern, ignoreCase) { listOf(token(it)) }

    private fun time(m: MatchResult, hour: Int = 1, minute: Int = 0, meridiem: Int = 0) = TimeToken(
        hour = m.groupValues[hour].toInt(),
        minute = if (minute == 0) 0 else m.groupValues[minute].toIntOrNull() ?: 0,
        meridiem = if (meridiem == 0) null else m.groupValues[meridiem].firstOrNull()?.lowercaseChar(),
    )

    /**
     * Tried in this order at each position of a part whose accents are removed. A word that
     * matches none of them makes the whole part [Verbatim]. An empty list is a word that says
     * nothing ("du", "open", a colon after the days).
     */
    private val RULES: List<Rule> = listOf(
        // Around the clock, every day.
        Rule("24\\s*/\\s*7$END") { listOf(DayToken(OpeningHours.ALL_DAYS), SpanToken(ALL_DAY)) },
        one("7\\s*(?:j|jours|d|days)?\\s*(?:/|sur)\\s*7(?:\\s*j)?$END") { DayToken(OpeningHours.ALL_DAYS) },
        one("24\\s*(?:h|heures|hours)?\\s*(?:/|sur)\\s*24(?:\\s*h)?$END") { SpanToken(ALL_DAY) },

        // Times: 9:30, 9.30, 9:30 Uhr, 9:30 pm; 11h, 11h30, 9 Uhr, 9u30; 5pm; 0930; and a bare
        // hour, which only counts on one side of a range ("9-18").
        one("(\\d{1,2})[.:](\\d{2})(?!\\d)(?:\\s*(?:h|uhr|uur|u)$END)?(?:\\s*$MERIDIEM)?") { time(it, 1, 2, 3) },
        one("(\\d{1,2})\\s*(?:heures?|hrs?|uhr|uur|h|u)(?:\\s*(\\d{2}))?$END") { time(it, 1, 2) },
        one("(\\d{1,2})\\s*$MERIDIEM") { time(it, 1, meridiem = 2) },
        one("([01]\\d|2[0-4])([0-5]\\d)$END") { time(it, 1, 2) },
        one("(\\d{1,2})$END") { time(it) },
        one("(?:noon|midday|midi)$END") { TimeToken(12) },
        one("(?:midnight|minuit)$END") { TimeToken(0, midnight = true) },

        // Days. The codes are case-sensitive: DayNames has already written every day it knew as
        // `Mo`…`Su`, and "su" or "sa" in another spelling is a word of the sign.
        one("(?:Mo|Tu|We|Th|Fr|Sa|Su)$END", ignoreCase = false) {
            DayToken(setOf(OpeningHours.DAY_CODES.indexOf(it.value)))
        },
        one(
            "(?:week[\\s\\-]?ends?|wochenende|fine\\s+settimana|fin(?:es)?\\s+de\\s+semana|" +
                "fim\\s+de\\s+semana|fin\\s+de\\s+semaine)$END",
        ) { DayToken(WEEKEND) },
        one("weekdays?$END") { DayToken(OpeningHours.WORKING_DAYS) },
        one(
            "(?:every\\s*day|daily|tous\\s+les\\s+jours|tutti\\s+i\\s+giorni|todos\\s+los\\s+dias|" +
                "todos\\s+os\\s+dias|taglich|jeden\\s+tag|dagelijks|elke\\s+dag|alle\\s+dagen)$END",
        ) { DayToken(OpeningHours.ALL_DAYS) },
        one(
            "(?:ph|public\\s+holidays?|bank\\s+holidays?|jours?\\s+feries?|feries?|feiertage?n?|" +
                "feiertags|festivi|festivos|feriados|feestdagen)$END",
        ) { DayToken(emptySet(), publicHolidays = true) },

        one("(?:off|closed)$END") { Off },

        // Words between two days or two times.
        one(
            "(?:-|(?:to|till?|until|thru|through|a|au|aux|al|alle|as|bis|tot\\s+en\\s+met|tot|t/m|" +
                "jusqu'?\\s*a)$END)",
        ) { Dash },
        one("(?:[,/+]|&|(?:et|and|und|e|y|en)$END)") { Comma },

        // Words that say nothing.
        Rule(
            "(?:[.=:]|(?:du|de|des|le|les|la|from|von|vom|dal|dalle|dalla|del|van|das|dos|da|" +
                "open|ouvert|ouverte|ouverts|geoffnet|aperto|abierto|aberto|geopend)$END)",
        ) { emptyList() },
    )

    /** Cuts at `;` and at line breaks, except inside a quoted comment. Empty parts are dropped. */
    private fun splitSegments(value: String): List<String> {
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var quoted = false
        for (c in value) {
            when {
                c == '"' -> { quoted = !quoted; current.append(c) }
                (c == ';' || c == '\n' || c == '\r') && !quoted -> { parts.add(current.toString()); current.clear() }
                else -> current.append(c)
            }
        }
        parts.add(current.toString())
        return parts.map { it.trim().replace(SPACES, " ") }.filter { it.isNotEmpty() }
    }

    /** The tokens of [segment], or null when it holds something no rule knows. */
    private fun lex(segment: String): List<Token>? {
        val s = Normalizer.normalize(segment.replace('’', '\''), Normalizer.Form.NFD).replace(MARKS, "")
        val tokens = ArrayList<Token>()
        var pos = 0
        while (pos < s.length) {
            if (s[pos].isWhitespace()) { pos++; continue }
            var match: MatchResult? = null
            for (rule in RULES) {
                match = rule.regex.matchAt(s, pos) ?: continue
                tokens.addAll(rule.tokens(match))
                break
            }
            pos = (match ?: return null).range.last + 1
        }
        return tokens
    }

    /**
     * The items of a part: `[days] [times]`, `[days] off`, `off [days]` or days alone, one after
     * the other. Null when the part is anything else.
     */
    private fun parseSegment(segment: String): List<Item>? {
        val tokens = lex(segment) ?: return null
        val items = ArrayList<Item>()
        var i = 0
        fun at(offset: Int = 0): Token? = tokens.getOrNull(i + offset)
        fun timeAt(offset: Int): Boolean = at(offset) is TimeToken || at(offset) is SpanToken

        while (i < tokens.size) {
            if (items.isNotEmpty() && at() is Comma) i++
            if (i == tokens.size) break // a comma at the very end

            // "fermé le dimanche": the word first, then the days.
            var closed = false
            if (at() is Off && at(1) is DayToken) { closed = true; i++ }

            var days: MutableSet<Int>? = null
            var publicHolidays = false
            while (at() is DayToken) {
                val first = at() as DayToken
                val selected = days ?: HashSet<Int>().also { days = it }
                val last = at(2) as? DayToken
                if (at(1) is Dash && last != null) {
                    var d = first.days.singleOrNull() ?: return null
                    val end = last.days.singleOrNull() ?: return null
                    selected.add(d)
                    while (d != end) { // walks forward, so Sa-Mo wraps through Sunday
                        d = (d + 1) % 7
                        selected.add(d)
                    }
                    i += 3
                } else {
                    selected.addAll(first.days)
                    publicHolidays = publicHolidays || first.publicHolidays
                    i++
                }
                if (at() is Comma && at(1) is DayToken) i++
            }

            val spans = ArrayList<TimeSpan>()
            if (!closed) {
                if (days != null && at() is Comma && timeAt(1)) i++ // "Mo-Fr, 9h-12h"
                while (timeAt(0)) {
                    val start = at()
                    if (start is SpanToken) {
                        spans.add(start.span)
                        i++
                    } else {
                        val end = at(2) as? TimeToken
                        if (at(1) !is Dash || end == null) return null
                        spans.add(span(start as TimeToken, end) ?: return null)
                        i += 3
                    }
                    if (at() is Comma && timeAt(1)) i++
                }
                if (spans.isEmpty() && at() is Off) { closed = true; i++ }
            }

            if (days == null && spans.isEmpty() && !closed) return null
            // Only the first item may lack days: after another one, times or "off" without days
            // are not something to guess at ("Mo 10:00-12:00 off").
            if (days == null && items.isNotEmpty()) return null
            items.add(Item(days, publicHolidays, spans, closed, continues = items.isNotEmpty()))
        }

        // "24h/24 7j/7", "9h-19h tous les jours": the days after the times.
        if (items.size == 2 && items[0].days == null && items[0].spans.isNotEmpty() && items[1].daysOnly) {
            return listOf(items[1].copy(spans = items[0].spans, continues = false))
        }
        return items.takeIf { it.isNotEmpty() }
    }

    /**
     * A range from two times. One "am" or "pm" serves both ends: "9-5pm" is 09:00-17:00, "1-5pm"
     * 13:00-17:00, "8pm-2" 20:00-02:00. A closing time of midnight is 24:00, as from the editor.
     */
    private fun span(a: TimeToken, b: TimeToken): TimeSpan? {
        var first = a.meridiem
        var second = b.meridiem
        if (a.hour in 1..12 && b.hour in 1..12) {
            if (first == null && second != null) {
                first = if (a.hour % 12 < b.hour % 12) second else other(second)
            } else if (first != null && second == null) {
                second = if (b.hour % 12 > a.hour % 12) first else other(first)
            }
        }
        val start = minutes(a, first, maxHour = 24) ?: return null
        val end = minutes(b, second, maxHour = 48) ?: return null
        return TimeSpan(start, OpeningHours.closingTime(end))
    }

    private fun other(meridiem: Char): Char = if (meridiem == 'a') 'p' else 'a'

    private fun minutes(time: TimeToken, meridiem: Char?, maxHour: Int): Int? {
        if (time.midnight) return 0
        val hour = when {
            meridiem == null || time.hour !in 1..12 -> time.hour
            meridiem == 'p' -> time.hour % 12 + 12
            else -> time.hour % 12
        }
        if (time.minute > 59 || hour > maxHour || (hour == maxHour && time.minute > 0)) return null
        return hour * 60 + time.minute
    }

    // ---- Putting the parts together ------------------------------------------------------------

    /**
     * Times without days continue the part before them: "Mo-Fr 12h-15h; 18h-22h" is one rule with
     * two ranges. Read as written, the second rule would be "every day 18:00-22:00" and replace
     * the first. In the same way "off" alone closes days that stood alone.
     */
    private fun merge(parts: List<Part>): List<Part> {
        val out = ArrayList<Part>()
        for (part in parts) {
            val previous = out.lastOrNull()
            if (part is Item && part.days == null && previous is Item && !previous.closed &&
                (part.spans.isNotEmpty() || previous.spans.isEmpty())
            ) {
                out[out.lastIndex] = previous.copy(spans = previous.spans + part.spans, closed = part.closed)
            } else {
                out.add(part)
            }
        }
        return out
    }

    private fun format(parts: List<Part>): String {
        val out = StringBuilder()
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                val previous = parts[index - 1]
                val additional = part is Item && part.continues && previous is Item && !independent(previous, part)
                out.append(if (additional) ", " else "; ")
            }
            out.append(
                when (part) {
                    is Verbatim -> part.text
                    is Item -> text(part)
                },
            )
        }
        return out.toString()
    }

    private fun text(item: Item): String {
        val rule = WeekdayRule(item.days ?: OpeningHours.ALL_DAYS, item.publicHolidays, item.spans, item.closed)
        return when {
            item.days == null && item.closed -> "off"
            item.daysOnly -> OpeningHours.formatDays(rule)
            else -> OpeningHours.format(listOf(rule))
        }
    }

    /**
     * True when two rules written one after the other without a `;` can be separated by one. A
     * rule after `;` replaces what earlier rules say about its days, and that includes the hours
     * after midnight of the evening before. So rules that share a day, or that run past midnight,
     * stay joined by `, `, which adds instead of replacing.
     */
    private fun independent(a: Item, b: Item): Boolean {
        if (a.closed || b.closed) return true
        if (a.publicHolidays && b.publicHolidays) return false
        if (a.days.orEmpty().any { it in b.days.orEmpty() }) return false
        return (a.spans + b.spans).none { it.end > OpeningHours.MINUTES_PER_DAY || it.end <= it.start }
    }
}
