package com.instaprep.app

import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.SeedRecipes
import com.instaprep.app.data.StarterPack2
import com.instaprep.app.domain.CalorieCheck
import com.instaprep.app.domain.CalorieFinding.Verdict
import com.instaprep.app.domain.CheckedLine
import com.instaprep.app.domain.FoodAmounts
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.domain.IngredientMatch
import com.instaprep.app.domain.IngredientTable
import com.instaprep.app.domain.Nutrients
import com.instaprep.app.domain.Portion
import com.instaprep.app.domain.RecipeNutrition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IngredientMatchTest {
    private val table = IngredientTable.parse(File("src/main/assets/${IngredientTable.ASSET}").readText())

    /** A packaged food as a barcode lookup returns it: per 100 g, with a serving from the label. */
    private val turkey = FoodInfo(
        source = FoodInfo.SOURCE_OFF, ref = "0042222870118", brand = "Jennie-O",
        per100g = Nutrients(107.0, 23.2, 0.0, 1.3), portions = listOf(Portion("4 oz (112 g)", 112.0)),
    )
    private val buns = FoodInfo(
        source = FoodInfo.SOURCE_OFF, ref = "1", per100g = Nutrients(280.0, 9.0, 50.0, 4.0), portions = listOf(Portion("1 bun (43 g)", 43.0)),
    )
    private val yogurt = FoodInfo(
        source = FoodInfo.SOURCE_OFF, ref = "2", per100g = Nutrients(59.0, 10.0, 3.6, 0.4), portions = listOf(Portion("3/4 cup (170 g)", 170.0)),
    )

    private fun suggest(line: String, info: FoodInfo) = FoodAmounts.suggest(line, CalorieCheck.check(table, line), info)
        .let { (a, u) -> "${FoodAmounts.amountText(a)} ${FoodAmounts.unitName(u)}" }

    @Test
    fun readsTheAmountFromTheLine() {
        assertEquals("1.5 lb", suggest("1½ lb lean ground turkey", turkey))
        assertEquals("20 oz", suggest("20 oz ground turkey", turkey))
        assertEquals("12 bun (43 g)", suggest("12 slider buns", buns))
        assertEquals("2 cup", suggest("2 cups plain Greek yogurt", yogurt))
        assertEquals("3 Tbsp", suggest("3 tablespoons Greek yogurt", yogurt))
        // InstaPrep knows a drained can and an onion; the food only knows its own serving.
        val beans = buns.copy(portions = listOf(Portion("1/2 cup (130 g)", 130.0)))
        assertEquals("510 g", suggest("2 (15 oz) cans black beans, drained and rinsed", beans))
        assertEquals("110 g", suggest("1 onion, diced", turkey))
        // Nothing to go on: one serving.
        assertEquals("1 serving (4 oz (112 g))", suggest("ground meat of your choice", turkey))
        val label = FoodInfo(source = FoodInfo.SOURCE_MANUAL, perPortion = Nutrients(200.0, 20.0, 5.0, 9.0), portions = listOf(Portion("1 bar", null)))
        assertEquals("3 bar", suggest("3 protein bars", label))
    }

    @Test
    fun countsWithThePickedFood() {
        val lines = listOf("1½ lb lean ground turkey", "12 slider buns", "1 tsp salt")
        val m = listOf(
            IngredientMatch(lines[0], "Ground turkey breast", turkey, 1.5, FoodAmounts.POUND),
            IngredientMatch(lines[1], "Slider buns", buns, 12.0, buns.portions[0]),
        )
        val guess = CalorieCheck.estimate(table, lines, 6)
        assertFalse(guess.isAllMatched)
        val half = CalorieCheck.estimate(table, lines, 6, m.take(1))
        assertTrue(half.isComplete)
        assertFalse(half.isAllMatched)
        val all = CalorieCheck.estimate(table, lines, 6, m)
        assertTrue(all.isAllMatched)
        // 680.4 g × 1.07 + 516 g × 2.80
        assertEquals(728.0 + 1444.8, all.total.calories!!, 0.5)
        assertEquals(362, RecipeNutrition.calories(all))
        assertEquals("No calories listed. The ingredients add up to 362 a serving.", RecipeNutrition.message(CalorieCheck.compare(null, all)))
        // Leaving one out on purpose still gives a finished count.
        val without = CalorieCheck.estimate(table, lines, 6, listOf(m[0], IngredientMatch.leftOut(lines[1])))
        assertTrue(without.isAllMatched)
        assertEquals(121, RecipeNutrition.calories(without))
    }

    @Test
    fun aMatchFinishesACountInstaPrepCouldNot() {
        val r = RecipeEntity(title = "x", servings = 2, ingredients = listOf("8 oz Impossible ground vegan beef", "2 cups cooked rice"))
        assertEquals(Verdict.CANT_TELL, RecipeNutrition.check(table, r).verdict)
        val m = IngredientMatch(r.ingredients[0], "Impossible beef", turkey.copy(per100g = Nutrients(204.0, 17.0, 8.0, 12.0)), 8.0, FoodAmounts.OUNCE)
        val matched = r.copy(ingredientMatches = IngredientMatch.toJson(listOf(m)))
        val f = RecipeNutrition.check(table, matched)
        assertEquals(Verdict.NOT_LISTED, f.verdict)
        assertEquals(1, f.estimate.matched.size)
        assertEquals(m, RecipeNutrition.matches(matched).single())
    }

    @Test
    fun followsTheLineWhenItsAmountChanges() {
        val m = IngredientMatch("1 lb ground turkey", "Turkey", turkey, 1.0, FoodAmounts.POUND)
        assertEquals(2.0, m.forLine("2 lb ground turkey").amount, 1e-9)
        assertEquals(1.5, m.forLine("24 oz ground turkey").amount, 1e-3)
        val left = IngredientMatch.leftOut("4 hamburger buns, for serving")
        val now = IngredientMatch.follow(listOf(m, left), listOf("2 lb ground turkey", "1 onion", "4 hamburger buns, for serving"))
        assertEquals(setOf("2 lb ground turkey", "4 hamburger buns, for serving"), now.map { it.line }.toSet())
        assertEquals(2.0, now.first { it.line.startsWith("2 lb") }.amount, 1e-9)
        assertEquals(emptyList<IngredientMatch>(), IngredientMatch.follow(listOf(m), listOf("1 lb ground beef")))
    }

    @Test
    fun savedAndReadBack() {
        val list = listOf(
            IngredientMatch("1 lb ground turkey", "Turkey", turkey, 1.0, FoodAmounts.POUND),
            IngredientMatch("3 bars", "Bar", FoodInfo(FoodInfo.SOURCE_MANUAL, perPortion = Nutrients(200.0, 20.0, null, 9.0), portions = listOf(Portion("1 bar", null))), 3.0, Portion("1 bar", null)),
            IngredientMatch.leftOut("salsa"),
        )
        assertEquals(list, IngredientMatch.fromJson(IngredientMatch.toJson(list)))
        assertNull(IngredientMatch.toJson(emptyList()))
        listOf(null, "", "nonsense", "{}", "[{}]", "[{\"line\":\"x\"}]", "[{\"line\":\"x\",\"food\":{},\"amount\":-1}]").forEach {
            assertEquals(emptyList<IngredientMatch>(), IngredientMatch.fromJson(it))
        }
    }

    @Test
    fun writesALineForALookedUpFood() {
        fun line(name: String, amount: Double, unit: String) = FoodAmounts.lineFor(name, amount, Portion(unit, 100.0))
        assertEquals("1½ lb 93% lean ground turkey", line("93% lean ground turkey", 1.5, "1 lb"))
        assertEquals("2 cups cottage cheese", line("cottage cheese", 2.0, "1 cup"))
        assertEquals("½ cup cottage cheese", line("cottage cheese", 0.5, "1 cup"))
        assertEquals("2 medium onion", line("onion", 2.0, "1 medium (2-1/2\" dia)"))
        assertEquals("12 slider buns", line("slider buns", 12.0, "1 bun (43 g)"))
        assertEquals("3 flour tortilla", line("flour tortilla", 3.0, "1 whole"))
        assertEquals("6 Tbsp peanut butter", line("peanut butter", 3.0, "2 Tbsp (32 g)"))
        assertEquals("680 g chicken breast", line("chicken breast", 680.0, "1 g"))
        assertEquals("14.5 oz diced tomatoes", line("diced tomatoes", 14.5, "1 oz"))
        assertEquals("2 servings granola", line("granola", 2.0, "1 serving"))
        // What it writes reads back as the same amount.
        assertEquals(680.4, (CalorieCheck.check(table, "1½ lb 93% lean ground turkey") as CheckedLine.Counted).grams, 1.0)
        assertEquals("cheddar cheese", FoodAmounts.nameInRecipe("Cheese, cheddar", FoodInfo.SOURCE_USDA))
        assertEquals("apples", FoodAmounts.nameInRecipe("Apples, raw, with skin (Includes foods for USDA)", FoodInfo.SOURCE_USDA))
        assertEquals("Great Value Whey, Vanilla", FoodAmounts.nameInRecipe("Great Value Whey, Vanilla", FoodInfo.SOURCE_OFF))
    }

    @Test
    fun findsIngredientsAsYouType() {
        fun first(q: String) = table.search(q).firstOrNull()?.label
        assertEquals("chicken breast", first("chicken br"))
        assertEquals("cottage cheese", first("cottage"))
        assertEquals("onion", first("onions"))
        assertEquals("ground turkey", first("ground turkey"))
        assertTrue(table.search("ground turkey").any { it.label == "93% lean ground turkey" || it.label == "99% lean ground turkey" })
        fun unit(q: String) = table.search(q).first().let { FoodAmounts.unitName(FoodAmounts.usualUnit(it.label, it.toFood()!!)) }
        assertEquals("lb", unit("ground turkey"))
        assertEquals("lb", unit("chicken breast"))
        assertEquals("cup", unit("chicken broth"))
        assertEquals("cup", unit("cottage cheese"))
        assertEquals("medium", unit("onion"))
        assertTrue(table.search("salt").none { it.per100 == null })
        assertEquals(emptyList<Any>(), table.search("  "))
        assertEquals(table.search("cheese").size, table.search("cheese").map { it.row }.distinct().size)
        // Every ingredient can be picked and measured.
        "abcdefghijklmnopqrstuvwxyz".flatMap { table.search(it.toString(), 500) }.forEach { i ->
            val food = i.toFood()!!
            assertTrue(i.name, FoodAmounts.units(food).size >= 3 && FoodAmounts.units(food).all { it.grams!! > 0 })
        }
    }

    @Test
    fun numbersTypedForAnAmount() {
        assertEquals(1.5, FoodAmounts.amount("1½")!!, 1e-9)
        assertEquals(1.5, FoodAmounts.amount("1 1/2")!!, 1e-9)
        assertEquals(0.25, FoodAmounts.amount(".25")!!, 1e-9)
        listOf("", "abc", "0", "-1", "1/0").forEach { assertNull(it, FoodAmounts.amount(it)) }
        val label = FoodInfo(source = FoodInfo.SOURCE_MANUAL, perPortion = Nutrients(110.0, 20.0, 3.0, 1.0), portions = listOf(Portion("1 cup (55 g)", null)))
        assertEquals(200.0, FoodAmounts.withWeight(label).per100g!!.calories!!, 1e-9)
        assertEquals(label.copy(portions = listOf(Portion("1 bar", null))), FoodAmounts.withWeight(label.copy(portions = listOf(Portion("1 bar", null)))))
    }

    /** The check runs while you type, so half a line must never crash it. */
    @Test
    fun halfTypedLinesNeverCrash() {
        val lines = (SeedRecipes.all + StarterPack2.all).flatMap { it.ingredients } +
            listOf("7-inch tortillas", "2 (15 oz) cans", "1 1-inch piece ginger", "1½", "\"", "()", "1 T", "for the sauce:", "½ of a lemon", "a", "1 fl oz")
        for (line in lines) for (end in 0..line.length) {
            val part = line.take(end)
            CalorieCheck.estimate(table, listOf(part), 1)
            CalorieCheck.estimate(table, listOf(line.drop(end)), 1)
            FoodAmounts.suggest(part, CalorieCheck.check(table, part), turkey)
        }
    }
}
