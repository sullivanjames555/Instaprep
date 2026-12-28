package com.instaprep.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Recipe categories, used for filtering and for matching recipes to meal slots. */
object Categories {
    const val BREAKFAST = "Breakfast"
    const val LUNCH = "Lunch"
    const val DINNER = "Dinner"
    const val SNACK = "Snack"
    const val SIDE = "Side"
    const val DESSERT = "Dessert"
    val all = listOf(BREAKFAST, LUNCH, DINNER, SNACK, DESSERT, SIDE)
}

/** Meal slots in the calendar. Stored by [name]. */
enum class Slot(val label: String, val category: String) {
    BREAKFAST("Breakfast", Categories.BREAKFAST),
    LUNCH("Lunch", Categories.LUNCH),
    DINNER("Dinner", Categories.DINNER),
    SNACK("Snack & dessert", Categories.SNACK);

    companion object {
        fun of(name: String): Slot = entries.firstOrNull { it.name == name } ?: DINNER
    }
}

/**
 * One recipe. Nutrition values are per serving and stay null when the source did not provide them.
 * Columns added in schema v2 carry defaults so the 1 -> 2 migration keeps existing rows.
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
    // v2
    val imagePath: String? = null,
    val imageSourceUrl: String? = null,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    val category: String? = null,
    val tags: String? = null,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
    // v4: your own rating, 1 (didn't like it) to 10 (family favorite); null = not rated yet.
    val rating: Int? = null,
) {
    val categoryOrDefault: String get() = category ?: Categories.DINNER
    val tagList: List<String> get() = tags?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
}

/** One meal in the calendar. [date] is ISO yyyy-MM-dd so string order is date order. */
@Entity(tableName = "plan_entries", indices = [Index("date")])
data class PlanEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val slot: String,
    val recipeId: Long,
    val servings: Int,
    val locked: Boolean = false,
    val position: Int = 0,
)

/** A person in the household. [portion] scales servings: 1.0 adult, 0.5 child. */
@Entity(tableName = "household_members")
data class HouseholdMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val portion: Double = 1.0,
    val calorieTarget: Int? = null,
    val proteinTarget: Int? = null,
    val carbTarget: Int? = null,
    /** Comma-separated, as typed: "peanuts, shellfish". Checked against recipes. */
    val allergies: String? = null,
    /** Comma-separated foods this person doesn't like: "mushrooms, coleslaw". */
    val dislikes: String? = null,
)

/** Checked state of a generated grocery line for a given week. */
@Entity(tableName = "grocery_checks", primaryKeys = ["weekStart", "itemKey"])
data class GroceryCheckEntity(
    val weekStart: String,
    val itemKey: String,
    val checked: Boolean,
)

/** An item the user added to a week's grocery list by hand. */
@Entity(tableName = "grocery_extras")
data class GroceryExtraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weekStart: String,
    val text: String,
    val checked: Boolean = false,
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
