package com.instaprep.app.importer

import com.instaprep.app.data.RecipeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.net.URI

/**
 * Turns a recipe web page or a block of text into a draft recipe the user can check and save.
 *
 * Links: most recipe sites embed schema.org "Recipe" data (JSON-LD) for Google. We read that first,
 * because it is clean and includes servings, times and often nutrition. If a page has none, we fall
 * back to the text parser on the page's visible text.
 */
object RecipeParser {

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0 Mobile Safari/537.36"

    // ---------- Links ----------

    suspend fun fromUrl(url: String): RecipeEntity = withContext(Dispatchers.IO) {
        val doc = Jsoup.connect(url)
            .userAgent(USER_AGENT)
            .timeout(20_000)
            .followRedirects(true)
            .get()
        val host = runCatching { URI(url).host?.removePrefix("www.") }.getOrNull()

        val structured = doc.select("script[type=application/ld+json]").firstNotNullOfOrNull { script ->
            runCatching { findRecipe(JSONTokener(script.data().trim()).nextValue()) }.getOrNull()
        }

        val draft = if (structured != null) {
            fromJsonLd(structured)
        } else {
            val text = buildString {
                appendLine(doc.title())
                doc.select("h1, h2, h3, li, p").forEach { appendLine(it.text()) }
            }
            fromText(text)
        }
        draft.copy(sourceUrl = url, sourceName = host)
    }

    private fun findRecipe(node: Any?): JSONObject? = when (node) {
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { findRecipe(node.opt(it)) }
        is JSONObject -> when {
            isRecipe(node) -> node
            else -> findRecipe(node.opt("@graph")) ?: findRecipe(node.opt("mainEntity"))
        }
        else -> null
    }

    private fun isRecipe(obj: JSONObject): Boolean = when (val type = obj.opt("@type")) {
        is String -> type.equals("Recipe", ignoreCase = true)
        is JSONArray -> (0 until type.length()).any { type.optString(it).equals("Recipe", ignoreCase = true) }
        else -> false
    }

    private fun fromJsonLd(obj: JSONObject): RecipeEntity {
        val nutrition = obj.optJSONObject("nutrition")
        return RecipeEntity(
            title = clean(obj.optString("name")).ifBlank { "Imported recipe" },
            servings = servingsFrom(obj.opt("recipeYield")) ?: 4,
            prepMinutes = isoMinutes(obj.optString("prepTime")),
            cookMinutes = isoMinutes(obj.optString("cookTime")),
            calories = firstNumber(nutrition?.optString("calories")),
            protein = firstNumber(nutrition?.optString("proteinContent")),
            carbs = firstNumber(nutrition?.optString("carbohydrateContent")),
            fat = firstNumber(nutrition?.optString("fatContent")),
            ingredients = strings(obj.opt("recipeIngredient")),
            steps = instructions(obj.opt("recipeInstructions")),
        )
    }

    private fun clean(s: String): String = Jsoup.parse(s).text().trim()

    private fun strings(node: Any?): List<String> = when (node) {
        is JSONArray -> (0 until node.length())
            .mapNotNull { (node.opt(it) as? String)?.let(::clean) }
            .filter { it.isNotBlank() }
        is String -> listOf(clean(node)).filter { it.isNotBlank() }
        else -> emptyList()
    }

    private fun instructions(node: Any?): List<String> = when (node) {
        is String -> node.split('\n').map(::clean).filter { it.isNotBlank() }
        is JSONArray -> (0 until node.length()).flatMap { instructions(node.opt(it)) }
        is JSONObject -> {
            if (node.optString("@type").equals("HowToSection", ignoreCase = true) || node.has("itemListElement")) {
                instructions(node.opt("itemListElement"))
            } else {
                val text = clean(node.optString("text").ifBlank { node.optString("name") })
                if (text.isBlank()) emptyList() else listOf(text)
            }
        }
        else -> emptyList()
    }

    private fun firstNumber(s: String?): Double? =
        if (s.isNullOrBlank()) null else Regex("[0-9]+(?:\\.[0-9]+)?").find(s)?.value?.toDoubleOrNull()

    private fun servingsFrom(node: Any?): Int? = when (node) {
        is JSONArray -> if (node.length() > 0) servingsFrom(node.opt(0)) else null
        is Number -> node.toInt()
        is String -> firstNumber(node)?.toInt()
        else -> null
    }

    /** "PT1H30M" -> 90 */
    private fun isoMinutes(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        val match = Regex("T(?:(\\d+)H)?(?:(\\d+)M)?").find(s) ?: return null
        val hours = match.groupValues[1].toIntOrNull() ?: 0
        val minutes = match.groupValues[2].toIntOrNull() ?: 0
        val total = hours * 60 + minutes
        return if (total > 0) total else null
    }

    // ---------- Pasted text and photos ----------

    private val ingredientHeaders = listOf("ingredient")
    private val stepHeaders = listOf("instruction", "direction", "method", "steps", "preparation", "how to make")
    private val servingsRegex = Regex("(?:serves|servings|yield|makes)\\s*:?\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val quantityStart = Regex(
        "^([-•*▢◦·]\\s*)?([0-9½¼¾⅓⅔⅛]|one |two |three |a |an |pinch|dash|handful)",
        RegexOption.IGNORE_CASE,
    )
    private val numberedStep = Regex("^\\d+[.)]\\s")

    fun fromText(raw: String): RecipeEntity {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return RecipeEntity(title = "")

        val ingredientIndex = lines.indexOfFirst { isHeader(it, ingredientHeaders) }
        val stepIndex = lines.indexOfFirst { isHeader(it, stepHeaders) }
        val title = lines.firstOrNull { !isHeader(it, ingredientHeaders) && !isHeader(it, stepHeaders) }.orEmpty()

        val ingredients: List<String>
        val steps: List<String>
        if (ingredientIndex >= 0 && stepIndex > ingredientIndex) {
            ingredients = lines.subList(ingredientIndex + 1, stepIndex)
            steps = lines.subList(stepIndex + 1, lines.size)
        } else {
            // No clear headings: lines that start with an amount are ingredients, longer sentences are steps.
            val body = lines.drop(1)
            ingredients = body.filter { looksLikeIngredient(it) }
            steps = body.filter { !looksLikeIngredient(it) && it.length > 25 }
        }

        return RecipeEntity(
            title = title.take(120),
            servings = servingsRegex.find(raw)?.groupValues?.get(1)?.toIntOrNull() ?: 4,
            ingredients = ingredients.filterNot(::isMeta).map(::stripBullet).filter { it.isNotBlank() },
            steps = steps.filterNot(::isMeta)
                .filterNot { it.contains("Shared from InstaPrep") }
                .map { stripNumber(stripBullet(it)) }
                .filter { it.isNotBlank() },
        )
    }

    private fun isHeader(line: String, keys: List<String>): Boolean {
        val l = line.lowercase().trimEnd(':', ' ')
        return l.length < 30 && keys.any { l.startsWith(it) }
    }

    private fun looksLikeIngredient(line: String): Boolean =
        line.length <= 90 && quantityStart.containsMatchIn(line) && !numberedStep.containsMatchIn(line)

    private fun isMeta(line: String): Boolean = line.length < 30 && servingsRegex.containsMatchIn(line)

    private fun stripBullet(line: String): String = line.replace(Regex("^[-•*▢◦·]\\s*"), "").trim()

    private fun stripNumber(line: String): String =
        line.replace(Regex("^(step\\s*)?\\d+[.):]?\\s+", RegexOption.IGNORE_CASE), "").trim()
}
