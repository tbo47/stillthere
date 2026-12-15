package io.github.tbo47.stillthere.core.osm

/**
 * Decides which OSM objects the app treats as points of interest.
 *
 * An object has one *main key* (the first key of
 * [MAIN_KEYS] it carries), and only that key's value decides whether it is a POI. A lifecycle
 * prefix such as `disused:` is ignored for matching, so a closed shop is still listed.
 */
object PoiKind {

    /** Keys that say what an object is, most specific first. */
    val MAIN_KEYS = listOf(
        "amenity", "shop", "craft", "tourism", "historic", "club",
        "office", "healthcare", "leisure", "emergency", "attraction",
        "xmas:feature",
        // Never POIs themselves, but they outrank the structure keys below:
        "highway", "railway", "natural",
        "waterway", "man_made", "power", "aeroway", "aerialway",
        "marker", "public_transport", "traffic_sign", "hazard", "telecom",
        "advertising", "playground", "traffic_calming", "cemetery",
        "military", "barrier",
        "building", "entrance", "building:part", "indoor", "boundary", "landuse",
    )

    /** The main keys whose objects can be POIs. These are the ones a `disused:` toggle renames. */
    val AMENITY_MAIN_KEYS = setOf(
        "amenity", "shop", "craft", "tourism", "historic", "club",
        "office", "healthcare", "leisure", "emergency", "attraction",
    )

    const val DISUSED = "disused:"

    /** Prefix for "this used to be here and is gone": such an object is no POI any more. */
    const val GONE = "was:"

    private val LIFECYCLE_PREFIXES = setOf(
        "proposed", "planned", "construction", "disused", "abandoned", "ruins", "demolished",
        "removed", "razed", "destroyed", "was", "closed", "historic",
    )

    /** With these prefixes the object is gone for good and is not listed at all. */
    private val GONE_PREFIXES = setOf("was", "demolished", "removed", "razed", "destroyed")

    private val ALWAYS_POI_KEYS = setOf("shop", "craft", "office", "healthcare", "club")

    private val AMENITY_EXCEPT = setOf(
        "parking", "bench", "parking_space", "clothes_dryer", "dressing_room", "shower",
        "waste_basket", "bicycle_parking", "shelter", "post_box", "vending_machine", "hunting_stand",
        "grave_yard", "waste_disposal", "fountain", "parking_entrance", "telephone", "taxi",
        "water_point", "bbq", "motorcycle_parking", "grit_bin", "clock", "watering_place",
        "public_bookcase", "food_sharing", "give_box", "car_sharing", "bicycle_repair_station",
        "loading_dock", "letter_box", "waste_dump_site", "compressed_air", "sanitary_dump_station",
        "lavoir", "waste_transfer_station", "boat_storage", "weightbridge", "feeding_place",
        "game_feeding", "trolley_bay", "ticket_validator", "health_post", "kneipp_water_cure",
        "vacuum_cleaner", "car_pooling", "table", "garages", "vehicle_ramp", "water", "yes", "chair",
        "nameplate", "lounger", "reception_desk",
    )

    private val TOURISM_EXCEPT = setOf(
        "attraction", "viewpoint", "artwork", "picnic_site", "camp_pitch", "wilderness_hut", "cabin",
    )

    private val LEISURE_ONLY = setOf(
        "sports_centre", "fitness_centre", "stadium", "golf_course", "marina",
        "horse_riding", "resort", "sauna", "water_park", "sports_hall", "beach_resort", "miniature_golf",
        "dance", "ice_rink", "adult_gaming_centre", "bowling_alley", "amusement_arcade", "tanning_salon",
        "escape_game", "hackerspace", "climbing", "trampoline_park", "social_club", "club", "maze",
        "shooting_ground", "spa", "trampoline", "indoor_play", "racetrack", "hot_spring", "arena",
        "turkish_bath", "water_slide", "karaoke", "bird_hide", "wildlife_hide",
    )

    private val EMERGENCY_ONLY = setOf(
        "ambulance_station", "mountain_rescue", "ses_station", "water_rescue", "air_rescue_service",
    )

    private val MILITARY_ONLY = setOf("office", "school", "academy")

    private val ATTRACTION_ONLY = setOf(
        "big_wheel", "amusement_ride", "winery", "maze", "carousel", "geosite", "train",
        "summer_toboggan", "river_rafting",
    )

    /** Large, slow-changing places: they only need re-checking once a year. */
    private val STRUCTURE_AMENITIES = setOf(
        "kindergarten", "college", "library", "research_institute", "school", "university",
        "ferry_terminal", "hospital", "cinema", "theatre", "arts_centre", "conference_centre",
        "events_venue", "courthouse", "fire_station", "police", "prison", "townhall", "crematorium",
        "funeral_hall", "grave_yard", "marketplace", "monastery", "place_of_worship",
    )
    private val STRUCTURE_LEISURE = setOf("stadium", "golf_course", "resort")

    /** `disused:shop` -> `shop`; keys without a lifecycle prefix are returned unchanged. */
    fun clearPrefix(key: String): String {
        val colon = key.indexOf(':')
        if (colon <= 0) return key
        return if (key.substring(0, colon) in LIFECYCLE_PREFIXES) key.substring(colon + 1) else key
    }

    /** The lifecycle prefix of a key without the colon (`disused`), or null. */
    fun lifecyclePrefix(key: String): String? {
        val colon = key.indexOf(':')
        if (colon <= 0) return null
        return key.substring(0, colon).takeIf { it in LIFECYCLE_PREFIXES }
    }

    /**
     * The key that says what the object is, possibly with its lifecycle prefix
     * (`shop`, `disused:amenity`), or null if it has none.
     *
     * A plain key wins over a prefixed one, except that a prefixed POI key (`disused:shop`) wins
     * over a plain non-POI key (`building`), so a closed shop in a building stays a shop.
     */
    fun mainKey(tags: Map<String, String>): String? {
        var prefixed: String? = null
        var prefixedIsAmenity = false
        for (k in MAIN_KEYS) {
            if (tags[k] == "no") continue
            if (k in tags) {
                return if (prefixedIsAmenity && k !in AMENITY_MAIN_KEYS) prefixed else k
            }
            if (prefixed == null) {
                val found = tags.keys.firstOrNull { it.endsWith(":$k") && clearPrefix(it) == k }
                if (found != null) {
                    prefixed = found
                    prefixedIsAmenity = k in AMENITY_MAIN_KEYS
                }
            }
        }
        return prefixed
    }

    /** True for objects shown in the POI list. */
    fun isPoi(tags: Map<String, String>): Boolean {
        val raw = mainKey(tags) ?: return false
        if (lifecyclePrefix(raw) in GONE_PREFIXES) return false
        val key = clearPrefix(raw)
        val value = tags[raw] ?: return false
        return when (key) {
            in ALWAYS_POI_KEYS -> true
            "amenity" ->
                if (value == "recycling") tags["recycling_type"] == "centre"
                else value !in AMENITY_EXCEPT
            "tourism" ->
                if (value == "information") tags["information"] in setOf("office", "visitor_centre")
                else value !in TOURISM_EXCEPT
            "leisure" -> value in LEISURE_ONLY
            "emergency" -> value in EMERGENCY_ONLY
            "military" -> value in MILITARY_ONLY
            "attraction" -> value in ATTRACTION_ONLY
            "xmas:feature" -> value != "tree"
            else -> false
        }
    }

    /** True for schools, hospitals, churches and the like (see [STRUCTURE_AMENITIES]). */
    fun isStructure(tags: Map<String, String>): Boolean {
        val raw = mainKey(tags) ?: return false
        val value = tags[raw] ?: return false
        return when (clearPrefix(raw)) {
            "amenity" -> value in STRUCTURE_AMENITIES
            "leisure" -> value in STRUCTURE_LEISURE
            else -> false
        }
    }

    /** True when the main key carries the `disused:` prefix (closed, but the premises exist). */
    fun isDisused(tags: Map<String, String>): Boolean =
        mainKey(tags)?.startsWith(DISUSED) == true

    /**
     * Says "this POI is gone" on an object that cannot be deleted: the main key and every other
     * POI key, open or `disused:`, move into the `was:` namespace (`shop=bakery` ->
     * `was:shop=bakery`). The object then stops being a POI ([isPoi]) while its shape, address
     * and other tags stay.
     */
    fun markGone(tags: Map<String, String>): Map<String, String> {
        val main = mainKey(tags) ?: return tags
        val keys = ArrayList<String>()
        keys.add(main)
        for (k in AMENITY_MAIN_KEYS) {
            keys.add(k)
            keys.add(DISUSED + k)
        }
        val result = LinkedHashMap(tags)
        for (key in keys) {
            val value = result.remove(key) ?: continue
            result[GONE + clearPrefix(key)] = value
        }
        result.remove("disused")
        return result
    }

    /**
     * Marks an open POI as closed, or a closed one as open again, by moving the main key (and any
     * other POI key) in or out of the `disused:` namespace. Everything else is left alone, so
     * the name and address survive for whoever maps the next tenant.
     */
    fun toggleDisused(tags: Map<String, String>): Map<String, String> {
        val main = mainKey(tags) ?: return tags
        val result = LinkedHashMap(tags)
        if (main.startsWith(DISUSED)) {
            for (k in AMENITY_MAIN_KEYS) {
                val value = result.remove(DISUSED + k) ?: continue
                result[k] = value
            }
            result.remove("disused") // disused=yes would contradict the reopened object
        } else {
            val bare = clearPrefix(main)
            val mainValue = result.remove(main)
            if (mainValue != null) result[DISUSED + bare] = mainValue
            for (k in AMENITY_MAIN_KEYS) {
                val value = result.remove(k) ?: continue
                result[DISUSED + k] = value
            }
        }
        return result
    }
}
