package io.github.tbo47.stillthere.core.types

import io.github.tbo47.stillthere.core.nsi.NsiText
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import java.util.Locale

/** One kind of place a new POI can be: its main tag and how it is called. */
class PoiType(
    /** `amenity`, `shop`... */
    val key: String,
    /** `restaurant`, `bakery`... */
    val value: String,
    /** How it is shown, e.g. "Bakery"; the same text [PoiLabel] gives an object with this tag. */
    val label: String,
    /** Tags that go with the main tag by convention, e.g. `healthcare=pharmacy` with a pharmacy. */
    val extraTags: Map<String, String>,
    /** Simplified texts a search may start with: the label, its later words, the value, synonyms. */
    internal val searchKeys: List<String>,
) {
    /** `amenity=restaurant`; several types can share it, see [id]. */
    val tag: String get() = "$key=$value"

    /** All tags in one text, `amenity=pharmacy + healthcare=pharmacy`: no two types have the same. */
    val id: String get() = tags.entries.joinToString(" + ") { (k, v) -> "$k=$v" }

    /** The tags a new object of this type starts with, main tag first. */
    val tags: Map<String, String> get() = LinkedHashMap<String, String>().apply {
        put(key, value)
        putAll(extraTags)
    }
}

/**
 * The kinds of place offered when the user adds a POI.
 *
 * The list holds every value of the POI keys (`amenity`, `shop`, `craft`, `office`, `tourism`,
 * `leisure`, `healthcare`, `club`, `emergency`) that [PoiKind.isPoi] accepts and that is used at
 * least 3 000 times in OpenStreetMap, most used first (taginfo, 15 December 2026). Left out are
 * values that duplicate another one (`healthcare=pharmacy` beside `amenity=pharmacy`,
 * `shop=estate_agent` beside `office=estate_agent`...), deprecated ones and ones that are no
 * place to visit. `amenity=auction_house` is listed although it is rare: it is the documented
 * tag for auctions. Anything else can still be typed as `key=value` ([custom]).
 *
 * Places for elderly people are social facilities in OpenStreetMap; only further tags say which
 * kind. They are types of their own that share the main tag `amenity=social_facility`. The nail
 * salon is one more of that sort: a beauty salon (`shop=beauty`) with `beauty=nails`.
 */
object PoiTypes {

    /** How many search results are shown. */
    const val SEARCH_LIMIT = 30

    /**
     * What is offered before anything is typed: the places a surveyor on a shopping street adds
     * most often. Hand-picked, in this order.
     */
    private val COMMON_TAGS = listOf(
        "amenity=restaurant", "amenity=cafe", "amenity=fast_food", "amenity=bar", "amenity=pub",
        "amenity=ice_cream", "shop=bakery", "shop=convenience", "shop=supermarket", "shop=clothes",
        "shop=shoes", "shop=hairdresser", "shop=beauty", "amenity=pharmacy", "shop=optician",
        "amenity=bank", "amenity=atm", "office=estate_agent", "shop=mobile_phone", "shop=florist",
        "shop=gift", "shop=jewelry", "shop=books", "tourism=hotel",
    )

    // One type per line, most used first: `key=value`, then ` + key=value` for each tag that
    // goes with it, then ` | ` and synonyms separated by commas.
    private const val LIST = """
        amenity=restaurant | diner, bistro, eatery, brasserie
        amenity=place_of_worship | church, mosque, temple, synagogue, chapel
        amenity=school
        shop=convenience | corner shop, mini market, minimarket, grocery, bodega, epicerie
        amenity=fast_food | takeaway, take away, burger, kebab, snack bar, chippy, fried chicken, sandwich
        amenity=cafe | coffee, coffee shop, tea room, tearoom
        amenity=fuel | petrol station, gas station, filling station, service station
        amenity=toilets | wc, restroom, lavatory, public toilet, loo
        shop=supermarket | grocery, groceries, hypermarket
        shop=clothes | clothing, fashion, apparel
        tourism=hotel
        amenity=pharmacy + healthcare=pharmacy | chemist, drugstore, apothecary
        shop=hairdresser | barber, hair salon, hairstylist, coiffeur
        amenity=bank
        amenity=drinking_water | water fountain, drinking fountain, water tap, potable water, bubbler
        amenity=kindergarten | nursery, preschool, daycare
        office=government | council
        office=company
        shop=car_repair | garage, mechanic, auto repair
        leisure=sports_centre | leisure centre, swimming pool
        shop=bakery | bread, baker, boulangerie
        amenity=bar | cocktail, wine bar
        amenity=atm | cash machine, cashpoint, cash dispenser
        amenity=community_centre | community hall, village hall
        amenity=clinic + healthcare=clinic | medical centre, health centre
        amenity=post_office | mail
        amenity=hospital + healthcare=hospital
        amenity=charging_station | ev charger, electric car
        amenity=doctors + healthcare=doctor | gp, general practitioner, physician, surgery, medical practice
        tourism=guest_house | bed and breakfast, b&b, bnb, pension
        amenity=pub | tavern, inn
        shop=beauty | spa, waxing
        amenity=social_facility | shelter, food bank
        amenity=townhall | city hall, council, mairie
        shop=car | car dealership, auto dealer
        amenity=police
        amenity=dentist + healthcare=dentist
        tourism=camp_site | campsite, campground, camping
        amenity=fire_station
        amenity=car_wash
        amenity=library
        tourism=chalet | holiday cottage, holiday home
        tourism=museum
        leisure=fitness_centre | gym, health club, yoga, pilates, crossfit
        shop=hardware | ironmonger, tools
        amenity=parcel_locker | package locker, pickup station
        shop=butcher | meat
        shop=kiosk | newsstand
        office=estate_agent | real estate, realtor, property
        shop=mobile_phone | cell phone, phone shop, smartphone
        shop=furniture
        amenity=marketplace | market
        shop=car_parts | auto parts
        amenity=bicycle_rental | bike hire, bike rental, bike share
        shop=alcohol | liquor store, off licence, bottle shop, spirits
        tourism=apartment | holiday flat, vacation rental
        shop=variety_store | pound shop, dollar store, discount, bazaar
        shop=florist | flowers, flower shop
        shop=optician | glasses, eyewear, spectacles
        shop=jewelry | jewelry, jeweller, jeweler
        shop=electronics | tv
        shop=shoes | footwear
        office=insurance
        shop=mall | shopping mall, shopping center, mall
        amenity=childcare | nursery, daycare, creche
        shop=gift | souvenirs, presents
        amenity=social_facility + social_facility:for=senior | seniors, elderly, old people
        amenity=college
        shop=doityourself | home improvement, hardware
        amenity=ice_cream | gelato, gelateria
        amenity=bus_station
        shop=greengrocer | fruit, vegetables, produce
        amenity=veterinary | veterinarian, animal doctor
        tourism=hostel | backpackers
        shop=chemist | toiletries
        shop=laundry | laundromat, launderette, washing
        shop=books | bookstore, book shop
        amenity=university
        shop=bicycle | bike shop, cycle shop
        office=lawyer | solicitor, attorney, law firm, legal
        amenity=theatre | theater, playhouse
        shop=department_store
        leisure=stadium
        shop=pet | pet store, animals, pet supplies
        shop=travel_agency | travel agent, holidays
        shop=stationery | office supplies, paper, pens
        leisure=sports_hall
        tourism=motel
        office=educational_institution
        shop=sports | sporting goods
        shop=confectionery | sweets, candy, sweet shop
        shop=storage_rental | storage units
        shop=tyres | tires, tire shop
        shop=tobacco | tobacco, cigarettes, tabac
        club=sport
        shop=cosmetics | makeup, beauty products
        leisure=golf_course
        shop=trade | builders merchant, building supplies
        craft=grinding_mill
        amenity=recycling + recycling_type=centre | tip, dump, waste
        shop=massage
        amenity=ferry_terminal
        amenity=events_venue | function hall, banquet hall, wedding
        shop=tailor | alterations, seamstress
        shop=computer | pc, laptop
        office=association
        tourism=caravan_site | rv park, motorhome
        amenity=driving_school
        shop=pastry | patisserie, cakes, cake shop
        shop=funeral_directors | undertaker, funeral home
        shop=copyshop | printing, print shop, photocopy
        shop=motorcycle | motorbike, scooter
        shop=beauty + beauty=nails | manicure, pedicure, manucure, onglerie, ongles
        shop=dry_cleaning | dry cleaning, pressing
        office=telecommunication | telecom
        shop=farm
        amenity=car_rental | car hire, rent a car
        tourism=information + information=office | tourist office, visitor centre
        shop=garden_centre | nursery, plants
        leisure=marina
        amenity=courthouse
        shop=beverages | drinks
        amenity=cinema | movie theater, movies
        shop=newsagent | newspapers, magazines, press
        shop=ticket | tickets, box office
        shop=general | village shop
        healthcare=physiotherapist | physio, physical therapy
        amenity=arts_centre
        shop=interior_decoration
        shop=deli | deli, fine food
        amenity=social_facility + social_facility=nursing_home + social_facility:for=senior | care home, senior home, seniors, elderly, old people, ehpad
        amenity=social_facility + social_facility=group_home + social_facility:for=senior | old people's home, care home, senior home, seniors, elderly, maison de retraite
        leisure=resort
        shop=houseware | homeware, household
        healthcare=alternative | chiropractor, osteopath, acupuncture, homeopath
        shop=toys | toy store
        shop=seafood | fish shop, seafood
        amenity=nightclub | disco, club
        office=ngo | non-profit, nonprofit
        healthcare=laboratory | blood test, lab
        office=it | software, tech
        tourism=gallery | gallery
        shop=tattoo | tattoo studio, piercing
        shop=wine | wine merchant, vintner
        leisure=horse_riding
        craft=carpenter | woodworker
        shop=wholesale | cash and carry
        amenity=bureau_de_change | currency exchange, money exchange
        shop=second_hand | thrift, used, vintage
        shop=paint
        shop=pawnbroker | pawn shop
        craft=electronics_repair | phone repair, computer repair
        office=accountant | accounting, bookkeeper
        office=religion | parish
        shop=medical_supply | mobility
        shop=charity | thrift, op shop
        amenity=studio | tv, radio, recording
        leisure=sauna
        amenity=food_court
        craft=winery | vineyard, wine
        shop=bed | mattress
        shop=photo | camera, photography
        shop=kitchen
        office=diplomatic | diplomatic
        shop=art | art dealer
        craft=metal_construction
        shop=bookmaker | betting shop, bookie
        office=employment_agency | job centre, recruitment, temp agency
        emergency=ambulance_station
        amenity=monastery
        shop=agrarian | agrarian, feed, seeds
        shop=lottery | lotto
        office=research
        craft=photographer | photo studio
        amenity=internet_cafe | cybercafe
        amenity=prison
        amenity=social_centre
        office=architect
        leisure=beach_resort
        shop=antiques | antique
        shop=outdoor | camping, hiking
        craft=electrician
        shop=e-cigarette | vape, vaping, vape shop
        shop=coffee | coffee beans, roastery, roaster
        shop=fabric | textiles, haberdashery, cloth
        office=tax_advisor | tax consultant
        tourism=alpine_hut | mountain hut, refuge
        amenity=music_school
        shop=perfumery | perfume, fragrance
        amenity=vehicle_inspection
        amenity=payment_terminal
        shop=gas | gas bottles, propane, lpg
        amenity=animal_breeding
        amenity=prep_school
        leisure=water_park
        amenity=public_bath | bathhouse, onsen, hammam
        shop=motorcycle_repair
        craft=hvac | heating, air conditioning
        craft=plumber
        shop=appliance | white goods, washing machine
        shop=hearing_aids | audiologist
        office=financial
        shop=electrical | electrical supplies
        shop=craft | art supplies, hobby
        office=logistics
        leisure=dance | dance studio, dance hall
        office=advertising_agency
        shop=telecommunication | internet provider, phone company
        craft=brewery | microbrewery
        amenity=social_facility + social_facility=assisted_living + social_facility:for=senior | retirement home, sheltered housing, senior home, seniors, elderly, old people
        shop=pet_grooming | dog grooming
        office=notary
        shop=money_lender | loans, payday
        shop=tea
        tourism=theme_park
        healthcare=psychotherapist | psychologist, therapist
        amenity=mobile_money_agent
        leisure=miniature_golf | minigolf, crazy golf
        amenity=language_school
        craft=tailor
        craft=caterer | catering
        craft=sawmill
        amenity=biergarten | biergarten
        craft=shoemaker | cobbler
        leisure=ice_rink | ice skating
        shop=bag | luggage, handbags, suitcases
        amenity=dojo | martial arts, karate, judo
        shop=dairy | milk
        craft=window_construction
        shop=baby_goods | baby shop
        shop=musical_instrument | guitars, pianos
        leisure=amusement_arcade | arcade
        tourism=zoo
        shop=rental
        shop=fashion_accessories
        shop=health_food | organic, wholefoods
        shop=cannabis | dispensary, cbd
        amenity=money_transfer | remittance
        office=financial_advisor
        office=property_management
        shop=chocolate | chocolatier
        office=political_party
        office=consulting
        amenity=animal_shelter | rescue
        office=energy_supplier
        shop=boutique
        leisure=bird_hide
        shop=carpet | rugs
        shop=music | records, cds, vinyl
        shop=cheese | cheesemonger, fromagerie
        leisure=adult_gaming_centre | slot machines
        office=security
        craft=handicraft
        shop=repair
        craft=gardener
        shop=fishing | angling, tackle
        amenity=casino
        amenity=conference_centre
        shop=locksmith | keys
        shop=nutrition_supplements | vitamins, supplements
        shop=bathroom_furnishing | bathrooms
        shop=watches | watchmaker, watches
        craft=joiner
        office=newspaper | press
        healthcare=optometrist | eye doctor, eye test
        amenity=research_institute
        amenity=boat_rental
        craft=stonemason
        shop=sewing | haberdashery
        craft=dressmaker | seamstress
        office=engineer | engineer
        craft=painter
        craft=glaziery | glass, glaziery
        leisure=bowling_alley | bowling
        shop=video_games | gaming
        club=scout
        amenity=post_depot
        craft=beekeeper
        healthcare=rehabilitation
        craft=roofer
        office=coworking | shared office
        shop=curtain | blinds
        amenity=animal_boarding | kennel, cattery, pet hotel
        amenity=training
        shop=lighting | lamps
        craft=builder
        amenity=funeral_hall
        shop=herbalist | herbs
        shop=tiles
        amenity=gambling | betting, bingo
        shop=flooring
        healthcare=podiatrist | chiropodist, foot
        shop=doors
        shop=frozen_food
        amenity=photo_booth
        amenity=love_hotel
        amenity=ranger_station
        shop=hifi | audio, stereo, hifi
        shop=shoe_repair | cobbler
        craft=cleaning | cleaners
        shop=water
        shop=party | balloons, costumes
        craft=key_cutter | keys, key cutting
        office=construction_company
        amenity=driver_training
        shop=erotic | sex shop, adult
        healthcare=counselling
        craft=upholsterer
        office=water_utility
        office=foundation
        shop=religion | church supplies
        amenity=dancing_school | dance school
        shop=frame | framing, picture frames
        shop=swimming_pool
        shop=hairdresser_supply
        office=union | union
        shop=video | dvd
        shop=games | board games
        craft=pottery
        shop=leather
        craft=blacksmith
        leisure=indoor_play | soft play
        club=social
        amenity=crematorium
        healthcare=nurse
        amenity=brothel
        office=forestry
        shop=weapons | guns, gun shop, knives
        healthcare=speech_therapist
        shop=country_store
        craft=signmaker
        office=moving_company | removals
        leisure=escape_game | escape room
        office=charity
        shop=pottery
        craft=distillery
        shop=boat
        amenity=auction_house | auctioneer, auction room, saleroom, salle des ventes
    """

    /** Every offered type, most used first. */
    val ALL: List<PoiType> = LIST.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.map(::parse).toList()

    /** By main tag; of several types that share one, the most used, which is the general one. */
    private val BY_TAG: Map<String, PoiType> = ALL.groupBy { it.tag }.mapValues { it.value.first() }

    /** The quick choices, see [COMMON_TAGS]. */
    val COMMON: List<PoiType> = COMMON_TAGS.map { BY_TAG.getValue(it) }

    /** The (most used) listed type with this main tag (`shop=bakery`), or null. */
    fun find(tag: String): PoiType? = BY_TAG[tag]

    /**
     * The types matching what was typed: first the one whose label is exactly that, then those
     * whose label starts with it, then those where a later word of the label, the tag value or a
     * synonym does. Within each, most used first. Accents, case and punctuation are ignored. An
     * empty query gives every type.
     */
    fun search(query: String, limit: Int = SEARCH_LIMIT): List<PoiType> {
        val q = NsiText.simplify(query)
        if (q.isEmpty()) return ALL
        val exact = ArrayList<PoiType>()
        val byLabel = ArrayList<PoiType>()
        val otherwise = ArrayList<PoiType>()
        for (type in ALL) {
            when (type.searchKeys.indexOfFirst { it.startsWith(q) }) {
                -1 -> Unit
                0 -> if (type.searchKeys[0] == q) exact.add(type) else byLabel.add(type)
                else -> otherwise.add(type)
            }
        }
        return (exact + byLabel + otherwise).take(limit)
    }

    /**
     * The type for a tag typed by hand, `key=value`, for what the list does not have. Accepted
     * when the key is one of the POI keys and the app would list such an object
     * ([PoiKind.isPoi]); a listed type is returned as listed, with the tags that go with it.
     */
    fun custom(typed: String): PoiType? {
        val parts = typed.split('=')
        if (parts.size != 2) return null
        val key = parts[0].trim().lowercase(Locale.ROOT)
        val value = parts[1].trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), "_")
        if (!TAG_PART.matches(key) || !TAG_PART.matches(value)) return null
        BY_TAG["$key=$value"]?.let { return it }
        if (key !in PoiKind.AMENITY_MAIN_KEYS || !PoiKind.isPoi(mapOf(key to value))) return null
        return PoiType(key, value, PoiLabel.typeOf(key, value), emptyMap(), emptyList())
    }

    private val TAG_PART = Regex("[a-z0-9_:-]+")

    private fun parse(line: String): PoiType {
        val synonyms = line.substringAfter('|', "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val tags = line.substringBefore('|').split('+').map { it.trim() }
        val (key, value) = tags[0].split('=')
        val extra = LinkedHashMap<String, String>()
        for (tag in tags.drop(1)) extra[tag.substringBefore('=')] = tag.substringAfter('=')

        val label = PoiLabel.type(mapOf(key to value) + extra)
        val keys = LinkedHashSet<String>()
        keys.add(NsiText.simplify(label))
        keys.addAll(NsiText.wordTails(label))
        keys.add(NsiText.simplify(value))
        keys.addAll(NsiText.wordTails(value))
        for (synonym in synonyms) {
            keys.add(NsiText.simplify(synonym))
            keys.addAll(NsiText.wordTails(synonym))
        }
        keys.remove("")
        return PoiType(key, value, label, extra, keys.toList())
    }
}
