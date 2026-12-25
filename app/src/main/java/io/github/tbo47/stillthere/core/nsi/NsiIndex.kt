package io.github.tbo47.stillthere.core.nsi

import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.PoiKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.Normalizer

/** One name-suggestion-index entry: a brand or operator and the tags that identify it. */
class NsiItem(
    /** What to show in the list. Usually the name, sometimes with a hint: "INPS (Italy)". */
    val displayName: String,
    /** The category the entry is filed under, e.g. `amenity` / `fast_food`. */
    val key: String,
    val value: String,
    val tags: Map<String, String>,
    /** Keys matching one of these keep the value the object already has. */
    val preserveTags: List<Regex>,
    /** From NSI's "operators" tree (post offices, schools...) rather than "brands". */
    val isOperator: Boolean,
    internal val fullKeys: List<String>,
    internal val wordKeys: List<String>,
) {
    val category: String get() = "$key/$value"

    /**
     * The tag that says which brand or operator this is, for people and programs alike:
     * `brand:wikidata`, or `operator:wikidata` for an entry without one. Null when the entry has
     * neither (about one in ten).
     */
    val idKey: String? get() = ID_KEYS.firstOrNull { !tags[it].isNullOrBlank() }

    /** The value of [idKey], e.g. `Q3382454`. */
    val id: String? get() = idKey?.let { tags[it] }

    private companion object {
        val ID_KEYS = listOf("brand:wikidata", "operator:wikidata")
    }
}

/** @param sameType the entry is the same kind of thing the edited object already is. */
data class NsiSuggestion(val item: NsiItem, val sameType: Boolean)

/**
 * One tag a [BrandMatch] would change. [before] is the value the object has, null when the tag
 * is new; [after] the value it gets, null when the tag is removed.
 */
data class TagChange(val key: String, val before: String?, val after: String?)

/**
 * An object that goes by the name of a brand while its tags do not say so – they name no brand,
 * or another one; see [NsiIndex.match]. Nothing is changed until the user says so:
 * [NsiApply.complete] gives the tags after "yes", [NsiApply.rejected] after "it is another
 * business".
 */
class BrandMatch(
    val item: NsiItem,
    /** What accepting changes; see [NsiApply.changes]. Never empty: the id is always among them. */
    val changes: List<TagChange>,
    /**
     * How the index writes the name, when the object writes its name differently ("APC" for
     * "A.P.C."). Taking it over is a separate choice: the sign on the shop decides.
     */
    val spelling: String?,
    /**
     * The id the object carries now, when it names another brand than [item]. Accepting then
     * replaces somebody's deliberate tagging, so the user is asked a second time.
     */
    val replacedId: String? = null,
    /** What the index calls [replacedId], if it knows that brand here: "Carrefour City". */
    val replacedName: String? = null,
)

/**
 * The name-suggestion-index entries that are valid at one place, searchable by what the user
 * types into a name field.
 *
 * It is built for a position (see [load]) and has to be rebuilt when the user travels far enough
 * for the set of valid entries to change; [isValidAt] tells.
 */
class NsiIndex private constructor(
    val items: List<NsiItem>,
    /** `amenity/bar` -> every category NSI considers interchangeable with it, itself included. */
    private val related: Map<String, Set<String>>,
    private val codes: Set<String>,
    private val lat: Double,
    private val lon: Double,
) {
    val size: Int get() = items.size

    /** False once the position has left the area this index was filtered for. */
    fun isValidAt(codesHere: Set<String>, lat: Double, lon: Double): Boolean =
        codesHere == codes && Geo.distanceMeters(this.lat, this.lon, lat, lon) < REBUILD_DISTANCE_M

    /**
     * Entries whose name starts with [query], or contains a word sequence that does.
     *
     * Ranking: entries of the object's own type first; then exact name, name prefix, prefix of a
     * later word; brands before operators; shorter names first.
     *
     * @param tags the current tags of the object being edited, used for the type ranking only
     */
    fun suggest(query: String, tags: Map<String, String>, limit: Int = DEFAULT_LIMIT): List<NsiSuggestion> {
        val q = NsiText.simplify(query)
        if (q.length < MIN_QUERY_LENGTH) return emptyList()

        val objectCategories = categoriesOf(tags)

        class Hit(val item: NsiItem, val sameType: Boolean, val rank: Int, val length: Int)

        val hits = ArrayList<Hit>()
        for (item in items) {
            var rank = Int.MAX_VALUE
            var length = Int.MAX_VALUE
            for (k in item.fullKeys) {
                if (!k.startsWith(q)) continue
                val r = if (k.length == q.length) 0 else 1
                if (r < rank || (r == rank && k.length < length)) { rank = r; length = k.length }
            }
            if (rank == Int.MAX_VALUE) {
                for (k in item.wordKeys) {
                    if (k.startsWith(q) && k.length < length) { rank = 2; length = k.length }
                }
            }
            if (rank == Int.MAX_VALUE) continue
            val sameType = related[item.category].orEmpty().ifEmpty { setOf(item.category) }
                .any { it in objectCategories }
            hits.add(Hit(item, sameType, rank, length))
        }
        return hits
            .sortedWith(
                compareByDescending<Hit> { it.sameType }
                    .thenBy { it.rank }
                    .thenBy { it.item.isOperator }
                    .thenBy { it.length }
                    .thenBy { it.item.displayName.lowercase() }
            )
            .take(limit)
            .map { NsiSuggestion(it.item, it.sameType) }
    }

    /**
     * The brand or operator an object with these [tags] goes by, when its tags do not identify
     * it yet. A cautious guess, to be put to the user:
     *
     * - the object is open, and the entry is filed under the same kind of place or one NSI
     *   treats as interchangeable (bar / pub / restaurant). An object with the deprecated
     *   `shop=organic` fits any `shop` entry with `organic=only|yes`, and accepting also
     *   replaces `shop=organic` with the entry's store type;
     * - the object's `name` – failing that its `brand`, then its `operator` – equals one of the
     *   entry's names once both are reduced by [NsiText.simplify]. No prefixes, no "nearly";
     * - the entry has an id ([NsiItem.idKey]) and the object does not carry it. An object
     *   that names one of the brands its name fits is settled. One that names another brand
     *   altogether is still matched, with [BrandMatch.replacedId] set: the name and the id
     *   contradict each other, and the user decides which is wrong;
     * - no `not:` tag on the object rules the entry out;
     * - where several entries fit they must mean the same brand (the same id).
     */
    fun match(tags: Map<String, String>): BrandMatch? {
        val mainKey = PoiKind.mainKey(tags) ?: return null
        if (PoiKind.clearPrefix(mainKey) != mainKey) return null // closed: the brand has left
        val category = "$mainKey/${tags[mainKey]}"
        val kinds = related[category] ?: setOf(category)
        val organicShop = category == DEPRECATED_ORGANIC
        fun fitsKind(item: NsiItem) =
            if (organicShop) item.key == mainKey && item.tags["organic"] in ORGANIC_VALUES else item.category in kinds

        for (nameKey in MATCHED_KEYS) {
            val wanted = NsiText.simplify(tags[nameKey].orEmpty())
            if (wanted.isEmpty()) continue
            val fitting = items.filter { it.idKey != null && fitsKind(it) && wanted in it.fullKeys }
            if (fitting.isEmpty()) continue
            // It names one of the brands this name stands for: nothing to ask.
            if (fitting.any { it.id in idsIn(tags[it.idKey]) }) return null
            val candidates = fitting.filter { it.category == category }.ifEmpty { fitting }
            if (candidates.distinctBy { it.id }.size != 1) continue
            val item = candidates.minWith(compareBy<NsiItem> { it.isOperator }.thenBy { it.displayName })

            val idKey = item.idKey ?: continue
            if (item.id in idsIn(tags["not:$idKey"])) return null

            var changes = NsiApply.changes(tags, item)
            if (changes.none { it.key == idKey }) return null // the entry itself asks to keep the id
            if (organicShop) changes = listOf(TagChange(mainKey, tags[mainKey], item.value)) + changes
            val official = item.tags["name"]?.takeIf { nameKey == "name" && !NsiApply.isNameless(item) }
            val current = tags[idKey]?.trim()?.takeIf { it.isNotEmpty() }
            return BrandMatch(
                item = item,
                changes = changes,
                spelling = official?.takeIf { it != tags["name"]?.trim() },
                replacedId = current,
                replacedName = current?.let { id -> items.firstOrNull { it.tags[idKey] == id }?.displayName },
            )
        }
        return null
    }

    /**
     * True when [newName] is only another name of the brand an object was already: a name the
     * index lists for an entry ("McDonald's") whose id the object carries, or of which its old
     * name ("McDo") is another one. [before] are the object's tags before it was renamed.
     */
    fun isSameBrand(before: Map<String, String>, newName: String): Boolean {
        val old = NsiText.simplify(before["name"].orEmpty())
        val new = NsiText.simplify(newName)
        if (new.isEmpty()) return false
        return items.any { item ->
            new in item.fullKeys &&
                (old in item.fullKeys || item.idKey?.let { item.id in idsIn(before[it]) } == true)
        }
    }

    /**
     * How the index writes a [name] that was read in capitals off a sign, or null when it cannot
     * tell:
     *
     * - its own spelling when only the capitals differ, and the accents and the form of the
     *   apostrophe that go with them: "LIDL" is "Lidl", "CREDIT AGRICOLE" is "Crédit Agricole",
     *   "IKEA" stays "IKEA";
     * - [name] as it was read when the index writes it in capitals too, but not letter for letter
     *   ("APC" for "A.P.C."), or has two spellings of which one is in capitals: an acronym is not
     *   to be made a word, and the rest is for the box about the brand to settle;
     * - null otherwise: a name the index does not know, knows only as another name of a brand, or
     *   writes with other spaces and punctuation ("GRAND OPTICAL" for "GrandOptical").
     *
     * As in [match] it must be the whole name, but the kind of place does not matter: a brand is
     * written the same on whatever carries its name.
     */
    fun spelling(name: String): String? {
        val wanted = NsiText.simplify(name)
        if (wanted.isEmpty()) return null
        val written = items
            .filter { wanted in it.fullKeys }
            .flatMap { item -> item.tags.filterKeys { isSearched(it) }.values }
            .filter { NsiText.simplify(it) == wanted }
            .distinct()
        val read = NsiText.unaccented(name)
        written.singleOrNull { NsiText.unaccented(it) == read }?.let { return it }
        return name.takeIf { written.any { w -> w.any(Char::isUpperCase) && w.none(Char::isLowerCase) } }
    }

    /** `Q1; Q2` -> [Q1, Q2]: a few objects list more than one id in a tag. */
    private fun idsIn(value: String?): List<String> =
        value.orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }

    /** `amenity/fast_food` etc. for every tag of the object, with lifecycle prefixes removed. */
    private fun categoriesOf(tags: Map<String, String>): Set<String> =
        tags.entries.mapTo(HashSet()) { (k, v) -> "${PoiKind.clearPrefix(k)}/$v" }

    companion object {
        const val MIN_QUERY_LENGTH = 2
        const val DEFAULT_LIMIT = 8

        /** NSI's default radius around a `[lon, lat]` location is 25 km. */
        private const val DEFAULT_RADIUS_KM = 25.0

        /** Far below the smallest radius used in practice, so point locations stay accurate. */
        private const val REBUILD_DISTANCE_M = 5_000.0

        /**
         * @param lines  the lines of `nsi.jsonl`; the first one is a header
         * @param codes  the location codes valid at the position, from [RegionIndex.codesAt]
         * @param accept decides from an entry's tags whether the app deals with such objects
         */
        fun load(
            lines: Sequence<String>,
            codes: Set<String>,
            lat: Double,
            lon: Double,
            accept: (Map<String, String>) -> Boolean = PoiKind::isPoi,
        ): NsiIndex {
            val iterator = lines.iterator()
            val related = HashMap<String, MutableSet<String>>()
            if (iterator.hasNext()) {
                val header = Json.parseToJsonElement(iterator.next()).jsonObject
                header["matchGroups"]?.jsonObject?.values?.forEach { group ->
                    val members = group.jsonArray.map { it.jsonPrimitive.content }
                    for (m in members) related.getOrPut(m) { HashSet() }.addAll(members)
                }
            }

            fun here(location: JsonElement): Boolean = when (location) {
                is JsonPrimitive -> location.content.lowercase() in codes
                is JsonArray -> {
                    val centreLon = location[0].jsonPrimitive.double
                    val centreLat = location[1].jsonPrimitive.double
                    val radiusKm = location.getOrNull(2)?.jsonPrimitive?.double ?: DEFAULT_RADIUS_KM
                    Geo.distanceMeters(lat, lon, centreLat, centreLon) <= radiusKm * 1000
                }
                else -> false
            }

            val items = ArrayList<NsiItem>()
            while (iterator.hasNext()) {
                val line = iterator.next()
                if (line.isBlank()) continue
                val o = Json.parseToJsonElement(line).jsonObject
                if (o["i"]?.jsonArray?.any { here(it) } != true) continue
                if (o["x"]?.jsonArray?.any { here(it) } == true) continue
                val tags = LinkedHashMap<String, String>()
                for ((k, v) in o["t"]!!.jsonObject) tags[k] = v.jsonPrimitive.content
                if (!accept(tags)) continue

                val displayName = o["n"]!!.jsonPrimitive.content
                val names = LinkedHashSet<String>()
                names.add(displayName)
                for ((k, v) in tags) {
                    if (isSearched(k)) names.add(v)
                }
                o["m"]?.jsonArray?.forEach { names.add(it.jsonPrimitive.content) }

                val fullKeys = LinkedHashSet<String>()
                val wordKeys = LinkedHashSet<String>()
                for (name in names) {
                    NsiText.simplify(name).takeIf { it.isNotEmpty() }?.let { fullKeys.add(it) }
                    wordKeys.addAll(NsiText.wordTails(name))
                }
                wordKeys.removeAll(fullKeys)

                items.add(
                    NsiItem(
                        displayName = displayName,
                        key = o["k"]!!.jsonPrimitive.content,
                        value = o["v"]!!.jsonPrimitive.content,
                        tags = tags,
                        preserveTags = o["p"]?.jsonArray.orEmpty().mapNotNull {
                            runCatching { Regex(it.jsonPrimitive.content, RegexOption.IGNORE_CASE) }.getOrNull()
                        },
                        isOperator = o["o"] != null,
                        fullKeys = fullKeys.toList(),
                        wordKeys = wordKeys.toList(),
                    )
                )
            }
            return NsiIndex(items, related, codes, lat, lon)
        }

        /**
         * `shop=organic` is deprecated in OpenStreetMap: the store type plus `organic=only`.
         * NSI files organic chains (Bio C' Bon, Biocoop) under that store type, so an object
         * still tagged this way is matched against every organic `shop` entry instead.
         */
        private const val DEPRECATED_ORGANIC = "shop/organic"
        private val ORGANIC_VALUES = setOf("only", "yes")

        private val SEARCHED_KEYS = setOf("name", "brand", "operator", "short_name", "alt_name", "official_name")

        /** A tag that holds a name of the entry, in any language: `name`, `brand:en`, not `brand:wikidata`. */
        private fun isSearched(key: String): Boolean = key.substringBefore(':') in SEARCHED_KEYS && "wiki" !in key

        /** The tags of an object that can give its brand away, in the order they are tried. */
        private val MATCHED_KEYS = listOf("name", "brand", "operator")
    }
}

/** Text normalisation shared by the index and the queries against it. */
object NsiText {
    private val WORD_SEPARATORS = Regex("[\\s\\-_/.,:;'’()&+]+")
    private val MARKS = Regex("\\p{M}+")
    private const val MAX_WORDS = 8

    /**
     * Reduces a name to its letters and digits, lower-cased and without accents, so that
     * "Crédit Agricole", "credit-agricole" and "CREDIT AGRICOLE" all become `creditagricole`.
     * `&` counts as "and", as in name-suggestion-index's own matcher.
     */
    fun simplify(text: String): String {
        val decomposed = Normalizer.normalize(text.replace("&", "and"), Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (!ch.isLetterOrDigit()) continue // also drops the combining accents NFD split off
            when (val c = ch.lowercaseChar()) {
                'ß' -> sb.append("ss")
                'æ' -> sb.append("ae")
                'œ' -> sb.append("oe")
                'ø' -> sb.append('o')
                'đ' -> sb.append('d')
                'ł' -> sb.append('l')
                'ı' -> sb.append('i')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /**
     * A name without what capitals change on a sign: the case, the accents, and the form of the
     * apostrophe. Unlike [simplify] it keeps spaces and punctuation, so "CREDIT AGRICOLE" equals
     * "Crédit Agricole" but "APC" does not equal "A.P.C.".
     */
    fun unaccented(text: String): String =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFD).replace(MARKS, "").replace('’', '\'').lowercase()

    /** The words of a name as they are written, split at spaces and punctuation. */
    fun words(name: String): List<String> = name.split(WORD_SEPARATORS).filter { it.isNotEmpty() }

    /**
     * The simplified name starting at its second word, third word, and so on, so that typing
     * "agricole" finds "Crédit Agricole".
     */
    fun wordTails(name: String): List<String> {
        val words = words(name).take(MAX_WORDS)
        return (1 until words.size)
            .map { simplify(words.subList(it, words.size).joinToString("")) }
            .filter { it.isNotEmpty() }
    }
}
