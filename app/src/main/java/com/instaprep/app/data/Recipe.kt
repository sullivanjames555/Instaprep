package com.instaprep.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One recipe. Nutrition values are per serving.
 * Ingredients and steps are stored one line per item.
 */
@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val sourceUrl: String? = null,
    val sourceName: String? = null,
    val servings: Int = 4,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val calories: Double? = null,
    val protein: Double? = null,
    val carbs: Double? = null,
    val fat: Double? = null,
    val ingredients: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** Plain-text version for sharing with someone else's InstaPrep (or any app). */
fun RecipeEntity.toShareText(): String = buildString {
    appendLine(title)
    sourceUrl?.let { appendLine(it) }
    appendLine()
    appendLine("Serves $servings")
    appendLine()
    appendLine("Ingredients")
    ingredients.forEach { appendLine("- $it") }
    appendLine()
    appendLine("Instructions")
    steps.forEachIndexed { i, s -> appendLine("${i + 1}. $s") }
    if (notes.isNotBlank()) {
        appendLine()
        appendLine("Notes: $notes")
    }
    appendLine()
    append("Shared from InstaPrep")
}
