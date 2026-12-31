package com.instaprep.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.instaprep.app.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Builds a 0.1 database by hand and opens it with the current app: every upgrade step runs and Room checks the result. */
@RunWith(AndroidJUnit4::class)
class DatabaseUpgradeTest {
    @Test
    fun upgradesFromTheFirstVersionAndKeepsRecipes() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "upgrade-test.db"
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { db ->
            db.execSQL(
                "CREATE TABLE `recipes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, " +
                    "`sourceUrl` TEXT, `sourceName` TEXT, `servings` INTEGER NOT NULL, `prepMinutes` INTEGER, " +
                    "`cookMinutes` INTEGER, `calories` REAL, `protein` REAL, `carbs` REAL, `fat` REAL, " +
                    "`ingredients` TEXT NOT NULL, `steps` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            )
            db.execSQL(
                "INSERT INTO recipes (title, servings, ingredients, steps, notes, createdAt) " +
                    "VALUES ('Old Chili', 6, '[\"1 lb turkey\"]', '[\"Cook.\"]', '', 1)",
            )
            db.version = 1
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*AppDatabase.ALL_MIGRATIONS).build()
        try {
            val recipe = db.recipeDao().allOnce().single()
            assertEquals("Old Chili", recipe.title)
            assertEquals(listOf("1 lb turkey"), recipe.ingredients)
            assertNull(recipe.rating)
            assertEquals(false, recipe.isFood)
            assertEquals(false, recipe.isEstimated)
            assertEquals(0, db.planDao().allOnce().size)
            assertEquals(0, db.eatenDao().allOnce().size)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
