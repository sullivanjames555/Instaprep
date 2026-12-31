package com.instaprep.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray

class Converters {
    @TypeConverter
    fun fromList(list: List<String>): String = JSONArray(list).toString()

    @TypeConverter
    fun toList(value: String): List<String> {
        val array = JSONArray(value)
        return List(array.length()) { array.getString(it) }
    }
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY title COLLATE NOCASE")
    fun all(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes ORDER BY title COLLATE NOCASE")
    suspend fun allOnce(): List<RecipeEntity>

    @Query("SELECT * FROM recipes WHERE id = :id")
    fun byId(id: Long): Flow<RecipeEntity?>

    @Query("SELECT * FROM recipes WHERE sourceUrl = :url LIMIT 1")
    suspend fun bySourceUrl(url: String): RecipeEntity?

    @Query("SELECT COUNT(*) FROM recipes")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(recipe: RecipeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(recipes: List<RecipeEntity>)

    @Delete
    suspend fun delete(recipe: RecipeEntity)

    @Query("DELETE FROM recipes")
    suspend fun deleteAll()
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM plan_entries ORDER BY date, slot, position, id")
    fun all(): Flow<List<PlanEntryEntity>>

    @Query("SELECT * FROM plan_entries WHERE date >= :start AND date <= :end ORDER BY date, slot, position, id")
    fun between(start: String, end: String): Flow<List<PlanEntryEntity>>

    @Query("SELECT * FROM plan_entries ORDER BY date, slot, position, id")
    suspend fun allOnce(): List<PlanEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PlanEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<PlanEntryEntity>)

    @Update
    suspend fun update(entry: PlanEntryEntity)

    @Delete
    suspend fun delete(entry: PlanEntryEntity)

    @Query("DELETE FROM plan_entries WHERE recipeId = :recipeId")
    suspend fun deleteForRecipe(recipeId: Long)

    @Query("DELETE FROM plan_entries")
    suspend fun deleteAll()
}

@Dao
interface HouseholdDao {
    @Query("SELECT * FROM household_members ORDER BY id")
    fun all(): Flow<List<HouseholdMemberEntity>>

    @Query("SELECT * FROM household_members ORDER BY id")
    suspend fun allOnce(): List<HouseholdMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(member: HouseholdMemberEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(members: List<HouseholdMemberEntity>)

    @Delete
    suspend fun delete(member: HouseholdMemberEntity)

    @Query("DELETE FROM household_members")
    suspend fun deleteAll()
}

@Dao
interface GroceryDao {
    @Query("SELECT * FROM grocery_checks WHERE weekStart = :weekStart")
    fun checks(weekStart: String): Flow<List<GroceryCheckEntity>>

    @Query("SELECT * FROM grocery_extras WHERE weekStart = :weekStart ORDER BY id")
    fun extras(weekStart: String): Flow<List<GroceryExtraEntity>>

    @Query("SELECT * FROM grocery_checks")
    suspend fun allChecksOnce(): List<GroceryCheckEntity>

    @Query("SELECT * FROM grocery_extras ORDER BY id")
    suspend fun allExtrasOnce(): List<GroceryExtraEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setCheck(check: GroceryCheckEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChecks(checks: List<GroceryCheckEntity>)

    @Query("DELETE FROM grocery_checks WHERE weekStart = :weekStart")
    suspend fun clearChecks(weekStart: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtra(extra: GroceryExtraEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExtras(extras: List<GroceryExtraEntity>)

    @Delete
    suspend fun deleteExtra(extra: GroceryExtraEntity)

    @Query("DELETE FROM grocery_checks")
    suspend fun deleteAllChecks()

    @Query("DELETE FROM grocery_extras")
    suspend fun deleteAllExtras()
}

@Dao
interface EatenDao {
    @Query("SELECT * FROM eaten_log")
    fun all(): Flow<List<EatenEntity>>

    @Query("SELECT * FROM eaten_log")
    suspend fun allOnce(): List<EatenEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(e: EatenEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<EatenEntity>)

    @Query("DELETE FROM eaten_log WHERE planEntryId = :entryId AND memberId = :memberId")
    suspend fun delete(entryId: Long, memberId: Long)

    @Query("DELETE FROM eaten_log WHERE planEntryId = :entryId")
    suspend fun deleteForEntry(entryId: Long)

    /** Removes checks whose planned meal no longer exists. */
    @Query("DELETE FROM eaten_log WHERE planEntryId NOT IN (SELECT id FROM plan_entries)")
    suspend fun deleteOrphans()

    @Query("DELETE FROM eaten_log")
    suspend fun deleteAll()
}

@Database(
    entities = [
        RecipeEntity::class,
        PlanEntryEntity::class,
        HouseholdMemberEntity::class,
        GroceryCheckEntity::class,
        GroceryExtraEntity::class,
        EatenEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun planDao(): PlanDao
    abstract fun householdDao(): HouseholdDao
    abstract fun groceryDao(): GroceryDao
    abstract fun eatenDao(): EatenDao

    companion object {
        const val VERSION = 8
        const val NAME = "instaprep.db"

        /** v0.1 -> v0.2: recipe photos, favorites, categories, tags; calendar, household and grocery tables. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `imagePath` TEXT")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `imageSourceUrl` TEXT")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `category` TEXT")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `tags` TEXT")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plan_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT NOT NULL, `slot` TEXT NOT NULL, `recipeId` INTEGER NOT NULL, " +
                        "`servings` INTEGER NOT NULL, `locked` INTEGER NOT NULL, `position` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_entries_date` ON `plan_entries` (`date`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `household_members` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `portion` REAL NOT NULL, `calorieTarget` INTEGER, " +
                        "`proteinTarget` INTEGER, `carbTarget` INTEGER)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `grocery_checks` (`weekStart` TEXT NOT NULL, `itemKey` TEXT NOT NULL, " +
                        "`checked` INTEGER NOT NULL, PRIMARY KEY(`weekStart`, `itemKey`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `grocery_extras` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`weekStart` TEXT NOT NULL, `text` TEXT NOT NULL, `checked` INTEGER NOT NULL)",
                )
            }
        }

        /** v0.2.1 -> v0.2.2: allergies and disliked foods per household member. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `household_members` ADD COLUMN `allergies` TEXT")
                db.execSQL("ALTER TABLE `household_members` ADD COLUMN `dislikes` TEXT")
            }
        }

        /** v0.2.3 -> v0.2.4: a 1-10 rating per recipe. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `rating` INTEGER")
            }
        }

        /** v0.2.4 -> v0.2.5: serving size per recipe, and the "eaten" check-off log. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `servingSize` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `eaten_log` (`planEntryId` INTEGER NOT NULL, `memberId` INTEGER NOT NULL, " +
                        "`servings` REAL NOT NULL, `eatenAt` INTEGER NOT NULL, PRIMARY KEY(`planEntryId`, `memberId`))",
                )
            }
        }

        /** v0.2.6 -> v0.2.7: simple foods (kind, foodInfo) and unplanned logged meals. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `kind` TEXT")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `foodInfo` TEXT")
                db.execSQL("ALTER TABLE `plan_entries` ADD COLUMN `unplanned` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v0.2.9 -> v0.2.10: the listed numbers of a recipe whose nutrition is an estimate. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `listedNutrition` TEXT")
            }
        }

        /** v0.2.11 -> v0.2.12: the foods picked for a recipe's ingredients. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `ingredientMatches` TEXT")
            }
        }

        val ALL_MIGRATIONS =
            arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { instance = it }
            }
    }
}
