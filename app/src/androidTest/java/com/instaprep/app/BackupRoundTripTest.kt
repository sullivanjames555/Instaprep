package com.instaprep.app

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.instaprep.app.backup.BackupManager
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.Repository
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.importer.FoodDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Backs up, wipes and restores on a device: recipes, foods, ratings, plan, people and check-offs must all come back. */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    @Test
    fun backupBringsEverythingBack() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = Repository(context)
        val before = repo.snapshot()
        try {
            repo.seedIfNeeded()
            val apple = FoodDatabase.search(context, "apple").everyday.first()
            val food = repo.saveRecipe(FoodRecipes.toRecipe(apple.name, apple.info))
            val chili = repo.snapshot().recipes.first { !it.isFood }
            repo.saveRecipe(chili.copy(rating = 9, favorite = true, listedNutrition = "505.0|39.0||10.0", ingredientMatches = "[{\"line\":\"salsa\",\"skip\":true}]"))
            val person = repo.saveMember(
                HouseholdMemberEntity(name = "Test Person", portion = 0.5, calorieTarget = 1400, allergies = "peanuts", dislikes = "coleslaw"),
            )
            val meal = repo.savePlanEntry(PlanEntryEntity(date = "2027-01-04", slot = "SNACK", recipeId = food, servings = 3))
            repo.setEaten(meal, person, 1.5)

            val saved = repo.snapshot()
            val file = BackupManager.createBackup(context, repo)
            assertTrue(file.length() > 0)

            repo.replaceAll(saved.copy(recipes = emptyList(), plan = emptyList(), members = emptyList(), eaten = emptyList()))
            assertEquals(0, repo.snapshot().recipes.size)

            BackupManager.restore(context, repo, Uri.fromFile(file))
            val back = repo.snapshot()
            assertEquals(saved.recipes.sortedBy { it.id }, back.recipes.sortedBy { it.id })
            assertEquals(saved.plan.sortedBy { it.id }, back.plan.sortedBy { it.id })
            assertEquals(saved.members.sortedBy { it.id }, back.members.sortedBy { it.id })
            assertEquals(saved.eaten.toSet(), back.eaten.toSet())
            file.delete()
            Unit
        } finally {
            if (before.recipes.isNotEmpty()) repo.replaceAll(before)
        }
    }
}
