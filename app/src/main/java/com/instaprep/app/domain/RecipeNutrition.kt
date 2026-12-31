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

    fun canCheck(r: RecipeEntity): Boolean = !r.isFood && r.ingredients.isNotEmpty()

    fun check(table: IngredientTable, r: RecipeEntity): CalorieFinding =
        CalorieCheck.compare(listed(r).calories, CalorieCheck.estimate(table, r.ingredients, r.servings))

    /** An estimate isn't exact to the calorie, so it isn't shown or saved as if it were. */
    fun rounded(e: CalorieEstimate): Nutrients = Nutrients(
        roundCalories(e.calories).toDouble(),
        e.perServing.protein?.roundToInt()?.toDouble(),
        e.perServing.carbs?.roundToInt()?.toDouble(),
        e.perServing.fat?.roundToInt()?.toDouble(),
    )

    fun roundCalories(calories: Double): Int {
        val step = if (calories < 100) 5 else 10
        return (calories / step).roundToInt() * step
    }

    fun withEstimate(r: RecipeEntity, e: CalorieEstimate): RecipeEntity {
        if (!e.isComplete) return r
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

    /** What the check found, in a sentence or two. */
    fun message(f: CalorieFinding): String {
        val sum = roundCalories(f.estimate.calories)
        val listed = f.listed?.roundToInt()
        val side = f.sideNotCounted?.text?.substringBefore(',')?.substringBefore('(')?.trim()
        return when (f.verdict) {
            CalorieFinding.Verdict.LOOKS_RIGHT -> "Checked: the ingredients add up to about $sum calories, close to the $listed listed."
            CalorieFinding.Verdict.LISTED_TOO_LOW -> when {
                side != null -> "Lists $listed calories, but that seems to leave out the $side. With that, a serving is about $sum."
                f.estimate.isComplete -> "Lists $listed calories, but the ingredients add up to about $sum."
                else -> "Lists $listed calories, but the ingredients add up to at least $sum."
            }
            CalorieFinding.Verdict.LISTED_TOO_HIGH -> "Lists $listed calories, but the ingredients only add up to about $sum."
            CalorieFinding.Verdict.NOT_LISTED -> "No calories listed. The ingredients add up to about $sum a serving."
            CalorieFinding.Verdict.CANT_TELL -> {
                val names = f.estimate.unknown.map { "\u201C${it.text.substringBefore('(').trim().take(60)}\u201D" }
                val what = names.take(2).joinToString(" or ") + if (names.size > 2) " or ${names.size - 2} more" else ""
                (if (listed == null) "No calories listed, and they can't be worked out: " else "Couldn't check the $listed calories: ") +
                    (if (names.isEmpty()) "the ingredients have no amounts." else "InstaPrep can't count $what.")
            }
        }
    }
}
