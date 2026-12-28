package com.instaprep.app.domain

import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.importer.RecipeParser

/** What an "Add from a file" import did. */
data class MergeResult(
    val recipesAdded: Int,
    val recipesMatched: Int,
    val mealsAdded: Int,
    val mealsSkipped: Int,
    val peopleAdded: Int,
    /** New recipes that mention something on someone's allergy list. */
    val allergyMatches: Int = 0,
    /** New recipes that mention a food someone doesn't like. */
    val dislikeMatches: Int = 0,
) {
    fun summary(): String = buildList {
        add("$recipesAdded new recipe${if (recipesAdded == 1) "" else "s"}")
        if (recipesMatched > 0) add("$recipesMatched already in your library")
        add("$mealsAdded meal${if (mealsAdded == 1) "" else "s"} added to the plan")
        if (mealsSkipped > 0) add("$mealsSkipped already planned")
        if (peopleAdded > 0) add("$peopleAdded ${if (peopleAdded == 1) "person" else "people"} added")
    }.joinToString(", ") + "." +
        (if (allergyMatches > 0) " Allergy warning: $allergyMatches new recipe${if (allergyMatches == 1) "" else "s"} may contain something on someone's allergy list. Open them to see what." else "") +
        (if (dislikeMatches > 0) " $dislikeMatches new recipe${if (dislikeMatches == 1) " has" else "s have"} a food someone doesn't like." else "")
}

/**
 * Rules for merging another InstaPrep file into existing data. Nothing existing is changed or deleted:
 * recipes are matched by their source link (ignoring tracking parameters) or, failing that, by name;
 * meals already planned (same day, slot and recipe) are skipped; people are matched by name.
 */
object MergeRules {
    private fun titleKey(title: String) = title.trim().lowercase().replace(Regex("\\s+"), " ")

    fun findMatch(candidate: RecipeEntity, existing: List<RecipeEntity>): RecipeEntity? {
        val url = candidate.sourceUrl?.takeIf { it.isNotBlank() }?.let { RecipeParser.normalizeUrl(it) }
        if (url != null) {
            existing.firstOrNull { e -> e.sourceUrl?.let { RecipeParser.normalizeUrl(it) } == url }?.let { return it }
        }
        val key = titleKey(candidate.title)
        return existing.firstOrNull { titleKey(it.title) == key }
    }

    fun urlKey(url: String): String = RecipeParser.normalizeUrl(url)

    fun mealKey(e: PlanEntryEntity) = "${e.date}|${e.slot}|${e.recipeId}"

    fun isNewMember(candidate: HouseholdMemberEntity, existing: List<HouseholdMemberEntity>): Boolean =
        existing.none { titleKey(it.name) == titleKey(candidate.name) }
}
