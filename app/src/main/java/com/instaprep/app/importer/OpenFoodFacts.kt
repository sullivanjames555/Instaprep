package com.instaprep.app.importer

import com.instaprep.app.BuildConfig
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.Portion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Packaged foods from Open Food Facts (free, no account; data is community-entered and licensed
 * ODbL, so it's always labelled with its source). Searches are limited by the service to about
 * 10 a minute, so the app searches only when asked, never as you type.
 */
object OpenFoodFacts {
    private const val HOST = "https://world.openfoodfacts.org"
    private const val FIELDS = "code,product_name,product_name_en,brands,nutriments,serving_size,serving_quantity,quantity"
    private val userAgent = "InstaPrep/${BuildConfig.VERSION_NAME} (Android; github.com/sullivanjames555/Instaprep)"

    suspend fun search(query: String): List<FoodHit> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$HOST/cgi/search.pl?search_terms=$q&search_simple=1&action=process&json=1&page_size=24" +
            "&sort_by=unique_scans_n&fields=$FIELDS"
        val root = get(url)
        val products = root.optJSONArray("products") ?: return@withContext emptyList()
        (0 until products.length()).mapNotNull { hit(products.getJSONObject(it)) }
    }

    /** Looks up a scanned barcode; null when Open Food Facts doesn't have the product (or its nutrition). */
    suspend fun byBarcode(code: String): FoodHit? = withContext(Dispatchers.IO) {
        val clean = code.filter(Char::isDigit)
        if (clean.length < 6) return@withContext null
        val root = try {
            get("$HOST/api/v2/product/$clean.json?fields=$FIELDS")
        } catch (e: SafeFetcher.FetchException) {
            if (e.reason == SafeFetcher.Reason.NOT_FOUND) return@withContext null else throw e
        }
        if (root.optInt("status") != 1) return@withContext null
        root.optJSONObject("product")?.let { hit(it, fallbackCode = clean) }
    }

    private fun get(url: String): JSONObject {
        val body = SafeFetcher.fetch(
            url = url,
            maxBytes = 2 * 1024 * 1024,
            accept = "application/json",
            isAllowedType = { it.contains("json") || it.contains("javascript") || it.isBlank() },
            userAgent = userAgent,
        ).body
        return JSONObject(body.decodeToString())
    }

    internal fun hit(p: JSONObject, fallbackCode: String? = null): FoodHit? {
        val n = p.optJSONObject("nutriments") ?: return null
        fun num(key: String): Double? = if (!n.has(key) || n.isNull(key)) null else n.optDouble(key).takeUnless { it.isNaN() }
        val kcal100 = num("energy-kcal_100g") ?: num("energy_100g")?.let { it / 4.184 }
        val per100 = Nutrients(kcal100, num("proteins_100g"), num("carbohydrates_100g"), num("fat_100g"), num("fiber_100g"), num("sugars_100g"))
        val kcalServing = num("energy-kcal_serving")
        if (kcal100 == null && kcalServing == null) return null

        val name = p.optString("product_name_en").ifBlank { p.optString("product_name") }.trim()
        if (name.isBlank()) return null
        val brand = p.optString("brands").split(',').firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
        val servingGrams = p.optDouble("serving_quantity").takeIf { !it.isNaN() && it > 0 }
        val servingText = p.optString("serving_size").trim()

        val portions = buildList {
            if (servingGrams != null) add(Portion(servingText.ifBlank { "1 serving" }, servingGrams))
            add(Portion("100 g", 100.0))
        }.distinctBy { it.label }
        val info = if (kcal100 != null) {
            FoodInfo(FoodInfo.SOURCE_OFF, p.optString("code").ifBlank { fallbackCode }, brand, per100g = per100, portions = portions, portionIndex = 0)
        } else {
            // Only per-serving numbers: keep them for that one portion.
            FoodInfo(
                FoodInfo.SOURCE_OFF, p.optString("code").ifBlank { fallbackCode }, brand,
                perPortion = Nutrients(kcalServing, num("proteins_serving"), num("carbohydrates_serving"), num("fat_serving")),
                portions = listOf(Portion(servingText.ifBlank { "1 serving" }, servingGrams)),
            )
        }
        return FoodHit(name = name, detail = listOfNotNull(brand, p.optString("quantity").takeIf { it.isNotBlank() }).joinToString(" · "), info = info)
    }
}
