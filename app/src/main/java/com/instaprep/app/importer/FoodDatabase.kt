package com.instaprep.app.importer

import android.content.Context
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.Portion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.GZIPInputStream

/** A food from search: the built-in USDA list or Open Food Facts. */
data class FoodHit(
    val name: String,
    val detail: String,
    val info: FoodInfo,
    /** UPC/EAN when the source lists one. */
    val detailBarcode: String? = null,
) {
    val perPortion: Nutrients? get() = info.nutrientsFor()
}

/**
 * The built-in list of common foods (USDA FoodData Central, SR Legacy, public domain), bundled as
 * assets/usda_foods.json.gz and searched offline. Loaded into memory on first use.
 */
object FoodDatabase {
    private class Entry(
        val id: Int,
        val name: String,
        val lower: String,
        val category: String,
        val per100: Nutrients,
        val portions: List<Portion>,
    )

    private val lock = Mutex()
    private var entries: List<Entry>? = null

    private suspend fun load(context: Context): List<Entry> = lock.withLock {
        entries ?: withContext(Dispatchers.IO) {
            val text = context.assets.open("usda_foods.json.gz").use { GZIPInputStream(it).readBytes().decodeToString() }
            val root = JSONObject(text)
            val cats = root.getJSONArray("categories")
            val foods = root.getJSONArray("foods")
            List(foods.length()) { i ->
                val f = foods.getJSONArray(i)
                fun d(k: Int) = if (f.isNull(k)) null else f.optDouble(k).takeUnless { it.isNaN() }
                val portions = f.optJSONArray(9) ?: JSONArray()
                val name = FoodRecipes.cleanName(f.getString(1))
                Entry(
                    id = f.getInt(0),
                    name = name,
                    lower = name.lowercase(),
                    category = cats.optString(f.optInt(2)),
                    per100 = Nutrients(d(3), d(4), d(5), d(6), d(7), d(8)),
                    portions = List(portions.length()) { j ->
                        val p = portions.getJSONArray(j)
                        Portion(p.getString(0), p.getDouble(1))
                    },
                )
            }.also { entries = it }
        }
    }

    /**
     * Name search: every word must appear (as the start of a word). Ranks plain, common forms first:
     * names that start with the search, raw/whole foods, and everyday categories, then shorter names.
     */
    suspend fun search(context: Context, query: String, limit: Int = 30): List<FoodHit> {
        val words = query.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 || it.all(Char::isDigit) }
        if (words.isEmpty()) return emptyList()
        val all = load(context)
        val patterns = words.map { w -> Regex("(^|[^a-z])${Regex.escape(w)}") }
        return withContext(Dispatchers.Default) {
            all.asSequence()
                .filter { e -> patterns.all { it.containsMatchIn(e.lower) } }
                .map { e -> e to score(e, words) }
                .sortedByDescending { it.second }
                .take(limit)
                .map { (e, _) -> toHit(e) }
                .toList()
        }
    }

    private val everyday = setOf(
        "Fruits and Fruit Juices", "Vegetables and Vegetable Products", "Dairy and Egg Products",
        "Nut and Seed Products", "Legumes and Legume Products", "Baked Products", "Snacks", "Breakfast Cereals",
    )

    private fun score(e: Entry, words: List<String>): Double {
        var s = 0.0
        val first = e.lower.substringBefore(',')
        if (first.startsWith(words.first())) s += 30
        if (words.any { first.contains(it) }) s += 15
        if (e.lower.contains(", raw")) s += 12
        if (e.category in everyday) s += 8
        if (e.portions.isNotEmpty()) s += 5
        s -= e.lower.count { it == ',' } * 3.0
        s -= e.lower.length / 12.0
        return s
    }

    private fun toHit(e: Entry): FoodHit {
        val portions = (e.portions + Portion("100 g", 100.0)).distinctBy { it.label }
        val default = defaultPortion(portions)
        return FoodHit(
            name = e.name,
            detail = e.category,
            info = FoodInfo(
                source = FoodInfo.SOURCE_USDA,
                ref = e.id.toString(),
                per100g = e.per100,
                portions = portions,
                portionIndex = default,
            ),
        )
    }

    /** Picks the everyday portion: "1 medium", else a single item or container, else the first listed. */
    fun defaultPortion(portions: List<Portion>): Int {
        fun idx(pred: (String) -> Boolean) = portions.indexOfFirst { pred(it.label.lowercase()) }
        return listOf(
            idx { it.startsWith("1 medium") },
            idx { it.startsWith("1 ") && !it.contains("cup") && !it.startsWith("1 oz") },
            idx { it.startsWith("1 cup") },
            0,
        ).first { it >= 0 }
    }
}
