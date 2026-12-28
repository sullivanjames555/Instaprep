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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opens the real app and walks through the main screens, so a crash stops the release. */
@RunWith(AndroidJUnit4::class)
class AppSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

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
        val out = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/Pictures/instaprep/$name.png")
        ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes() }
    }

    @Test
    fun everyTabOpens() {
        waitFor("Today's meals", substring = true)
        shot("01-home")
        tab("Plan"); waitFor("Breakfast"); shot("02-plan")
        tab("Recipes"); waitFor("Recipe library", substring = true); shot("03-recipes")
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
        tap("Turkey Tacos")
        waitFor("Add to meal plan"); shot("09-recipe")
    }

    @Test
    fun searchAndSaveAFood() {
        tab("Recipes")
        tap("Foods (", substring = true)
        tap("Add food")
        waitFor("Easy snacks and foods"); shot("10-foods")
        type("banana")
        waitFor("Banana"); shot("11-food-search")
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
        waitFor("Apple"); shot("15-add-apple")
        tap("Apple")
        waitFor("Add to breakfast"); shot("16-add-apple-form")
        rule.onNode(hasText("Add to breakfast") and hasClickAction()).performScrollTo().performClick()
        waitGone("Add to breakfast")
        waitFor("Apple"); shot("17-plan-with-apple")
        rule.onAllNodesWithText("Apple").onFirst().assertIsDisplayed()
    }

    @Test
    fun logAnOrangeAsEaten() {
        waitFor("Log something", substring = true)
        rule.onAllNodesWithText("Log something", substring = true).onFirst().performScrollTo().performClick()
        waitFor("Easy snacks and foods")
        type("orange")
        tap("Orange")
        waitFor("Log as eaten today"); shot("18-log-form")
        rule.onNode(hasText("Log as eaten today") and hasClickAction()).performScrollTo().performClick()
        waitGone("Log as eaten today")
        waitFor("Orange"); shot("19-home-after-log")
    }
}
