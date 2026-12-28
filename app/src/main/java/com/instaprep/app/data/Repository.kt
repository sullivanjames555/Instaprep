package com.instaprep.app.data

import android.content.Context
import androidx.room.withTransaction
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.DietIssue
import com.instaprep.app.domain.MergeResult
import com.instaprep.app.domain.MergeRules
import com.instaprep.app.importer.ImageStore
import kotlinx.coroutines.flow.Flow

/** Everything stored by the app, in one portable shape (used by backup, restore and export). */
data class Snapshot(
    val recipes: List<RecipeEntity>,
    val plan: List<PlanEntryEntity>,
    val members: List<HouseholdMemberEntity>,
    val groceryChecks: List<GroceryCheckEntity>,
    val groceryExtras: List<GroceryExtraEntity>,
    val eaten: List<EatenEntity> = emptyList(),
)

/**
 * The single entry point to stored data. Screens and the view model never touch DAOs directly,
 * so a future sync or Google Drive layer can wrap this class without changing the UI.
 */
class Repository(private val context: Context) {
    val db = AppDatabase.get(context)
    val settings = Settings(context)
    private val recipes = db.recipeDao()
    private val plan = db.planDao()
    private val household = db.householdDao()
    private val grocery = db.groceryDao()
    private val eatenLog = db.eatenDao()

    fun allPlan(): Flow<List<PlanEntryEntity>> = plan.all()

    // "Eaten" check-offs
    fun eaten(): Flow<List<EatenEntity>> = eatenLog.all()
    suspend fun setEaten(entryId: Long, memberId: Long, servings: Double) =
        eatenLog.upsert(EatenEntity(entryId, memberId, servings))
    suspend fun clearEaten(entryId: Long, memberId: Long) = eatenLog.delete(entryId, memberId)

    // Recipes
    fun allRecipes(): Flow<List<RecipeEntity>> = recipes.all()
    fun recipe(id: Long): Flow<RecipeEntity?> = recipes.byId(id)
    suspend fun recipeOnce(id: Long): RecipeEntity? = recipes.allOnce().firstOrNull { it.id == id }
    suspend fun recipesMissingPhoto(): List<RecipeEntity> =
        recipes.allOnce().filter { !it.isFood && it.imagePath == null && !it.sourceUrl.isNullOrBlank() }
    suspend fun findBySourceUrl(url: String): RecipeEntity? = recipes.bySourceUrl(url)
    suspend fun saveRecipe(recipe: RecipeEntity): Long = recipes.upsert(recipe.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteRecipe(recipe: RecipeEntity) {
        db.withTransaction {
            plan.deleteForRecipe(recipe.id)
            recipes.delete(recipe)
            eatenLog.deleteOrphans()
        }
        ImageStore.delete(context, recipe.imagePath)
    }

    /** First launch only: load the starter recipes. Upgrades from v0.1 keep their data. */
    /**
     * Adds the built-in starter recipes. A fresh install gets every pack; an existing install gets
     * only packs it hasn't had yet, skipping recipes already in the library (same link or name).
     * A pack is added once, so deleting one of its recipes keeps it deleted.
     */
    suspend fun seedIfNeeded() {
        if (!settings.seeded) {
            if (recipes.count() == 0) {
                recipes.insertAll(SeedRecipes.all.map { it.copy(category = seedCategory(it.title)) })
            }
            settings.seeded = true
            settings.starterPack = 1
        }
        if (settings.starterPack < StarterPack2.VERSION) {
            db.withTransaction {
                val existing = recipes.allOnce().toMutableList()
                for (r in StarterPack2.all) {
                    if (MergeRules.findMatch(r, existing) == null) {
                        val id = recipes.upsert(r)
                        existing += r.copy(id = id)
                    }
                }
            }
            settings.starterPack = StarterPack2.VERSION
        }
        if (!settings.servingSizesFilled) {
            val sizes = StarterPack2.servingSizes.mapKeys { MergeRules.urlKey(it.key) }
            recipes.allOnce().forEach { r ->
                val size = r.sourceUrl?.let { sizes[MergeRules.urlKey(it)] }
                if (r.servingSize == null && size != null) recipes.upsert(r.copy(servingSize = size))
            }
            settings.servingSizesFilled = true
        }
        if (settings.starterPack < StarterPack3.VERSION) {
            // Link pack: queued here, imported from each page by the app in the background.
            settings.packPending = settings.packPending + StarterPack3.links.map { (url, category) -> "$category|$url" }
            settings.starterPack = StarterPack3.VERSION
        }
    }

    private fun seedCategory(title: String): String = when {
        title.contains("Oats") || title.contains("Egg Bites") -> Categories.BREAKFAST
        title.contains("Burger Bowls") || title.contains("Tuna") -> Categories.LUNCH
        else -> Categories.DINNER
    }

    // Calendar
    fun planBetween(start: String, end: String): Flow<List<PlanEntryEntity>> = plan.between(start, end)
    suspend fun savePlanEntry(entry: PlanEntryEntity): Long = plan.upsert(entry)
    suspend fun deletePlanEntry(entry: PlanEntryEntity) = db.withTransaction {
        plan.delete(entry)
        eatenLog.deleteForEntry(entry.id)
    }

    /** Puts a different recipe in a planned slot (e.g. a dessert instead of a snack). Clears its eaten checks. */
    suspend fun swapPlanEntry(entry: PlanEntryEntity, recipeId: Long) = db.withTransaction {
        plan.update(entry.copy(recipeId = recipeId))
        eatenLog.deleteForEntry(entry.id)
    }

    // Household
    fun members(): Flow<List<HouseholdMemberEntity>> = household.all()
    suspend fun saveMember(member: HouseholdMemberEntity): Long = household.upsert(member)
    suspend fun deleteMember(member: HouseholdMemberEntity) = household.delete(member)

    // Grocery
    fun groceryChecks(weekStart: String): Flow<List<GroceryCheckEntity>> = grocery.checks(weekStart)
    fun groceryExtras(weekStart: String): Flow<List<GroceryExtraEntity>> = grocery.extras(weekStart)
    suspend fun setGroceryCheck(weekStart: String, key: String, checked: Boolean) =
        grocery.setCheck(GroceryCheckEntity(weekStart, key, checked))
    suspend fun clearGroceryChecks(weekStart: String) = grocery.clearChecks(weekStart)
    suspend fun saveExtra(extra: GroceryExtraEntity) = grocery.upsertExtra(extra)
    suspend fun deleteExtra(extra: GroceryExtraEntity) = grocery.deleteExtra(extra)

    // Backup support
    suspend fun snapshot(): Snapshot = Snapshot(
        recipes = recipes.allOnce(),
        plan = plan.allOnce(),
        members = household.allOnce(),
        groceryChecks = grocery.allChecksOnce(),
        groceryExtras = grocery.allExtrasOnce(),
        eaten = eatenLog.allOnce(),
    )

    /** Replaces all stored data with [snapshot] in one transaction (used by restore). */
    suspend fun replaceAll(snapshot: Snapshot) {
        db.withTransaction {
            grocery.deleteAllChecks()
            grocery.deleteAllExtras()
            eatenLog.deleteAll()
            plan.deleteAll()
            household.deleteAll()
            recipes.deleteAll()
            recipes.insertAll(snapshot.recipes)
            plan.insertAll(snapshot.plan)
            household.insertAll(snapshot.members)
            grocery.insertChecks(snapshot.groceryChecks)
            grocery.insertExtras(snapshot.groceryExtras)
            eatenLog.insertAll(snapshot.eaten)
            eatenLog.deleteOrphans()
        }
        settings.seeded = true
    }

    /**
     * Adds another file's recipes, meals and people to the current data without changing or deleting
     * anything (see [MergeRules]). Runs in one transaction: it either all lands or none of it does.
     */
    suspend fun mergeIn(incoming: Snapshot): MergeResult = db.withTransaction {
        val existingRecipes = recipes.allOnce().toMutableList()
        val idMap = mutableMapOf<Long, Long>()
        val addedRecipes = mutableListOf<RecipeEntity>()
        var matched = 0
        for (r in incoming.recipes) {
            val match = MergeRules.findMatch(r, existingRecipes)
            if (match != null) {
                idMap[r.id] = match.id
                matched++
            } else {
                // Ratings are personal, so a shared file's ratings aren't copied.
                val newId = recipes.upsert(r.copy(id = 0, rating = null, updatedAt = System.currentTimeMillis()))
                idMap[r.id] = newId
                existingRecipes += r.copy(id = newId)
                addedRecipes += r
            }
        }

        val planned = plan.allOnce().map { MergeRules.mealKey(it) }.toMutableSet()
        var mealsAdded = 0
        var mealsSkipped = 0
        for (e in incoming.plan) {
            val localId = idMap[e.recipeId]
            if (localId == null) {
                mealsSkipped++
                continue
            }
            val entry = e.copy(id = 0, recipeId = localId)
            if (!planned.add(MergeRules.mealKey(entry))) {
                mealsSkipped++
                continue
            }
            plan.upsert(entry)
            mealsAdded++
        }

        val people = household.allOnce()
        var peopleAdded = 0
        for (m in incoming.members) {
            if (MergeRules.isNewMember(m, people)) {
                household.upsert(m.copy(id = 0))
                peopleAdded++
            }
        }
        settings.seeded = true
        val everyone = household.allOnce()
        val added = addedRecipes.size
        val checks = addedRecipes.map { DietCheck.check(it.title, it.ingredients, everyone) }
        MergeResult(
            added, matched, mealsAdded, mealsSkipped, peopleAdded,
            allergyMatches = checks.count { c -> c.any { it.kind == DietIssue.Kind.ALLERGY } },
            dislikeMatches = checks.count { c -> c.any { it.kind == DietIssue.Kind.DISLIKE } },
        )
    }

    /** Flushes the write-ahead log so the database file on disk is complete (for backups). */
    fun checkpoint() {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
    }

    fun databaseFile() = context.getDatabasePath(AppDatabase.NAME)
}
