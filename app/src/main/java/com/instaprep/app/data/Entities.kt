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
    // v5: what one serving is, as the source states it ("1½ cups", "4 meatballs with sauce").
    val servingSize: String? = null,
    // v6: "food" for simple foods (an apple, a yogurt cup); null for recipes. foodInfo holds the
    // food's source, nutrition per 100 g and portion choices as JSON (see FoodInfo).
    val kind: String? = null,
    val foodInfo: String? = null,
    // v7: set while the numbers above are InstaPrep's estimate from the ingredients. It keeps what the
    // recipe itself listed (see ListedNutrition), so the estimate can be undone.
    val listedNutrition: String? = null,
    // v8: the foods picked for ingredient lines, as JSON (see domain/IngredientMatch.kt).
    val ingredientMatches: String? = null,
) {
    /** The nutrition was worked out from the ingredients, not listed by the source or typed in. */
    val isEstimated: Boolean get() = listedNutrition != null
    val isFood: Boolean get() = kind == "food"

    /** Something from a restaurant's menu, as opposed to food you'd have at home. */
    val isRestaurant: Boolean get() = isFood && foodInfo?.contains("\"source\":\"restaurant\"") == true
    val categoryOrDefault: String get() = category ?: Categories.DINNER

    /** The serving size, or, when the source doesn't give one, the share of the recipe. */
    val servingLabel: String
        get() = servingSize?.takeIf { it.isNotBlank() }
            ?: if (servings <= 1) "the whole recipe" else "1/$servings of the recipe (it makes $servings servings)"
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
    /** v6: logged after the fact ("I just had an apple"), so it isn't put on the grocery list. */
    @ColumnInfo(defaultValue = "0") val unplanned: Boolean = false,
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

/**
 * One person's "I ate this" check on a planned meal. [servings] is how much they ate
 * (their household portion by default), so the day's calories can be tallied.
 */
@Entity(tableName = "eaten_log", primaryKeys = ["planEntryId", "memberId"])
data class EatenEntity(
    val planEntryId: Long,
    /** Household member id; 0 when no household is set up ("Me"). */
    val memberId: Long,
    val servings: Double,
    val eatenAt: Long = System.currentTimeMillis(),
)
