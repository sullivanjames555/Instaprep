package com.instaprep.app.domain

import com.instaprep.app.data.Categories
import org.json.JSONObject
import kotlin.math.roundToInt

/** One thing on a restaurant's menu, with the restaurant's own numbers for the order as sold. */
data class MenuItem(
    val section: String,
    val kind: Kind,
    val name: String,
    val portion: String,
    val nutrients: Nutrients,
) {
    enum class Kind { MAIN, SIDE, SWEET, DRINK, EXTRA }

    val calories: Double get() = nutrients.calories ?: 0.0
    val protein: Double get() = nutrients.protein ?: 0.0
    val isKids: Boolean get() = section.startsWith("Kids")
    val isBreakfast: Boolean get() = section.startsWith("Breakfast")
}

/** A restaurant's published nutrition, bundled with the app. [asOf] is when the numbers were read. */
data class Restaurant(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val region: String,
    val asOf: String,
    val source: String,
    val url: String,
    val items: List<MenuItem>,
) {
    internal val nameTokens: List<String> = Restaurants.tokens(name)
    private val aliasTokens: Set<String> = aliases.map { FoodSearch.stem(it) }.toSet()

    /**
     * The words of a search left over once this restaurant's name is taken out, or null if it isn't
     * named: "taco bell crunchy" leaves "crunchy". "taco" alone doesn't name Taco Bell, "tims" does
     * name Tim Hortons, and a half-typed "tim hor" counts.
     */
    internal fun wordsAfterName(words: List<String>): List<String>? {
        words.indexOfFirst { it in aliasTokens }.takeIf { it >= 0 }?.let { at ->
            // "tim hortons": the rest of the name goes too.
            return words.filterIndexed { i, w -> i != at && nameTokens.none { it == w || (w.length > 2 && it.startsWith(w)) } }
        }
        val n = nameTokens.size
        for (at in 0..words.size - n) {
            val part = words.subList(at, at + n)
            val named = part.withIndex().all { (i, w) ->
                w == nameTokens[i] || (i == n - 1 && nameTokens[i].startsWith(w) && w.length >= (if (n == 1) 6 else 2))
            }
            if (named) return words.take(at) + words.drop(at + n)
        }
        return null
    }

    /** The food record for [item], saved like any other food but kept off the grocery list. */
    fun food(item: MenuItem) = FoodInfo(
        source = FoodInfo.SOURCE_RESTAURANT,
        ref = "$id/${Restaurants.slug(item.name)}",
        brand = name,
        perPortion = item.nutrients,
        portions = listOf(Portion(item.portion, null)),
        url = url,
    )

    /** "Crunchy Taco (Taco Bell)", so it's clear where it's from in the plan and in Your foods. */
    fun title(item: MenuItem) = "${item.name} ($name)"
}

/** Parses and searches the bundled restaurant menus (assets/restaurants.json). Works offline. */
object Restaurants {
    const val ASSET = "restaurants.json"

    fun parse(text: String): List<Restaurant> {
        val list = JSONObject(text).getJSONArray("restaurants")
        return List(list.length()) { i ->
            val r = list.getJSONObject(i)
            val items = r.getJSONArray("items")
            Restaurant(
                id = r.getString("id"),
                name = r.getString("name"),
                aliases = r.getJSONArray("aliases").let { a -> List(a.length()) { a.getString(it) } },
                region = r.getString("region"),
                asOf = r.getString("asOf"),
                source = r.getString("source"),
                url = r.getString("url"),
                items = List(items.length()) { j ->
                    val m = items.getJSONArray(j)
                    fun d(k: Int) = if (m.isNull(k)) null else m.optDouble(k).takeUnless { it.isNaN() }
                    MenuItem(
                        section = m.getString(0),
                        kind = MenuItem.Kind.valueOf(m.getString(1).uppercase()),
                        name = m.getString(2),
                        portion = m.getString(3),
                        nutrients = Nutrients(
                            calories = d(4), protein = d(5), carbs = d(6), fat = d(7),
                            fiber = d(8), sugar = d(9), sodium = d(10),
                        ),
                    )
                },
            )
        }
    }

    fun slug(name: String): String = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** Search words with apostrophes dropped, so "mcdonalds" and "McDonald's" are the same. */
    fun tokens(text: String): List<String> =
        FoodSearch.words(text.replace("'", "").replace("’", ""))

    data class Match(val restaurant: Restaurant, val item: MenuItem)

    /** The restaurant someone is naming ("tims", "mcdonalds big mac"), if any. */
    fun named(all: List<Restaurant>, query: String): Restaurant? {
        val words = tokens(query)
        return if (words.isEmpty()) null else all.firstOrNull { it.wordsAfterName(words) != null }
    }

    /**
     * Menu items whose name has every word of [query] (leaving out the restaurant's own name), best
     * match first. Naming only the restaurant returns nothing here; show its menu instead.
     */
    fun search(all: List<Restaurant>, query: String, limit: Int = 12): List<Match> {
        val words = tokens(query)
        if (words.isEmpty() || query.trim().length < 2) return emptyList()
        val named = named(all, query)
        val left = named?.wordsAfterName(words) ?: words
        if (left.isEmpty()) return emptyList()
        return (named?.let { listOf(it) } ?: all).flatMap { r ->
            r.items.mapNotNull { item ->
                val own = tokens(item.name)
                if (left.any { w -> own.none { it.startsWith(w) } }) return@mapNotNull null
                val score = left.count { it in own } * 10 + (if (own.first() == left.first()) 8 else 0) - own.size
                Match(r, item) to score
            }
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    /** True for an older USDA entry ("McDONALD'S, BIG MAC") from a restaurant that has its own menu here. */
    fun replaces(all: List<Restaurant>, usdaName: String): Boolean {
        val words = tokens(usdaName)
        return all.any { r -> words.size > r.nameTokens.size && words.take(r.nameTokens.size) == r.nameTokens }
    }

    /** Items on one menu matching [query]; the whole menu when it's blank. */
    fun filter(restaurant: Restaurant, query: String): List<MenuItem> {
        val words = tokens(query).let { restaurant.wordsAfterName(it) ?: it }
        if (words.isEmpty()) return restaurant.items
        return restaurant.items.filter { item ->
            val own = tokens("${item.section} ${item.name}")
            words.all { w -> own.any { it.startsWith(w) } }
        }
    }

    /** A sensible category when saving, so a burger isn't filed (or suggested) as a snack. */
    fun category(item: MenuItem): String = when (item.kind) {
        MenuItem.Kind.MAIN -> if (item.isBreakfast) Categories.BREAKFAST else Categories.DINNER
        MenuItem.Kind.SIDE, MenuItem.Kind.EXTRA -> Categories.SIDE
        MenuItem.Kind.SWEET -> Categories.DESSERT
        MenuItem.Kind.DRINK -> Categories.SNACK
    }
}

/**
 * Picks the lighter things on a restaurant menu for one person: what fits the calories for one meal,
 * ranked by how much of it is protein, with fat and high sodium counting against it. It's arithmetic
 * on the restaurant's own numbers, not medical advice, and it knows nothing about allergens.
 */
object LighterPicks {
    /** Used when someone has no calorie target. */
    const val DEFAULT_MEAL = 600
    private const val MIN_PROTEIN = 12.0
    private const val SMALL = 200.0

    data class Budget(val calories: Int, val reason: String)
    data class Picks(val budget: Budget, val mains: List<MenuItem>, val sides: List<MenuItem>, val sweets: List<MenuItem>)

    /**
     * What one meal can be: a third of the day's target, or what's left of it if that's less.
     * [eaten] is only what's been checked off, since eating out usually replaces a planned meal.
     */
    fun budget(target: Int?, eaten: Double, name: String): Budget {
        if (target == null || target <= 0) {
            return Budget(DEFAULT_MEAL, "Up to $DEFAULT_MEAL calories. Set a calorie target under More → Household to fit these to $name.")
        }
        val day = "%,d".format(target)
        val third = (target / 3.0 / 10).roundToInt() * 10
        val left = (((target - eaten) / 10).roundToInt() * 10).coerceAtLeast(0)
        return if (left >= third) Budget(third, "Up to about $third calories, a third of $name's $day for the day.")
        else Budget(left, "Up to about $left calories, what's left of $name's $day today.")
    }

    /** Higher is lighter: protein's share of the calories, less half of fat's, less a bit for salt over 800 mg. */
    fun score(item: MenuItem): Double {
        val n = item.nutrients
        val salt = ((n.sodium ?: 0.0) - 800).coerceAtLeast(0.0) / 8000
        return (4 * item.protein - 4.5 * (n.fat ?: 0.0)) / item.calories - salt
    }

    /**
     * Picks for one menu. In the [morning] a restaurant with a breakfast menu shows that; the rest of
     * the day it's left out. Kids' meals aren't suggested. [skip] leaves out what someone can't have.
     */
    fun pick(menu: Restaurant, budget: Budget, morning: Boolean, skip: (MenuItem) -> Boolean = { false }): Picks {
        val items = menu.items.filterNot { it.isKids || skip(it) }
        fun mains(breakfast: Boolean) = items.asSequence()
            .filter { it.kind == MenuItem.Kind.MAIN && it.isBreakfast == breakfast }
            .filter { it.calories in 1.0..budget.calories.toDouble() && it.protein >= MIN_PROTEIN }
            .sortedByDescending { score(it) }
            // "Soft Taco, Chicken" and "Soft Taco, Beef" are the same dish; keep the better one.
            .distinctBy { it.name.substringBefore(',').lowercase() }
            .take(5)
            .toList()
        fun small(kind: MenuItem.Kind, limit: Int) = items
            .filter { it.kind == kind && it.calories in 1.0..minOf(SMALL, budget.calories.toDouble()) }
            .sortedBy { it.calories }
            .take(limit)
        return Picks(
            budget = budget,
            mains = if (morning) mains(true).ifEmpty { mains(false) } else mains(false),
            sides = small(MenuItem.Kind.SIDE, 3),
            sweets = small(MenuItem.Kind.SWEET, 2),
        )
    }
}
