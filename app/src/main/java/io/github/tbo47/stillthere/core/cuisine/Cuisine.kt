package io.github.tbo47.stillthere.core.cuisine

import io.github.tbo47.stillthere.core.nsi.NsiText
import io.github.tbo47.stillthere.core.osm.PoiKind
import java.util.Locale

/** The two families of `cuisine` values the OSM wiki distinguishes. */
enum class CuisineGroup(val title: String) {
    /** What is on the plate: pizza, burger, sushi... */
    FOOD("Food"),

    /** Where the cooking comes from: french, thai, regional... */
    REGION("Country or region"),
}

class CuisineOption(
    /** The tag value, e.g. `fish_and_chips`. */
    val value: String,
    /** How it is shown, e.g. "Fish and chips". */
    val label: String,
    val group: CuisineGroup,
    /** Simplified texts a search may start with: the label, its later words, the value, synonyms. */
    internal val searchKeys: List<String>,
)

/**
 * The `cuisine` tag of a place that serves food: `cuisine=burger`, `cuisine=italian;pizza`.
 *
 * Several values are joined with `;`. The choices offered are the documented values that are
 * most used in OpenStreetMap, in the order of their use counts (taginfo, December 2026); any
 * other value can still be typed. A value that is already on the object is kept and shown
 * whether it is in the list or not.
 */
object Cuisine {
    const val KEY = "cuisine"

    /** The `amenity` values whose editor offers the cuisine chooser. */
    val AMENITIES = setOf("restaurant", "fast_food", "cafe", "food_court")

    /** How many suggestions are shown without opening the full list. */
    const val QUICK_PICK_COUNT = 12

    /** The same for a restaurant, where more cuisines are common. */
    const val RESTAURANT_QUICK_PICK_COUNT = 14

    // Both lists are ordered by number of uses, most used first; the values after the blank
    // line had no count among the 230 most used values and follow in no particular order.
    private val FOOD_VALUES = listOf(
        "pizza", "burger", "coffee_shop", "sandwich", "chicken", "kebab", "sushi", "seafood",
        "ice_cream", "barbecue", "bubble_tea", "steak_house", "noodle", "fish_and_chips", "ramen",
        "juice", "donut", "fish", "breakfast", "friture", "wings", "beef_bowl", "crepe", "hot_dog",
        "bagel", "tapas", "tea", "dessert", "frozen_yogurt", "cake", "pasta", "grill", "salad",
        "tacos", "soba", "dumplings", "shawarma", "curry", "hotpot", "pretzel", "poke", "pancake",
        "heuriger", "buschenschank", "udon", "sausage", "churro", "brunch", "fried_food",
        "empanada", "piadina", "fried_chicken", "pita", "french_tacos", "waffle", "soup",
        "savory_pancakes", "yakiniku", "pie",

        "falafel", "smoothie", "fondue",
    )

    private val REGION_VALUES = listOf(
        "regional", "chinese", "italian", "mexican", "japanese", "indian", "american", "asian",
        "thai", "korean", "french", "greek", "vietnamese", "german", "tex-mex", "turkish",
        "international", "spanish", "mediterranean", "filipino", "indonesian", "lebanese",
        "georgian", "portuguese", "african", "arab", "polish", "malaysian", "peruvian",
        "caribbean", "brazilian", "russian", "taiwanese", "middle_eastern", "british", "persian",
        "argentinian", "bavarian", "moroccan", "balkan", "hawaiian", "latin_american",
        "ethiopian", "austrian", "irish", "jamaican", "nepalese", "ukrainian", "cuban", "uzbek",
        "syrian", "cantonese", "croatian", "afghan", "lao", "bolivian", "swedish", "malagasy",
        "hungarian", "colombian",

        "danish", "swiss", "belgian", "dutch", "czech", "pakistani", "egyptian", "bulgarian",
        "armenian", "australian", "mongolian", "tibetan", "basque", "cajun", "jewish",
    )

    /** Labels that are more than the value with spaces and a capital letter. */
    private val LABELS = mapOf(
        "crepe" to "Crêpe",
        "friture" to "Fries (friture)",
        "heuriger" to "Heuriger (wine tavern)",
        "buschenschank" to "Buschenschank (wine tavern)",
        "hotpot" to "Hot pot",
        "tex-mex" to "Tex-Mex",
        "middle_eastern" to "Middle Eastern",
        "latin_american" to "Latin American",
    )

    /** Other words people type when they mean the value. */
    private val SYNONYMS = mapOf(
        "pizza" to listOf("pizzeria"),
        "burger" to listOf("hamburger", "cheeseburger"),
        "coffee_shop" to listOf("cafe", "espresso"),
        "sandwich" to listOf("sub", "baguette", "panini"),
        "kebab" to listOf("doner"),
        "sushi" to listOf("maki"),
        "seafood" to listOf("shellfish"),
        "ice_cream" to listOf("gelato", "glace"),
        "barbecue" to listOf("bbq"),
        "bubble_tea" to listOf("boba"),
        "steak_house" to listOf("steakhouse"),
        "noodle" to listOf("noodles"),
        "fish_and_chips" to listOf("chippy"),
        "donut" to listOf("doughnut"),
        "friture" to listOf("chips", "frites", "fries"),
        "crepe" to listOf("creperie", "galette"),
        "hot_dog" to listOf("hotdog"),
        "tacos" to listOf("taco"),
        "dumplings" to listOf("dumpling", "gyoza", "momo"),
        "pancake" to listOf("pancakes"),
        "regional" to listOf("local", "traditional"),
        "tex-mex" to listOf("texmex"),
        "british" to listOf("english"),
        "persian" to listOf("iranian"),
        "arab" to listOf("arabic"),
    )

    /** The cuisine a restaurant most often has in a country: ISO 3166-1 alpha-2 -> value. */
    internal val LOCAL = mapOf(
        "fr" to "french", "it" to "italian", "de" to "german", "es" to "spanish",
        "pt" to "portuguese", "gr" to "greek", "tr" to "turkish", "gb" to "british",
        "ie" to "irish", "at" to "austrian", "ch" to "swiss", "be" to "belgian", "nl" to "dutch",
        "dk" to "danish", "se" to "swedish", "pl" to "polish", "cz" to "czech",
        "hu" to "hungarian", "hr" to "croatian", "bg" to "bulgarian", "ru" to "russian",
        "ua" to "ukrainian", "ge" to "georgian", "am" to "armenian", "us" to "american",
        "mx" to "mexican", "cu" to "cuban", "jm" to "jamaican", "co" to "colombian",
        "pe" to "peruvian", "bo" to "bolivian", "br" to "brazilian", "ar" to "argentinian",
        "cn" to "chinese", "tw" to "taiwanese", "jp" to "japanese", "kr" to "korean",
        "th" to "thai", "vn" to "vietnamese", "la" to "lao", "my" to "malaysian",
        "id" to "indonesian", "ph" to "filipino", "in" to "indian", "np" to "nepalese",
        "pk" to "pakistani", "af" to "afghan", "ir" to "persian", "uz" to "uzbek",
        "mn" to "mongolian", "lb" to "lebanese", "sy" to "syrian", "eg" to "egyptian",
        "ma" to "moroccan", "et" to "ethiopian", "mg" to "malagasy", "au" to "australian",
    )

    /** What to suggest first, by type of place. Hand-picked from the most used values. */
    private val QUICK_PICKS = mapOf(
        "restaurant" to listOf(
            "regional", "pizza", "italian", "chinese", "japanese", "sushi", "burger", "indian",
            "mexican", "thai", "asian", "lebanese", "moroccan", "seafood", "steak_house", "french",
            "kebab", "vietnamese", "korean", "greek", "american", "noodle", "barbecue",
        ),
        "fast_food" to listOf(
            "burger", "pizza", "kebab", "sandwich", "chicken", "sushi", "fish_and_chips", "tacos",
            "noodle", "hot_dog", "friture", "crepe", "mexican", "asian", "chinese", "indian",
            "bagel", "donut", "salad", "wings",
        ),
        "cafe" to listOf(
            "coffee_shop", "ice_cream", "bubble_tea", "cake", "tea", "dessert", "crepe",
            "breakfast", "sandwich", "donut", "juice", "bagel", "pancake", "waffle",
            "frozen_yogurt", "brunch",
        ),
        "food_court" to listOf(
            "pizza", "burger", "chinese", "sandwich", "chicken", "japanese", "mexican", "indian",
            "asian", "sushi", "kebab", "noodle", "thai", "korean", "italian", "ice_cream",
        ),
    )

    /** Every offered value, food first, each group most used first. */
    val OPTIONS: List<CuisineOption> =
        FOOD_VALUES.map { option(it, CuisineGroup.FOOD) } + REGION_VALUES.map { option(it, CuisineGroup.REGION) }

    private val BY_VALUE: Map<String, CuisineOption> = OPTIONS.associateBy { it.value }

    private fun option(value: String, group: CuisineGroup): CuisineOption {
        val label = LABELS[value] ?: prettify(value)
        val keys = LinkedHashSet<String>()
        keys.add(NsiText.simplify(label))
        keys.addAll(NsiText.wordTails(label))
        keys.add(NsiText.simplify(value))
        SYNONYMS[value]?.forEach { keys.add(NsiText.simplify(it)) }
        keys.remove("")
        return CuisineOption(value, label, group, keys.toList())
    }

    private fun prettify(value: String): String =
        value.replace('_', ' ').trim().replaceFirstChar { it.uppercaseChar() }

    /** True for the places whose editor shows the cuisine chooser, open or closed. */
    fun appliesTo(tags: Map<String, String>): Boolean {
        val main = PoiKind.mainKey(tags) ?: return false
        return PoiKind.clearPrefix(main) == "amenity" && tags[main] in AMENITIES
    }

    /** `italian; pizza` -> `[italian, pizza]`. Empty parts and repeats are dropped. */
    fun parse(value: String?): List<String> =
        value.orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun format(values: List<String>): String = values.joinToString(";")

    fun selected(tags: Map<String, String>): List<String> = parse(tags[KEY])

    /**
     * Adds [value] to the object's cuisines, after the ones it has, or removes it if it is there.
     * With none left the tag is removed.
     */
    fun toggle(tags: Map<String, String>, value: String): Map<String, String> {
        val current = selected(tags)
        val next = if (value in current) current - value else current + value
        return if (next.isEmpty()) tags - KEY else tags + (KEY to format(next))
    }

    /**
     * Words of a name that say what a place serves, compared after [NsiText.simplify] (no
     * accents, lower case): "Crêperie du Port" serves crêpes, "Le Bistrot" French food.
     */
    private val NAME_WORDS = linkedMapOf(
        "creperie" to "crepe", "creperies" to "crepe",
        "bistro" to "french", "bistros" to "french", "bistrot" to "french", "bistrots" to "french",
    )

    private val NAME_WORD_SEPARATORS = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    /**
     * The cuisines a name gives away, in the order their words come in the name; empty for
     * most names. Only whole words count: "Bistronomie" says nothing.
     */
    fun fromName(name: String?): List<String> =
        name.orEmpty().split(NAME_WORD_SEPARATORS)
            .mapNotNull { NAME_WORDS[NsiText.simplify(it)] }
            .distinct()

    /** "Fish and chips" for `fish_and_chips`; unknown values are made readable the same way. */
    fun label(value: String): String = BY_VALUE[value]?.label ?: prettify(value)

    /**
     * The tag value for something typed by hand: lower case, words joined by `_`, no `;`.
     * Null when nothing usable is left.
     */
    fun normalize(typed: String): String? =
        typed.replace(';', ' ').trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "_").takeIf { it.isNotEmpty() }

    /** The cuisine most restaurants of a country have, or null when the app knows none. */
    fun localCuisine(countryCode: String?): String? = LOCAL[countryCode?.lowercase(Locale.ROOT)]

    /**
     * The values to offer at a glance for this kind of place, leaving out the ones the object
     * already has. A restaurant gets its country's own cuisine first.
     *
     * @param countryCode ISO 3166-1 alpha-2 code of where the object is, if known
     * @param limit how many at most; null for the usual number for this kind of place
     */
    fun quickPicks(tags: Map<String, String>, countryCode: String?, limit: Int? = null): List<String> {
        val main = PoiKind.mainKey(tags)
        val amenity = main?.let { tags[it] }
        val picks = LinkedHashSet<String>()
        if (amenity == "restaurant") localCuisine(countryCode)?.let { picks.add(it) }
        picks.addAll(QUICK_PICKS[amenity] ?: QUICK_PICKS.getValue("restaurant"))
        picks.removeAll(selected(tags).toSet())
        return picks.take(limit ?: if (amenity == "restaurant") RESTAURANT_QUICK_PICK_COUNT else QUICK_PICK_COUNT)
    }

    /**
     * The options matching what was typed: first the one whose label is exactly that, then those
     * whose label starts with it, then those where a later word of the label, the value or a
     * synonym does. Within each, the usual order. Accents, case and punctuation are ignored. An
     * empty query gives every option.
     */
    fun search(query: String): List<CuisineOption> {
        val q = NsiText.simplify(query)
        if (q.isEmpty()) return OPTIONS
        val exact = ArrayList<CuisineOption>()
        val byLabel = ArrayList<CuisineOption>()
        val otherwise = ArrayList<CuisineOption>()
        for (option in OPTIONS) {
            when (option.searchKeys.indexOfFirst { it.startsWith(q) }) {
                -1 -> Unit
                0 -> if (option.searchKeys[0] == q) exact.add(option) else byLabel.add(option)
                else -> otherwise.add(option)
            }
        }
        return exact + byLabel + otherwise
    }
}
