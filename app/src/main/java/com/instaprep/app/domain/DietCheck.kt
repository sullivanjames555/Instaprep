package com.instaprep.app.domain

import com.instaprep.app.data.HouseholdMemberEntity

/** One thing in a recipe that someone in the household is allergic to or doesn't like. */
data class DietIssue(
    val kind: Kind,
    /** What the person wrote, e.g. "peanuts" or "mushrooms". */
    val term: String,
    val people: List<String>,
    /** The recipe lines that matched (title or ingredients), at most three. */
    val found: List<String>,
) {
    enum class Kind { ALLERGY, DISLIKE }

    fun label(): String = "${term.replaceFirstChar { it.uppercase() }} (${people.joinToString(", ")})"
}

/**
 * Checks a recipe's title and ingredient lines against each person's allergies and disliked foods.
 *
 * This is a helper, not a guarantee: it only reads the words in the recipe. Packaged ingredients
 * (broth, sauces, seasoning mixes) can contain allergens that aren't written in the recipe.
 */
object DietCheck {

    private val dairy = listOf(
        "milk", "cheese", "cheddar", "mozzarella", "parmesan", "ricotta", "feta", "queso", "butter", "buttermilk",
        "cream", "sour cream", "half and half", "half-and-half", "yogurt", "yoghurt", "whey", "casein", "ghee",
    )
    private val egg = listOf("egg", "egg white", "egg yolk", "mayonnaise", "mayo", "meringue")
    private val peanut = listOf("peanut", "peanut butter", "peanut oil")
    private val treeNut = listOf(
        "almond", "walnut", "pecan", "cashew", "pistachio", "hazelnut", "macadamia", "pine nut", "brazil nut",
        "almond butter", "almond flour", "nutella", "praline",
    )
    private val shellfish = listOf(
        "shrimp", "prawn", "crab", "lobster", "crawfish", "crayfish", "scallop", "clam", "mussel", "oyster",
    )
    private val fish = listOf(
        "fish", "tuna", "salmon", "cod", "tilapia", "halibut", "trout", "anchovy", "anchovies", "sardine",
        "mahi", "catfish", "fish sauce", "worcestershire",
    )
    private val wheat = listOf(
        "flour", "wheat", "bread", "breadcrumb", "breadcrumbs", "panko", "pasta", "spaghetti", "ziti", "penne",
        "macaroni", "noodle", "lasagna", "orzo", "couscous", "tortilla", "bun", "roll", "pita", "flatbread",
        "naan", "bagel", "cracker", "barley", "rye", "soy sauce", "biscuit", "croissant", "pizza dough", "crust",
    )
    private val soy = listOf("soy", "soy sauce", "soybean", "tofu", "edamame", "tamari", "miso", "tempeh")
    private val sesame = listOf("sesame", "sesame oil", "sesame seed", "sesame seeds", "tahini")

    /** What people commonly type for an allergy, mapped to ingredient words to look for. */
    private val groups: Map<String, List<String>> = mapOf(
        "dairy" to dairy, "milk" to dairy, "lactose" to dairy,
        "egg" to egg, "eggs" to egg,
        "peanut" to peanut, "peanuts" to peanut,
        "tree nut" to treeNut, "tree nuts" to treeNut, "nut" to treeNut + peanut, "nuts" to treeNut + peanut,
        "shellfish" to shellfish, "seafood" to shellfish + fish,
        "fish" to fish,
        "wheat" to wheat, "gluten" to wheat,
        "soy" to soy, "soya" to soy,
        "sesame" to sesame,
    )

    /** Words that contain a trigger word but aren't that allergen; removed before matching. */
    private val notThis: Map<List<String>, List<String>> = mapOf(
        dairy to listOf(
            "peanut butter", "almond butter", "cashew butter", "sunflower butter", "apple butter", "cocoa butter",
            "almond milk", "oat milk", "soy milk", "rice milk", "coconut milk", "coconut cream", "cream of tartar",
            "dairy-free", "dairy free", "vegan cheese", "vegan butter",
        ),
        wheat to listOf(
            "corn tortilla", "corn tortillas", "rice noodle", "rice noodles", "gluten-free", "gluten free",
            "buckwheat", "egg roll", "spring roll",
        ),
        egg to listOf("eggplant", "egg-free", "egg free", "vegan mayo"),
        fish to listOf("fish-free"),
        soy to listOf("soy-free", "soy free"),
    )

    /** Splits what someone typed ("peanuts, shellfish; mushrooms") into separate items. */
    fun parseList(raw: String?): List<String> =
        raw.orEmpty().split(',', ';', '\n')
            .map { it.trim().lowercase().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinct()

    fun check(title: String, ingredients: List<String>, members: List<HouseholdMemberEntity>): List<DietIssue> {
        val lines = (listOf(title) + ingredients).filter { it.isNotBlank() }
        val issues = mutableMapOf<Pair<DietIssue.Kind, String>, MutableSet<String>>()
        val found = mutableMapOf<Pair<DietIssue.Kind, String>, MutableList<String>>()
        for (m in members) {
            val name = m.name.ifBlank { "Someone" }
            val entries = parseList(m.allergies).map { DietIssue.Kind.ALLERGY to it } +
                parseList(m.dislikes).map { DietIssue.Kind.DISLIKE to it }
            for ((kind, term) in entries) {
                val hits = lines.filter { matches(it, term, useGroups = kind == DietIssue.Kind.ALLERGY) }
                if (hits.isEmpty()) continue
                val key = kind to term
                issues.getOrPut(key) { linkedSetOf() } += name
                val list = found.getOrPut(key) { mutableListOf() }
                hits.forEach { if (it !in list) list += it }
            }
        }
        return issues.map { (key, people) ->
            DietIssue(key.first, key.second, people.toList(), found[key].orEmpty().take(3))
        }.sortedBy { it.kind.ordinal }
    }

    /** True if [line] mentions [term]. Allergies also match the common foods in that allergen group. */
    fun matches(line: String, term: String, useGroups: Boolean): Boolean {
        var text = " " + line.lowercase().replace(Regex("[^a-z0-9'\\- ]"), " ") + " "
        val needles = buildList {
            add(term)
            if (useGroups) {
                val group = groups[term] ?: groups[singular(term)]
                if (group != null) {
                    addAll(group)
                    notThis[group]?.forEach { text = text.replace(it, " ") }
                    // Groups made of two lists (e.g. "nuts") still need each part's exclusions.
                    notThis.forEach { (g, ex) -> if (g !== group && group.containsAll(g)) ex.forEach { text = text.replace(it, " ") } }
                }
            }
        }
        return needles.any { needle -> wordMatch(text, needle) }
    }

    private fun wordMatch(text: String, needle: String): Boolean {
        val base = singular(needle.trim())
        if (base.isEmpty()) return false
        val body = if (base.length > 2 && base.endsWith("y") && base[base.length - 2] !in "aeiou") {
            Regex.escape(base.dropLast(1)) + "(y|ies)"
        } else {
            Regex.escape(base) + "(s|es)?"
        }
        val pattern = Regex("(?<![a-z])$body(?![a-z])")
        return pattern.containsMatchIn(text)
    }

    private fun singular(word: String): String = when {
        word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
        word.endsWith("oes") -> word.dropLast(2)
        word.endsWith("ches") || word.endsWith("shes") -> word.dropLast(2)
        word.endsWith("s") && !word.endsWith("ss") && word.length > 3 -> word.dropLast(1)
        else -> word
    }
}
