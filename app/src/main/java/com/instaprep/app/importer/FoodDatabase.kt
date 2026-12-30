package com.instaprep.app.importer

import android.content.Context
import com.instaprep.app.domain.EverydayFood
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.domain.FoodSearch
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.Portion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** A food from search: the built-in USDA list, USDA online or Open Food Facts. */
data class FoodHit(
    val name: String,
    val detail: String,
    val info: FoodInfo,
    /** UPC/EAN when the source lists one. */
    val detailBarcode: String? = null,
    /** The category to file it under, when the source says what it is (restaurant menus). */
    val category: String? = null,
) {
    val perPortion: Nutrients? get() = info.nutrientsFor()
}

/** Matches from the built-in list: everyday foods with plain names first, then the full USDA list. */
data class CommonFoods(val everyday: List<FoodHit>, val more: List<FoodHit>)

/**
 * The built-in list of common foods (USDA FoodData Central, SR Legacy, public domain), bundled as
 * assets/usda_foods.json and searched offline. Loaded into memory on first use.
 *
 * The file is plain JSON on purpose: the APK compresses it anyway, and Android's build tools
 * unpack and rename any asset ending in ".gz", so a gzipped file isn't there under its own name.
 */
object FoodDatabase {
    const val ASSET = "usda_foods.json"

    class Entry(
        val id: Int,
        val name: String,
        val lower: String,
        val category: String,
        val per100: Nutrients,
        val portions: List<Portion>,
    )

    private val nleaServing = Regex("NLEA serving", RegexOption.IGNORE_CASE)
    private val lock = Mutex()
    private var entries: List<Entry>? = null

    private suspend fun load(context: Context): List<Entry> = lock.withLock {
        entries ?: withContext(Dispatchers.IO) {
            parse(context.assets.open(ASSET).use { it.readBytes().decodeToString() })
        }.also { entries = it }
    }

    fun parse(text: String): List<Entry> {
        val root = JSONObject(text)
        val cats = root.getJSONArray("categories")
        val foods = root.getJSONArray("foods")
        return List(foods.length()) { i ->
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
                    // "NLEA serving" is USDA's name for the serving size used on nutrition labels.
                    Portion(p.getString(0).replace(nleaServing, "label serving"), p.getDouble(1))
                },
            )
        }
    }

    /** Searches the built-in list. A blank [query] returns all the everyday foods. */
    suspend fun search(context: Context, query: String, limit: Int = 30): CommonFoods {
        val all = load(context)
        return withContext(Dispatchers.Default) { search(all, query, limit) }
    }

    fun search(all: List<Entry>, query: String, limit: Int = 30): CommonFoods {
        val picks = FoodSearch.everyday(query)
        val byId = if (picks.isEmpty()) emptyMap() else {
            val ids = picks.map { it.fdcId }.toSet()
            all.filter { it.id in ids }.associateBy { it.id }
        }
        val everyday = picks.mapNotNull { p -> byId[p.fdcId]?.let { everydayHit(p, it) } }

        val words = FoodSearch.words(query)
        if (words.isEmpty() || query.trim().length < 2) return CommonFoods(everyday, emptyList())
        val patterns = FoodSearch.patterns(words)
        val more = all.asSequence()
            .filter { e -> e.id !in byId && patterns.all { it.containsMatchIn(e.lower) } }
            .map { e -> e to FoodSearch.score(e.name, e.category, e.portions.isNotEmpty(), words) }
            .sortedByDescending { it.second }
            .take(limit)
            .map { (e, _) -> toHit(e) }
            .toList()
        return CommonFoods(everyday, more)
    }

    private fun everydayHit(food: EverydayFood, e: Entry): FoodHit {
        val grams = food.portion.grams ?: 0.0
        val others = e.portions.filter { p -> abs((p.grams ?: 0.0) - grams) > 0.5 }
        return FoodHit(
            name = food.name,
            detail = "",
            info = FoodInfo(
                source = FoodInfo.SOURCE_USDA,
                ref = e.id.toString(),
                per100g = e.per100,
                portions = (listOf(food.portion) + others + Portion("100 g", 100.0)).distinctBy { it.label },
                portionIndex = 0,
            ),
        )
    }

    private fun toHit(e: Entry): FoodHit {
        val portions = (e.portions + Portion("100 g", 100.0)).distinctBy { it.label }
        return FoodHit(
            name = e.name,
            detail = e.category,
            info = FoodInfo(
                source = FoodInfo.SOURCE_USDA,
                ref = e.id.toString(),
                per100g = e.per100,
                portions = portions,
                portionIndex = defaultPortion(portions),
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
