package com.instaprep.app.domain

import com.instaprep.app.data.EatenEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity

/** What one person ate on one day, from the meals they checked off. */
data class DayIntake(
    val calories: Double,
    val protein: Double,
    val carbs: Double,
    /** Meals checked off whose recipe has no calorie figure, so the totals are missing them. */
    val unknown: Int,
    val eatenEntryIds: Set<Long>,
    /** Planned meals for the day this person hasn't checked off yet. */
    val stillToEat: List<PlanEntryEntity>,
    /** Calories in the meals still to eat (one portion each), when known. */
    val plannedRemaining: Double,
)

object Intake {
    /**
     * Totals for [memberId] on [date]: each checked-off meal counts the recipe's per-serving numbers
     * times the servings that person ate. [portion] is that person's usual portion (for "still to eat").
     */
    fun forDay(
        date: String,
        memberId: Long,
        portion: Double,
        plan: List<PlanEntryEntity>,
        eaten: List<EatenEntity>,
        recipes: Map<Long, RecipeEntity>,
    ): DayIntake {
        val dayEntries = plan.filter { it.date == date }
        val checks = eaten.filter { it.memberId == memberId }.associateBy { it.planEntryId }
        var cal = 0.0
        var protein = 0.0
        var carbs = 0.0
        var unknown = 0
        val eatenIds = mutableSetOf<Long>()
        val remaining = mutableListOf<PlanEntryEntity>()
        var plannedLeft = 0.0
        for (e in dayEntries) {
            val r = recipes[e.recipeId]
            val check = checks[e.id]
            if (check != null) {
                eatenIds += e.id
                if (r?.calories == null) unknown++ else cal += r.calories * check.servings
                protein += (r?.protein ?: 0.0) * check.servings
                carbs += (r?.carbs ?: 0.0) * check.servings
            } else {
                remaining += e
                plannedLeft += (r?.calories ?: 0.0) * portion
            }
        }
        return DayIntake(cal, protein, carbs, unknown, eatenIds, remaining, plannedLeft)
    }

    /** Amounts offered when a meal is checked off. */
    val servingChoices = listOf(0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0)

    /** "¼", "1", "1½"… for servings eaten. */
    fun servingsLabel(s: Double): String = Quantities.format(s)

    /** "½ serving", "1 serving", "1½ servings". */
    fun servingsText(s: Double): String = "${servingsLabel(s)} serving${if (s > 1.0) "s" else ""}"
}
