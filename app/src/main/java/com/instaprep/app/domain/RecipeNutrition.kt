package com.instaprep.app.domain

import com.instaprep.app.data.RecipeEntity
import kotlin.math.roundToInt

/** The numbers a recipe came with, as stored next to an estimate: "505|39|67|10", empty where nothing was listed. */
object ListedNutrition {
    fun encode(n: Nutrients): String =
        listOf(n.calories, n.protein, n.carbs, n.fat).joinToString("|") { it?.toString().orEmpty() }

    fun decode(text: String?): Nutrients? {
        val v = text?.split('|') ?: return null
        fun at(i: Int) = v.getOrNull(i)?.toDoubleOrNull()?.takeIf { it.isFinite() }
        return Nutrients(at(0), at(1), at(2), at(3))
    }
}

/** Swapping a recipe's listed nutrition for the estimate, and back. */
object RecipeNutrition {
    /** What the recipe itself lists, even while an estimate is shown instead. */
    fun listed(r: RecipeEntity): Nutrients =
        ListedNutrition.decode(r.listedNutrition) ?: Nutrients(r.calories, r.protein, r.carbs, r.fat)

    fun matches(r: RecipeEntity): List<IngredientMatch> = IngredientMatch.fromJson(r.ingredientMatches)

    fun canCheck(r: RecipeEntity): Boolean = !r.isFood && r.ingredients.isNotEmpty()

    fun check(table: IngredientTable, r: RecipeEntity): CalorieFinding =
        CalorieCheck.compare(listed(r).calories, CalorieCheck.estimate(table, r.ingredients, r.servings, matches(r)))

    /** A guess isn't exact to the calorie, so it isn't shown or saved as if it were. */
    fun rounded(e: CalorieEstimate): Nutrients = Nutrients(
        calories(e).toDouble(),
        e.perServing.protein?.roundToInt()?.toDouble(),
        e.perServing.carbs?.roundToInt()?.toDouble(),
        e.perServing.fat?.roundToInt()?.toDouble(),
    )

    /** A serving's calories to show or save: to the calorie when every food was picked by you, else about. */
    fun calories(e: CalorieEstimate): Int = if (e.isAllMatched) e.calories.roundToInt() else roundCalories(e.calories)

    fun roundCalories(calories: Double): Int {
        val step = if (calories < 100) 5 else 10
        return (calories / step).roundToInt() * step
    }

    fun withEstimate(r: RecipeEntity, e: CalorieEstimate): RecipeEntity {
        // An estimate already in use keeps up with the ingredients, even while one of them can't be counted.
        if (!e.isComplete && !(r.isEstimated && e.counted.isNotEmpty())) return r
        val n = rounded(e)
        return r.copy(
            calories = n.calories, protein = n.protein, carbs = n.carbs, fat = n.fat,
            listedNutrition = r.listedNutrition ?: ListedNutrition.encode(listed(r)),
        )
    }

    fun withListed(r: RecipeEntity): RecipeEntity {
        val n = ListedNutrition.decode(r.listedNutrition) ?: return r
        return r.copy(calories = n.calories, protein = n.protein, carbs = n.carbs, fat = n.fat, listedNutrition = null)
    }

    /** What a recipe's own estimate is based on, while it's in use. */
    fun estimateMessage(f: CalorieFinding): String {
        val e = f.estimate
        val listed = f.listed?.roundToInt()
        val basis = when {
            e.isAllMatched -> "Added up from the foods you matched."
            e.matched.isNotEmpty() -> "Added up from the ingredients: ${e.matched.size} of ${e.counted.size} matched by you, the rest InstaPrep's guess."
            else -> "These numbers are InstaPrep's estimate from the ingredients."
        }
        val missing = e.unknown.firstOrNull()?.let {
            " Not counted yet: \u201C${short(it.text)}\u201D" + if (e.unknown.size > 1) " and ${e.unknown.size - 1} more." else "."
        }.orEmpty()
        return basis + missing + if (listed != null) " The recipe itself lists $listed calories." else " The recipe itself doesn't list any."
    }

    private fun short(line: String) = line.substringBefore('(').trim().take(60)

    /** What the check found, in a sentence or two. */
    fun message(f: CalorieFinding): String {
        val sum = calories(f.estimate)
        val about = if (f.estimate.isAllMatched) "" else "about "
        val listed = f.listed?.roundToInt()
        val side = f.sideNotCounted?.text?.substringBefore(',')?.substringBefore('(')?.trim()
        return when (f.verdict) {
            CalorieFinding.Verdict.LOOKS_RIGHT -> "Checked: the ingredients add up to $about$sum calories, close to the $listed listed."
            CalorieFinding.Verdict.LISTED_TOO_LOW -> when {
                side != null -> "Lists $listed calories, but that seems to leave out the $side. With that, a serving is $about$sum."
                f.estimate.isComplete -> "Lists $listed calories, but the ingredients add up to $about$sum."
                else -> "Lists $listed calories, but the ingredients add up to at least $sum."
            }
            CalorieFinding.Verdict.LISTED_TOO_HIGH -> "Lists $listed calories, but the ingredients only add up to $about$sum."
            CalorieFinding.Verdict.NOT_LISTED -> "No calories listed. The ingredients add up to $about$sum a serving."
            CalorieFinding.Verdict.CANT_TELL -> {
                val names = f.estimate.unknown.map { "\u201C${short(it.text)}\u201D" }
                val what = names.take(2).joinToString(" or ") + if (names.size > 2) " or ${names.size - 2} more" else ""
                (if (listed == null) "No calories listed, and they can't be worked out: " else "Couldn't check the $listed calories: ") +
                    (if (names.isEmpty()) "the ingredients have no amounts." else "InstaPrep can't count $what. Match it to a food to finish the count.")
            }
        }
    }
}
