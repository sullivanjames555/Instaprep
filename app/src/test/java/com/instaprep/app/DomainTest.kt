package com.instaprep.app

import com.instaprep.app.backup.Csv
import com.instaprep.app.backup.JsonMapping
import com.instaprep.app.data.GroceryCheckEntity
import com.instaprep.app.data.GroceryExtraEntity
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Snapshot
import com.instaprep.app.domain.GroceryBuilder
import com.instaprep.app.domain.IngredientParser
import com.instaprep.app.domain.Measure
import com.instaprep.app.domain.PlannedMeal
import com.instaprep.app.domain.Quantities
import com.instaprep.app.importer.RecipeParser
import com.instaprep.app.importer.SafeFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class IngredientParserTest {
    /** Some sites write one and a half as "1-1/2"; the grocery list must not turn that into half a pound. */
    @Test fun hyphenatedMixedNumber() {
        val p = IngredientParser.parse("1-1/2 lbs boneless skinless chicken breast")
        assertEquals(1.5, p.quantity!!, 1e-9)
        assertNull(p.quantityMax)
        assertEquals(1.0, IngredientParser.parse("1-2 tsp cumin").quantity!!, 1e-9)
        assertEquals(2.0, IngredientParser.parse("1-2 tsp cumin").quantityMax!!, 1e-9)
        assertEquals(1.5, IngredientParser.parse("1-1½ cups milk").quantityMax!!, 1e-9)
        assertEquals("3 lbs boneless skinless chicken breast", Quantities.scaleLine("1-1/2 lbs boneless skinless chicken breast", 2.0))
    }

    /** A blog post that talks about its ingredients before the recipe card. */
    @Test fun usesTheIngredientListWithAmounts() {
        val r = RecipeParser.fromText(
            """
            Chicken Carnitas
            Ingredients You'll Need
            Boneless, skinless chicken thighs stay juicy in the slow cooker.
            Tomato paste for concentrated flavor
            How to Make Chicken Carnitas
            Add everything to the slow cooker and stir.
            Ingredients
            1 ½ lbs boneless skinless chicken thighs
            2 teaspoons garlic powder
            2 bay leaves, dry
            Instructions
            Cook on low for 6 to 8 hours.
            """.trimIndent(),
        )
        assertEquals("Chicken Carnitas", r.title)
        assertEquals(listOf("1 ½ lbs boneless skinless chicken thighs", "2 teaspoons garlic powder", "2 bay leaves, dry"), r.ingredients)
        assertEquals(listOf("Cook on low for 6 to 8 hours."), r.steps)
    }

    @Test fun mixedNumberAndUnit() {
        val p = IngredientParser.parse("1½ lb boneless skinless chicken breast")
        assertEquals(1.5, p.quantity!!, 1e-9)
        assertEquals(Measure.LB, p.measure)
        assertEquals("boneless skinless chicken breast", p.name)
    }

    @Test fun sizeInParenthesesAndPrepNote() {
        val p = IngredientParser.parse("2 (15 oz) cans cannellini beans, drained and rinsed")
        assertEquals(2.0, p.quantity!!, 1e-9)
        assertEquals(Measure.CAN, p.measure)
        assertEquals("cannellini beans", p.name)
        assertTrue(p.note.contains("15 oz"))
        assertTrue(p.note.contains("drained"))
    }

    @Test fun fractionsAndRanges() {
        assertEquals(0.25, IngredientParser.parse("¼ tsp cayenne pepper").quantity!!, 1e-9)
        val range = IngredientParser.parse("2-3 cloves garlic")
        assertEquals(2.0, range.quantity!!, 1e-9)
        assertEquals(3.0, range.quantityMax!!, 1e-9)
        assertEquals(Measure.CLOVE, range.measure)
    }

    @Test fun labelIsStripped() {
        val p = IngredientParser.parse("Sauce: ½ cup plain nonfat Greek yogurt")
        assertEquals(0.5, p.quantity!!, 1e-9)
        assertEquals(Measure.CUP, p.measure)
        assertEquals("plain nonfat Greek yogurt", p.name)
    }

    @Test fun noQuantity() {
        val p = IngredientParser.parse("Black pepper, to taste")
        assertNull(p.quantity)
        assertEquals("Black pepper", p.name)
    }

    @Test fun nameKeysMergeCommonVariants() {
        assertEquals(IngredientParser.nameKey("yellow onions"), IngredientParser.nameKey("Yellow Onion"))
        assertEquals(IngredientParser.nameKey("large eggs"), IngredientParser.nameKey("egg"))
    }
}

class QuantitiesTest {
    @Test fun formatting() {
        assertEquals("1½", Quantities.format(1.5))
        assertEquals("⅓", Quantities.format(1.0 / 3))
        assertEquals("2", Quantities.format(1.97))
        assertEquals("12", Quantities.format(12.4))
    }

    @Test fun scaling() {
        assertEquals("3 cups chicken broth", Quantities.scaleLine("2 cups chicken broth", 1.5))
        assertEquals("¾ tsp salt", Quantities.scaleLine("1½ tsp salt", 0.5))
        assertEquals("Salt to taste", Quantities.scaleLine("Salt to taste", 2.0))
        assertEquals("2 cups rice", Quantities.scaleLine("2 cups rice", 1.0))
    }
}

class GroceryBuilderTest {
    @Test fun mergesAndScales() {
        val meals = listOf(
            PlannedMeal("Chili", 6, 6, listOf("1 onion, diced", "2 cups chicken broth", "1½ lb chicken breast")),
            PlannedMeal("Tacos", 4, 8, listOf("1 small onion, chopped", "1 Tbsp chili powder", "1 lb lean ground turkey")),
        )
        val sections = GroceryBuilder.build(meals)
        val lines = sections.flatMap { it.lines }
        val onion = lines.first { it.name.lowercase().contains("onion") }
        assertEquals("3", onion.amount) // 1 + (1 x 2)
        assertEquals(2, onion.mealCount)
        assertEquals("2 cups", lines.first { it.name.contains("broth") }.amount)
        assertEquals("2 lb", lines.first { it.name.contains("turkey") }.amount) // 1 lb x 2
        assertEquals("Produce", onion.section)
        assertEquals("Meat & seafood", lines.first { it.name.lowercase().contains("chicken") }.section)
    }

    @Test fun deterministic() {
        val meals = listOf(PlannedMeal("A", 2, 4, listOf("1 cup rice", "2 eggs", "Salt")))
        assertEquals(GroceryBuilder.build(meals), GroceryBuilder.build(meals))
    }

    @Test fun volumesConvert() {
        val meals = listOf(PlannedMeal("A", 1, 1, listOf("8 Tbsp butter", "4 Tbsp butter")))
        assertEquals("¾ cup", GroceryBuilder.build(meals).flatMap { it.lines }.single().amount)
    }
}

class SafeFetcherTest {
    @Test fun privateAddressesAreBlocked() {
        listOf("127.0.0.1", "10.1.2.3", "192.168.1.1", "172.16.0.5", "169.254.169.254", "100.64.0.1", "0.0.0.0", "::1", "fd00::1")
            .forEach { assertTrue(it, SafeFetcher.isPrivate(InetAddress.getByName(it))) }
    }

    @Test fun publicAddressesAreAllowed() {
        listOf("8.8.8.8", "1.1.1.1", "2606:4700:4700::1111")
            .forEach { assertFalse(it, SafeFetcher.isPrivate(InetAddress.getByName(it))) }
    }
}

class RecipeParserTest {
    @Test fun textWithHeadings() {
        val r = RecipeParser.fromText(
            """
            Easy Chili
            Serves 6
            Ingredients
            - 1 lb ground turkey
            - 1 onion, diced
            Instructions
            1. Brown the turkey with the onion.
            2. Simmer everything for 20 minutes.
            """.trimIndent(),
        )
        assertEquals("Easy Chili", r.title)
        assertEquals(6, r.servings)
        assertEquals(listOf("1 lb ground turkey", "1 onion, diced"), r.ingredients)
        assertEquals("Brown the turkey with the onion.", r.steps.first())
    }

    @Test fun urlNormalization() {
        assertEquals(
            "https://example.com/recipe/chili",
            RecipeParser.normalizeUrl("http://www.Example.com/recipe/chili/?utm_source=x&fbclid=y"),
        )
        assertEquals("https://example.com/r?id=5", RecipeParser.normalizeUrl("https://example.com/r?id=5&utm_medium=z"))
    }
}

class BackupFormatTest {
    @Test fun jsonRoundTrip() {
        val snapshot = Snapshot(
            recipes = listOf(
                RecipeEntity(
                    id = 7, title = "Chili", servings = 6, calories = 505.0, protein = null,
                    ingredients = listOf("1 onion"), steps = listOf("Cook"), favorite = true, category = "Dinner",
                    tags = "batch, freezer", imagePath = "a.webp", createdAt = 1, updatedAt = 2,
                ),
            ),
            plan = listOf(PlanEntryEntity(id = 1, date = "2026-12-28", slot = "DINNER", recipeId = 7, servings = 4, locked = true)),
            members = listOf(HouseholdMemberEntity(id = 1, name = "James", portion = 1.0, calorieTarget = 2200)),
            groceryChecks = listOf(GroceryCheckEntity("2026-12-28", "onion|each", true)),
            groceryExtras = listOf(GroceryExtraEntity(id = 3, weekStart = "2026-12-28", text = "Coffee", checked = false)),
        )
        val back = JsonMapping.snapshotFromJson(JsonMapping.snapshotToJson(snapshot))
        assertEquals(snapshot, back)
    }

    @Test fun csvEscaping() {
        assertEquals("\"a, b\"", Csv.cell("a, b"))
        assertEquals("\"say \"\"hi\"\"\"", Csv.cell("say \"hi\""))
        assertEquals("'=SUM(A1)", Csv.cell("=SUM(A1)"))
        assertEquals("", Csv.cell(null))
        assertEquals("505", Csv.cell(505.0))
    }
}

class MergeRulesTest {
    private val existing = listOf(
        RecipeEntity(id = 1, title = "Turkey Tacos", sourceUrl = "https://www.example.com/turkey-tacos/"),
        RecipeEntity(id = 2, title = "Grandma's Chili"),
    )

    @Test
    fun matchesBySourceLinkIgnoringTracking() {
        val incoming = RecipeEntity(id = 9, title = "Best Tacos", sourceUrl = "http://example.com/turkey-tacos?utm_source=x")
        assertEquals(1L, com.instaprep.app.domain.MergeRules.findMatch(incoming, existing)?.id)
    }

    @Test
    fun matchesByNameWhenNoLink() {
        val incoming = RecipeEntity(id = 9, title = "  grandma's   CHILI ")
        assertEquals(2L, com.instaprep.app.domain.MergeRules.findMatch(incoming, existing)?.id)
    }

    @Test
    fun newRecipeHasNoMatch() {
        assertNull(com.instaprep.app.domain.MergeRules.findMatch(RecipeEntity(title = "Baked Ziti"), existing))
    }

    @Test
    fun sameMealSameDayIsDuplicate() {
        val a = PlanEntryEntity(id = 1, date = "2026-12-28", slot = "DINNER", recipeId = 1, servings = 4)
        val b = a.copy(id = 7, servings = 2)
        assertEquals(com.instaprep.app.domain.MergeRules.mealKey(a), com.instaprep.app.domain.MergeRules.mealKey(b))
    }

    @Test
    fun peopleMatchedByName() {
        val people = listOf(HouseholdMemberEntity(id = 1, name = "James", portion = 1.0))
        assertFalse(com.instaprep.app.domain.MergeRules.isNewMember(HouseholdMemberEntity(name = "james", portion = 1.0), people))
        assertTrue(com.instaprep.app.domain.MergeRules.isNewMember(HouseholdMemberEntity(name = "Wife", portion = 1.0), people))
    }
}

class DietCheckTest {
    private fun person(name: String, allergies: String? = null, dislikes: String? = null) =
        HouseholdMemberEntity(name = name, allergies = allergies, dislikes = dislikes)

    private val dietCheck = com.instaprep.app.domain.DietCheck
    private val allergy = com.instaprep.app.domain.DietIssue.Kind.ALLERGY
    private val dislike = com.instaprep.app.domain.DietIssue.Kind.DISLIKE

    @Test
    fun dairyGroupCatchesCheeseButNotPeanutButter() {
        assertTrue(dietCheck.matches("1 cup shredded cheddar cheese", "dairy", useGroups = true))
        assertTrue(dietCheck.matches("2 Tbsp butter", "dairy", useGroups = true))
        assertFalse(dietCheck.matches("2 Tbsp creamy peanut butter", "dairy", useGroups = true))
        assertFalse(dietCheck.matches("1 can coconut milk", "dairy", useGroups = true))
    }

    @Test
    fun pluralsAndYEndings() {
        assertTrue(dietCheck.matches("1 lb medium shrimp", "shellfish", useGroups = true))
        assertTrue(dietCheck.matches("2 anchovies", "fish", useGroups = true))
        assertTrue(dietCheck.matches("8 oz mushrooms, sliced", "mushroom", useGroups = false))
        assertTrue(dietCheck.matches("1 mushroom", "mushrooms", useGroups = false))
    }

    @Test
    fun wordBoundariesAvoidFalseMatches() {
        assertFalse(dietCheck.matches("1 eggplant, diced", "egg", useGroups = true))
        assertFalse(dietCheck.matches("1 butternut squash", "dairy", useGroups = true))
        assertTrue(dietCheck.matches("2 large eggs", "eggs", useGroups = true))
    }

    @Test
    fun glutenFlagsFlourTortillasNotCornTortillas() {
        assertTrue(dietCheck.matches("6 flour tortillas", "gluten", useGroups = true))
        assertFalse(dietCheck.matches("6 corn tortillas", "gluten", useGroups = true))
        assertTrue(dietCheck.matches("1/4 cup reduced sodium soy sauce", "gluten", useGroups = true))
    }

    @Test
    fun dislikesMatchLiterallyNotByGroup() {
        // Someone who dislikes "fish" isn't warned about tuna; an allergy to fish is.
        assertFalse(dietCheck.matches("1 can tuna", "fish", useGroups = false))
        assertTrue(dietCheck.matches("1 can tuna", "fish", useGroups = true))
    }

    @Test
    fun checkGroupsPeopleAndListsAllergiesFirst() {
        val issues = dietCheck.check(
            "Coleslaw Chicken Sandwich",
            listOf("2 cups coleslaw mix", "1 lb chicken", "4 brioche buns", "2 Tbsp peanut butter"),
            listOf(person("James", dislikes = "coleslaw"), person("Mia", allergies = "Peanuts", dislikes = "coleslaw")),
        )
        assertEquals(2, issues.size)
        assertEquals(allergy, issues[0].kind)
        assertEquals(listOf("Mia"), issues[0].people)
        assertEquals(dislike, issues[1].kind)
        assertEquals(listOf("James", "Mia"), issues[1].people)
        assertTrue(issues[1].found.any { it.contains("Coleslaw") })
    }

    @Test
    fun parseListSplitsAndCleans() {
        assertEquals(listOf("peanuts", "tree nuts", "shellfish"), dietCheck.parseList(" Peanuts,tree  nuts; shellfish, ,peanuts"))
    }
}

class StarterPackTest {
    @Test
    fun packsAreCompleteAndDontOverlap() {
        val all = com.instaprep.app.data.SeedRecipes.all + com.instaprep.app.data.StarterPack2.all
        assertEquals(all.size, all.map { it.title.lowercase() }.toSet().size)
        assertEquals(all.size, all.mapNotNull { it.sourceUrl }.toSet().size)
        com.instaprep.app.data.StarterPack2.all.forEach { r ->
            assertTrue(r.title, r.sourceUrl!!.startsWith("https://"))
            assertTrue(r.title, r.ingredients.isNotEmpty() && r.steps.isNotEmpty())
            assertTrue(r.title, r.category in com.instaprep.app.data.Categories.all)
            // No starter recipe should match another one when merged.
            val others = all.filter { it !== r }
            assertNull(r.title, com.instaprep.app.domain.MergeRules.findMatch(r, others))
        }
    }
}

class LinkPackTest {
    @Test
    fun packLinksAreUniqueHttpsAndCategorized() {
        val links = com.instaprep.app.data.StarterPack3.links
        assertEquals(40, links.size)
        assertEquals(40, links.map { com.instaprep.app.importer.RecipeParser.normalizeUrl(it.first) }.toSet().size)
        links.forEach { (url, category) ->
            assertTrue(url, url.startsWith("https://"))
            assertTrue(url, category in com.instaprep.app.data.Categories.all)
        }
        assertTrue(links.count { it.second == com.instaprep.app.data.Categories.DESSERT } >= 6)
    }

    @Test
    fun extractLinksFromPastedText() {
        val text = "Try these:\nhttps://a.com/one/\nhttps://b.com/two, and https://a.com/one/ again (https://c.com/x)."
        assertEquals(listOf("https://a.com/one/", "https://b.com/two", "https://c.com/x"),
            com.instaprep.app.importer.BulkImporter.extractLinks(text))
    }
}

class IntakeTest {
    private val chili = RecipeEntity(id = 1, title = "Chili", calories = 500.0, protein = 40.0, carbs = 50.0, servings = 6)
    private val bowl = RecipeEntity(id = 2, title = "Bowl", servings = 4) // no nutrition listed
    private val plan = listOf(
        PlanEntryEntity(id = 10, date = "2027-01-04", slot = "LUNCH", recipeId = 2, servings = 2),
        PlanEntryEntity(id = 11, date = "2027-01-04", slot = "DINNER", recipeId = 1, servings = 4),
        PlanEntryEntity(id = 12, date = "2027-01-05", slot = "DINNER", recipeId = 1, servings = 4),
    )

    @Test
    fun talliesOnlyThatPersonsChecksForThatDay() {
        val eaten = listOf(
            com.instaprep.app.data.EatenEntity(11, memberId = 1, servings = 1.5),
            com.instaprep.app.data.EatenEntity(11, memberId = 2, servings = 1.0),
            com.instaprep.app.data.EatenEntity(12, memberId = 1, servings = 1.0),
        )
        val day = com.instaprep.app.domain.Intake.forDay("2027-01-04", 1, 1.0, plan, eaten, mapOf(1L to chili, 2L to bowl))
        assertEquals(750.0, day.calories, 0.01)
        assertEquals(60.0, day.protein, 0.01)
        assertEquals(75.0, day.carbs, 0.01)
        assertEquals(0, day.unknown)
        assertEquals(listOf(10L), day.stillToEat.map { it.id })
    }

    @Test
    fun countsMealsWithoutNutritionAsUnknown() {
        val eaten = listOf(com.instaprep.app.data.EatenEntity(10, memberId = 0, servings = 1.0))
        val day = com.instaprep.app.domain.Intake.forDay("2027-01-04", 0, 1.0, plan, eaten, mapOf(1L to chili, 2L to bowl))
        assertEquals(0.0, day.calories, 0.01)
        assertEquals(1, day.unknown)
        assertEquals(500.0, day.plannedRemaining, 0.01)
    }

    @Test
    fun servingLabels() {
        val i = com.instaprep.app.domain.Intake
        assertEquals("½", i.servingsLabel(0.5))
        assertEquals("1", i.servingsLabel(1.0))
        assertEquals("1½", i.servingsLabel(1.5))
        assertEquals("¼", i.servingsLabel(0.25))
        assertEquals("¾ serving", i.servingsText(0.75))
        assertEquals("1 serving", i.servingsText(1.0))
        assertEquals("2½ servings", i.servingsText(2.5))
        assertEquals("1/6 of the recipe (it makes 6 servings)", chili.servingLabel)
        assertEquals("4 meatballs", chili.copy(servingSize = "4 meatballs").servingLabel)
    }
}

class ServingSizeTest {
    @Test
    fun takesNutritionServingSizeOrYieldNote() {
        assertEquals("4 meatballs", RecipeParser.servingSizeFrom("4 meatballs", "6"))
        assertNull(RecipeParser.servingSizeFrom("1 serving", "6"))
        assertEquals("1 1/2 cups", RecipeParser.servingSizeFrom(null, "4 servings (1 1/2 cups each)"))
        assertNull(RecipeParser.servingSizeFrom("", "4"))
    }
}

class ReminderScheduleTest {
    private val s = com.instaprep.app.reminders.ReminderSchedule(enabled = true)

    @Test
    fun nextIsTheNextEnabledMealToday() {
        val now = java.time.LocalDateTime.of(2027, 1, 4, 10, 0) // a Monday
        assertEquals(java.time.LocalDateTime.of(2027, 1, 4, 12, 0) to com.instaprep.app.data.Slot.LUNCH, s.next(now))
    }

    @Test
    fun rollsToTomorrowAndSkipsDaysOff() {
        val now = java.time.LocalDateTime.of(2027, 1, 8, 20, 0) // Friday evening
        val weekdays = s.copy(days = setOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.FRIDAY))
        assertEquals(java.time.LocalDateTime.of(2027, 1, 11, 7, 30), weekdays.next(now)?.first)
    }

    @Test
    fun offMeansNoReminder() {
        assertNull(s.copy(enabled = false).next(java.time.LocalDateTime.of(2027, 1, 4, 6, 0)))
        val noSlots = s.copy(slots = s.slots.mapValues { it.value.copy(enabled = false) })
        assertNull(noSlots.next(java.time.LocalDateTime.of(2027, 1, 4, 6, 0)))
    }
}

class SnackSuggestTest {
    private fun snack(id: Long, cal: Double?, protein: Double, cat: String = "Snack") =
        RecipeEntity(id = id, title = "S$id", calories = cal, protein = protein, category = cat)

    @Test
    fun picksSnacksAndDessertsThatFitMostProteinFirst() {
        val recipes = listOf(
            snack(1, 150.0, 20.0), snack(2, 300.0, 25.0, "Dessert"), snack(3, 500.0, 40.0),
            snack(4, null, 30.0), snack(5, 200.0, 10.0, "Dinner"), snack(6, 120.0, 12.0),
        )
        val picks = com.instaprep.app.domain.SnackSuggest.suggest(recipes, 320.0, plannedToday = setOf(6L))
        assertEquals(listOf(2L, 1L), picks.map { it.id })
        assertTrue(com.instaprep.app.domain.SnackSuggest.suggest(recipes, 40.0, emptySet()).isEmpty())
    }
}

class FoodsTest {
    private val apple = com.instaprep.app.domain.FoodInfo(
        source = com.instaprep.app.domain.FoodInfo.SOURCE_USDA,
        ref = "171688",
        per100g = com.instaprep.app.domain.Nutrients(52.0, 0.26, 13.81, 0.17, 2.4, 10.39),
        portions = listOf(
            com.instaprep.app.domain.Portion("1 cup slices", 109.0),
            com.instaprep.app.domain.Portion("1 medium (3\" dia)", 182.0),
            com.instaprep.app.domain.Portion("100 g", 100.0),
        ),
        portionIndex = 1,
    )

    @Test
    fun nutritionScalesWithPortion() {
        assertEquals(94.64, apple.nutrientsFor()!!.calories!!, 0.01)
        assertEquals(52.0, apple.nutrientsFor(apple.portions[2])!!.calories!!, 0.01)
    }

    @Test
    fun jsonRoundTrip() {
        val back = com.instaprep.app.domain.FoodInfo.fromJson(apple.toJson())!!
        assertEquals(apple, back)
    }

    @Test
    fun foodRecipeIsGroceryFriendly() {
        val r = com.instaprep.app.domain.FoodRecipes.toRecipe("Apples, raw, with skin (Includes foods for USDA's Food Distribution Program)", apple)
        assertEquals("Apples, raw, with skin", r.title)
        assertTrue(r.isFood)
        assertEquals(1, r.servings)
        assertEquals(listOf("1 medium apple"), r.ingredients)
        assertEquals(95, Math.round(r.calories!!).toInt())
        assertEquals("1 medium (3\" dia) (182 g)", r.servingSize)
        assertEquals("Snack", r.category)
        // Lands on the grocery list as apples, counted.
        val lines = GroceryBuilder.build(listOf(PlannedMeal(r.title, r.servings, 3, r.ingredients))).flatMap { it.lines }
        assertTrue(lines.toString(), lines.any { it.name.lowercase().contains("apple") })
    }

    @Test
    fun defaultPortionPrefersMedium() {
        assertEquals(1, com.instaprep.app.importer.FoodDatabase.defaultPortion(apple.portions))
        val yogurt = listOf(com.instaprep.app.domain.Portion("1 cup", 245.0), com.instaprep.app.domain.Portion("1 container", 170.0))
        assertEquals(1, com.instaprep.app.importer.FoodDatabase.defaultPortion(yogurt))
    }

    @Test
    fun openFoodFactsProductParses() {
        val json = org.json.JSONObject(
            """{"code":"0123456789012","product_name":"Triple Zero Greek Yogurt","brands":"Oikos, Danone",
               "serving_size":"1 container (150 g)","serving_quantity":150,
               "nutriments":{"energy-kcal_100g":60,"proteins_100g":10,"carbohydrates_100g":4.7,"fat_100g":0}}""",
        )
        val hit = com.instaprep.app.importer.OpenFoodFacts.hit(json)!!
        assertEquals("Triple Zero Greek Yogurt", hit.name)
        assertEquals("Oikos", hit.info.brand)
        assertEquals(90.0, hit.perPortion!!.calories!!, 0.01)
        assertEquals(15.0, hit.perPortion!!.protein!!, 0.01)
    }
}

/** Searches the real built-in list, so ranking changes and bad everyday entries show up here. */
class FoodListTest {
    private val foods = com.instaprep.app.importer.FoodDatabase.parse(
        java.io.File("src/main/assets/${com.instaprep.app.importer.FoodDatabase.ASSET}").readText(),
    )
    private fun search(q: String) = com.instaprep.app.importer.FoodDatabase.search(foods, q)
    private fun first(q: String) = search(q).let { it.everyday + it.more }.first().name

    @Test
    fun assetNameSurvivesPackaging() {
        // Android's build tools unpack and rename assets ending in .gz, which crashed 0.2.7.
        assertFalse(com.instaprep.app.importer.FoodDatabase.ASSET.endsWith(".gz"))
        assertTrue(foods.size > 7000)
    }

    @Test
    fun everyEverydayFoodExistsWithCalories() {
        val all = com.instaprep.app.domain.FoodSearch.everydayFoods
        assertEquals(all.size, all.map { it.name }.toSet().size)
        val hits = search("").everyday
        assertEquals(all.map { it.name }, hits.map { it.name })
        hits.forEach { assertTrue(it.name, (it.perPortion?.calories ?: 0.0) > 0) }
    }

    @Test
    fun commonSearchesFindThePlainFoodFirst() {
        assertEquals("Apple", first("apple"))
        assertEquals("Apple", first("Apples"))
        assertEquals("Egg, hard-boiled", first("eggs"))
        assertEquals("String cheese", first("string cheese"))
        assertEquals("Strawberries", first("strawberry"))
        assertEquals("Greek yogurt, plain nonfat", first("yogurt"))
        assertEquals("Baby carrots", first("carrots"))
        assertEquals("Milk, 2%", first("milk"))
        assertEquals("Chicken breast, cooked", first("chicken"))
        assertTrue(search("egg").more.first().name.startsWith("Egg, whole"))
        assertTrue(search("zzzz").let { it.everyday.isEmpty() && it.more.isEmpty() })
    }

    @Test
    fun everydayNutritionUsesThePlainPortion() {
        val apple = search("apple").everyday.first()
        assertEquals("1 medium", apple.info.portion.label)
        assertEquals(95, Math.round(apple.perPortion!!.calories!!).toInt())
        assertFalse(search("apple").more.any { it.info.ref == apple.info.ref })
    }

    @Test
    fun groceryLinesReadNaturally() {
        val f = com.instaprep.app.domain.FoodRecipes
        fun line(label: String, name: String) = f.groceryLine(com.instaprep.app.domain.Portion(label, 28.0), name)
        assertEquals("1 granola bar", line("1 bar", "granola bar"))
        assertEquals("½ avocado", line("½ avocado", "avocado"))
        assertEquals("1 stick string cheese", line("1 stick", "string cheese"))
        assertEquals("1 oz almond", line("1 oz (about 23)", "almond"))
    }
}

/** Checks the bundled restaurant menus themselves, and that searches and suggestions make sense on them. */
class RestaurantsTest {
    private val all = com.instaprep.app.domain.Restaurants.parse(
        java.io.File("src/main/assets/${com.instaprep.app.domain.Restaurants.ASSET}").readText(),
    )
    private val r = com.instaprep.app.domain.Restaurants
    private val picks = com.instaprep.app.domain.LighterPicks
    private fun menu(name: String) = all.first { it.name == name }
    private fun names(q: String) = r.search(all, q).map { "${it.restaurant.name}: ${it.item.name}" }

    @Test
    fun menusAreCompleteAndNamesAreUnique() {
        assertEquals(
            listOf("Tim Hortons", "Taco Bell", "McDonald's", "Burger King", "Applebee's", "Olive Garden"), all.map { it.name },
        )
        all.forEach { m ->
            assertTrue(m.name, m.items.size >= 30)
            assertEquals(m.name, m.items.size, m.items.map { r.slug(it.name) }.toSet().size)
            assertTrue(m.url.startsWith("https://"))
            m.items.forEach { assertTrue("${m.name} ${it.name}", it.nutrients.calories != null && it.portion.isNotBlank()) }
        }
    }

    @Test
    fun publishedNumbersAreCopiedRight() {
        fun check(place: String, item: String, cal: Int, protein: Int, carbs: Int, fat: Int, sodium: Int) {
            val n = menu(place).items.first { it.name == item }.nutrients
            assertEquals(item, listOf(cal, protein, carbs, fat, sodium), listOf(n.calories, n.protein, n.carbs, n.fat, n.sodium).map { it!!.toInt() })
        }
        check("Tim Hortons", "Chili", 310, 19, 23, 16, 900)
        check("Taco Bell", "Crunchwrap Supreme", 530, 15, 74, 20, 1210)
        check("McDonald's", "Big Mac", 580, 25, 45, 34, 1060)
        check("Burger King", "Whopper", 710, 34, 57, 42, 1250)
        check("Applebee's", "6 oz. Sirloin", 560, 42, 43, 25, 1880)
        check("Olive Garden", "Chicken Parmigiana", 1020, 64, 80, 51, 3300)
    }

    @Test
    fun namingARestaurantFindsIt() {
        assertEquals("Tim Hortons", r.named(all, "tim hortons")?.name)
        assertEquals("Tim Hortons", r.named(all, "tims")?.name)
        assertEquals("Tim Hortons", r.named(all, "tim hor")?.name)
        assertEquals("McDonald's", r.named(all, "mcdonalds")?.name)
        assertEquals("McDonald's", r.named(all, "McDonald's fries")?.name)
        assertEquals("Burger King", r.named(all, "bk whopper")?.name)
        assertEquals("Applebee's", r.named(all, "applebees")?.name)
        // Ordinary foods must not turn into restaurants.
        listOf("apple", "burger", "taco", "olive", "garden", "king").forEach { assertEquals(it, null, r.named(all, it)) }
    }

    @Test
    fun menuSearch() {
        assertEquals("McDonald's: Big Mac", names("big mac").first())
        assertEquals("Taco Bell: Crunchwrap Supreme", names("crunchwrap").first())
        assertEquals("Burger King: Whopper", names("whopper").first())
        assertTrue(names("taco bell quesadilla").all { it.startsWith("Taco Bell: ") && "Quesadilla" in it })
        assertTrue(names("taco bell").isEmpty())
        // "apple" finds apple dishes, not everything at Applebee's.
        assertEquals("McDonald's: Apple Slices", names("apple").first())
        assertTrue(names("apple").all { "Apple" in it.substringAfter(": ") })
        assertEquals(menu("Olive Garden").items, r.filter(menu("Olive Garden"), ""))
        assertTrue(r.filter(menu("Olive Garden"), "soup").size >= 4)
    }

    @Test
    fun olderUsdaCopiesAreReplaced() {
        assertTrue(r.replaces(all, "McDONALD'S, BIG MAC"))
        assertTrue(r.replaces(all, "TACO BELL, BURRITO SUPREME with beef"))
        assertFalse(r.replaces(all, "WENDY'S, CLASSIC SINGLE Hamburger, no cheese"))
        assertFalse(r.replaces(all, "Apples, raw, with skin"))
    }

    @Test
    fun mealBudget() {
        assertEquals(730, picks.budget(2200, 0.0, "James").calories)
        assertEquals(470, picks.budget(1400, 0.0, "Sam").calories)
        assertEquals(300, picks.budget(2200, 1900.0, "James").calories)
        assertEquals(0, picks.budget(2200, 2500.0, "James").calories)
        assertEquals(600, picks.budget(null, 0.0, "you").calories)
    }

    @Test
    fun lighterPicksFitTheBudgetAndMakeSense() {
        for (target in listOf(1400, 1800, 2200)) {
            val budget = picks.budget(target, 0.0, "x")
            all.forEach { m ->
                val p = picks.pick(m, budget, morning = false)
                assertTrue("${m.name} at $target has picks", p.mains.size >= 2)
                assertTrue(p.mains.all { it.calories <= budget.calories && !it.isKids && !it.isBreakfast })
                assertTrue(p.sides.all { it.calories <= 200 && !it.isKids })
            }
        }
        fun top(name: String) = picks.pick(menu(name), picks.budget(2200, 0.0, "x"), morning = false).mains.map { it.name }
        assertEquals("Strawberry Balsamic Chicken Salad", top("Applebee's").first())
        assertEquals("Soft Taco, Chicken", top("Taco Bell").first())
        assertTrue(top("Burger King").none { "Bacon" in it || "Double" in it })
        assertEquals("Egg McMuffin", picks.pick(menu("McDonald's"), picks.budget(2200, 0.0, "x"), morning = true).mains.first().name)
        assertTrue(picks.pick(menu("Olive Garden"), picks.budget(2200, 0.0, "x"), morning = false) { "Shrimp" in it.name }.mains.none { "Shrimp" in it.name })
    }

    @Test
    fun savedRestaurantFoodStaysOffTheGroceryListAndOutOfSnacks() {
        val m = menu("McDonald's")
        val cone = m.items.first { it.name == "Vanilla Cone" }
        val saved = com.instaprep.app.domain.FoodRecipes.toRecipe(m.title(cone), m.food(cone), r.category(cone))
        assertEquals("Vanilla Cone (McDonald's)", saved.title)
        assertEquals(200.0, saved.calories!!, 0.01)
        assertTrue(saved.isRestaurant && saved.ingredients.isEmpty())
        assertEquals("https://www.mcdonalds.com/us/en-us/about-our-food/nutrition-calculator.html", saved.sourceUrl)
        val back = com.instaprep.app.domain.FoodInfo.fromJson(saved.foodInfo)!!
        assertEquals(80.0, back.nutrientsFor()!!.sodium!!, 0.01)
        assertEquals("mcdonalds/vanilla-cone", back.ref)
        assertTrue(com.instaprep.app.domain.SnackSuggest.suggest(listOf(saved), 500.0, emptySet()).isEmpty())
    }
}
