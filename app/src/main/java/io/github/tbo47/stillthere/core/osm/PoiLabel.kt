package io.github.tbo47.stillthere.core.osm

/** Human-readable names for a POI, derived from its tags alone (no preset database). */
object PoiLabel {

    /** Keys whose value needs the key to make sense: `office=insurance` -> "Insurance office". */
    private val KEY_AS_SUFFIX = setOf("shop", "office", "club")

    /**
     * What kind of thing this is, e.g. "Fast food", "Bakery", "Insurance office".
     * A value of `yes` falls back to the key ("Shop").
     */
    fun type(tags: Map<String, String>): String {
        val raw = PoiKind.mainKey(tags) ?: return "Object"
        val key = PoiKind.clearPrefix(raw)
        val value = tags[raw].orEmpty()
        return socialFacility(key, value, tags) ?: nailSalon(key, value, tags) ?: typeOf(key, value)
    }

    /**
     * `shop=beauty` is any beauty salon, and `beauty` lists what is done there. One where that is
     * nails and nothing else is a nail salon; null for the others.
     */
    private fun nailSalon(key: String, value: String, tags: Map<String, String>): String? {
        if (key != "shop" || value.substringBefore(';').trim() != "beauty") return null
        val services = tags["beauty"].orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }
        return if (services == listOf("nails")) "Nail salon" else null
    }

    /**
     * `amenity=social_facility` covers everything from a food bank to a nursing home. What it is
     * stands in `social_facility` and whom it serves in `social_facility:for`. The homes and
     * whatever else is for elderly people are named after those; null for the others.
     */
    private fun socialFacility(key: String, value: String, tags: Map<String, String>): String? {
        if (key != "amenity" || value.substringBefore(';').trim() != "social_facility") return null
        val forSeniors = tags["social_facility:for"].orEmpty().split(';').any { it.trim() == "senior" }
        return when (tags["social_facility"]?.substringBefore(';')?.trim()) {
            "nursing_home" -> "Nursing home"
            "assisted_living" -> "Assisted living"
            "group_home" -> if (forSeniors) "Retirement home" else null
            else -> if (forSeniors) "Senior facility" else null
        }
    }

    /**
     * The label of one main tag. Only the first of several values counts (`bakery;cafe`). A tag
     * in [LABELS] has its own wording; any other is its value made readable, followed by the key
     * where that is needed ([KEY_AS_SUFFIX]).
     */
    fun typeOf(key: String, value: String): String {
        val first = value.substringBefore(';').trim()
        if (first.isEmpty() || first == "yes") return pretty(key)
        LABELS["$key=$first"]?.let { return it }
        val words = pretty(first)
        return if (key in KEY_AS_SUFFIX) "$words $key" else words
    }

    /**
     * Tags whose mechanical label reads wrong: "Bakery shop", "Supermarket shop", "Estate agent
     * office", "Townhall", "Fuel"...
     */
    private val LABELS: Map<String, String> = mapOf(
        "amenity=biergarten" to "Beer garden",
        "amenity=doctors" to "Doctor",
        "amenity=fuel" to "Fuel station",
        "amenity=gambling" to "Gambling venue",
        "amenity=ice_cream" to "Ice cream parlour",
        "amenity=internet_cafe" to "Internet café",
        "amenity=recycling" to "Recycling centre",
        "amenity=townhall" to "Town hall",
        "amenity=training" to "Training centre",
        "amenity=veterinary" to "Vet",

        "shop=agrarian" to "Farm supplies shop",
        "shop=bakery" to "Bakery",
        "shop=beauty" to "Beauty salon",
        "shop=bookmaker" to "Bookmaker",
        "shop=books" to "Bookshop",
        "shop=boutique" to "Boutique",
        "shop=butcher" to "Butcher",
        "shop=car" to "Car dealer",
        "shop=chemist" to "Drugstore (chemist)",
        "shop=coffee" to "Coffee retailer",
        "shop=convenience" to "Convenience store",
        "shop=copyshop" to "Copy shop",
        "shop=country_store" to "Country store",
        "shop=deli" to "Delicatessen",
        "shop=department_store" to "Department store",
        "shop=doityourself" to "DIY shop",
        "shop=doors" to "Door shop",
        "shop=dry_cleaning" to "Dry cleaner",
        "shop=florist" to "Florist",
        "shop=funeral_directors" to "Funeral directors",
        "shop=garden_centre" to "Garden centre",
        "shop=gas" to "Bottled gas shop",
        "shop=general" to "General store",
        "shop=greengrocer" to "Greengrocer",
        "shop=hairdresser" to "Hairdresser",
        "shop=hearing_aids" to "Hearing aid shop",
        "shop=herbalist" to "Herbalist",
        "shop=hifi" to "Hi-fi shop",
        "shop=jewelry" to "Jewellery shop",
        "shop=kiosk" to "Kiosk",
        "shop=laundry" to "Laundry",
        "shop=locksmith" to "Locksmith",
        "shop=mall" to "Shopping centre",
        "shop=massage" to "Massage parlour",
        "shop=money_lender" to "Money lender",
        "shop=motorcycle" to "Motorcycle dealer",
        "shop=newsagent" to "Newsagent",
        "shop=optician" to "Optician",
        "shop=pawnbroker" to "Pawnbroker",
        "shop=perfumery" to "Perfumery",
        "shop=pet_grooming" to "Pet grooming",
        "shop=religion" to "Religious goods shop",
        "shop=seafood" to "Fishmonger",
        "shop=shoe_repair" to "Shoe repair",
        "shop=shoes" to "Shoe shop",
        "shop=storage_rental" to "Self storage",
        "shop=supermarket" to "Supermarket",
        "shop=tattoo" to "Tattoo parlour",
        "shop=tea" to "Tea retailer",
        "shop=tiles" to "Tile shop",
        "shop=tobacco" to "Tobacconist",
        "shop=toys" to "Toy shop",
        "shop=trade" to "Trade supplies",
        "shop=travel_agency" to "Travel agency",
        "shop=tyres" to "Tyre shop",
        "shop=variety_store" to "Variety store",
        "shop=watches" to "Watch shop",
        "shop=wholesale" to "Wholesaler",

        "office=accountant" to "Accountant",
        "office=advertising_agency" to "Advertising agency",
        "office=architect" to "Architect",
        "office=construction_company" to "Construction company",
        "office=coworking" to "Coworking space",
        "office=diplomatic" to "Embassy or consulate",
        "office=employment_agency" to "Employment agency",
        "office=engineer" to "Engineering office",
        "office=estate_agent" to "Estate agent",
        "office=financial_advisor" to "Financial advisor",
        "office=it" to "IT office",
        "office=lawyer" to "Lawyer",
        "office=moving_company" to "Moving company",
        "office=ngo" to "NGO office",
        "office=notary" to "Notary",
        "office=religion" to "Religious office",
        "office=tax_advisor" to "Tax advisor",
        "office=union" to "Trade union office",

        "healthcare=alternative" to "Alternative medicine",
        "healthcare=laboratory" to "Medical laboratory",

        "craft=cleaning" to "Cleaning service",
        "craft=glaziery" to "Glazier",
        "craft=hvac" to "Heating and air conditioning",

        "club=sport" to "Sports club",

        "tourism=apartment" to "Holiday apartment",
        "tourism=gallery" to "Art gallery",
        "tourism=information" to "Tourist information",

        "leisure=dance" to "Dance venue",
    )

    /** The name to show: `name`, or failing that the brand or operator; null if there is none. */
    fun name(tags: Map<String, String>): String? =
        sequenceOf("name", "name:en", "int_name", "brand", "operator")
            .mapNotNull { tags[it]?.trim() }
            .firstOrNull { it.isNotEmpty() }

    /** "Name" if the POI has one, otherwise its type. */
    fun title(tags: Map<String, String>): String = name(tags) ?: type(tags)

    /** The longest lettering the map writes beside a marker, in characters. */
    const val MAP_LABEL_MAX = 40

    /**
     * What the map writes beside the POI's marker: its [title], and of a longer one the first
     * [MAP_LABEL_MAX] − 1 characters and "…". Names of a hundred characters exist, and on the map
     * one would cover the street it stands in.
     */
    fun onMap(tags: Map<String, String>): String {
        val title = title(tags)
        if (title.codePointCount(0, title.length) <= MAP_LABEL_MAX) return title
        return title.substring(0, title.offsetByCodePoints(0, MAP_LABEL_MAX - 1)).trimEnd() + "…"
    }

    /** Values that are abbreviations and read wrong in sentence case. */
    private val UPPERCASE = setOf("atm")

    private fun pretty(s: String): String =
        if (s in UPPERCASE) s.uppercase()
        else s.replace('_', ' ').replace(':', ' ').trim().replaceFirstChar { it.uppercaseChar() }
}
