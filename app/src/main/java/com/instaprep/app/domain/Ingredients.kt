package com.instaprep.app.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

enum class MeasureKind { VOLUME, WEIGHT, COUNT }

/**
 * Units InstaPrep understands. [base] converts to the kind's base unit:
 * teaspoons for volume, grams for weight. Count units are never converted into each other.
 */
enum class Measure(val label: String, val plural: String, val kind: MeasureKind, val base: Double) {
    TSP("tsp", "tsp", MeasureKind.VOLUME, 1.0),
    TBSP("Tbsp", "Tbsp", MeasureKind.VOLUME, 3.0),
    FL_OZ("fl oz", "fl oz", MeasureKind.VOLUME, 6.0),
    CUP("cup", "cups", MeasureKind.VOLUME, 48.0),
    PINT("pint", "pints", MeasureKind.VOLUME, 96.0),
    QUART("quart", "quarts", MeasureKind.VOLUME, 192.0),
    GALLON("gallon", "gallons", MeasureKind.VOLUME, 768.0),
    ML("ml", "ml", MeasureKind.VOLUME, 0.202884),
    LITER("l", "l", MeasureKind.VOLUME, 202.884),
    GRAM("g", "g", MeasureKind.WEIGHT, 1.0),
    KG("kg", "kg", MeasureKind.WEIGHT, 1000.0),
    OZ("oz", "oz", MeasureKind.WEIGHT, 28.3495),
    LB("lb", "lb", MeasureKind.WEIGHT, 453.592),
    CAN("can", "cans", MeasureKind.COUNT, 1.0),
    JAR("jar", "jars", MeasureKind.COUNT, 1.0),
    PACKAGE("package", "packages", MeasureKind.COUNT, 1.0),
    BAG("bag", "bags", MeasureKind.COUNT, 1.0),
    BOX("box", "boxes", MeasureKind.COUNT, 1.0),
    CLOVE("clove", "cloves", MeasureKind.COUNT, 1.0),
    SLICE("slice", "slices", MeasureKind.COUNT, 1.0),
    HEAD("head", "heads", MeasureKind.COUNT, 1.0),
    BUNCH("bunch", "bunches", MeasureKind.COUNT, 1.0),
    STALK("stalk", "stalks", MeasureKind.COUNT, 1.0),
    SPRIG("sprig", "sprigs", MeasureKind.COUNT, 1.0),
    PINCH("pinch", "pinches", MeasureKind.COUNT, 1.0),
    SCOOP("scoop", "scoops", MeasureKind.COUNT, 1.0),
    STICK("stick", "sticks", MeasureKind.COUNT, 1.0),
    LINK("link", "links", MeasureKind.COUNT, 1.0),
    PACKET("packet", "packets", MeasureKind.COUNT, 1.0);

    fun display(amount: Double): String = if (amount > 1.0 + 1e-9) plural else label

    val isImperialWeight: Boolean get() = this == OZ || this == LB
}

data class ParsedIngredient(
    val raw: String,
    val quantity: Double?,
    val quantityMax: Double?,
    val measure: Measure?,
    /** Text after the quantity, as written ("cups chicken broth"). Used to rebuild scaled lines. */
    val rest: String,
    /** Ingredient name without amount, unit or prep notes ("chicken broth"). */
    val name: String,
    val note: String,
)

object IngredientParser {

    private val unicodeFractions = mapOf(
        '½' to "1/2", '⅓' to "1/3", '⅔' to "2/3", '¼' to "1/4", '¾' to "3/4", '⅕' to "1/5",
        '⅛' to "1/8", '⅜' to "3/8", '⅝' to "5/8", '⅞' to "7/8", '⅙' to "1/6",
    )

    private val unitAliases: Map<String, Measure> = buildMap {
        listOf("tsp", "tsps", "teaspoon", "teaspoons", "t").forEach { put(it, Measure.TSP) }
        listOf("tbsp", "tbsps", "tbs", "tablespoon", "tablespoons", "tbl").forEach { put(it, Measure.TBSP) }
        listOf("cup", "cups", "c").forEach { put(it, Measure.CUP) }
        listOf("pint", "pints", "pt").forEach { put(it, Measure.PINT) }
        listOf("quart", "quarts", "qt").forEach { put(it, Measure.QUART) }
        listOf("gallon", "gallons", "gal").forEach { put(it, Measure.GALLON) }
        listOf("ml", "milliliter", "milliliters", "millilitre", "millilitres").forEach { put(it, Measure.ML) }
        listOf("l", "liter", "liters", "litre", "litres").forEach { put(it, Measure.LITER) }
        listOf("g", "gram", "grams", "gr").forEach { put(it, Measure.GRAM) }
        listOf("kg", "kilogram", "kilograms").forEach { put(it, Measure.KG) }
        listOf("oz", "ounce", "ounces").forEach { put(it, Measure.OZ) }
        listOf("lb", "lbs", "pound", "pounds").forEach { put(it, Measure.LB) }
        listOf("can", "cans").forEach { put(it, Measure.CAN) }
        listOf("jar", "jars").forEach { put(it, Measure.JAR) }
        listOf("package", "packages", "pkg", "pkgs").forEach { put(it, Measure.PACKAGE) }
        listOf("bag", "bags").forEach { put(it, Measure.BAG) }
        listOf("box", "boxes").forEach { put(it, Measure.BOX) }
        listOf("clove", "cloves").forEach { put(it, Measure.CLOVE) }
        listOf("slice", "slices").forEach { put(it, Measure.SLICE) }
        listOf("head", "heads").forEach { put(it, Measure.HEAD) }
        listOf("bunch", "bunches").forEach { put(it, Measure.BUNCH) }
        listOf("stalk", "stalks").forEach { put(it, Measure.STALK) }
        listOf("sprig", "sprigs").forEach { put(it, Measure.SPRIG) }
        listOf("pinch", "pinches").forEach { put(it, Measure.PINCH) }
        listOf("scoop", "scoops").forEach { put(it, Measure.SCOOP) }
        listOf("stick", "sticks").forEach { put(it, Measure.STICK) }
        listOf("link", "links").forEach { put(it, Measure.LINK) }
        listOf("packet", "packets").forEach { put(it, Measure.PACKET) }
    }

    /** The unit [word] stands for ("tablespoons", "lbs."), if any. */
    fun measure(word: String): Measure? = unitAliases[word.lowercase().trimEnd('.', ',')]

    private const val NUMBER = "(?:\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+(?:\\.\\d+)?)"
    private val quantityRegex = Regex("^($NUMBER)(?:\\s*(?:-|–|to)\\s*($NUMBER))?\\s*")
    private val labelRegex = Regex("^([A-Za-z][A-Za-z ]{1,15}):\\s+")
    private val parenRegex = Regex("^\\(([^)]*)\\)\\s*")

    private val hyphenated = Regex("(?<![\\d/])(\\d+)-(\\d/\\d+)(?!\\d)")

    /** Replaces "1½" with "1 1/2" so the quantity regex can read it. */
    fun normalize(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            val frac = unicodeFractions[ch]
            if (frac != null) {
                if (sb.isNotEmpty() && sb.last().isDigit()) sb.append(' ')
                sb.append(frac)
            } else {
                sb.append(ch)
            }
        }
        // "1-1/2 lbs" is one and a half, not "1 to 1/2".
        return sb.toString().replace('\u00A0', ' ').replace(hyphenated, "$1 $2").trim()
    }

    fun parseNumber(text: String): Double? {
        val t = text.trim()
        val parts = t.split(Regex("\\s+"))
        return when {
            parts.size == 2 -> {
                val whole = parts[0].toDoubleOrNull() ?: return null
                val frac = parseNumber(parts[1]) ?: return null
                whole + frac
            }
            t.contains('/') -> {
                val (a, b) = t.split('/').map { it.toDoubleOrNull() }.let { (it.getOrNull(0) to it.getOrNull(1)) }
                if (a == null || b == null || b == 0.0) null else a / b
            }
            else -> t.toDoubleOrNull()
        }
    }

    fun parse(line: String): ParsedIngredient {
        var text = normalize(line).removePrefix("-").removePrefix("•").trim()
        // Strip a short label such as "Sauce:" or "Toppings:"
        labelRegex.find(text)?.let { text = text.substring(it.range.last + 1) }

        val match = quantityRegex.find(text)
        if (match == null) {
            val (name, note) = splitNote(text)
            return ParsedIngredient(line, null, null, null, text, name, note)
        }
        val quantity = parseNumber(match.groupValues[1])
        val quantityMax = match.groupValues[2].takeIf { it.isNotBlank() }?.let { parseNumber(it) }
        val rest = text.substring(match.range.last + 1).trim()

        var remaining = rest
        var sizeNote = ""
        parenRegex.find(remaining)?.let {
            sizeNote = it.groupValues[1]
            remaining = remaining.substring(it.range.last + 1)
        }

        var measure: Measure? = null
        val words = remaining.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size >= 2 && words[0].lowercase().trimEnd('.') in setOf("fl", "fluid") &&
            words[1].lowercase().trimEnd('.') in setOf("oz", "ounce", "ounces")
        ) {
            measure = Measure.FL_OZ
            remaining = words.drop(2).joinToString(" ")
        } else if (words.isNotEmpty()) {
            val candidate = words[0].lowercase().trimEnd('.', ',')
            // "c" and "t" are only units when written exactly that way and followed by more text.
            val found = unitAliases[candidate]
            if (found != null && !(candidate in setOf("c", "t", "l") && words.size < 2)) {
                measure = found
                remaining = words.drop(1).joinToString(" ")
            }
        }
        remaining = remaining.removePrefix("of ").trim()
        val (name, note) = splitNote(remaining)
        val fullNote = listOf(sizeNote, note).filter { it.isNotBlank() }.joinToString(", ")
        return ParsedIngredient(line, quantity, quantityMax, measure, rest, name, fullNote)
    }

    private fun splitNote(text: String): Pair<String, String> {
        var name = text
        val notes = mutableListOf<String>()
        Regex("\\(([^)]*)\\)").findAll(name).forEach { notes += it.groupValues[1] }
        name = name.replace(Regex("\\([^)]*\\)"), " ")
        val comma = name.indexOf(',')
        if (comma >= 0) {
            notes += name.substring(comma + 1).trim()
            name = name.substring(0, comma)
        }
        return name.replace(Regex("\\s+"), " ").trim() to notes.filter { it.isNotBlank() }.joinToString(", ")
    }

    private val dropWords = setOf(
        "small", "medium", "large", "extra", "fresh", "freshly", "chopped", "diced", "minced", "sliced",
        "shredded", "grated", "optional", "about", "plus", "more", "to", "taste", "lean", "boneless", "skinless",
    )

    /** A stable key for merging the same ingredient across recipes ("Yellow Onions" -> "yellow onion"). */
    fun nameKey(name: String): String {
        val words = name.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() && it !in dropWords }
            .map { singular(it) }
        return words.joinToString(" ").ifBlank { name.lowercase().trim() }
    }

    private fun singular(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 4 && word.endsWith("oes") -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }
}

object Quantities {
    private val fractions = listOf(
        0.0 to "", 0.125 to "⅛", 0.25 to "¼", 1.0 / 3 to "⅓", 0.375 to "⅜", 0.5 to "½",
        0.625 to "⅝", 2.0 / 3 to "⅔", 0.75 to "¾", 0.875 to "⅞", 1.0 to "",
    )

    /** Kitchen-friendly number: 1.5 -> "1½", 0.33 -> "⅓", 12.4 -> "12". */
    fun format(value: Double): String {
        if (value <= 0) return "0"
        if (value >= 10) return value.roundToInt().toString()
        var whole = floor(value).toInt()
        val frac = value - whole
        val nearest = fractions.minBy { abs(it.first - frac) }
        if (nearest.first == 1.0) whole += 1
        val fracText = if (nearest.first == 1.0) "" else nearest.second
        return when {
            whole == 0 && fracText.isEmpty() -> "⅛"
            whole == 0 -> fracText
            else -> "$whole$fracText"
        }
    }

    /** Rebuilds an ingredient line for a different number of servings. Lines without a quantity are unchanged. */
    fun scaleLine(line: String, factor: Double): String {
        if (abs(factor - 1.0) < 1e-9) return line
        val p = IngredientParser.parse(line)
        val q = p.quantity ?: return line
        val amount = format(q * factor)
        val max = p.quantityMax?.let { "–" + format(it * factor) } ?: ""
        return "$amount$max ${p.rest}".trim()
    }
}
