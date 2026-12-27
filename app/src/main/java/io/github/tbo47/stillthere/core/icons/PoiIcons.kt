package io.github.tbo47.stillthere.core.icons

import io.github.tbo47.stillthere.core.osm.PoiKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One step of an outline: [command] is M, L, Q, C or Z, [points] its coordinates, x before y. */
class PathStep(val command: Char, val points: FloatArray)

/**
 * One outline of an icon, filled, stroked or both. Colours are 0xAARRGGBB without transparency;
 * [alpha] (0 to 1) is that of the whole shape. [width] is the stroke's, in the units of the
 * coordinates; [cap] is butt, round or square and [join] miter, round or bevel, as in SVG.
 */
class IconShape(
    val steps: List<PathStep>,
    val fill: Int?,
    val evenOdd: Boolean,
    val stroke: Int?,
    val width: Float,
    val cap: String,
    val join: String,
    val alpha: Float,
)

/**
 * An icon in the frame of the marker's disc: the disc is the circle of radius 1 around (0, 0),
 * x to the right and y down. [disc] is the colour CoMaps gives the disc under this drawing, or
 * null for a drawing that has no disc of its own and stands on a white one.
 */
class PoiIcon(val name: String, val disc: Int?, val shapes: List<IconShape>)

/**
 * The icons of the POI markers and the choice of one for a POI, both taken over from CoMaps:
 * the asset `map/poi_icons.json`, made by `tools/build_poi_icons.py` and described in
 * IMPLEMENTATION.md ("POI icons").
 */
class PoiIcons private constructor(
    private val icons: Map<String, JsonObject>,
    /** By the tag they ask for, `shop=bakery`, or by its key alone, `shop`, for any value. */
    private val rules: Map<String, List<Rule>>,
) {
    private val drawn = HashMap<String, PoiIcon?>()

    /** One condition on the tags of a POI. */
    private class Condition(val key: String, val value: String?, val unset: Boolean) {
        fun holds(tags: Map<String, String>): Boolean {
            val found = tags[key]
            return when {
                // Missing, or said not to apply.
                unset -> found == null || found == "no"
                value == null -> found != null && found != "no"
                else -> found != null && first(found) == value
            }
        }
    }

    private class Rule(val also: List<Condition>, val icon: String, val order: Int)

    /**
     * The name of the icon for a POI with these tags, or null if CoMaps has none for it.
     *
     * Only the rules about the POI's main tag are looked at ([PoiKind.mainKey], without a
     * lifecycle prefix: a closed bakery has the icon of a bakery), and of several values only
     * the first counts (`bakery;cafe`). Among the rules that apply, one for the value wins over
     * one for any value of the key (`shop`), then the one that asks for more further tags
     * (`religion=christian`), then the one that comes first in the file.
     */
    fun nameFor(tags: Map<String, String>): String? {
        val raw = PoiKind.mainKey(tags) ?: return null
        val value = tags[raw] ?: return null
        val key = PoiKind.clearPrefix(raw)
        val seen = if (raw == key) tags else tags + (key to value)
        for (candidates in listOf(rules["$key=${first(value)}"], rules[key])) {
            val best = candidates.orEmpty()
                .filter { rule -> rule.also.all { it.holds(seen) } }
                .maxWithOrNull(compareBy<Rule>({ it.also.size }, { -it.order }))
            if (best != null) return best.icon
        }
        return null
    }

    /** The icon of that name, or null if there is none or it cannot be read. */
    @Synchronized
    fun icon(name: String): PoiIcon? = drawn.getOrPut(name) {
        val json = icons[name] ?: return@getOrPut null
        runCatching {
            PoiIcon(
                name = name,
                disc = json["disc"]?.jsonPrimitive?.contentOrNull?.let(::parseColor),
                shapes = json.getValue("shapes").jsonArray.map { element ->
                    val shape = element.jsonObject
                    IconShape(
                        steps = parsePath(shape.getValue("d").jsonPrimitive.content),
                        fill = shape["fill"]?.jsonPrimitive?.contentOrNull?.let(::parseColor),
                        evenOdd = shape["evenodd"]?.jsonPrimitive?.booleanOrNull == true,
                        stroke = shape["stroke"]?.jsonPrimitive?.contentOrNull?.let(::parseColor),
                        width = shape["width"]?.jsonPrimitive?.floatOrNull ?: 0f,
                        cap = shape["cap"]?.jsonPrimitive?.contentOrNull ?: "butt",
                        join = shape["join"]?.jsonPrimitive?.contentOrNull ?: "miter",
                        alpha = shape["alpha"]?.jsonPrimitive?.floatOrNull ?: 1f,
                    )
                },
            )
        }.getOrNull()
    }

    /** The names of all icons. */
    val names: Set<String> get() = icons.keys

    /** The names of the icons the rules can give. */
    val used: Set<String> get() = rules.values.flatMapTo(HashSet()) { list -> list.map { it.icon } }

    companion object {
        /** Reads the asset. Throws when it is not what [PoiIcons] describes. */
        fun parse(json: String): PoiIcons {
            val root = Json.parseToJsonElement(json).jsonObject
            val icons = root.getValue("icons").jsonObject.mapValues { it.value.jsonObject }
            val rules = HashMap<String, MutableList<Rule>>()
            root.getValue("rules").jsonArray.forEachIndexed { index, element ->
                val rule = element.jsonObject
                val also = rule["also"]?.jsonArray.orEmpty().map { condition(it.jsonPrimitive.content) }
                rules.getOrPut(rule.getValue("tag").jsonPrimitive.content) { ArrayList() }
                    .add(Rule(also, rule.getValue("icon").jsonPrimitive.content, index))
            }
            return PoiIcons(icons, rules)
        }

        /** `key=value`, `key` (there and not "no") or `!key` (missing or "no"). */
        private fun condition(text: String): Condition = when {
            text.startsWith("!") -> Condition(text.substring(1), null, unset = true)
            '=' in text -> Condition(text.substringBefore('='), text.substringAfter('='), unset = false)
            else -> Condition(text, null, unset = false)
        }

        private fun first(value: String): String = value.substringBefore(';').trim()

        /** `#rrggbb` as 0xFFRRGGBB. */
        fun parseColor(text: String): Int {
            require(text.length == 7 && text[0] == '#') { "colour $text" }
            return 0xFF000000.toInt() or text.substring(1).toInt(16)
        }

        /**
         * An outline as the asset writes it: commands and numbers with one space between them,
         * `M x y`, `L x y`, `Q x1 y1 x y`, `C x1 y1 x2 y2 x y` and `Z`, all coordinates absolute.
         */
        fun parsePath(d: String): List<PathStep> {
            val steps = ArrayList<PathStep>()
            val tokens = d.split(' ')
            var i = 0
            while (i < tokens.size) {
                val command = tokens[i].single()
                val count = when (command) {
                    'M', 'L' -> 2
                    'Q' -> 4
                    'C' -> 6
                    'Z' -> 0
                    else -> throw IllegalArgumentException("path command $command")
                }
                require(i + count < tokens.size || count == 0) { "path ends inside $command" }
                steps.add(PathStep(command, FloatArray(count) { tokens[i + 1 + it].toFloat() }))
                i += count + 1
            }
            return steps
        }
    }
}
