package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.tbo47.stillthere.core.ai.PoiTagApplier
import io.github.tbo47.stillthere.core.cuisine.Cuisine
import io.github.tbo47.stillthere.core.hours.OhRule
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.links.LinkChoice
import io.github.tbo47.stillthere.core.links.LinkProposal
import io.github.tbo47.stillthere.core.links.Links
import io.github.tbo47.stillthere.core.links.StoredLink
import io.github.tbo47.stillthere.core.nsi.BrandMatch
import io.github.tbo47.stillthere.core.nsi.NsiApply
import io.github.tbo47.stillthere.core.nsi.NsiIndex
import io.github.tbo47.stillthere.core.nsi.NsiItem
import io.github.tbo47.stillthere.core.nsi.NsiSuggestion
import io.github.tbo47.stillthere.core.nsi.TagReplacement
import io.github.tbo47.stillthere.core.osm.Geo
import io.github.tbo47.stillthere.core.osm.LatLon
import io.github.tbo47.stillthere.core.osm.NameChange
import io.github.tbo47.stillthere.core.osm.ObsoleteTags
import io.github.tbo47.stillthere.core.osm.OsmElement
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.TagDiff

/** A picked name suggestion that would overwrite existing tags and waits for the user's OK. */
class PendingSuggestion(
    val suggestion: NsiSuggestion,
    val tagsAfter: Map<String, String>,
    val replacements: List<TagReplacement>,
)

/** Where the scan of a QR code stands. */
sealed interface ScanState {
    /** The camera is showing. */
    data object Camera : ScanState

    /** A link was read; the app is finding out where it leads. */
    data class Checking(val url: String) : ScanState

    /** The user is asked how to store the link. */
    data class Found(val proposal: LinkProposal) : ScanState

    /** The code holds nothing to store. [text] is what it holds, or null when that is not shown. */
    data class NoLink(val text: String?) : ScanState
}

/**
 * The state of one open POI editor: the tags as edited so far, where the POI is, and the name
 * suggestions for what is being typed. Nothing is stored until the screen's save action hands
 * [tags] and [position] over.
 */
@Stable
class EditorSession(
    val poi: Poi,
    /** Lower-case ISO country code of where the POI is, if known; picks the local cuisine. */
    country: String? = null,
    initialTags: Map<String, String> = poi.tags,
) {
    /**
     * The name before any typing; restored when a picked suggestion carries no name, and what
     * the new name is compared with ([obsoleteTags]).
     */
    private val originalName: String? = poi.tags["name"]

    var tags: Map<String, String> by mutableStateOf(initialTags)
        private set

    /** Set once the suggestions for the POI's location are loaded. */
    var nsi: NsiIndex? by mutableStateOf(null)

    var suggestions: List<NsiSuggestion> by mutableStateOf(emptyList())
        private set

    var pendingSuggestion: PendingSuggestion? by mutableStateOf(null)
        private set

    /** The POI is not on the server yet: the user added it. */
    val isNew: Boolean get() = poi.isNew

    /** A new POI that only exists in this editor so far; closing without saving drops it. */
    val isUnsaved: Boolean get() = poi.element.id == OsmElement.UNSAVED_ID

    /** True when saving would change anything besides the check date. */
    val isDirty: Boolean
        get() = isUnsaved || TagDiff.clean(tags) != poi.tags || !Geo.samePosition(position, poi.position)

    /** How far the editor was scrolled: it leaves the screen while a position is chosen on the map. */
    val scroll = ScrollState(0)

    // ---- position --------------------------------------------------------------------------

    /** Where the POI is to be: where it was when the editor opened, until [moveTo]. */
    var position: LatLon by mutableStateOf(poi.position)
        private set

    /** Only a node nothing refers to, or one that is not uploaded yet; see [OsmElement.canBeMoved]. */
    val canMove: Boolean get() = poi.isNew || poi.element.canBeMoved

    /** Where the server has the POI; null for a new one, which is nowhere yet. */
    val serverPosition: LatLon? = if (poi.isNew) null else LatLon(poi.element.lat, poi.element.lon)

    /** How far [position] is from where the server has the POI; null when it is not moved. */
    val movedMeters: Double?
        get() = serverPosition?.takeUnless { Geo.samePosition(it, position) }?.let { Geo.distanceMeters(it, position) }

    fun moveTo(target: LatLon) {
        if (canMove) position = target
    }

    /** Takes a move back, also one saved earlier and not uploaded yet. */
    fun putBack() {
        serverPosition?.let { position = it }
    }

    // ---- name ------------------------------------------------------------------------------

    val name: String get() = tags["name"].orEmpty()

    fun setName(text: String) {
        tags = if (text.isEmpty()) tags - "name" else tags + ("name" to text)
        followName()
        suggestions = nsi?.suggest(text, tags).orEmpty()
    }

    fun dismissSuggestions() {
        suggestions = emptyList()
    }

    /** Applies a suggestion right away, or asks first if it would overwrite something. */
    fun pick(suggestion: NsiSuggestion) {
        val before = tags
        val after = NsiApply.apply(before, originalName, suggestion.item)
        val replacements = NsiApply.replacements(before, after)
        suggestions = emptyList()
        if (replacements.isEmpty()) {
            tags = after
            acceptedBrand = suggestion.item
            followName()
        } else {
            pendingSuggestion = PendingSuggestion(suggestion, after, replacements)
        }
    }

    fun confirmPendingSuggestion() {
        pendingSuggestion?.let {
            tags = it.tagsAfter
            acceptedBrand = it.suggestion.item
            followName()
        }
        pendingSuggestion = null
    }

    fun dismissPendingSuggestion() {
        pendingSuggestion = null
    }

    // ---- a brand the tags do not name ---------------------------------------------------------

    /**
     * The brand the POI goes by without its tags saying so, for the tags as they are right now:
     * it appears when the user types a brand's name by hand and goes once the tags name the
     * brand or rule it out. Null until [nsi] is loaded.
     */
    val brandMatch: BrandMatch? by derivedStateOf { nsi?.match(tags) }

    /** Whether accepting [brandMatch] also takes over the index's way of writing the name. */
    var brandSpelling: Boolean by mutableStateOf(false)

    /**
     * The match the user accepted although the object names another brand: replacing that takes
     * a second "yes" ([confirmBrandReplacement]).
     */
    var brandReplacement: BrandMatch? by mutableStateOf(null)
        private set

    fun acceptBrand() {
        val match = brandMatch ?: return
        if (match.replacedId != null) brandReplacement = match else complete(match)
    }

    fun confirmBrandReplacement() {
        brandReplacement?.let(::complete)
        brandReplacement = null
    }

    fun dismissBrandReplacement() {
        brandReplacement = null
    }

    private fun complete(match: BrandMatch) {
        tags = NsiApply.complete(tags, match, withSpelling = brandSpelling)
        acceptedBrand = match.item
        brandSpelling = false
        followName()
    }

    /** "It is another business": written into the tags, so that nobody is asked again. */
    fun rejectBrand() {
        val match = brandMatch ?: return
        tags = NsiApply.rejected(tags, match.item)
        brandSpelling = false
    }

    // ---- what a completely different name leaves behind --------------------------------------

    /** The brand the user picked or confirmed in this editor: what it says is not obsolete. */
    private var acceptedBrand: NsiItem? by mutableStateOf(null)

    /** The user has said what to do with [obsoleteTags]; they are not asked twice. */
    private var obsoleteAnswered: Boolean by mutableStateOf(false)

    /**
     * Tags that probably describe the business that was here before, because the name has become
     * a completely different one since the editor was opened. Empty while there is nothing to
     * ask; follows the tags as they are edited.
     */
    val obsoleteTags: Map<String, String> by derivedStateOf {
        if (obsoleteAnswered || !NameChange.isAnotherName(originalName, name) ||
            nsi?.isSameBrand(poi.tags, name) == true
        ) emptyMap()
        else ObsoleteTags.find(poi.element.tags, tags, acceptedBrand?.tags.orEmpty())
    }

    /** Those of [obsoleteTags] the user wants to keep; the others are ticked for removal. */
    var keptTags: Set<String> by mutableStateOf(emptySet())
        private set

    fun toggleKept(key: String) {
        keptTags = if (key in keptTags) keptTags - key else keptTags + key
    }

    fun removeObsolete() {
        tags = tags - (obsoleteTags.keys - keptTags)
        obsoleteAnswered = true
    }

    fun keepObsolete() {
        obsoleteAnswered = true
    }

    /**
     * The cuisine chips offered at a glance: what the object had when the editor opened, then
     * suggestions for its kind of place. The row is fixed while the editor is open, so chips do
     * not move when they are tapped; a value chosen elsewhere is added at the end.
     */
    private var cuisineChoices: List<String> by mutableStateOf(
        Cuisine.selected(poi.tags) + Cuisine.quickPicks(poi.tags, country)
    )

    val cuisines: List<String> get() = Cuisine.selected(tags)

    val cuisineChips: List<String> get() = cuisineChoices + cuisines.filterNot { it in cuisineChoices }

    fun toggleCuisine(value: String) {
        // Pin whatever is showing first, so that removing a value does not make its chip vanish.
        cuisineChoices = cuisineChips
        cuisineChosen = true
        tags = Cuisine.toggle(tags, value)
        if (value !in cuisineChoices) cuisineChoices = cuisineChoices + value
    }

    /** The cuisines the name of a new POI put in ([followName]), as long as nothing else set one. */
    private var nameCuisines: List<String> = emptyList()

    /** The user set the cuisine by hand: from then on the name does not change it. */
    private var cuisineChosen = false

    /**
     * For a new POI, sets `cuisine` from the name ("Crêperie du Port" → `crepe`, "Le Bistrot" →
     * `french`, see `Cuisine.fromName`) and takes it back when the name stops saying so. Only a
     * cuisine that is empty or was set this way is touched; one chosen by hand, by a brand or
     * by a scan is left alone.
     */
    private fun followName() {
        if (!isNew || cuisineChosen || !Cuisine.appliesTo(tags)) return
        val current = Cuisine.selected(tags)
        if (current != nameCuisines) {
            nameCuisines = emptyList()
            return
        }
        val wanted = Cuisine.fromName(name)
        if (wanted == current) return
        tags = if (wanted.isEmpty()) tags - Cuisine.KEY else tags + (Cuisine.KEY to Cuisine.format(wanted))
        nameCuisines = wanted
    }

    init {
        followName()
    }

    /** The scan of a QR code that is going on, or null. Moved along by the view model. */
    var scan: ScanState? by mutableStateOf(null)

    /** Website, menu and social-network tags of the object. */
    val links: List<StoredLink> get() = Links.present(tags)

    fun startScan() {
        suggestions = emptyList()
        scan = ScanState.Camera
    }

    fun endScan() {
        scan = null
    }

    /** Stores the scanned link the way the user chose. */
    fun addLink(choice: LinkChoice) {
        tags = Links.apply(tags, choice)
        scan = null
    }

    /** Offers the link exactly as it is in the code, in place of the address it leads to. */
    fun useLinkInCode() {
        val short = (scan as? ScanState.Found)?.proposal?.shortLink ?: return
        scan = ScanState.Found(Links.propose(listOf(short), tags))
    }

    val openingHours: List<OhRule> get() = OpeningHours.parse(tags[OpeningHours.KEY])

    /** Rewrites `opening_hours` from the rules; with no rules left, the tag is removed. */
    fun setOpeningHours(rules: List<OhRule>) {
        val value = OpeningHours.format(rules)
        tags = if (value.isEmpty()) tags - OpeningHours.KEY else tags + (OpeningHours.KEY to value)
    }

    fun toggleDisused() {
        tags = PoiKind.toggleDisused(tags)
    }

    /** Sets a tag; when [oldKey] differs from [key], the tag is renamed in place. */
    fun setTag(oldKey: String?, key: String, value: String) {
        val k = key.trim()
        if (k.isEmpty()) return
        if (k == Cuisine.KEY || oldKey == Cuisine.KEY) cuisineChosen = true
        val result = LinkedHashMap<String, String>()
        var placed = false
        for ((existingKey, existingValue) in tags) {
            when (existingKey) {
                oldKey -> { result[k] = value; placed = true }
                k -> if (oldKey == null || oldKey == k) { result[k] = value; placed = true } // else dropped: replaced by the renamed tag
                else -> result[existingKey] = existingValue
            }
        }
        if (!placed) result[k] = value
        tags = result
    }

    /**
     * What the AI scanner read off a sign, as the user kept it in its review: each value given
     * replaces the one in the form (see `PoiTagApplier`); nothing is stored yet.
     */
    fun applyExtracted(name: String?, website: String?, phone: String?, openingHours: String?) {
        tags = PoiTagApplier.apply(tags, name, website, phone, openingHours)
        followName()
        suggestions = emptyList()
    }

    fun removeTag(key: String) {
        if (key == Cuisine.KEY) cuisineChosen = true
        tags = tags - key
        if (key == "name") followName()
        // The list of brands belongs to a name that may just have been removed.
        suggestions = emptyList()
    }
}
