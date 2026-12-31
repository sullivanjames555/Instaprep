package com.instaprep.app.domain

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The food you chose for one ingredient line (looked up, scanned or typed from a label), and how much of it
 * the whole recipe uses: [amount] times [unit]. With no [food], the line is left out of the count on purpose.
 */
data class IngredientMatch(
    /** The ingredient as it's written in the recipe. */
    val line: String,
    val name: String = "",
    val food: FoodInfo? = null,
    val amount: Double = 1.0,
    val unit: Portion = Portion("1 serving", null),
) {
    val isLeftOut: Boolean get() = food == null

    /** Null when the food's weight isn't known (typed in from a label that doesn't say). */
    val grams: Double? get() = unit.grams?.times(amount)

    val nutrients: Nutrients
        get() {
            val per100 = food?.per100g
            val g = grams
            return when {
                food == null -> Nutrients(0.0, 0.0, 0.0, 0.0)
                per100 != null && g != null -> per100.times(g / 100)
                else -> (food.perPortion ?: food.nutrientsFor() ?: Nutrients(null, null, null, null)).times(amount)
            }
        }

    /** The same food for a changed line: twice the turkey is twice the match. */
    fun forLine(newLine: String): IngredientMatch {
        val a = IngredientParser.parse(line)
        val b = IngredientParser.parse(newLine)
        val before = a.quantity
        val after = b.quantity
        val ratio = when {
            before == null || after == null || before <= 0 || after <= 0 -> 1.0
            a.measure == b.measure -> after / before
            a.measure?.kind == b.measure?.kind && a.measure != null && b.measure != null && a.measure.kind != MeasureKind.COUNT ->
                after * b.measure.base / (before * a.measure.base)
            else -> 1.0
        }
        return copy(line = newLine, amount = amount * ratio)
    }

    companion object {
        fun leftOut(line: String) = IngredientMatch(line)

        fun toJson(matches: List<IngredientMatch>): String? {
            if (matches.isEmpty()) return null
            return JSONArray(
                matches.map { m ->
                    val o = JSONObject().put("line", m.line)
                    if (m.food == null) o.put("skip", true)
                    else o.put("name", m.name).put("amount", m.amount)
                        .put("unit", m.unit.label).put("unitGrams", m.unit.grams ?: JSONObject.NULL)
                        .put("food", JSONObject(m.food.toJson()))
                },
            ).toString()
        }

        fun fromJson(json: String?): List<IngredientMatch> = runCatching {
            val a = JSONArray(json ?: return emptyList())
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val line = o.optString("line")
                if (line.isBlank()) return@mapNotNull null
                if (o.optBoolean("skip")) return@mapNotNull leftOut(line)
                val food = FoodInfo.fromJson(o.optJSONObject("food")?.toString()) ?: return@mapNotNull null
                val amount = o.optDouble("amount").takeIf { it.isFinite() && it > 0 } ?: return@mapNotNull null
                val grams = if (o.isNull("unitGrams")) null else o.optDouble("unitGrams").takeIf { it.isFinite() && it > 0 }
                IngredientMatch(line, o.optString("name"), food, amount, Portion(o.optString("unit", "1 serving"), grams))
            }
        }.getOrDefault(emptyList())

        /**
         * The matches that still belong to [lines]. A line that only got a different amount ("1 lb turkey" to
         * "2 lb turkey") keeps its food; one that's gone or became something else doesn't.
         */
        fun follow(matches: List<IngredientMatch>, lines: List<String>): List<IngredientMatch> {
            val exact = matches.filter { it.line in lines }.distinctBy { it.line }
            val taken = exact.mapTo(mutableSetOf()) { it.line }
            val moved = matches.filter { it.line !in lines }.mapNotNull { m ->
                val key = IngredientParser.parse(m.line).name.lowercase()
                val line = lines.firstOrNull { it !in taken && key.isNotBlank() && IngredientParser.parse(it).name.lowercase() == key }
                    ?: return@mapNotNull null
                taken += line
                m.forLine(line)
            }
            return exact + moved
        }
    }
}

/** Working out how much of a food an ingredient line means, and writing a line for a food. */
object FoodAmounts {
    val GRAM = Portion("1 g", 1.0)
    val OUNCE = Portion("1 oz", 28.3495)
    val POUND = Portion("1 lb", 453.592)
    private val leadingOne = Regex("^1\\s+")
    private val gramsInLabel = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:g|grams?|ml)\\b", RegexOption.IGNORE_CASE)
    private val sizes = setOf("small", "medium", "large", "whole", "each", "piece")

    /**
     * A label typed in as "1 cup (55 g)" says what the portion weighs, so the food can then be measured by
     * weight like any other.
     */
    fun withWeight(info: FoodInfo): FoodInfo {
        val p = info.portion
        val n = info.perPortion
        if (info.per100g != null || p.grams != null || n == null) return info
        val g = gramsInLabel.find(p.label)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 } ?: return info
        return info.copy(per100g = n.times(100 / g), portions = listOf(Portion(p.label, g)), portionIndex = 0)
    }

    /** What one teaspoon weighs, from a portion like "1 cup" or "2 Tbsp". */
    private fun teaspoon(info: FoodInfo): Double? = info.portions.firstNotNullOfOrNull { p ->
        val parsed = IngredientParser.parse("${plain(p.label)} x")
        val m = parsed.measure
        if (p.grams == null || m?.kind != MeasureKind.VOLUME) null else p.grams / ((parsed.quantity ?: 1.0) * m.base)
    }

    private fun plain(label: String) = label.replace(Regex("\\s*\\([^)]*\\)"), "").trim()

    private fun same(a: Portion, b: Portion) = a.label.lowercase() == b.label.lowercase()

    /** Every way this food can be measured: its own portions, then cups and spoons, then weights. */
    fun units(info: FoodInfo): List<Portion> {
        val byWeight = info.per100g != null
        val own = if (byWeight) info.portions.filter { it.grams != null } else info.portions
        if (!byWeight) return own
        val spoons = teaspoon(info)?.let { listOf(Portion("1 cup", it * 48), Portion("1 Tbsp", it * 3), Portion("1 tsp", it)) }.orEmpty()
        return (own.filterNot { same(it, GRAM) || it.label == "100 g" } + spoons + listOf(GRAM, OUNCE, POUND))
            .distinctBy { plain(it.label).lowercase().ifBlank { it.label } }
    }

    private val meat = setOf(
        "ground", "beef", "pork", "chicken", "turkey", "lamb", "steak", "roast", "sausage", "shrimp", "salmon", "cod", "tilapia", "brisket",
    )

    /** What a new ingredient starts out measured in: meat by the pound, the rest by its first portion. */
    fun usualUnit(name: String, info: FoodInfo): Portion {
        val words = IngredientTable.words(name)
        val byPound = info.source != FoodInfo.SOURCE_OFF && info.per100g != null && words.any { it in meat } &&
            words.none { it == "broth" || it == "stock" || it == "bouillon" || it == "cooked" || it == "flaxseed" || it == "ginger" }
        return if (byPound) POUND else units(info).first()
    }

    /** "1 medium (3" dia)" is measured in "medium (3" dia)"; "2 Tbsp" is a serving of 2 Tbsp. */
    fun unitName(p: Portion): String =
        if (leadingOne.containsMatchIn(p.label)) p.label.replace(leadingOne, "") else "serving (${p.label})"

    /**
     * How much of [info] the ingredient [line] most likely means. [guess] is how InstaPrep read the line, which
     * knows what an onion or a drained can weighs.
     */
    fun suggest(line: String, guess: CheckedLine?, info: FoodInfo): Pair<Double, Portion> {
        val parsed = IngredientParser.parse(line)
        val q = parsed.quantity?.let { (it + (parsed.quantityMax ?: it)) / 2 }
        val m = parsed.measure
        val units = units(info)
        val byWeight = info.per100g != null
        val container = m == Measure.CAN || m == Measure.JAR || m == Measure.PACKAGE || m == Measure.BAG || m == Measure.BOX
        if (q != null && q > 0 && byWeight && m?.kind == MeasureKind.WEIGHT && guess !is CheckedLine.Counted) return when (m) {
            Measure.LB -> q to POUND
            Measure.OZ -> q to OUNCE
            else -> q * m.base to GRAM
        }
        if (q != null && q > 0 && byWeight && m?.kind == MeasureKind.WEIGHT && guess is CheckedLine.Counted) {
            // The guess has already taken off the bone, or the liquid in a can.
            val plainWeight = abs(guess.grams - q * m.base) < q * m.base * 0.02
            if (plainWeight) return when (m) {
                Measure.LB -> q to POUND
                Measure.OZ -> q to OUNCE
                else -> q * m.base to GRAM
            }
        }
        if (q != null && q > 0 && m?.kind == MeasureKind.VOLUME) teaspoon(info)?.let { tsp ->
            return when (m) {
                Measure.TSP -> q to Portion("1 tsp", tsp)
                Measure.TBSP -> q to Portion("1 Tbsp", tsp * 3)
                else -> q * m.base / 48 to Portion("1 cup", tsp * 48)
            }
        }
        // "12 slider buns" and a food sold by the bun.
        if (q != null && q > 0 && (m == null || (m.kind == MeasureKind.COUNT && !container))) {
            val lineWords = IngredientTable.words(line).toSet()
            units.firstOrNull { u ->
                val name = plain(u.label).replace(leadingOne, "")
                val words = IngredientTable.words(name)
                leadingOne.containsMatchIn(u.label) && words.isNotEmpty() && IngredientParser.measure(name.substringBefore(' '))?.kind.let { it == null || it == MeasureKind.COUNT } &&
                    words.any { it in lineWords }
            }?.let { return q to it }
        }
        if (byWeight && guess is CheckedLine.Counted) return guess.grams.roundToInt().coerceAtLeast(1).toDouble() to GRAM
        // An amount like "2" with a food sold in medium or whole ones.
        if (q != null && q > 0 && m == null) units.firstOrNull { u -> IngredientTable.words(u.label).any { it in sizes } }?.let { return q to it }
        val usual = units.firstOrNull { it.label == info.portion.label } ?: units.first()
        return (if (q != null && q > 0 && m == null) q else 1.0) to usual
    }

    /** A number for a text field or a line: 1.5, 14.5, 680. */
    fun amountText(v: Double): String {
        val s = "%.2f".format(java.util.Locale.US, v)
        return s.trimEnd('0').trimEnd('.').ifEmpty { "0" }
    }

    /** Reads "1.5", "1 1/2" or "1½". */
    fun amount(text: String): Double? {
        val t = IngredientParser.normalize(text).trim()
        return (IngredientParser.parseNumber(t) ?: t.toDoubleOrNull())?.takeIf { it.isFinite() && it > 0 && it < 100_000 }
    }

    private fun kitchen(v: Double): String {
        val pretty = Quantities.format(v)
        val back = IngredientParser.parseNumber(IngredientParser.normalize(pretty))
        return if (back != null && abs(back - v) <= 0.02) pretty else amountText(v)
    }

    /** An ingredient line for a looked-up food: "1½ lb 93% lean ground turkey", "2 cups cottage cheese". */
    fun lineFor(name: String, amount: Double, unit: Portion): String {
        val label = plain(unit.label)
        val parsed = IngredientParser.parse("$label x")
        val count = (parsed.quantity ?: 1.0) * amount
        val measure = parsed.measure
        val number = kitchen(count)
        if (measure != null) return "$number ${if (count > 1) measure.plural else measure.label} $name"
        val noun = label.replace(Regex("^[\\d/.½¼¾⅓⅔⅛\\s]+"), "").trim()
        val nounWords = IngredientTable.words(noun).toSet()
        return when {
            noun.isEmpty() || noun == "whole" || noun == "each" || noun == "serving" && amount == 1.0 -> "$number $name"
            // "1 bun" of "slider bun"
            IngredientTable.words(name).any { it in nounWords } -> "$number $name"
            else -> "$number $noun${if (count > 1 && noun == "serving") "s" else ""} $name"
        }
    }

    private val notAName = setOf("raw", "cooked", "fresh", "frozen", "canned", "dried", "dry", "plain", "all", "whole", "prepared", "regular", "commercial")

    /** "Cheese, cheddar" reads better as "cheddar cheese" in a recipe. */
    fun nameInRecipe(name: String, source: String): String {
        val clean = FoodRecipes.cleanName(name)
        if (source != FoodInfo.SOURCE_USDA || ',' !in clean) return clean
        val parts = clean.split(',').map { it.trim().lowercase() }
        val kind = parts[1].takeIf { ' ' !in it && it !in notAName }
        return listOfNotNull(kind, parts[0]).joinToString(" ")
    }
}
