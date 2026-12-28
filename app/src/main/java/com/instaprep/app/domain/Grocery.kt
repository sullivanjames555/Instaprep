package com.instaprep.app.domain

import kotlin.math.ceil

/** A planned meal reduced to what the grocery builder needs. */
data class PlannedMeal(
    val recipeTitle: String,
    val recipeServings: Int,
    val plannedServings: Int,
    val ingredients: List<String>,
)

data class GroceryLine(
    val key: String,
    val name: String,
    val amount: String,
    val section: String,
    val mealCount: Int,
    val sources: List<String>,
)

data class GrocerySection(val name: String, val lines: List<GroceryLine>)

/**
 * Builds a consolidated shopping list from planned meals. Deterministic: the same meals give the same list.
 * Amounts in the same family (volume or weight) are added together; count units stay separate.
 */
object GroceryBuilder {

    val sectionOrder = listOf("Produce", "Meat & seafood", "Dairy & eggs", "Bakery", "Frozen", "Pantry", "Spices & baking", "Other")

    private class Acc(
        val key: String,
        val name: String,
        val family: String,
        var total: Double = 0.0,
        var counted: Boolean = false,
        var imperial: Boolean = false,
        var measure: Measure? = null,
        val sources: LinkedHashSet<String> = linkedSetOf(),
    )

    fun build(meals: List<PlannedMeal>): List<GrocerySection> {
        val accs = LinkedHashMap<String, Acc>()
        for (meal in meals) {
            val factor = if (meal.recipeServings > 0) meal.plannedServings.toDouble() / meal.recipeServings else 1.0
            for (line in meal.ingredients) {
                val p = IngredientParser.parse(line)
                if (p.name.isBlank()) continue
                val nameKey = IngredientParser.nameKey(p.name)
                val m = p.measure
                val family = when (m?.kind) {
                    MeasureKind.VOLUME -> "vol"
                    MeasureKind.WEIGHT -> "wt"
                    MeasureKind.COUNT -> m.name
                    null -> if (p.quantity != null) "each" else "any"
                }
                val key = "$nameKey|$family"
                val acc = accs.getOrPut(key) { Acc(key, p.name, family) }
                acc.sources += meal.recipeTitle
                val q = p.quantityMax ?: p.quantity
                if (q != null) {
                    acc.counted = true
                    acc.total += q * factor * (p.measure?.base ?: 1.0)
                    acc.measure = acc.measure ?: p.measure
                    if (p.measure?.isImperialWeight == true) acc.imperial = true
                }
            }
        }
        val lines = accs.values.map { acc ->
            GroceryLine(
                key = acc.key,
                name = acc.name.replaceFirstChar { it.uppercase() },
                amount = if (acc.counted) amountText(acc) else "as needed",
                section = sectionFor(acc.name),
                mealCount = acc.sources.size,
                sources = acc.sources.toList(),
            )
        }
        return sectionOrder.mapNotNull { section ->
            val inSection = lines.filter { it.section == section }.sortedBy { it.name.lowercase() }
            if (inSection.isEmpty()) null else GrocerySection(section, inSection)
        }
    }

    private fun amountText(acc: Acc): String {
        val total = acc.total
        return when (acc.family) {
            "vol" -> when {
                total >= 12.0 -> "${Quantities.format(total / Measure.CUP.base)} ${Measure.CUP.display(total / Measure.CUP.base)}"
                total >= 3.0 -> "${Quantities.format(total / Measure.TBSP.base)} Tbsp"
                else -> "${Quantities.format(total)} tsp"
            }
            "wt" -> if (acc.imperial || acc.measure == null) {
                val oz = total / Measure.OZ.base
                if (oz >= 16) "${Quantities.format(oz / 16.0)} lb" else "${Quantities.format(oz)} oz"
            } else {
                if (total >= 1000) "${Quantities.format(total / 1000.0)} kg" else "${Math.round(total)} g"
            }
            "each" -> {
                val n = ceil(total - 1e-9)
                if (total == n) Quantities.format(total) else "${Quantities.format(total)} (buy ${n.toInt()})"
            }
            else -> {
                val m = acc.measure
                if (m != null) "${Quantities.format(total)} ${m.display(total)}" else Quantities.format(total)
            }
        }
    }

    private val frozen = listOf("frozen")
    private val spices = listOf(
        "salt", "black pepper", "cayenne", "paprika", "cumin", "oregano", "rosemary", "thyme", "chili powder",
        "garlic powder", "onion powder", "cinnamon", "nutmeg", "ground ginger", "italian seasoning", "seasoning",
        "extract", "baking powder", "baking soda", "bay leaf", "red pepper flakes", "dried",
    )
    private val meat = listOf(
        "chicken", "turkey", "beef", "pork", "sausage", "bacon", "steak", "sirloin", "ham", "shrimp", "salmon",
        "pepperoni", "tenderloin", "ground meat",
    )
    private val dairy = listOf(
        "milk", "cheese", "cheddar", "mozzarella", "parmesan", "yogurt", "butter", "cream", "egg", "cottage",
    )
    private val bakery = listOf("bun", "bread", "tortilla", "wrap", "pita", "roll", "bagel", "taco shell")
    private val produce = listOf(
        "onion", "garlic", "lettuce", "romaine", "spinach", "arugula", "tomato", "potato", "bell pepper",
        "jalapeño", "jalapeno", "lemon", "lime", "carrot", "celery", "cilantro", "parsley", "basil", "dill",
        "scallion", "avocado", "banana", "apple", "berries", "cucumber", "mushroom", "broccoli", "zucchini",
        "cabbage", "coleslaw", "ginger", "kale", "fruit", "orange", "grape",
    )

    fun sectionFor(name: String): String {
        val n = name.lowercase()
        fun has(words: List<String>) = words.any { n.contains(it) }
        return when {
            has(frozen) -> "Frozen"
            has(spices) -> "Spices & baking"
            n.contains("tuna") || n.contains("broth") || n.contains("sauce") -> "Pantry"
            has(meat) -> "Meat & seafood"
            has(dairy) -> "Dairy & eggs"
            has(bakery) -> "Bakery"
            has(produce) -> "Produce"
            n.isNotBlank() -> "Pantry"
            else -> "Other"
        }
    }

    /** Plain text for sharing the list (unchecked items only). */
    fun toText(sections: List<GrocerySection>, isChecked: (String) -> Boolean, extras: List<String>): String = buildString {
        sections.forEach { s ->
            val open = s.lines.filterNot { isChecked(it.key) }
            if (open.isNotEmpty()) {
                appendLine(s.name.uppercase())
                open.forEach { appendLine("- ${it.name}: ${it.amount}") }
                appendLine()
            }
        }
        if (extras.isNotEmpty()) {
            appendLine("EXTRAS")
            extras.forEach { appendLine("- $it") }
        }
    }.trim()
}
