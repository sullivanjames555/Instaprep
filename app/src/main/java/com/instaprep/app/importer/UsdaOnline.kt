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
 * USDA FoodData Central online search, mainly for brand-name (Branded) foods and barcodes.
 * Needs a free api.data.gov key, which you enter in the app (More → USDA food search); it's kept
 * only on the phone. Without it this is switched off and the app uses the built-in list and
 * Open Food Facts.
 */
object UsdaOnline {
    private const val HOST = "https://api.nal.usda.gov/fdc/v1"

    /** Set from Settings at start-up and whenever you change it. */
    @Volatile
    var apiKey: String = ""

    val enabled: Boolean get() = apiKey.isNotBlank()

    /** Keys from api.data.gov are letters and digits; anything else is stripped so it can't alter the URL. */
    fun cleanKey(raw: String): String = raw.trim().filter { it.isLetterOrDigit() }.take(80)

    suspend fun search(query: String, brandedOnly: Boolean = true): List<FoodHit> = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext emptyList()
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val types = if (brandedOnly) "Branded" else "Branded,Foundation,SR%20Legacy"
        val root = get("$HOST/foods/search?query=$q&dataType=$types&pageSize=25&api_key=$apiKey")
        val foods = root.optJSONArray("foods") ?: return@withContext emptyList()
        (0 until foods.length()).mapNotNull { hit(foods.getJSONObject(it)) }
    }

    /** Finds a packaged food by its UPC/EAN barcode among USDA's branded foods. */
    suspend fun byBarcode(code: String): FoodHit? {
        val digits = code.filter(Char::isDigit)
        if (digits.length < 6 || !enabled) return null
        // USDA stores 12-digit UPCs, sometimes with leading zeros; match on the significant digits.
        return search(digits).firstOrNull { h -> h.info.ref != null && h.barcodeMatches(digits) }
    }

    private fun FoodHit.barcodeMatches(digits: String): Boolean {
        val upc = detailBarcode ?: return false
        return upc.trimStart('0') == digits.trimStart('0')
    }

    private fun get(url: String): JSONObject {
        val body = SafeFetcher.fetch(
            url = url,
            maxBytes = 3 * 1024 * 1024,
            accept = "application/json",
            isAllowedType = { it.contains("json") || it.isBlank() },
            userAgent = "InstaPrep/${BuildConfig.VERSION_NAME} (Android)",
        ).body
        return JSONObject(body.decodeToString())
    }

    private fun hit(f: JSONObject): FoodHit? {
        val nutrients = f.optJSONArray("foodNutrients") ?: return null
        val values = mutableMapOf<Int, Double>()
        for (i in 0 until nutrients.length()) {
            val n = nutrients.getJSONObject(i)
            val id = n.optInt("nutrientId")
            val v = n.optDouble("value").takeUnless { it.isNaN() } ?: continue
            if (id == 1008 && !n.optString("unitName").equals("KCAL", ignoreCase = true)) continue
            values[id] = v
        }
        val kcal = values[1008] ?: values[2047] ?: values[2048] ?: return null
        // Branded and SR values in search results are per 100 g (or 100 ml).
        val per100 = Nutrients(kcal, values[1003], values[1005], values[1004], values[1079], values[2000])
        val name = f.optString("description").trim().ifBlank { return null }
        val brand = f.optString("brandName").ifBlank { f.optString("brandOwner") }.trim().takeIf { it.isNotBlank() }
        val servingSize = f.optDouble("servingSize").takeIf { !it.isNaN() && it > 0 }
        val unit = f.optString("servingSizeUnit").lowercase()
        val household = f.optString("householdServingFullText").trim()
        val portions = buildList {
            if (servingSize != null && (unit == "g" || unit == "grm" || unit == "ml" || unit == "mlt")) {
                add(Portion(household.ifBlank { "1 serving" }, servingSize))
            }
            add(Portion("100 g", 100.0))
        }.distinctBy { it.label }
        val upc = f.optString("gtinUpc").takeIf { it.isNotBlank() }
        return FoodHit(
            name = titleCase(name),
            detail = listOfNotNull(brand?.let(::titleCase), "USDA").joinToString(" · "),
            info = FoodInfo(FoodInfo.SOURCE_USDA, f.optLong("fdcId").toString(), brand?.let(::titleCase), per100g = per100, portions = portions, portionIndex = 0),
            detailBarcode = upc,
        )
    }

    /** USDA branded names are often ALL CAPS. */
    private fun titleCase(s: String): String =
        if (s.any { it.isLowerCase() }) s else s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}
