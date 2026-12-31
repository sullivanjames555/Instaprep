package com.instaprep.app.domain

import java.text.Normalizer
import kotlin.math.abs

/** An ingredient the app knows: nutrition per 100 g and what common measures of it weigh, in grams. */
class KnownIngredient(
    val name: String,
    /** Null for things with next to no calories in the amounts recipes use (salt, herbs, water). */
    val per100: Nutrients?,
    private val weights: Map<String, Double>,
    /** Names for the same thing share a row. */
    internal val row: Int = 0,
) {
    internal val words: List<String> = IngredientTable.words(name)

    /** For showing: "93 ground turkey" reads "93% lean ground turkey", "2 milk" reads "2% milk". */
    val label: String
        get() {
            val number = name.substringBefore(' ').toIntOrNull() ?: return name
            return "$number%${if (number >= 70) " lean" else ""} ${name.substringAfter(' ')}"
        }

    operator fun get(key: String): Double? = weights[key]

    /** Grams in one teaspoon. */
    val teaspoon: Double?
        get() = weights["tsp"] ?: weights["tbsp"]?.div(3) ?: weights["cup"]?.div(48)

    /** As a food that can be picked for a recipe, with its usual measures. Null when there's nothing to count. */
    fun toFood(): FoodInfo? {
        if (per100 == null) return null
        val drained = weights["keep"] ?: 1.0
        val portions = listOfNotNull(
            weights["each"]?.let { Portion(if (weights["sm"] != null || weights["lg"] != null) "1 medium" else "1 whole", it) },
            weights["sm"]?.let { Portion("1 small", it) },
            weights["lg"]?.let { Portion("1 large", it) },
            weights["cup"]?.let { Portion("1 cup", it) },
            weights["can"]?.let { Portion(if (drained < 1) "1 can (drained)" else "1 can", it * drained) },
            weights["pkg"]?.let { Portion("1 package", it) },
        ) + listOf("scoop", "slice", "clove", "stalk", "head", "bunch", "stick", "link", "packet")
            .mapNotNull { k -> weights[k]?.let { Portion("1 $k", it) } }
        return FoodInfo(
            source = FoodInfo.SOURCE_BUILT_IN,
            ref = name,
            per100g = per100,
            portions = portions.ifEmpty { listOf(Portion("1 lb", 453.592)) },
        )
    }
}

/** The bundled ingredient list (built by tools/build_ingredients.py, mostly from USDA data). */
class IngredientTable(private val foods: List<KnownIngredient>) {

    val size: Int get() = foods.size

    /** Ingredients whose name has every word of [query] in it, as you type ("chick br" finds chicken breast). */
    fun search(query: String, limit: Int = 12): List<KnownIngredient> {
        val wanted = words(query)
        if (wanted.isEmpty()) return emptyList()
        return foods.asSequence()
            .filter { f -> f.per100 != null && wanted.all { w -> f.words.any { it.startsWith(w) } } }
            .sortedWith(
                compareByDescending<KnownIngredient> { it.words.toSet() == wanted.toSet() }
                    .thenByDescending { it.words.first().startsWith(wanted.first()) }
                    .thenBy { it.words.size }
                    .thenBy { it.row },
            )
            .distinctBy { it.row }
            .take(limit)
            .toList()
    }

    /** Ingredients by the first word of their name, so a lookup doesn't go through the whole list. */
    private val byWord = foods.withIndex().filter { it.value.words.isNotEmpty() }.groupBy { it.value.words.first() }

    /**
     * The ingredient whose name best fits [text]: every word of it has to be there, the name with the most
     * words wins, and the last word counts extra because that's what the thing is ("peanut butter").
     */
    fun find(text: String, mustInclude: Set<String> = emptySet(), implied: String? = null): KnownIngredient? {
        val words = words(text)
        if (words.isEmpty()) return null
        val all = if (implied == null) words.toSet() else words.toSet() + implied
        val best = all.flatMap { byWord[it].orEmpty() }.sortedBy { it.index }.map { it.value }
            .filter { f -> all.containsAll(f.words) && (mustInclude.isEmpty() || f.words.any { it in mustInclude }) }
            .maxByOrNull { f ->
                f.words.size * 2.0 + (if (words.last() in f.words) 3.0 else 0.0) + f.words.count { it in mustInclude } * 0.1 -
                    (if (implied != null && implied !in words && implied in f.words) 0.5 else 0.0)
            } ?: return null
        // "Tomato soup" is not a tomato, and vegan cheese is not cheese.
        val end = words.indexOfLast { it in best.words }
        val different = words.drop(end + 1).any { it in otherThings } || words.any { it in alwaysDifferent && it !in best.words }
        return best.takeUnless { different }
    }

    companion object {
        const val ASSET = "ingredients.txt"

        fun parse(text: String): IngredientTable {
            val foods = mutableListOf<KnownIngredient>()
            for ((row, line) in text.lineSequence().withIndex()) {
                if (line.isBlank() || line.startsWith("#")) continue
                if (line.startsWith("~")) {
                    line.drop(1).split(',').forEach { foods += KnownIngredient(it, null, emptyMap(), row) }
                    continue
                }
                val (names, values, sizes) = line.split('|')
                val v = values.split('/').map { it.toDouble() }
                val per100 = Nutrients(v[0], v[1], v[2], v[3])
                val weights = sizes.split(' ').filter { '=' in it }
                    .associate { it.substringBefore('=') to it.substringAfter('=').toDouble() }
                names.split(',').forEach { foods += KnownIngredient(it, per100, weights, row) }
            }
            return IngredientTable(foods)
        }

        private val otherThings = setOf(
            "soup", "mix", "sauce", "dressing", "powder", "juice", "chip", "crust", "salad", "broth", "stock", "oil",
            "butter", "milk", "flour", "vinegar", "paste", "spread", "jerky", "bar", "cooky", "cake", "syrup", "noodle",
            "tortilla", "bread", "roll", "cracker", "cream", "creamer", "soda", "ale", "pie", "candy", "jello", "liqueur",
            "dip", "glaze", "marinade", "gravy", "jam", "popcorn", "pretzel", "wrapper", "wine", "drink", "burger", "patty", "shake", "smoothie", "pudding", "wafer", "filling",
        )
        private val alwaysDifferent = setOf("vegan", "sugarfree", "imitation")

        /** Different ways of writing the same thing, evened out before the words are compared. */
        private val spellings: List<Pair<Regex, String>> = listOf(
            "['’`]" to "",
            "\\b(\\d{2})\\s*/\\s*\\d{1,2}\\b" to "$1%",
            "\\b(non-?\\s?fat|fat[- ]free|0%)" to " fatfree ",
            "\\b(low[- ]?fat|reduced[- ]fat|lite|light)\\b" to " light ",
            "\\bsugar[- ]free\\b" to " sugarfree ",
            "\\bno[- ]sugar[- ]added\\b" to " unsweetened ",
            "\\b(dairy[- ]free|plant[- ]based|meatless|vegan|(vegetarian|veggie)(?= (ground|crumbles|sausage|bacon|burger|chicken|beef|meat)))\\b" to " vegan ",
            "\\b(gluten[- ]free|salt[- ]free|no[- ]salt[- ]added|low[- ]sodium|reduced[- ]sodium|low[- ]salt|unsalted|salted)\\b" to " ",
            "\\bhalf[\\s-]*(and|&|n)[\\s-]*half\\b" to " halfandhalf ",
            "\\b(bar-?b-?q(ue)?|barbe[cq]ue)\\b" to " bbq ",
            "\\bbreadcrumbs?\\b" to " bread crumb ",
            "\\bchil(i|li|ies|lies|e|es|is)\\b" to " chile ",
            "\\byoghurts?\\b" to " yogurt ",
            "\\bcatsup\\b" to " ketchup ",
            "\\bparm\\b" to " parmesan ",
            "\\bevoo\\b" to " olive oil ",
            "\\bveggies?\\b" to " vegetable ",
        ).map { (from, to) -> Regex(from) to to }
        private val percent = Regex("\\b(\\d{2,3})\\s*%")
        private val accents = Regex("\\p{Mn}+")
        private val splitter = Regex("[^a-z0-9]+")

        /** "93/7 Lean Ground Turkey" becomes [93, ground, turkey]. */
        fun words(text: String): List<String> {
            var t = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(accents, "")
            for ((from, to) in spellings) t = t.replace(from, to)
            var hasPercent = false
            t = t.replace(percent) { m ->
                val p = m.groupValues[1].toInt()
                if (p < 70) return@replace " "
                hasPercent = true
                // Meat comes in a few usual grades.
                when {
                    p < 83 -> " 80 "
                    p < 89 -> " 85 "
                    p < 92 -> " 90 "
                    p < 97 -> " 93 "
                    else -> " 99 "
                }
            }
            return t.split(splitter).filter { it.isNotEmpty() && !(hasPercent && it == "lean") }.map(::singular)
        }

        private fun singular(w: String): String = when {
            w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
            w.endsWith("oes") || w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") -> w.dropLast(2)
            w == "leaves" -> "leaf"
            w == "loaves" -> "loaf"
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") -> w.dropLast(1)
            else -> w
        }
    }
}

/** What the check made of one ingredient line. */
sealed class CheckedLine {
    abstract val text: String

    /** What this line adds to the whole recipe; null when it isn't counted. */
    open val nutrients: Nutrients? get() = null

    /** Counted with the food you picked for it. */
    data class Matched(override val text: String, val match: IngredientMatch) : CheckedLine() {
        override val nutrients: Nutrients get() = match.nutrients
    }

    /** Counted with InstaPrep's guess. */
    data class Counted(override val text: String, val food: KnownIngredient, val grams: Double) : CheckedLine() {
        override val nutrients: Nutrients get() = food.per100!!.times(grams / 100)
    }

    /** Salt, herbs, headings: nothing to count. */
    data class Nothing(override val text: String) : CheckedLine()

    /** Left out on purpose, the way recipe sites do: [why] says "optional" or "no amount given". */
    data class LeftOut(override val text: String, val why: String) : CheckedLine()

    /** The app doesn't know this one, so the total is only part of the recipe. */
    data class Unknown(override val text: String, val why: String) : CheckedLine()
}

/** What a recipe's ingredients add up to. */
data class CalorieEstimate(
    /** For each ingredient line, how it was read; "1 egg + 2 egg whites" is two readings. */
    val perLine: List<List<CheckedLine>>,
    val servings: Int,
) {
    val lines: List<CheckedLine> = perLine.flatten()
    val counted: List<CheckedLine> = lines.filter { it.nutrients != null }
    val matched: List<CheckedLine.Matched> = lines.filterIsInstance<CheckedLine.Matched>()
    val unknown: List<CheckedLine.Unknown> = lines.filterIsInstance<CheckedLine.Unknown>()
    val leftOut: List<CheckedLine.LeftOut> = lines.filterIsInstance<CheckedLine.LeftOut>()

    /** Every ingredient that matters was counted. */
    val isComplete: Boolean get() = counted.isNotEmpty() && unknown.isEmpty()

    /** Nothing in the total is a guess: you picked the food for every line that counts. */
    val isAllMatched: Boolean get() = isComplete && matched.size == counted.size

    /** The whole recipe. */
    val total: Nutrients = counted.mapNotNull { it.nutrients }.let { all ->
        fun sum(pick: (Nutrients) -> Double?) = all.sumOf { pick(it) ?: 0.0 }
        Nutrients(sum { it.calories }, sum { it.protein }, sum { it.carbs }, sum { it.fat })
    }

    val perServing: Nutrients = counted.mapNotNull { it.nutrients }.let { all ->
        fun sum(pick: (Nutrients) -> Double?) = all.sumOf { pick(it) ?: 0.0 } / servings.coerceAtLeast(1)
        Nutrients(sum { it.calories }, sum { it.protein }, sum { it.carbs }, sum { it.fat })
    }
    val calories: Double get() = perServing.calories ?: 0.0
}

/** How a recipe's listed calories compare with its ingredients. */
data class CalorieFinding(
    val verdict: Verdict,
    val listed: Double?,
    val estimate: CalorieEstimate,
    /** The bun, rice or pasta the listed number seems to leave out: without it, it fits. */
    val sideNotCounted: CheckedLine? = null,
) {
    enum class Verdict {
        /** The listed calories agree with the ingredients. */
        LOOKS_RIGHT,

        /** The ingredients add up to clearly more, or clearly less, than what's listed. */
        LISTED_TOO_LOW,
        LISTED_TOO_HIGH,

        /** Nothing listed; there is an estimate. */
        NOT_LISTED,

        /** Some ingredients aren't known, so there's no fair comparison. */
        CANT_TELL,
    }

    val looksOff: Boolean get() = verdict == Verdict.LISTED_TOO_LOW || verdict == Verdict.LISTED_TOO_HIGH
}

object CalorieCheck {

    /** Adds up [ingredients]: with the food you matched to a line where there is one, otherwise with a guess. */
    fun estimate(
        table: IngredientTable,
        ingredients: List<String>,
        servings: Int,
        matches: List<IngredientMatch> = emptyList(),
    ): CalorieEstimate {
        val byLine = matches.associateBy { it.line }
        return CalorieEstimate(
            ingredients.filter { it.isNotBlank() }.map { line ->
                val m = byLine[line]
                when {
                    m == null -> checkAll(table, line)
                    m.isLeftOut -> listOf(CheckedLine.LeftOut(line, "you left it out"))
                    else -> listOf(CheckedLine.Matched(line, m))
                }
            },
            servings.coerceAtLeast(1),
        )
    }

    private val twoThings = Regex("^(.*[A-Za-z]{3}.*?)\\s+(?:\\+|plus|and|&)\\s+(\\d.*)$", RegexOption.IGNORE_CASE)

    /** "1 egg + 2 egg whites" is two ingredients; "1 cup plus 2 tablespoons flour" is one. */
    private fun checkAll(table: IngredientTable, line: String): List<CheckedLine> {
        twoThings.find(IngredientParser.normalize(line))?.takeIf { it.groupValues[1].count { c -> c == '(' } == it.groupValues[1].count { c -> c == ')' } }?.let { m ->
            val both = listOf(check(table, m.groupValues[1]), check(table, m.groupValues[2]))
            if (both.all { it is CheckedLine.Counted || it is CheckedLine.Nothing }) return both
        }
        return listOf(check(table, line))
    }

    /** How far off a listed number may be before it's worth mentioning. Home cooking isn't more exact than this. */
    fun allowance(listed: Double): Double = maxOf(75.0, listed * 0.25)

    fun compare(listed: Double?, estimate: CalorieEstimate): CalorieFinding {
        val sum = estimate.calories
        if (listed == null || listed <= 0) {
            val v = if (estimate.isComplete) CalorieFinding.Verdict.NOT_LISTED else CalorieFinding.Verdict.CANT_TELL
            return CalorieFinding(v, null, estimate)
        }
        val room = allowance(listed)
        return when {
            // Even without the unknown ingredients it's already over.
            sum - listed > room ->
                CalorieFinding(CalorieFinding.Verdict.LISTED_TOO_LOW, listed, estimate, sideLeftOut(listed, estimate))
            !estimate.isComplete -> CalorieFinding(CalorieFinding.Verdict.CANT_TELL, listed, estimate)
            listed - sum > room -> CalorieFinding(CalorieFinding.Verdict.LISTED_TOO_HIGH, listed, estimate)
            else -> CalorieFinding(CalorieFinding.Verdict.LOOKS_RIGHT, listed, estimate)
        }
    }

    private val side = Regex("\\b(?:for|to) serv(?:e|ing)\\b|\\bserve[ds]? with\\b", RegexOption.IGNORE_CASE)
    private val sideFoods = setOf("bun", "roll", "bread", "tortilla", "shell", "pita", "naan", "flatbread")

    private fun sideLeftOut(listed: Double, estimate: CalorieEstimate): CheckedLine? = estimate.counted
        .filter { l ->
            val name = when (l) {
                is CheckedLine.Counted -> l.food.words
                is CheckedLine.Matched -> IngredientTable.words(l.match.name)
                else -> emptyList()
            }
            side.containsMatchIn(l.text) || name.lastOrNull() in sideFoods
        }
        .map { it to abs(estimate.calories - (it.nutrients?.calories ?: 0.0) / estimate.servings - listed) }
        .filter { (_, gap) -> gap <= maxOf(50.0, listed * 0.2) }
        .minByOrNull { it.second }?.first

    /**
     * Calories worked out from the listed protein, carbs and fat (4, 4 and 9 per gram) when they clearly
     * don't fit the listed calories; null when they do, or when one of them is missing.
     */
    fun macroMismatch(calories: Double?, protein: Double?, carbs: Double?, fat: Double?): Double? {
        if (calories == null || protein == null || carbs == null || fat == null) return null
        val sum = protein * 4 + carbs * 4 + fat * 9
        return sum.takeIf { abs(it - calories) > maxOf(80.0, calories * 0.25) }
    }

    // ----- One ingredient line -----

    private const val NUM = "(?:\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+(?:\\.\\d+)?|\\.\\d+)"
    private const val WEIGHT = "(oz|ounces?|g|grams?|gr|kg|kilograms?|lbs?|pounds?)"
    private val bullet = Regex("^[-–•*▢□\\s]+")
    private val label = Regex("^[A-Za-z][A-Za-z &]{1,30}:\\s*")
    private val leadIn = Regex("^(?:about|approximately|approx\\.?|roughly|around|scant|heaping|generous|up to)\\s+", RegexOption.IGNORE_CASE)
    private val juiceOf = Regex("^(?:the\\s+)?(?:freshly\\s+squeezed\\s+)?(juice|zest)(?:\\s+and\\s+zest)?\\s+(?:of|from)\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val quantity = Regex("^($NUM)(?:\\s*(?:-|–|—|to|or)\\s*($NUM)(?!\\s*[-\\s]?\\s*$WEIGHT\\b\\.?\\s+(?:can|jar|package|pkg|bag|box|container|tub)))?\\s*")
    private val multiplied = Regex("^[x×]\\s*(?=\\d)")
    private val size = Regex("^\\(?\\s*($NUM)(?:\\s*(?:-|–|to)\\s*($NUM))?[\\s-]*(?:fl\\.?\\s*)?$WEIGHT\\b\\.?\\)?[\\s,-]*", RegexOption.IGNORE_CASE)
    private val weightInside = Regex("($NUM)(?:\\s*(?:-|–|to)\\s*($NUM))?[\\s-]*(?:fl\\.?\\s*)?$WEIGHT\\b", RegexOption.IGNORE_CASE)
    private val more = Regex("^(?:plus|\\+|and|&)\\s+($NUM)\\s*([A-Za-z]+)\\.?\\s+", RegexOption.IGNORE_CASE)
    private val parens = Regex("\\(([^)]*)\\)")
    private val nameEnds = Regex("\\s(?:with|for|such as|like|from|cut|at|plus|about|to|until|if|in (?:oil|water|adobo|juice|brine))\\b.*$", RegexOption.IGNORE_CASE)
    private val either = Regex("\\s+(?:and/or|or)\\s+|(?<=[A-Za-z])/(?=[A-Za-z])", RegexOption.IGNORE_CASE)
    private val optional = Regex("\\boptional\\b|\\bif desired\\b|\\bif you like\\b", RegexOption.IGNORE_CASE)
    private val heading = Regex("^(?:for (?:the|serving)\\b.*|.*:)$", RegexOption.IGNORE_CASE)
    private val alreadyCooked = Regex("\\b(?:pre-?)?cooked\\b(?!\\s+(?:according|per|to|al dente|as directed))", RegexOption.IGNORE_CASE)
    /** "7-inch tortillas": a size, not an amount. */
    private val inches = Regex("^($NUM)\\s*(?:-|–)?\\s*(?:inch(?:es)?\\b|in\\.|\"|”)-?\\s*", RegexOption.IGNORE_CASE)
    private val fromPackage = Regex("\\bfrom\\b|\\bpackage\\b|\\bpkg\\b", RegexOption.IGNORE_CASE)
    private val onePiece = Regex("^(?:piece|knob|chunk|nub|stick|slice)\\b", RegexOption.IGNORE_CASE)
    private val meatGrade = Regex("(\\d{2})\\s*(?:%|/\\s*\\d{1,2}\\b)")
    private val zestOnly = Regex("\\bzest(?:ed)?\\b", RegexOption.IGNORE_CASE)
    private val juiced = Regex("\\bjuiced?\\b", RegexOption.IGNORE_CASE)
    private val numberWords = mapOf(
        "a" to "1", "an" to "1", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6",
        "eight" to "8", "ten" to "10", "twelve" to "12", "half" to "1/2",
    )
    private val sizeWords = mapOf(
        "small" to "sm", "medium" to "each", "medium-large" to "lg", "large" to "lg", "lg" to "lg", "extra-large" to "lg", "jumbo" to "lg",
        "extra" to null, "big" to "lg", "heaping" to null, "level" to null, "packed" to null, "scant" to null,
        "full" to null, "lightly" to null, "thin" to null, "thick" to null, "heaped" to null, "rounded" to null,
    )
    private val drainedContainers = setOf("can", "jar", "tin")
    private val containers = setOf(
        "can", "jar", "tin", "package", "pkg", "packet", "envelope", "bag", "box", "container", "tub", "carton", "block",
        "bottle", "tube", "pouch", "brick", "loaf", "pack",
    )
    private val otherUnits = setOf("handful", "leaf", "ball", "sheet", "rack", "fillet", "piece", "strip", "cube", "wedge", "envelope")
    private val barely = setOf("dash", "pinch", "sprinkle", "splash", "drizzle", "sprig", "knob", "shake", "spritz", "squeeze")

    private fun number(a: String, b: String): Double? {
        val low = IngredientParser.parseNumber(a) ?: return null
        val high = b.takeIf { it.isNotBlank() }?.let { IngredientParser.parseNumber(it) } ?: return low
        return (low + high) / 2
    }

    private fun grams(amount: Double, unit: String): Double = amount * when (unit.lowercase().first()) {
        'o' -> 28.35
        'k' -> 1000.0
        'l', 'p' -> 453.6
        else -> 1.0
    }

    private fun unit(word: String): String = word.lowercase().trimEnd('.', ',').let { w ->
        when {
            w == "leaves" -> "leaf"
            w == "loaves" -> "loaf"
            w.length > 3 && w.endsWith("xes") -> w.dropLast(2)
            w.length > 3 && w.endsWith("s") -> w.dropLast(1)
            else -> w
        }
    }

    fun check(table: IngredientTable, line: String): CheckedLine {
        var text = IngredientParser.normalize(line).replace('⁄', '/').replace(bullet, "").trim()
        if (heading.matches(text) && !text.first().isDigit()) return CheckedLine.Nothing(line)
        if (optional.containsMatchIn(text)) return CheckedLine.LeftOut(line, "optional")
        text = text.replace(label, "").replace(leadIn, "")
        juiceOf.find(text)?.let { text = "${it.groupValues[2]} ${it.groupValues[1].lowercase()}" }
        val firstWord = text.substringBefore(' ')
        numberWords[firstWord.lowercase()]?.let { n ->
            text = "$n ${text.drop(firstWord.length + 1).replace(Regex("^(?:of\\s+)?(?:an?\\s+)(?!or)"), "")}"
        }

        if (zestOnly.containsMatchIn(text) && !juiced.containsMatchIn(text)) return CheckedLine.Nothing(line)

        var wide: Double? = null
        inches.find(text)?.let { m ->
            wide = IngredientParser.parseNumber(m.groupValues[1])
            text = text.substring(m.range.last + 1)
            if (onePiece.containsMatchIn(text)) text = "1 $text"
            else if (text.firstOrNull()?.isDigit() != true) return if (known(table, text)?.per100 == null) CheckedLine.Nothing(line) else CheckedLine.Unknown(line, "no amount given")
        }
        val q = quantity.find(text)
        if (q == null) {
            // "Salt and pepper to taste", "shredded cheese for topping"
            val food = known(table, text)
            return if (food != null && food.per100 == null) CheckedLine.Nothing(line) else CheckedLine.LeftOut(line, "no amount given")
        }
        var amount = number(q.groupValues[1], q.groupValues[2]) ?: return CheckedLine.Unknown(line, "amount not clear")
        text = text.substring(q.range.last + 1).replace(multiplied, "").removePrefix("-").replace(Regex("^(?:of\\s+)?an?\\s+"), "")

        inches.find(text)?.let { m ->
            wide = IngredientParser.parseNumber(m.groupValues[1])
            text = text.substring(m.range.last + 1)
        }
        // "2 (15 oz) cans", "1 15-ounce can": the weight of each one.
        var eachGrams: Double? = null
        size.find(text)?.let { m ->
            eachGrams = number(m.groupValues[1], m.groupValues[2])?.let { grams(it, m.groupValues[3]) }
            text = text.substring(m.range.last + 1)
        }

        var sizeKey: String? = null
        var measure: Measure? = null
        var word: String? = null
        while (true) {
            val first = text.substringBefore(' ').lowercase().trimEnd(',')
            if (first !in sizeWords || ' ' !in text) break
            sizeKey = sizeWords[first] ?: sizeKey
            text = text.substringAfter(' ').trim()
        }
        val candidate = text.substringBefore(' ')
        val found = if (candidate == "T") Measure.TBSP else IngredientParser.measure(candidate)
        when {
            Regex("^fl(uid|\\.)?\\s*o(z|unces?)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> {
                measure = Measure.FL_OZ
                text = text.split(Regex("\\s+"), limit = 3).drop(2).joinToString("")
            }
            found != null && ' ' in text -> {
                measure = found
                word = unit(candidate)
                text = text.substringAfter(' ').trim()
            }
            ' ' in text && unit(candidate).let { it in containers || it in otherUnits || it in barely } -> {
                word = unit(candidate)
                text = text.substringAfter(' ').trim()
            }
        }
        // "1 cup plus 2 tablespoons"
        if (measure != null && measure.kind == MeasureKind.VOLUME) more.find(text)?.let { m ->
            val extra = IngredientParser.measure(m.groupValues[2])
            val n = IngredientParser.parseNumber(m.groupValues[1])
            if (extra?.kind == MeasureKind.VOLUME && n != null) {
                amount += n * extra.base / measure!!.base
                text = text.substring(m.range.last + 1)
            }
        }
        // "15 oz can black beans"
        var container = word?.takeIf { it in containers }
        if (measure?.kind == MeasureKind.WEIGHT) unit(text.substringBefore(' ')).takeIf { it in containers && ' ' in text }?.let {
            container = it
            text = text.substringAfter(' ')
        }
        text = text.removePrefix("of ").trim()

        val volume = measure?.kind == MeasureKind.VOLUME
        val teaspoons = if (volume) amount * measure!!.base else null
        val food = known(table, text, cups = volume && teaspoons!! >= 12)
        // A 6-inch tortilla is a small one, a 10-inch one is large.
        if (sizeKey == null && food?.get("sm") != null) wide?.let { sizeKey = if (it <= 7) "sm" else if (it >= 10) "lg" else null }
        val little = word in barely || (teaspoons != null && teaspoons <= 3.0) ||
            (measure?.kind == MeasureKind.WEIGHT && amount * measure!!.base <= 15)
        if (food == null) {
            return if (little) CheckedLine.LeftOut(line, "small amount") else CheckedLine.Unknown(line, "not in the app's ingredient list")
        }
        if (food.per100 == null || word in barely) return CheckedLine.Nothing(line)

        // A weight in brackets: "2 cups (240 g)", "2 cans black beans (15 oz each)", "4 chicken breasts (2 lb)"
        val inside = parens.findAll(text).map { it.groupValues[1] }.filterNot { fromPackage.containsMatchIn(it) }
            .firstNotNullOfOrNull { p -> weightInside.find(p)?.let { it to p } }
        if (inside != null && eachGrams == null && measure?.kind != MeasureKind.WEIGHT) {
            val (m, p) = inside
            val g = number(m.groupValues[1], m.groupValues[2])?.let { grams(it, m.groupValues[3]) } ?: 0.0
            val usual = food[sizeKey ?: "each"] ?: food["each"]
            val perItem = "each" in p.lowercase() || container != null ||
                (!volume && usual != null && g / amount < usual * 0.35)
            eachGrams = if (perItem) g else g / amount
        }

        val lower = line.lowercase()
        val byWeight: Double? = when {
            measure?.kind == MeasureKind.WEIGHT -> amount * measure!!.base
            eachGrams != null -> amount * eachGrams!!
            else -> null
        }
        var total: Double? = if (byWeight != null) {
            // The printed weight of a can includes the liquid; a weight on the bone includes the bone.
            val inCan = container in drainedContainers || (container == null && "drained" in lower && food["keep"] != null)
            val boneless = "boneless" in lower
            byWeight * (if (inCan) food["keep"] ?: 1.0 else 1.0) *
                (if (!boneless && Regex("bone[- ]in").containsMatchIn(lower)) food["bone"] ?: 1.0 else 1.0) *
                (if (!boneless) food["yield"] ?: 1.0 else 1.0)
        } else if (volume) {
            food.teaspoon?.times(teaspoons!!)
        } else {
            val one = when {
                word == "handful" -> food["cup"]?.div(2)
                container != null -> food[container!!] ?: when (container) {
                    in drainedContainers, "container", "tub", "carton", "bottle", "tube" -> food["can"] ?: food["pkg"] ?: food["each"]
                    "envelope", "packet" -> food["packet"] ?: food["pkg"]
                    else -> food["pkg"] ?: food["bag"] ?: food["packet"] ?: food["can"] ?: food["each"]
                }?.let { if (container in drainedContainers) it * (food["keep"] ?: 1.0) else it }
                word != null && word !in setOf("fillet", "piece", "strip") -> food[word!!] ?: food["each"].takeIf { word in food.words }
                else -> bySize(food, sizeKey)
            }
            one?.times(amount)
        }
        if (container in drainedContainers && byWeight == null && food[container!!] != null) {
            total = food[container!!]!! * (food["keep"] ?: 1.0) * amount
        }
        // Most of the oil in the pan stays there.
        if (total != null && total > 100 && Regex("for (?:deep[- ]?)?frying").containsMatchIn(lower)) total *= 0.12
        return if (total == null || total <= 0) {
            if (little) CheckedLine.LeftOut(line, "small amount") else CheckedLine.Unknown(line, "amount not clear")
        } else {
            CheckedLine.Counted(line, food, total)
        }
    }

    private fun bySize(food: KnownIngredient, key: String?): Double? {
        val each = food["each"]
        return when (key) {
            "sm" -> food["sm"] ?: each?.times(0.7)
            "lg" -> food["lg"] ?: each?.times(1.3)
            else -> each
        }
    }

    /** Finds the ingredient [text] is about: "boneless, skinless chicken breasts (about 2)", "butter or olive oil". */
    private fun known(table: IngredientTable, text: String, cups: Boolean = false): KnownIngredient? {
        val plain = text.replace(parens, " ").replace(Regex("\\s+"), " ").trim()
        // Cooked meat and rice weigh and count differently; a cup of chicken is always cooked chicken.
        val cooked = alreadyCooked.containsMatchIn(text) && !Regex("\\buncooked\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
            (cups && Regex("\\b(chicken|turkey)\\b", RegexOption.IGNORE_CASE).containsMatchIn(plain) && !Regex("\\bground\\b", RegexOption.IGNORE_CASE).containsMatchIn(plain))
        val implied = if (cooked) "cooked" else null
        for (part in listOf(plain.substringBefore(','), plain.replace(',', ' '))) {
            val name = part.replace(nameEnds, " ").trim()
            if (name.equals("peppers", ignoreCase = true)) return table.find("bell pepper")
            val choices = name.split(either)
            // "ground beef (93% lean)"
            val grade = if (Regex("\\bground\\b", RegexOption.IGNORE_CASE).containsMatchIn(name)) meatGrade.find(text)?.groupValues?.get(1)?.let { "$it% " }.orEmpty() else ""
            val left = if (meatGrade.containsMatchIn(choices.first())) choices.first() else grade + choices.first()
            val first = table.find(left, implied = implied)
            if (choices.size > 1) {
                // "chicken or vegetable broth" is chicken broth, but "ground turkey or beef" is ground turkey.
                val leftWords = IngredientTable.words(left)
                val whole = table.find(choices.joinToString(" "), leftWords.toSet(), implied)
                val firstSize = first?.words?.count { it != implied } ?: 0
                val leftIsEnough = first != null && firstSize > 1 && leftWords.last() in first.words
                if (whole != null && !leftIsEnough && whole.words.count { it != implied } > firstSize) return whole
            }
            if (first != null) return first
            if (choices.size > 1) table.find(choices.last(), implied = implied)?.let { return it }
        }
        return null
    }
}
