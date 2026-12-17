package io.github.tbo47.stillthere.core.osm

import io.github.tbo47.stillthere.core.cuisine.Cuisine
import io.github.tbo47.stillthere.core.links.Links
import io.github.tbo47.stillthere.core.nsi.NsiText

/**
 * What to suspect once a POI has got a completely different name or has become another kind of
 * place: most likely another business has moved in, and the opening hours, website or Wikidata
 * id on the object are still the old one's. Nothing is removed without the user's OK.
 */
object ObsoleteTags {

    /**
     * Keys that describe the business and not its premises, each with everything below it
     * (`brand` stands for `brand:wikidata` too). The address, the level, wheelchair access, means
     * of payment and the like are absent on purpose: the next tenant often shares them.
     */
    private val FAMILIES = listOf(
        // Who it is
        "brand", "operator", "network", "owner", "branch", "wikidata", "wikipedia",
        "not:brand", "not:operator", "not:name",
        "alt_name", "short_name", "official_name", "int_name", "loc_name",
        "ref:vatin", "ref:FR:SIRET", "ref:FR:SIREN", "ref:FR:NAF",
        // How to reach it
        "website", "url", "contact", "phone", "mobile", "fax", "email",
        "facebook", "instagram", "twitter", "tiktok", "youtube", "linkedin", "telegram", "whatsapp",
        // When it is open, and since when
        "opening_hours", "happy_hours", "service_times", "opening_date", "start_date",
        // What it is like
        "description", "cuisine", "diet", "stars",
        "image", "wikimedia_commons", "mapillary", "panoramax",
    )

    /** Only make sense for some kinds of place, whatever the business is called. */
    private val TYPE_FAMILIES = listOf(
        "healthcare:speciality", "dispensing", "ref:FR:FINESS", "religion", "denomination", "sport",
        "service", "trade", "second_hand", "self_service", "rooms", "beds",
    )

    /** The same for places that serve food or drink; of no use where nobody does. */
    private val SERVING_FAMILIES = listOf(
        "takeaway", "delivery", "drive_through", "reservation", "outdoor_seating", "indoor_seating",
        "bar", "brewery", "microbrewery", "website:menu",
    )

    /** `contact:street` and so on: some mappers write the address this way, and it stays. */
    private val ADDRESS_PARTS = setOf(
        "housenumber", "housename", "street", "place", "postcode", "city", "suburb", "district",
        "state", "country", "unit", "floor",
    )

    /**
     * The tags to suggest for removal, in the object's own order. Only those the user has left
     * as they were downloaded: a value changed since is the user's own and up to date.
     *
     * @param downloaded the tags the object has on the server
     * @param current    its tags as edited so far
     * @param vouched    tags known to be right for the new business, from the brand the user picked
     * @param withName   whether `name` is suspected too: the kind of place has changed, and
     *                   nobody has said that it is still called the same
     */
    fun find(
        downloaded: Map<String, String>,
        current: Map<String, String>,
        vouched: Map<String, String> = emptyMap(),
        withName: Boolean = false,
    ): Map<String, String> = current.filter { (key, value) ->
        (describesBusiness(key, current) || withName && key == "name") &&
            downloaded[key] == value && vouched[key] != value
    }

    /**
     * The tags to suggest for removal because the object has become another kind of place, even
     * if it is still the same business: the cuisine of what is now a supermarket, `fuel:diesel`
     * where no fuel is sold, a second kind of place beside the first.
     *
     * @param old     the tags that say what the old kind of place was
     * @param current the tags now
     * @param vouched tags that came with the new kind of place
     * @param before  the tags right before the change; only what is still the same is suspected
     */
    fun findOfType(
        old: Map<String, String>,
        current: Map<String, String>,
        vouched: Map<String, String> = emptyMap(),
        before: Map<String, String> = old,
    ): Map<String, String> {
        val main = PoiKind.mainKey(current) ?: return emptyMap()
        val oldMain = PoiKind.mainKey(old) ?: return emptyMap()
        val oldValues = old.getValue(oldMain).split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val serves = PoiKind.clearPrefix(main) == "amenity" && current[main] in Links.MENU_AMENITIES
        // `clothes=women` goes with shop=clothes, `fuel:diesel` with amenity=fuel.
        val families = TYPE_FAMILIES + oldValues +
            (if (serves) emptyList() else SERVING_FAMILIES) +
            (if (Cuisine.appliesTo(current)) emptyList() else listOf(Cuisine.KEY, "diet"))
        return current.filter { (key, value) ->
            key != main && before[key] == value && vouched[key] != value &&
                (isIn(key, families) || isSecondKind(key, value))
        }
    }

    /** `shop=books` on a cafe. What is historic stays so, whoever moves in. */
    private fun isSecondKind(key: String, value: String): Boolean =
        key in PoiKind.AMENITY_MAIN_KEYS && key != "historic" && PoiKind.isPoi(mapOf(key to value))

    private fun isIn(key: String, families: List<String>): Boolean =
        families.any { key == it || key.startsWith("$it:") }

    private fun describesBusiness(key: String, tags: Map<String, String>): Boolean = when {
        // On a building it is the year the building is from.
        key == "start_date" && "building" in tags -> false
        key.startsWith("contact:") && key.removePrefix("contact:") in ADDRESS_PARTS -> false
        // The old name in other languages; `name` itself is the new one.
        key.startsWith("name:") -> true
        else -> isIn(key, FAMILIES)
    }
}

/** Tells a completely different name from a corrected, shortened or extended one. */
object NameChange {

    /** Say nothing about which business it is, in the languages the app is most likely used in. */
    private val ARTICLES = words(
        """
        le la les un une du de des au aux et en sur chez
        the of and at in on by
        der die das den dem am im zum zur und bei beim von
        el los las del al y con il lo gli i della dello dei delle da do dos e o
        het een van op
        """
    )

    /** The kind of place: two bakeries share the word "Boulangerie" and nothing else. */
    private val KINDS = words(
        """
        restaurant restaurante ristorante brasserie bistro bistrot cafe caffe coffee kaffee bar pub
        taverne taverna tavern trattoria osteria pizzeria pizza creperie kebab sushi burger grill
        snack food traiteur salon tea
        boulangerie patisserie bakery backerei konditorei panaderia panificio boucherie charcuterie
        butcher metzgerei fleischerei carniceria fromagerie epicerie primeur alimentation cave vins
        wine wines supermarche supermarket supermercado supermarkt superette market marche markt
        mercado shop store boutique magasin laden tienda negozio maison house haus casa
        hotel hostel auberge gasthaus gasthof pension
        pharmacie pharmacy apotheke farmacia parapharmacie optique opticien opticiens optician optik
        optica cabinet clinique clinic dentaire dentiste dental medical docteur dr doctor
        librairie bookshop books buchhandlung libreria papeterie presse tabac tabacs kiosk kiosque
        fleuriste fleurs florist flowers blumen bijouterie joaillerie jewellery jewelry juwelier
        coiffure coiffeur hair hairdresser friseur barber barbier barbershop beauty beaute institut
        nails ongles spa pressing laverie laundry garage auto
        banque bank banco banca credit caisse assurance assurances insurance agence agency
        immobilier immobiliere bureau office
        centre center zentrum centro ecole school college lycee creche kindergarten
        galerie gallery theatre cinema musee museum fitness gym club studio atelier
        """
    )

    /**
     * True when [after] has no word in common with [before] that says which business it is.
     *
     * Case, accents and punctuation do not count, nor do a letter or two in a longer word ("Alain
     * Aflelou" / "Alain Afflelou"). Articles and the kind of place never count as common. A name
     * that consists of nothing else ("Boulangerie") is the same as one that contains all of it
     * ("Boulangerie Martin").
     * Getting a name for the first time, or losing it, is no change of name.
     */
    fun isAnotherName(before: String?, after: String?): Boolean {
        val old = NsiText.simplify(before.orEmpty())
        val new = NsiText.simplify(after.orEmpty())
        if (old.isEmpty() || new.isEmpty() || isClose(old, new)) return false

        val oldWords = telling(before.orEmpty())
        val newWords = telling(after.orEmpty())
        val oldDistinct = oldWords - KINDS
        val newDistinct = newWords - KINDS
        if (oldDistinct.isEmpty() || newDistinct.isEmpty()) {
            val extended = oldDistinct.isEmpty() && isWithin(oldWords, newWords)
            val shortened = newDistinct.isEmpty() && isWithin(newWords, oldWords)
            return !extended && !shortened
        }
        // "Mac Donald" / "McDonald" and the like: nearly the same letters, divided differently.
        if (isClose(oldDistinct.joinToString(""), newDistinct.joinToString(""))) return false
        return oldDistinct.none { o -> newDistinct.any { n -> isClose(o, n) } }
    }

    /** True when every one of [words] is also among [others]. */
    private fun isWithin(words: Set<String>, others: Set<String>): Boolean =
        words.all { w -> others.any { isClose(w, it) } }

    /** The words of a name without articles and single letters; the whole name if none is left. */
    private fun telling(name: String): Set<String> =
        NsiText.words(name).map(NsiText::simplify).filterTo(LinkedHashSet()) { it.length > 1 && it !in ARTICLES }
            .ifEmpty { setOf(NsiText.simplify(name)) }

    /** Equal, or so nearly that one is a misspelling of the other. Short words must be equal. */
    private fun isClose(a: String, b: String): Boolean {
        if (a == b) return true
        val shorter = minOf(a.length, b.length)
        val tolerated = if (shorter >= 9) 2 else if (shorter >= 5) 1 else return false
        return maxOf(a.length, b.length) - shorter <= tolerated && distance(a, b) <= tolerated
    }

    /** Levenshtein distance: letters to insert, delete or replace to get from [a] to [b]. */
    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val row = IntArray(b.length + 1)
            row[0] = i
            for (j in 1..b.length) {
                val replaced = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                row[j] = minOf(replaced, previous[j] + 1, row[j - 1] + 1)
            }
            previous = row
        }
        return previous[b.length]
    }

    private fun words(text: String): Set<String> = text.split(Regex("\\s+")).filterTo(HashSet()) { it.isNotEmpty() }
}
