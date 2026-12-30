package com.instaprep.app

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.Repository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** Opens the real app and walks through the main screens, so a crash stops the release. */
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @get:Rule(order = 0)
    val rule = createAndroidComposeRule<MainActivity>()

    /** Inside the compose rule, so the screen is still up when a failure is photographed. */
    @get:Rule(order = 1)
    val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description) = screencap("fail-${description.methodName}")
    }

    private fun waitFor(text: String, substring: Boolean = false) =
        rule.waitUntil("\"$text\" to appear", 20_000) {
            rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }

    private fun waitGone(text: String) =
        rule.waitUntil("\"$text\" to go away", 20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    private fun tap(text: String, substring: Boolean = false) {
        waitFor(text, substring)
        rule.onAllNodesWithText(text, substring = substring).onFirst().performClick()
    }

    private fun tab(name: String) {
        rule.onNode(hasText(name) and isSelectable()).performClick()
        rule.waitForIdle()
    }

    private fun type(text: String) = rule.onNode(hasSetTextAction()).performTextInput(text)

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(400)
        screencap(name)
    }

    private fun screencap(name: String) {
        val out = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/Pictures/instaprep/$name.png")
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
    }

    @Test
    fun everyTabOpens() {
        waitFor("Log something", substring = true)
        shot("01-home")
        tab("Plan"); waitFor("Breakfast"); shot("02-plan")
        tab("Recipes"); waitFor("Search name, ingredient or tag"); shot("03-recipes")
        tab("Shop"); shot("04-shop")
        tab("More"); waitFor("Meal reminders"); shot("05-more")
    }

    @Test
    fun settingsPagesOpen() {
        tab("More")
        tap("Household, allergies and servings"); rule.waitForIdle(); shot("06-household")
        rule.onNodeWithContentDescription("Back").performClick()
        tap("Meal reminders"); waitFor("Remind me at meal times"); shot("07-reminders")
        rule.onNodeWithContentDescription("Back").performClick()
        tap("Backup, restore and export"); waitFor("Add from a file"); shot("08-backup")
    }

    @Test
    fun recipePageOpens() {
        tab("Recipes")
        tap("BBQ Pulled Chicken Sliders")
        waitFor("Add to meal plan"); shot("09-recipe")
    }

    @Test
    fun searchAndSaveAFood() {
        tab("Recipes")
        tap("Foods (", substring = true)
        rule.waitForIdle(); shot("09b-foods-list")
        rule.onNodeWithContentDescription("Add food").performClick()
        waitFor("Easy snacks and foods"); shot("10-foods")
        type("banana")
        waitGone("String cheese"); waitFor("Banana"); shot("11-food-search")
        tap("Banana")
        waitFor("Save to my foods"); shot("12-food-form")
        rule.onNode(hasText("Save to my foods") and hasClickAction()).performScrollTo().performClick()
        waitFor("Saved \"Banana\" to your foods.")
    }

    @Test
    fun addAnAppleToBreakfast() {
        tab("Plan")
        tap("Add")
        waitFor("Add to Breakfast", substring = true); shot("13-add-sheet")
        tap("Snacks & foods")
        waitFor("Easy snacks and foods"); shot("14-add-snacks")
        type("apple")
        waitGone("String cheese"); waitFor("Apple"); shot("15-add-apple")
        tap("Apple")
        waitFor("Add to breakfast"); shot("16-add-apple-form")
        rule.onNode(hasText("Add to breakfast") and hasClickAction()).performScrollTo().performClick()
        waitGone("Add to breakfast")
        waitFor("Apple"); shot("17-plan-with-apple")
        rule.onAllNodesWithText("Apple").onFirst().assertIsDisplayed()
    }

    /** Everyone's button has to be visible and tappable in a bigger family. */
    @Test
    fun bigHouseholdFitsOnScreen() {
        val names = listOf("Alexander", "Riley", "Emma", "Charlotte", "Sam")
        val repo = Repository(rule.activity)
        runBlocking { names.forEach { repo.saveMember(HouseholdMemberEntity(name = it, calorieTarget = 2000)) } }
        try {
            waitFor("Sam"); shot("20-home-family")
            names.forEach { n -> rule.onNode(hasText(n) and isSelectable()).assertIsDisplayed() }
            rule.onNode(hasText("Sam") and isSelectable()).performClick()
            waitFor("Log something Sam ate")
        } finally {
            runBlocking { repo.members().first().forEach { repo.deleteMember(it) } }
        }
    }

    @Test
    fun logAnOrangeAsEaten() {
        waitFor("Log something", substring = true)
        rule.onAllNodesWithText("Log something", substring = true).onFirst().performScrollTo().performClick()
        waitFor("Easy snacks and foods")
        type("orange")
        waitGone("String cheese"); tap("Orange")
        waitFor("Log as eaten today"); shot("18-log-form")
        rule.onNode(hasText("Log as eaten today") and hasClickAction()).performScrollTo().performClick()
        waitGone("Log as eaten today")
        waitFor("Orange"); shot("19-home-after-log")
    }

    /** Opens a restaurant's menu from "Log what you ate", sees the lighter picks and logs one. */
    @Test
    fun logARestaurantMeal() {
        waitFor("Log something", substring = true)
        rule.onAllNodesWithText("Log something", substring = true).onFirst().performScrollTo().performClick()
        waitFor("Eating out?"); shot("21-eating-out")
        tap("Applebee's")
        waitFor("Lighter picks for", substring = true); shot("22-restaurant-menu")
        tap("Strawberry Balsamic Chicken Salad")
        waitFor("Log as eaten today"); shot("23-restaurant-item")
        rule.onNode(hasText("Log as eaten today") and hasClickAction()).performScrollTo().performClick()
        waitGone("Log as eaten today")
        waitFor("Strawberry Balsamic Chicken Salad (Applebee's)"); shot("24-home-after-restaurant")
    }

    /** Finds a menu item by typing, and plans one from the plan's "Eating out" tab. */
    @Test
    fun planAndSearchRestaurants() {
        tab("Recipes")
        tap("Foods (", substring = true)
        rule.onNodeWithContentDescription("Add food").performClick()
        waitFor("Eating out?")
        type("tim hortons")
        waitFor("Tim Hortons menu"); shot("25-search-tims")
        tap("Tim Hortons menu")
        waitFor("Lighter picks for", substring = true); shot("26-tims-menu")
        rule.onNodeWithContentDescription("Back to all foods").performClick()
        waitFor("Eating out?")
        type("big mac")
        waitFor("Big Mac (McDonald's)"); shot("27-search-big-mac")
        rule.onNodeWithContentDescription("Back").performClick()

        tab("Plan")
        tap("Add")
        waitFor("Add to Breakfast", substring = true)
        rule.onNode(hasText("Eating out") and isSelectable()).performScrollTo().performClick()
        waitFor("Olive Garden"); shot("28-plan-eating-out")
        tap("McDonald's")
        waitFor("Egg McMuffin"); shot("29-plan-breakfast-picks")
        tap("Egg McMuffin")
        waitFor("Add to breakfast"); shot("30-plan-restaurant-item")
        rule.onNode(hasText("Add to breakfast") and hasClickAction()).performScrollTo().performClick()
        waitGone("Add to breakfast")
        waitFor("Egg McMuffin (McDonald's)"); shot("31-plan-with-mcmuffin")
    }
}
