package com.instaprep.app.domain

import com.instaprep.app.data.Categories
import com.instaprep.app.data.RecipeEntity
import org.json.JSONArray
import org.json.JSONObject

/** Nutrition numbers; per 100 g or per portion depending on where they're used. */
data class Nutrients(
    val calories: Double?,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val fiber: Double? = null,
    val sugar: Double? = null,
    /** Milligrams. Only restaurant menus fill this in. */
    val sodium: Double? = null,
) {
    fun times(f: Double) = Nutrients(
        calories?.times(f), protein?.times(f), carbs?.times(f), fat?.times(f), fiber?.times(f), sugar?.times(f),
        sodium?.times(f),
    )
}

/** A way to measure a food: "1 medium (3" dia)" weighing 182 g. Grams are unknown for hand-entered foods. */
data class Portion(val label: String, val grams: Double?)

/**
 * A simple food (an apple, a yogurt cup, a protein bar), stored as a recipe with kind = "food"
 * so planning, check-offs, tallies, ratings and the grocery list all work the same way.
 * Nutrition is kept per 100 g when the source gives it, so any of the [portions] can be chosen;
 * hand-entered foods keep [perPortion] for their single portion instead.
 */
data class FoodInfo(
    val source: String,
    val ref: String? = null,
    val brand: String? = null,
    val per100g: Nutrients? = null,
    val perPortion: Nutrients? = null,
    val portions: List<Portion>,
    val portionIndex: Int = 0,
    /** Where the numbers come from, when it isn't worked out from [ref] (restaurants). */
    val url: String? = null,
) {
    val portion: Portion get() = portions.getOrElse(portionIndex) { portions.first() }

    /** Nutrition for one of [portions] (the chosen one by default). */
    fun nutrientsFor(p: Portion = portion): Nutrients? = when {
        per100g != null && p.grams != null -> per100g.times(p.grams / 100.0)
        else -> perPortion
    }

    val sourceLabel: String
        get() = when (source) {
            SOURCE_USDA -> "USDA FoodData Central"
            SOURCE_OFF -> "Open Food Facts"
            SOURCE_RESTAURANT -> "the restaurant's own nutrition info"
            SOURCE_BUILT_IN -> "InstaPrep's ingredient list (mostly USDA averages)"
            else -> "Entered by hand"
        }

    fun toJson(): String = JSONObject()
        .put("source", source).put("ref", ref ?: JSONObject.NULL).put("brand", brand ?: JSONObject.NULL)
        .put("per100g", per100g?.let { nutrientsJson(it) } ?: JSONObject.NULL)
        .put("perPortion", perPortion?.let { nutrientsJson(it) } ?: JSONObject.NULL)
        .put("portions", JSONArray(portions.map { JSONObject().put("label", it.label).put("grams", it.grams ?: JSONObject.NULL) }))
        .put("portionIndex", portionIndex)
        .put("url", url ?: JSONObject.NULL)
        .toString()

    companion object {
        const val KIND = "food"
        const val SOURCE_USDA = "usda"
        const val SOURCE_OFF = "off"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_RESTAURANT = "restaurant"
        /** The list the calorie check uses (tools/ingredients.txt). */
        const val SOURCE_BUILT_IN = "ingredient"

        fun fromJson(json: String?): FoodInfo? = runCatching {
            val o = JSONObject(json ?: return null)
            val portions = o.optJSONArray("portions")?.let { a ->
                (0 until a.length()).map { i ->
                    val p = a.getJSONObject(i)
                    Portion(p.optString("label"), if (p.isNull("grams")) null else p.optDouble("grams"))
                }
            }.orEmpty().ifEmpty { listOf(Portion("1 serving", null)) }
            FoodInfo(
                source = o.optString("source", SOURCE_MANUAL),
                ref = o.optString("ref").takeUnless { o.isNull("ref") || it.isBlank() },
                brand = o.optString("brand").takeUnless { o.isNull("brand") || it.isBlank() },
                per100g = o.optJSONObject("per100g")?.let { nutrientsFrom(it) },
                perPortion = o.optJSONObject("perPortion")?.let { nutrientsFrom(it) },
                portions = portions,
                portionIndex = o.optInt("portionIndex").coerceIn(0, portions.size - 1),
                url = o.optString("url").takeIf { !o.isNull("url") && it.startsWith("https://") },
            )
        }.getOrNull()

        private fun nutrientsJson(n: Nutrients) = JSONObject()
            .put("calories", n.calories ?: JSONObject.NULL).put("protein", n.protein ?: JSONObject.NULL)
            .put("carbs", n.carbs ?: JSONObject.NULL).put("fat", n.fat ?: JSONObject.NULL)
            .put("fiber", n.fiber ?: JSONObject.NULL).put("sugar", n.sugar ?: JSONObject.NULL)
            .put("sodium", n.sodium ?: JSONObject.NULL)

        private fun nutrientsFrom(o: JSONObject): Nutrients {
            fun d(k: String) = if (!o.has(k) || o.isNull(k)) null else o.optDouble(k).takeUnless { it.isNaN() }
            return Nutrients(d("calories"), d("protein"), d("carbs"), d("fat"), d("fiber"), d("sugar"), d("sodium"))
        }
    }
}

/** Builds and updates the recipe row that stores a food. */
object FoodRecipes {
    /** "Apples, raw, with skin (Includes …)" → "Apples, raw, with skin". */
    fun cleanName(name: String): String =
        name.replace(Regex("\\s*\\((Includes|includes)[^)]*\\)"), "").trim().ifBlank { name.trim() }

    /** What goes on the grocery list: "Apples, raw" → "apple", a brand item keeps its name. */
    fun groceryName(name: String, source: String): String {
        if (source != FoodInfo.SOURCE_USDA) return name.trim()
        val first = cleanName(name).substringBefore(',').trim().lowercase()
        return when {
            first.endsWith("ies") && first.length > 4 -> first.dropLast(3) + "y"
            first.endsWith("oes") -> first.dropLast(2)
            first.endsWith("s") && !first.endsWith("ss") && first.length > 3 -> first.dropLast(1)
            else -> first
        }
    }

    /** "1 medium (3" dia)" + "apple" → "1 medium apple"; "1 bar" + "granola bar" → "1 granola bar". */
    fun groceryLine(portion: Portion, name: String): String {
        val label = portion.label.replace(Regex("\\s*\\([^)]*\\)"), "").replace("\"", "").trim()
        val first = label.firstOrNull() ?: return "1 $name"
        if (!first.isDigit() && first !in "½¼¾") return "1 $name ($label)"
        // Don't repeat the noun when the portion is the item itself.
        val lastOfLabel = FoodSearch.stem(label.substringAfterLast(' ').lowercase())
        val lastOfName = FoodSearch.stem(name.substringAfterLast(' ').lowercase())
        val amount = if (' ' in label && lastOfLabel == lastOfName) label.substringBeforeLast(' ') else label
        return "$amount $name"
    }

    fun portionText(p: Portion): String = buildString {
        append(p.label)
        if (p.grams != null && !p.label.contains("${p.grams.toInt()} g")) append(" (${Quantities.format(p.grams)} g)")
    }

    fun sourceUrl(info: FoodInfo): String? = when (info.source) {
        FoodInfo.SOURCE_USDA -> info.ref?.let { "https://fdc.nal.usda.gov/food-details/$it/nutrients" }
        FoodInfo.SOURCE_OFF -> info.ref?.let { "https://world.openfoodfacts.org/product/$it" }
        else -> info.url
    }

    /** A new food recipe, or [existing] updated (keeping its id, photo, rating, favorite and category). */
    fun toRecipe(name: String, info: FoodInfo, category: String? = null, existing: RecipeEntity? = null): RecipeEntity {
        val n = info.nutrientsFor()
        val title = cleanName(name)
        val base = existing ?: RecipeEntity(title = title)
        return base.copy(
            title = title,
            sourceUrl = sourceUrl(info) ?: base.sourceUrl,
            sourceName = if (info.source == FoodInfo.SOURCE_RESTAURANT) info.brand else info.sourceLabel,
            servings = 1,
            prepMinutes = null,
            cookMinutes = null,
            calories = n?.calories,
            protein = n?.protein,
            carbs = n?.carbs,
            fat = n?.fat,
            // You don't shop for a restaurant meal, so it adds nothing to the grocery list.
            ingredients = if (info.source == FoodInfo.SOURCE_RESTAURANT) emptyList()
            else listOf(groceryLine(info.portion, groceryName(title, info.source))),
            steps = emptyList(),
            notes = base.notes,
            category = category ?: base.category ?: Categories.SNACK,
            servingSize = portionText(info.portion),
            kind = FoodInfo.KIND,
            foodInfo = info.toJson(),
            updatedAt = System.currentTimeMillis(),
        )
    }
}
