package com.instaprep.app.data

/**
 * Starter pack 3 (0.2.4): 40 high-protein recipes, including desserts, picked from the sites'
 * own high-protein collections. Only links are bundled: the phone imports each one from its page,
 * exactly like pasting the link (ingredients, steps, servings, published nutrition and the page's
 * photo where the site allows it). Links that can't be reached yet are retried on later launches.
 */
object StarterPack3 {
    const val VERSION = 3
    const val TAG = "high protein"

    /** Link to the recipe, and the category it goes in. */
    val links: List<Pair<String, String>> = listOf(
        // Breakfast
        "https://www.skinnytaste.com/breakfast-quesadilla/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/high-protein-oat-waffles/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/cottage-cheese-egg-and-sausage-frittata/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/egg-white-muffins/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/banana-nut-protein-oats/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/crustless-ham-and-cheese-quiche/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/high-protein-scrambled-eggs-with-cottage-cheese/" to Categories.BREAKFAST,
        "https://www.skinnytaste.com/huevos-rancheros/" to Categories.BREAKFAST,
        // Lunch
        "https://www.skinnytaste.com/taco-salad-meal-prep/" to Categories.LUNCH,
        "https://www.skinnytaste.com/tuna-egg-salad/" to Categories.LUNCH,
        "https://www.eatingbirdfood.com/turkey-taco-meal-prep-bowl/" to Categories.LUNCH,
        "https://www.eatingbirdfood.com/chicken-tortilla-soup/" to Categories.LUNCH,
        "https://www.eatingbirdfood.com/lemon-chicken-orzo-soup/" to Categories.LUNCH,
        "https://www.eatingbirdfood.com/bbq-chicken-salad/" to Categories.LUNCH,
        "https://www.eatingbirdfood.com/chicken-avocado-club-salad/" to Categories.LUNCH,
        "https://www.eatingbirdfood.com/kale-caesar-salad-shrimp/" to Categories.LUNCH,
        // Dinner
        "https://www.skinnytaste.com/ground-beef-and-broccoli-stir-fry/" to Categories.DINNER,
        "https://www.skinnytaste.com/white-bean-turkey-chili-4-pts/" to Categories.DINNER,
        "https://www.skinnytaste.com/lighter-chicken-francese-83-pts/" to Categories.DINNER,
        "https://www.skinnytaste.com/slow-cooker-birria-tacos-recipe/" to Categories.DINNER,
        "https://www.skinnytaste.com/beef-ragu/" to Categories.DINNER,
        "https://www.skinnytaste.com/slow-cooker-lemon-feta-chicken/" to Categories.DINNER,
        "https://www.skinnytaste.com/one-pot-chicken-tikka-and-rice/" to Categories.DINNER,
        "https://www.skinnytaste.com/slow-cooker-chicken-carnitas/" to Categories.DINNER,
        "https://www.skinnytaste.com/turkey-and-black-bean-enchiladas/" to Categories.DINNER,
        "https://www.skinnytaste.com/crockpot-chicken-with-apples/" to Categories.DINNER,
        "https://www.skinnytaste.com/bacon-wrapped-pork-tenderloin/" to Categories.DINNER,
        "https://www.skinnytaste.com/maple-dijon-sheet-pan-chicken/" to Categories.DINNER,
        "https://www.skinnytaste.com/embarrassingly-easy-crock-pot-salsa/" to Categories.DINNER,
        "https://www.skinnytaste.com/slow-cooker-chicken-tacos/" to Categories.DINNER,
        "https://www.skinnytaste.com/lemon-pepper-chicken-wings/" to Categories.DINNER,
        "https://www.skinnytaste.com/turkey-burgers-with-apples-and-gruyere/" to Categories.DINNER,
        // Snacks
        "https://www.skinnytaste.com/high-protein-whipped-cottage-cheese-bowls/" to Categories.SNACK,
        "https://www.skinnytaste.com/savory-cottage-cheese-bowl/" to Categories.SNACK,
        // Desserts
        "https://thebigmansworld.com/cottage-cheese-brownies/" to Categories.DESSERT,
        "https://thebigmansworld.com/cottage-cheese-chocolate-mousse/" to Categories.DESSERT,
        "https://thebigmansworld.com/protein-cheesecake/" to Categories.DESSERT,
        "https://thebigmansworld.com/cottage-cheese-ice-cream/" to Categories.DESSERT,
        "https://thebigmansworld.com/protein-banana-bread/" to Categories.DESSERT,
        "https://www.skinnytaste.com/protein-cookies/" to Categories.DESSERT,
    )
}
