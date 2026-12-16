package io.github.tbo47.stillthere.core.hours

import java.text.Normalizer

/**
 * Turns the day names of a sign into the English two-letter codes of `opening_hours`.
 *
 * AI extraction (above all the small on-device model) and the OCR fallback often hand back the
 * days as printed, e.g. "Lu-Ve 08:30-20:00; Sa 09:00-19:00". This rewrites them in place and
 * leaves everything else alone.
 *
 * Some abbreviations mean different days in different languages ("Di" is Sunday in French and
 * Tuesday in German, "Ma" Tuesday in French and Monday in Dutch, "Do" Sunday in Italian and
 * Thursday in German). So the whole text is read in one language: the one that recognises the
 * most of its words, English first on a tie, then the order of [LANGUAGES].
 */
object DayNames {
    /** Words of each language, accents removed and lower case, to day index 0 = Monday. */
    private val LANGUAGES: List<Map<String, Int>> = listOf(
        // English
        days(
            listOf("mo", "mon", "monday"),
            listOf("tu", "tue", "tues", "tuesday"),
            listOf("we", "wed", "wednesday"),
            listOf("th", "thu", "thur", "thurs", "thursday"),
            listOf("fr", "fri", "friday"),
            listOf("sa", "sat", "saturday"),
            listOf("su", "sun", "sunday"),
        ),
        // French
        days(
            listOf("lu", "lun", "lundi"),
            listOf("ma", "mar", "mardi"),
            listOf("me", "mer", "mercredi"),
            listOf("je", "jeu", "jeudi"),
            listOf("ve", "ven", "vendredi"),
            listOf("sa", "sam", "samedi"),
            listOf("di", "dim", "dimanche"),
        ),
        // Italian
        days(
            listOf("lu", "lun", "lunedi"),
            listOf("ma", "mar", "martedi"),
            listOf("me", "mer", "mercoledi"),
            listOf("gi", "gio", "giovedi"),
            listOf("ve", "ven", "venerdi"),
            listOf("sa", "sab", "sabato"),
            listOf("do", "dom", "domenica"),
        ),
        // Spanish
        days(
            listOf("lu", "lun", "lunes"),
            listOf("ma", "mar", "martes"),
            listOf("mi", "mie", "miercoles"),
            listOf("ju", "jue", "jueves"),
            listOf("vi", "vie", "viernes"),
            listOf("sa", "sab", "sabado"),
            listOf("do", "dom", "domingo"),
        ),
        // German
        days(
            listOf("mo", "montag"),
            listOf("di", "dienstag"),
            listOf("mi", "mittwoch"),
            listOf("do", "donnerstag"),
            listOf("fr", "freitag"),
            listOf("sa", "samstag", "sonnabend"),
            listOf("so", "sonntag"),
        ),
        // Dutch
        days(
            listOf("ma", "maandag"),
            listOf("di", "dinsdag"),
            listOf("wo", "woensdag"),
            listOf("do", "donderdag"),
            listOf("vr", "vrijdag"),
            listOf("za", "zaterdag"),
            listOf("zo", "zondag"),
        ),
        // Portuguese
        days(
            listOf("seg", "segunda"),
            listOf("ter", "terca"),
            listOf("qua", "quarta"),
            listOf("qui", "quinta"),
            listOf("sex", "sexta"),
            listOf("sab", "sabado"),
            listOf("dom", "domingo"),
        ),
    )

    /** "Closed" in the same languages; written as `off`. */
    private val CLOSED = setOf(
        "closed", "ferme", "chiuso", "cerrado", "geschlossen", "gesloten", "fechado",
    )

    /** A word, with the dot of an abbreviation ("Lun.") if there is one. */
    private val WORD = Regex("""(\p{L}+)(\.?)""")
    private val DAY_RANGE = Regex("""\b(Mo|Tu|We|Th|Fr|Sa|Su)\s*-\s*(Mo|Tu|We|Th|Fr|Sa|Su)\b""")
    private val TIME_RANGE = Regex("""(\d)\s*-\s*(\d)""")

    /** [text] with its day names as `Mo`…`Su`; unchanged when it holds none. */
    fun toEnglish(text: String): String {
        val words = WORD.findAll(text).map { key(it.groupValues[1]) }.toList()
        val language = LANGUAGES.maxBy { lang -> words.count { it in lang } }
        if (words.none { it in language || it in CLOSED }) return text
        val translated = WORD.replace(text) { m ->
            val k = key(m.groupValues[1])
            val day = language[k]
            when {
                day != null -> OpeningHours.DAY_CODES[day]
                k in CLOSED -> "off"
                else -> m.value
            }
        }
        return translated
            .replace(DAY_RANGE, "$1-$2")
            .replace(TIME_RANGE, "$1-$2")
    }

    private fun key(word: String): String =
        Normalizer.normalize(word, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()

    private fun days(vararg names: List<String>): Map<String, Int> =
        names.withIndex().flatMap { (i, list) -> list.map { it to i } }.toMap()
}
