package com.instaprep.app

import com.instaprep.app.backup.JsonMapping
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.SeedRecipes
import com.instaprep.app.data.StarterPack2
import com.instaprep.app.domain.CalorieCheck
import com.instaprep.app.domain.CalorieFinding.Verdict
import com.instaprep.app.domain.CheckedLine
import com.instaprep.app.domain.IngredientTable
import com.instaprep.app.domain.ListedNutrition
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.RecipeNutrition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class CalorieCheckTest {
    private val table = IngredientTable.parse(File("src/main/assets/${IngredientTable.ASSET}").readText())
    private val builtIn = SeedRecipes.all + StarterPack2.all

    private fun line(text: String) = CalorieCheck.check(table, text)

    /** Checks what a line was read as: the ingredient and its weight, within 3%. */
    private fun reads(text: String, name: String, grams: Double) {
        val l = line(text)
        assertTrue("$text -> $l", l is CheckedLine.Counted)
        l as CheckedLine.Counted
        assertEquals(text, name, l.food.name)
        assertEquals(text, grams, l.grams, grams * 0.03)
    }

    private fun finding(title: String) = RecipeNutrition.check(table, builtIn.first { it.title == title })

    @Test
    fun weightsAndMeasures() {
        reads("1½ lb boneless skinless chicken breast", "chicken breast", 680.0)
        reads("2 (15 oz) cans cannellini beans, drained and rinsed", "cannellini bean", 510.0)
        reads("one 15-ounce can black beans, drained", "black bean", 255.0)
        reads("15 oz. can pinto beans (drained and rinsed)", "pinto bean", 264.0)
        reads("1 cup plus 2 tablespoons all-purpose flour", "all purpose flour", 141.0)
        reads("2 cups (240g) all purpose flour", "all purpose flour", 240.0)
        reads("4 boneless, skinless chicken breasts (6 oz each)", "chicken breast", 680.0)
        reads("4 chicken breasts (about 2 pounds)", "chicken breast", 907.0)
        reads("2 to 3 pounds pork shoulder", "pork shoulder", 1134.0)
        reads("3 lb bone-in skinless chicken thighs", "chicken thigh", 1021.0)
        reads("2 lbs bone-in chicken wings", "chicken wing", 499.0)
        reads("1 T olive oil", "olive oil", 13.5)
        reads("4 garlic cloves, minced", "garlic clove", 12.0)
        reads("2 cloves garlic, minced", "garlic", 6.0)
        reads("1 x 400g can chopped tomatoes", "tomato", 400.0)
        reads("1 cup vegetable oil, for frying", "vegetable oil", 26.0)
        // From real recipe pages
        reads("1-1/2 lbs boneless skinless chicken breast", "chicken breast", 680.0)
        reads("8 6-inch whole wheat flour tortillas", "whole wheat tortilla", 240.0)
        reads("6 slices uncured turkey bacon (cut in half (from 1 8 oz package))", "turkey bacon", 96.0)
        reads("8 chicken drumsticks (skin removed (about 30 oz total after))", "chicken drumstick", 612.0)
        reads("2/3 cup liquid Orgain's vanilla protein shake", "vanilla protein shake", 160.0)
        reads("1-inch piece fresh ginger", "fresh ginger", 15.0)
        reads("1 whole chicken", "whole chicken", 1200.0)
        reads("2 whole eggs", "whole egg", 100.0)
        reads("16 ounce carton egg whites", "egg white", 454.0)
    }

    @Test
    fun picksTheRightIngredient() {
        fun name(text: String) = (line(text) as CheckedLine.Counted).food.name
        assertEquals("chicken broth", name("1 cup chicken or vegetable broth"))
        assertEquals("ground turkey", name("1 lb ground turkey or beef"))
        assertEquals("butter", name("1 tablespoon butter or olive oil"))
        assertEquals("low fat greek yogurt", name("1 cup low-fat or nonfat Greek yogurt"))
        assertEquals("99 ground turkey", name("1 lb 99% lean ground turkey"))
        assertEquals("90 ground beef", name("1 lb 90/10 ground beef"))
        assertEquals("ground beef", name("1 lb ground beef (80/20)"))
        assertEquals("tuna", name("6 oz tuna in water, drained"))
        assertEquals("shredded rotisserie chicken", name("4 cups shredded rotisserie chicken"))
        assertEquals("quinoa", name("1 cup uncooked quinoa"))
        assertEquals("cooked quinoa", name("1 cup cooked quinoa"))
        assertEquals("pasta", name("8 oz pasta, cooked according to package directions"))
        assertEquals("half and half", name("¾ cup half-and-half"))
        assertEquals("93 ground beef", name("1 pound ground beef (93% lean )"))
        assertEquals("coconut milk", name("1 can unsweetened coconut milk"))
        assertEquals("refried bean", name("1 can vegetarian refried beans"))
        assertEquals("unsweetened almond milk", name("1 cup unsweetened vanilla almond milk"))
        assertEquals("99% lean ground turkey", (line("1 lb 99% lean ground turkey") as CheckedLine.Counted).food.label)
        assertEquals("2% cottage cheese", (line("1 cup 2% cottage cheese") as CheckedLine.Counted).food.label)
        assertEquals("chicken breast", (line("1 chicken breast") as CheckedLine.Counted).food.label)
    }

    @Test
    fun leavesOutWhatItShouldAndAdmitsWhatItDoesNotKnow() {
        listOf("Kosher salt and freshly ground black pepper, to taste", "1 bunch cilantro", "For the sauce:", "2¼ cups water", "a pinch of salt", "1 Slow Cooker",
            "1 orange, zest of", "1 large Parmesan cheese rind")
            .forEach { assertTrue(it, line(it) is CheckedLine.Nothing) }
        listOf("1 jalapeño, diced (optional)", "Taco shells or tortillas", "1 tsp za'atar")
            .forEach { assertTrue(it, line(it) is CheckedLine.LeftOut) }
        listOf("1 can cheddar cheese soup", "1 cup ice cream", "2 tbsp vegan butter", "7- inch low carb tortillas (or gluten-free)", "1/2 cup peanut butter chips", "1 cup crushed pretzels")
            .forEach { assertTrue(it, line(it) is CheckedLine.Unknown) }
        // Nonsense never crashes the check.
        listOf("1", "½", "12 oz.", "1 (12 oz", "1 1 1", "1/0 cup milk", "(", "🍗 chicken", "1 cup", "- ", "or").forEach { line(it) }
    }

    /** Recipes with calories published by the site: the check has to agree, or say why not. */
    @Test
    fun agreesWithPublishedCalories() {
        val right = listOf(
            "Chicken Fried Rice", "High Protein Baked Ziti", "Chicken Flatbread Pizza", "Garlic Butter Chicken Bites and Potatoes",
            "Protein Overnight Oats", "Tuna and White Bean Salad", "Freezer Breakfast Burritos",
            "Cheesy Rotisserie Chicken Enchilada Skillet", "One Pot Cheeseburger Pasta", "Fluffy Greek Yogurt Pancakes",
            "Greek Yogurt Chicken Salad",
        )
        right.forEach { title ->
            val f = finding(title)
            assertEquals(title, Verdict.LOOKS_RIGHT, f.verdict)
            assertTrue("$title ${f.estimate.calories}", abs(f.estimate.calories - f.listed!!) <= f.listed!! * 0.2)
        }
        // These sites leave the bun, rice or pasta out of their number.
        mapOf(
            "BBQ Pulled Chicken Sliders" to "slider buns", "Turkey Sloppy Joes" to "hamburger buns",
            "Slow Cooker Honey Garlic Chicken" to "rice", "Turkey Meatballs in Tomato Sauce" to "spaghetti",
        ).forEach { (title, side) ->
            val f = finding(title)
            assertEquals(title, Verdict.LISTED_TOO_LOW, f.verdict)
            assertTrue(title, side in f.sideNotCounted!!.text)
            assertTrue(RecipeNutrition.message(f), "seems to leave out the" in RecipeNutrition.message(f))
        }
    }

    /** Lists 6,370 calories a serving on the site: the whole chicken's, not one serving's. */
    @Test
    fun catchesATypicalSiteMistake() {
        val e = CalorieCheck.estimate(table, listOf("4-5 lb. whole chicken", "1 medium lemon", "1/2 bulb garlic", "1/4 bunch parsley"), 6)
        val f = CalorieCheck.compare(6369.7, e)
        assertEquals(Verdict.LISTED_TOO_HIGH, f.verdict)
        assertTrue(e.calories in 350.0..600.0)
        assertEquals(6370.0, CalorieCheck.macroMismatch(1500.0, 372.6, 20.6, 526.2)!!, 70.0)
        assertNull(CalorieCheck.macroMismatch(505.0, 39.0, 67.0, 10.0))
        assertNull(CalorieCheck.macroMismatch(505.0, 39.0, null, 10.0))
    }

    @Test
    fun recipesWithoutCaloriesGetAnEstimateOnlyWhenEverythingIsCounted() {
        builtIn.filter { it.calories == null }.forEach {
            val f = RecipeNutrition.check(table, it)
            assertEquals(it.title, Verdict.NOT_LISTED, f.verdict)
        }
        val r = RecipeEntity(title = "x", servings = 2, ingredients = listOf("1 lb ground beef", "2 cups mystery powder"))
        val f = RecipeNutrition.check(table, r)
        assertEquals(Verdict.CANT_TELL, f.verdict)
        assertTrue("mystery powder" in RecipeNutrition.message(f))
        assertEquals(r, RecipeNutrition.withEstimate(r, f.estimate))
        // Known ingredients alone can still show that a listed number is too low.
        assertEquals(Verdict.LISTED_TOO_LOW, CalorieCheck.compare(150.0, f.estimate).verdict)
    }

    @Test
    fun anEstimateCanAlwaysBeUndone() {
        val sliders = builtIn.first { it.title == "BBQ Pulled Chicken Sliders" }
        val changed = RecipeNutrition.withEstimate(sliders, RecipeNutrition.check(table, sliders).estimate)
        assertTrue(changed.isEstimated)
        assertEquals(380.0, changed.calories!!, 0.01)
        assertEquals(214.0, RecipeNutrition.listed(changed).calories!!, 0.01)
        // Checking again still compares with the site's number, and using it twice doesn't lose it.
        assertEquals(214.0, RecipeNutrition.check(table, changed).listed!!, 0.01)
        val twice = RecipeNutrition.withEstimate(changed, RecipeNutrition.check(table, changed).estimate)
        assertEquals(sliders, RecipeNutrition.withListed(twice))

        val bites = builtIn.first { it.title == "Spinach Cheese Egg Bites" }
        val filled = RecipeNutrition.withEstimate(bites, RecipeNutrition.check(table, bites).estimate)
        assertEquals(70.0, filled.calories!!, 0.01)
        assertEquals(bites, RecipeNutrition.withListed(filled))
        assertFalse(RecipeNutrition.withListed(filled).isEstimated)

        val n = Nutrients(505.0, null, 67.5, 0.0)
        assertEquals(n, ListedNutrition.decode(ListedNutrition.encode(n)))
        assertNull(ListedNutrition.decode(null))
        val saved = com.instaprep.app.data.Snapshot(listOf(changed), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(changed, JsonMapping.snapshotFromJson(JsonMapping.snapshotToJson(saved)).recipes.single())
    }
}
