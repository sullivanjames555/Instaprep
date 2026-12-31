package com.instaprep.app.importer

import com.instaprep.app.data.RecipeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URL

/** A parsed web recipe plus the image the page designates for it (if any and if allowed). */
class WebImport(val draft: RecipeEntity, val imageUrl: String?, val method: String)

/**
 * Turns a recipe web page or a block of text into a draft recipe the user can check and save.
 *
 * Links, best source first:
 * 1. schema.org Recipe JSON-LD (what most recipe sites publish for search engines)
 * 2. Microdata (itemtype=…/Recipe)
 * 3. The page's visible text, through the text parser
 * Missing values (nutrition, times) stay empty; nothing is invented.
 */
object RecipeParser {

    private const val MAX_PAGE = 5 * 1024 * 1024

    // ---------- Links ----------

    suspend fun fromUrl(url: String): WebImport = withContext(Dispatchers.IO) {
        val response = SafeFetcher.fetch(
            url = url,
            maxBytes = MAX_PAGE,
            accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5",
            isAllowedType = { it.contains("html") || it.isBlank() },
        )
        val charset = Regex("charset=([\\w-]+)").find(response.contentType)?.groupValues?.get(1)
        val doc = Jsoup.parse(ByteArrayInputStream(response.body), charset, response.finalUrl)
        val canonical = canonicalUrl(doc, response.finalUrl)
        val host = runCatching { URI(canonical).host?.removePrefix("www.") }.getOrNull()
        val siteName = doc.select("meta[property=og:site_name]").attr("content").takeIf { it.isNotBlank() } ?: host

        val structured = doc.select("script[type=application/ld+json]").firstNotNullOfOrNull { script ->
            runCatching { findRecipe(JSONTokener(script.data().trim()).nextValue()) }.getOrNull()
        }

        val (draft, ldImage, method) = when {
            structured != null -> Triple(fromJsonLd(structured), imageFrom(structured.opt("image")), "Recipe data (JSON-LD)")
            doc.select("[itemtype~=(?i)schema.org/Recipe]").isNotEmpty() -> Triple(fromMicrodata(doc), null, "Recipe markup (microdata)")
            else -> {
                val text = buildString {
                    appendLine(doc.select("h1").first()?.text() ?: doc.title())
                    doc.select("h2, h3, li, p").forEach { appendLine(it.text()) }
                }
                Triple(fromText(text), null, "Page text")
            }
        }

        val robots = doc.select("meta[name=robots]").attr("content").lowercase()
        val imageAllowed = !robots.contains("noimageindex") && !robots.contains("none")
        val image = if (imageAllowed) {
            (ldImage ?: doc.select("meta[property=og:image]").attr("content").takeIf { it.isNotBlank() })
                ?.let { runCatching { URL(URL(response.finalUrl), it).toString() }.getOrNull() }
        } else null

        WebImport(draft.copy(sourceUrl = canonical, sourceName = siteName), image, method)
    }

    /** The page's canonical address with tracking parameters removed; used for duplicate detection. */
    fun canonicalUrl(doc: Document?, fallback: String): String {
        val raw = doc?.select("link[rel=canonical]")?.attr("abs:href")?.takeIf { it.startsWith("http") } ?: fallback
        return normalizeUrl(raw)
    }

    fun normalizeUrl(raw: String): String = runCatching {
        val uri = URI(raw.trim())
        val query = uri.rawQuery?.split('&')
            ?.filterNot { p ->
                val k = p.substringBefore('=').lowercase()
                k.startsWith("utm_") || k in setOf("fbclid", "gclid", "mc_cid", "mc_eid", "ref")
            }
            ?.joinToString("&")
            ?.takeIf { it.isNotBlank() }
        val path = (uri.rawPath ?: "").trimEnd('/').ifBlank { "/" }
        val scheme = if (uri.scheme.equals("http", true)) "https" else uri.scheme.lowercase()
        "$scheme://${uri.host.lowercase().removePrefix("www.")}$path" + (query?.let { "?$it" } ?: "")
    }.getOrDefault(raw.trim())

    private fun imageFrom(node: Any?): String? = when (node) {
        is String -> node.takeIf { it.isNotBlank() }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { imageFrom(node.opt(it)) }
        is JSONObject -> node.optString("url").ifBlank { node.optString("@id") }.takeIf { it.startsWith("http") || it.startsWith("/") }
        else -> null
    }

    private fun fromMicrodata(doc: Document): RecipeEntity {
        val root = doc.select("[itemtype~=(?i)schema.org/Recipe]").first()
        fun prop(name: String) = root?.select("[itemprop=$name]")
        return RecipeEntity(
            title = prop("name")?.first()?.text()?.trim().orEmpty().ifBlank { doc.title() },
            servings = firstNumber(prop("recipeYield")?.first()?.text())?.toInt() ?: 4,
            prepMinutes = isoMinutes(prop("prepTime")?.first()?.attr("content")),
            cookMinutes = isoMinutes(prop("cookTime")?.first()?.attr("content")),
            calories = firstNumber(prop("calories")?.first()?.text()),
            protein = firstNumber(prop("proteinContent")?.first()?.text()),
            carbs = firstNumber(prop("carbohydrateContent")?.first()?.text()),
            fat = firstNumber(prop("fatContent")?.first()?.text()),
            ingredients = (prop("recipeIngredient")?.takeIf { it.isNotEmpty() } ?: prop("ingredients"))
                ?.map { it.text().trim() }?.filter { it.isNotBlank() }.orEmpty(),
            steps = prop("recipeInstructions")?.flatMap { el ->
                val items = el.select("li")
                if (items.isNotEmpty()) items.map { it.text().trim() } else listOf(el.text().trim())
            }?.filter { it.isNotBlank() }.orEmpty(),
        )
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
            servingSize = servingSizeFrom(nutrition?.optString("servingSize"), obj.opt("recipeYield")),
        )
    }

    /**
     * What one serving is, as the page states it: schema.org nutrition.servingSize ("1 1/2 cups",
     * "4 meatballs"), else a note in the yield like "6 servings (1 cup each)". Nothing is guessed.
     */
    internal fun servingSizeFrom(nutritionSize: String?, yieldNode: Any?): String? {
        val direct = nutritionSize?.let { clean(it) }?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("null", true) && !Regex("(?i)^1\\s*(serving|portion)s?$").matches(it)
        }
        if (direct != null) return direct.take(80)
        val yields = when (yieldNode) {
            is JSONArray -> (0 until yieldNode.length()).map { yieldNode.optString(it) }
            null -> emptyList()
            else -> listOf(yieldNode.toString())
        }
        for (y in yields) {
            val each = Regex("(?i)\\(([^)]*?)\\s*(each|per serving)\\)").find(y)?.groupValues?.get(1)?.trim()
            if (!each.isNullOrBlank()) return each.take(80)
        }
        return null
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

        // Food blogs often have an "Ingredients you'll need" chat before the real list: use the one with amounts in it.
        val ingredientIndex = lines.indices.filter { isHeader(lines[it], ingredientHeaders) }
            .maxByOrNull { start -> lines.drop(start + 1).takeWhile { !isHeader(it, stepHeaders) && !isHeader(it, ingredientHeaders) }.count(::looksLikeIngredient) }
            ?: -1
        val stepIndex = lines.indices.firstOrNull { it > ingredientIndex && isHeader(lines[it], stepHeaders) } ?: -1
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
