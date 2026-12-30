package com.instaprep.app.domain

import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity

/**
 * Suggests snacks and desserts that fit the calories a person has left today:
 * their target minus what they've eaten minus the meals still planned (one portion each).
 */
object SnackSuggest {
    /** Calories left once everything planned today is eaten; null without a calorie target. */
    fun caloriesLeft(target: Int?, intake: DayIntake): Double? =
        target?.let { it - intake.calories - intake.plannedRemaining }

    /**
     * Snack and dessert recipes with listed calories that fit in [left] (one serving each),
     * most protein first, then the bigger snack that still fits. Skips ones already planned today.
     */
    fun suggest(recipes: List<RecipeEntity>, left: Double, plannedToday: Set<Long>, limit: Int = 3): List<RecipeEntity> {
        if (left < 60) return emptyList()
        return recipes.asSequence()
            .filter { it.categoryOrDefault == Categories.SNACK || it.categoryOrDefault == Categories.DESSERT }
            // A saved cone or soda from a restaurant isn't a snack you have at home.
            .filter { it.id !in plannedToday && !it.isRestaurant }
            .filter { r -> r.calories != null && r.calories > 0 && r.calories <= left }
            .sortedWith(compareByDescending<RecipeEntity> { it.protein ?: 0.0 }.thenByDescending { it.calories ?: 0.0 })
            .take(limit)
            .toList()
    }
}
