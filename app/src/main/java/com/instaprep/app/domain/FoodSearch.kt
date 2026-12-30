package com.instaprep.app.domain

/** An everyday snack or side with a plain name and a sensible portion, backed by a USDA entry. */
data class EverydayFood(val name: String, val fdcId: Int, val portion: Portion, val aliases: String = "")

/** Pure search logic for the built-in food list: word matching, ranking and the everyday picks. */
object FoodSearch {

    /** "strawberries" and "strawberry", "eggs" and "egg" reduce to the same stem. */
    fun stem(word: String): String = when {
        word.endsWith("ies") && word.length > 4 -> word.dropLast(3)
        word.endsWith("oes") -> word.dropLast(2)
        word.endsWith("ches") || word.endsWith("shes") -> word.dropLast(2)
        word.endsWith("s") && !word.endsWith("ss") && word.length > 3 -> word.dropLast(1)
        word.endsWith("y") && word.length > 3 -> word.dropLast(1)
        else -> word
    }

    private val splitter = Regex("[^a-z0-9]+")

    fun words(query: String): List<String> =
        query.lowercase().split(splitter).filter { it.length > 1 || (it.isNotEmpty() && it[0].isDigit()) }.map(::stem)

    /** Everyday foods matching [query]; all of them when it's blank. */
    fun everyday(query: String): List<EverydayFood> {
        val words = words(query)
        if (words.isEmpty()) return if (query.isBlank()) everydayFoods else emptyList()
        return everydayFoods.filter { food ->
            val tokens = "${food.name} ${food.aliases}".lowercase().split(splitter)
            words.all { w -> tokens.any { it.startsWith(w) } }
        }.sortedByDescending { food -> stem(food.name.lowercase().split(splitter).first()) == words.first() }
    }

    /** Patterns that must all be found in a food's name (each word as the start of a word). */
    fun patterns(words: List<String>): List<Regex> = words.map { Regex("(^|[^a-z0-9])${Regex.escape(it)}") }

    private val everydayCategories = setOf(
        "Fruits and Fruit Juices", "Vegetables and Vegetable Products", "Dairy and Egg Products",
        "Nut and Seed Products", "Legumes and Legume Products", "Baked Products", "Snacks", "Breakfast Cereals",
    )
    private val unusual = listOf(
        "dehydrated", "dried", "dry,", "powder", "peel", "juice", "imitation", "sheep", "buffalo", "duck", "goose",
        "quail", "goat", "human", "canned", "frozen", "low sodium", "condensed", "giblets",
    )
    private val brandWord = Regex("[A-Z]{4,}")

    /**
     * Higher is better. Prefers whole-word matches at the start of the name, plain raw foods and
     * everyday categories; pushes down brand items, unusual forms and long, fussy names.
     */
    fun score(name: String, category: String, hasPortions: Boolean, words: List<String>): Double {
        val low = name.lowercase()
        val all = low.split(splitter).filter { it.isNotEmpty() }.map(::stem)
        val first = low.substringBefore(',').split(splitter).filter { it.isNotEmpty() }.map(::stem)
        var s = words.count { it in all } * 18.0
        if (first.firstOrNull() == words.first()) s += 20
        if (first.containsAll(words)) s += 10
        s -= 6.0 * (first.size - words.size).coerceAtLeast(0)
        if (", raw" in low) s += 12
        if ("whole" in all) s += 4
        if (category in everydayCategories) s += 8
        if (hasPortions) s += 5
        s -= 10.0 * unusual.count { u -> u in low && words.none { it in u } }
        // Brand items go down the list unless the brand is what was searched for ("wendys").
        val brands = brandWord.findAll(name).map { it.value.lowercase() }.toList()
        if (brands.isNotEmpty() && brands.none { b -> words.any { b.startsWith(it) || it.startsWith(b) } }) s -= 12
        s -= low.count { it == ',' } * 3.0
        return s - low.length / 12.0
    }

    private fun f(name: String, id: Int, label: String, grams: Double, aliases: String = "") =
        EverydayFood(name, id, Portion(label, grams), aliases)

    /** Weights are USDA's for that measure, or a standard label serving (a string cheese stick is 1 oz). */
    val everydayFoods: List<EverydayFood> = listOf(
        f("Apple", 171688, "1 medium", 182.0),
        f("Banana", 173944, "1 medium", 118.0),
        f("String cheese", 171244, "1 stick", 28.0, "mozzarella cheese stick"),
        f("Greek yogurt, plain nonfat", 170894, "1 container", 170.0),
        f("Greek yogurt, vanilla nonfat", 170902, "1 container", 150.0),
        f("Egg, hard-boiled", 173424, "1 large", 50.0, "hard boiled eggs"),
        f("Cottage cheese, 2%", 172182, "½ cup", 113.0),
        f("Almonds", 170567, "1 oz (about 23)", 28.4, "nuts"),
        f("Baby carrots", 168568, "10 carrots", 100.0),
        f("Grapes", 174683, "1 cup", 151.0),
        f("Strawberries", 167762, "1 cup", 144.0, "berries"),
        f("Blueberries", 171711, "1 cup", 148.0, "berries"),
        f("Raspberries", 167755, "1 cup", 123.0, "berries"),
        f("Orange", 169097, "1 medium", 131.0),
        f("Mandarin orange", 169105, "1 small", 76.0, "clementine tangerine cutie halo"),
        f("Pear", 169118, "1 medium", 178.0),
        f("Peach", 169928, "1 medium", 150.0),
        f("Plum", 169949, "1 medium", 66.0),
        f("Kiwi", 168153, "1 medium", 69.0, "kiwifruit"),
        f("Mango", 169910, "1 cup", 165.0),
        f("Pineapple", 169124, "1 cup", 165.0),
        f("Watermelon", 167765, "1 cup", 152.0),
        f("Cherries", 171719, "1 cup", 138.0),
        f("Avocado", 171705, "½ avocado", 100.5),
        f("Applesauce, unsweetened", 167772, "½ cup", 122.0, "apple sauce"),
        f("Raisins", 168165, "1 small box", 43.0),
        f("Celery", 169988, "1 large stalk", 64.0),
        f("Cucumber", 168409, "1 cup", 104.0),
        f("Cherry tomatoes", 170457, "1 cup", 149.0, "grape tomatoes"),
        f("Bell pepper", 170108, "1 medium", 119.0, "red pepper sweet"),
        f("Broccoli", 170379, "1 cup", 91.0),
        f("Edamame", 168411, "1 cup", 155.0),
        f("Cheddar cheese", 170899, "1 slice", 28.0),
        f("Milk, 2%", 171267, "1 cup", 244.0),
        f("Peanuts", 174262, "1 oz", 28.4, "nuts"),
        f("Cashews", 169421, "1 oz", 28.4, "nuts"),
        f("Walnuts", 170187, "1 oz (14 halves)", 28.4, "nuts"),
        f("Pistachios", 169426, "1 oz (49 kernels)", 28.4, "nuts"),
        f("Trail mix", 167561, "1 oz", 28.4),
        f("Sunflower seeds", 169418, "1 oz", 28.4),
        f("Peanut butter", 174294, "2 tbsp", 32.0),
        f("Hummus", 174289, "2 tbsp", 30.0),
        f("Salsa", 174524, "2 tbsp", 36.0),
        f("Popcorn, air-popped", 167959, "3 cups", 24.0),
        f("Pretzels", 167555, "1 oz", 28.4),
        f("Tortilla chips", 173143, "1 oz", 28.4),
        f("Potato chips", 169677, "1 oz (22 chips)", 28.0),
        f("Whole-wheat crackers", 172749, "6 crackers", 28.0, "wheat crackers"),
        f("Rice cake", 170250, "1 cake", 9.0),
        f("Granola bar", 167954, "1 bar", 28.0),
        f("Beef jerky", 167536, "1 oz", 28.4),
        f("Dark chocolate", 170273, "1 oz", 28.4),
        f("Turkey breast, deli", 174572, "2 oz", 57.0, "lunch meat sliced turkey"),
        f("Ham, deli", 173863, "2 oz", 57.0, "lunch meat sliced"),
        f("Tuna, canned in water", 173709, "1 can", 165.0),
        f("Chicken breast, cooked", 171477, "3 oz", 85.0, "grilled chicken"),
        f("Whole-wheat bread", 172688, "1 slice", 32.0, "wheat toast"),
        f("Bagel, plain", 174899, "1 bagel", 99.0),
        f("English muffin, whole-wheat", 172762, "1 muffin", 66.0),
        f("Oatmeal, cooked", 173905, "1 cup", 234.0, "oats"),
        f("White rice, cooked", 168878, "1 cup", 158.0),
    )
}
