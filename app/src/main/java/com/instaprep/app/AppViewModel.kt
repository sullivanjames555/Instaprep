package com.instaprep.app

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.instaprep.app.backup.BackupManager
import com.instaprep.app.data.EatenEntity
import com.instaprep.app.data.GroceryExtraEntity
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.StarterPack3
import com.instaprep.app.data.Repository
import com.instaprep.app.data.Slot
import com.instaprep.app.data.ThemeMode
import com.instaprep.app.domain.CalorieCheck
import com.instaprep.app.domain.CalorieEstimate
import com.instaprep.app.domain.CalorieFinding
import com.instaprep.app.domain.CheckedLine
import com.instaprep.app.domain.IngredientMatch
import com.instaprep.app.domain.IngredientTable
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.RecipeNutrition
import com.instaprep.app.domain.DietIssue
import com.instaprep.app.domain.GroceryBuilder
import com.instaprep.app.domain.GrocerySection
import com.instaprep.app.domain.PlannedMeal
import com.instaprep.app.domain.Restaurant
import com.instaprep.app.domain.Restaurants
import com.instaprep.app.domain.Weeks
import com.instaprep.app.importer.BulkImporter
import com.instaprep.app.importer.ImageStore
import com.instaprep.app.importer.IngredientList
import com.instaprep.app.importer.OpenFoodFacts
import com.instaprep.app.importer.UsdaOnline
import com.instaprep.app.importer.FoodHit
import com.instaprep.app.importer.FoodDatabase
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.importer.OcrHelper
import com.instaprep.app.importer.PhotoFetcher
import com.instaprep.app.importer.RecipeParser
import com.instaprep.app.importer.RestaurantMenus
import com.instaprep.app.importer.SafeFetcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.math.ceil

/** Result of importing from a link. */
/** Whose eaten check-offs are shown, with their targets. */
data class Tracked(
    val id: Long,
    val name: String,
    val portion: Double,
    val calorieTarget: Int?,
    val proteinTarget: Int?,
    val carbTarget: Int?,
)

/** Results for a food search: your foods, everyday foods with plain names, and more from USDA's list. */
data class FoodMatches(
    val mine: List<RecipeEntity> = emptyList(),
    val everyday: List<FoodHit> = emptyList(),
    val more: List<FoodHit> = emptyList(),
    val listProblem: Boolean = false,
    /** Restaurant menu items that match, and the restaurant itself when the search names one. */
    val eatingOut: List<FoodHit> = emptyList(),
    val restaurant: Restaurant? = null,
)

sealed interface LinkImport {
    data class Ready(val draft: RecipeEntity, val note: String?) : LinkImport
    data class Duplicate(val existing: RecipeEntity, val draft: RecipeEntity, val note: String?) : LinkImport
    data class Failed(val message: String) : LinkImport
}

data class GroceryState(
    val weekStart: LocalDate,
    val sections: List<GrocerySection>,
    val checked: Set<String>,
    val extras: List<GroceryExtraEntity>,
) {
    val total: Int get() = sections.sumOf { it.lines.size } + extras.size
    val done: Int get() = sections.sumOf { s -> s.lines.count { it.key in checked } } + extras.count { it.checked }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {

    val repo = Repository(app)

    // ---------- Settings ----------
    var themeMode by mutableStateOf(repo.settings.themeMode)
        private set

    fun setTheme(mode: ThemeMode) {
        repo.settings.themeMode = mode
        themeMode = mode
    }

    // ---------- Recipes ----------
    val recipes: StateFlow<List<RecipeEntity>> =
        repo.allRecipes().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var editTarget by mutableStateOf<RecipeEntity?>(null)
        private set

    /** Text or a link shared into the app from another app (for example Chrome). */
    var sharedText by mutableStateOf<String?>(null)

    /** A recipe photo or screenshot shared into InstaPrep; the import screen reads its text. */
    var sharedImage by mutableStateOf<Uri?>(null)

    // ---------- Built-in link packs and "Add several links" ----------
    /** Progress or result of adding the built-in high-protein pack, shown in More. */
    var packStatus by mutableStateOf<String?>(null)
    var packRunning by mutableStateOf(false)
        private set

    /**
     * Imports the pack links still waiting (from the phone, like pasting each link). Links that
     * worked, were already in the library, or have no recipe are done; ones that couldn't be
     * reached (offline, site busy) stay queued for the next launch or the retry button.
     */
    fun addPendingPackRecipes() {
        if (packRunning) return
        viewModelScope.launch(Dispatchers.IO) {
            val pending = repo.settings.packPending.toMutableSet()
            if (pending.isEmpty()) return@launch
            packRunning = true
            val links = pending.mapNotNull { entry ->
                val bar = entry.indexOf('|')
                if (bar < 0) null else entry.substring(bar + 1) to entry.substring(0, bar)
            }
            val summary = BulkImporter.importAll(
                getApplication(), repo, links, StarterPack3.TAG,
                onProgress = { done, total -> packStatus = "Adding high-protein recipes: $done of $total…" },
                onEach = { url, outcome ->
                    val keep = outcome is BulkImporter.Outcome.Failed && outcome.canRetry
                    if (!keep) {
                        pending.removeAll { it.endsWith("|$url") }
                        repo.settings.packPending = pending
                    }
                },
            )
            packStatus = if (pending.isEmpty()) {
                "High-protein recipes added. ${summary.text()}"
            } else {
                "${summary.text()} ${pending.size} couldn't be reached right now; tap to try again."
            }
            packRunning = false
        }
    }

    val packWaiting: Int get() = repo.settings.packPending.size

    /** Imports several pasted links straight into the library. */
    suspend fun importLinks(links: List<String>, onProgress: (Int, Int) -> Unit): BulkImporter.Summary =
        BulkImporter.importAll(getApplication(), repo, links.map { it to null }, onProgress = onProgress)
            .also { fillMissingPhotos() }

    // ---------- Recipe photos ----------
    /** Message from the last "Get recipe photos" run, shown on the backup screen. */
    var photoStatus by mutableStateOf<String?>(null)
    var photosRunning by mutableStateOf(false)
        private set

    /**
     * Downloads the main photo for recipes with a source link and no photo. Runs quietly in the
     * background after start-up and after adding or restoring a file; [retryAll] is the manual button.
     */
    fun fillMissingPhotos(retryAll: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            photosRunning = true
            val summary = PhotoFetcher.fillMissing(getApplication(), repo, retryAll)
            photosRunning = false
            if (retryAll) photoStatus = summary.text()
        }
    }

    /** Gets the photo for one recipe (button on the recipe page). Returns a message to show. */
    suspend fun fetchPhoto(recipe: RecipeEntity): String =
        when (val o = PhotoFetcher.fetch(getApplication(), repo, recipe)) {
            is PhotoFetcher.Outcome.Saved -> "Photo added."
            PhotoFetcher.Outcome.NoPhoto -> "That site doesn't offer a photo InstaPrep can use. You can add your own with Edit."
            is PhotoFetcher.Outcome.Failed -> o.message
        }

    /** Allergy and dislike warnings for a recipe, checked against everyone in the household. */
    fun dietIssues(title: String, ingredients: List<String>): List<DietIssue> =
        DietCheck.check(title, ingredients, members.value)

    fun recipe(id: Long): Flow<RecipeEntity?> = repo.recipe(id)

    fun startEdit(recipe: RecipeEntity) {
        editTarget = recipe
    }

    /** Saves a recipe; if its photo was replaced or removed, the old photo file is deleted. */
    suspend fun save(recipe: RecipeEntity): Long = withContext(Dispatchers.IO) {
        val old = if (recipe.id != 0L) repo.recipeOnce(recipe.id) else null
        val id = repo.saveRecipe(recipe)
        if (old?.imagePath != null && old.imagePath != recipe.imagePath) ImageStore.delete(getApplication(), old.imagePath)
        id
    }

    /** Deletes a stored photo file that isn't going to be kept (e.g. replaced during an edit). */
    fun deleteImage(name: String?) {
        if (name == null) return
        viewModelScope.launch(Dispatchers.IO) { ImageStore.delete(getApplication(), name) }
    }

    /** Sets the user's own photo of the dish (gallery or camera) on a saved recipe. */
    suspend fun setOwnPhoto(recipe: RecipeEntity, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val name = ImageStore.importFromUri(getApplication(), uri)
            val current = repo.recipeOnce(recipe.id) ?: recipe
            save(current.copy(imagePath = name, imageSourceUrl = null))
            Unit
        }
    }

    fun removePhoto(recipe: RecipeEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = repo.recipeOnce(recipe.id) ?: return@launch
            save(current.copy(imagePath = null, imageSourceUrl = null))
        }
    }

    /** Your 1-10 rating; null clears it. */
    fun setRating(recipe: RecipeEntity, rating: Int?) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = repo.recipeOnce(recipe.id) ?: return@launch
            repo.saveRecipe(current.copy(rating = rating?.coerceIn(1, 10)))
        }
    }

    // ---------- Calorie check ----------
    private val estimates = java.util.concurrent.ConcurrentHashMap<Triple<List<String>, Int, List<IngredientMatch>>, CalorieEstimate>()

    /** Adds up [ingredients] (with the foods picked for them) and compares a serving with the [listed] calories. */
    suspend fun checkCalories(
        ingredients: List<String>,
        servings: Int,
        listed: Double?,
        matches: List<IngredientMatch> = emptyList(),
    ): CalorieFinding =
        withContext(Dispatchers.Default) {
            val table = IngredientList.load(getApplication())
            if (estimates.size > 500) estimates.clear()
            val estimate = estimates.getOrPut(Triple(ingredients, servings, matches)) {
                CalorieCheck.estimate(table, ingredients, servings, matches)
            }
            CalorieCheck.compare(listed, estimate)
        }

    suspend fun checkCalories(recipe: RecipeEntity): CalorieFinding? =
        if (!RecipeNutrition.canCheck(recipe)) null
        else checkCalories(recipe.ingredients, recipe.servings, RecipeNutrition.listed(recipe).calories, RecipeNutrition.matches(recipe))

    /** How one ingredient line reads on its own, before a food is picked for it. */
    suspend fun readIngredient(line: String): CheckedLine =
        withContext(Dispatchers.Default) { CalorieCheck.check(IngredientList.load(getApplication()), line) }

    /** Common cooking ingredients, with cups, spoons and usual sizes, for picking one in a recipe. */
    suspend fun searchIngredients(query: String): List<FoodHit> = withContext(Dispatchers.Default) {
        IngredientList.load(getApplication()).search(query).mapNotNull { i -> i.toFood()?.let { FoodHit(i.label, "", it) } }
    }

    /** Foods already picked for an ingredient in any recipe, so a product only has to be scanned once. */
    suspend fun foodsUsedInRecipes(query: String): List<IngredientMatch> = withContext(Dispatchers.Default) {
        val words = IngredientTable.words(query)
        recipes.value.filter { it.ingredientMatches != null }.sortedByDescending { it.updatedAt }
            .flatMap { RecipeNutrition.matches(it) }
            .filter { m -> m.food != null && m.food.source != FoodInfo.SOURCE_BUILT_IN }
            .distinctBy { it.food?.ref ?: it.name.lowercase() }
            .filter { m ->
                val has = IngredientTable.words(m.name + " " + m.line)
                words.all { w -> has.any { it.startsWith(w) } }
            }
            .take(6)
    }

    /** Every recipe's calorie check, by recipe id. Null until the first pass is done; only worked out while shown. */
    val calorieChecks: StateFlow<Map<Long, CalorieFinding>?> = recipes
        .map { list -> list.mapNotNull { r -> checkCalories(r)?.let { r.id to it } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Uses what the ingredients add up to as this recipe's nutrition. The listed numbers are kept for [useListedNutrition]. */
    fun useEstimate(recipe: RecipeEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = repo.recipeOnce(recipe.id) ?: return@launch
            val finding = checkCalories(current) ?: return@launch
            repo.saveRecipe(RecipeNutrition.withEstimate(current, finding.estimate))
        }
    }

    /** Goes back to the numbers the recipe came with. */
    fun useListedNutrition(recipe: RecipeEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = repo.recipeOnce(recipe.id) ?: return@launch
            repo.saveRecipe(RecipeNutrition.withListed(current))
        }
    }

    /** Fills in an estimate for every recipe that lists no calories and whose ingredients can all be counted. */
    fun fillMissingCalories() {
        viewModelScope.launch(Dispatchers.IO) {
            recipes.value.filter { it.calories == null && !it.isEstimated }.forEach { r ->
                val finding = checkCalories(r) ?: return@forEach
                if (finding.verdict == CalorieFinding.Verdict.NOT_LISTED) {
                    repo.recipeOnce(r.id)?.let { repo.saveRecipe(RecipeNutrition.withEstimate(it, finding.estimate)) }
                }
            }
        }
    }

    fun toggleFavorite(recipe: RecipeEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveRecipe(recipe.copy(favorite = !recipe.favorite)) }
    }

    fun delete(recipe: RecipeEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteRecipe(recipe) }
    }

    suspend fun importUrl(url: String): LinkImport = withContext(Dispatchers.IO) {
        try {
            val result = RecipeParser.fromUrl(url.trim())
            if (result.draft.ingredients.isEmpty() && result.draft.steps.isEmpty()) {
                return@withContext LinkImport.Failed(
                    "No recipe found on that page. Copy the recipe and use Text instead.",
                )
            }
            var draft = result.draft
            var note: String? = null
            val imageUrl = result.imageUrl
            if (imageUrl != null) {
                try {
                    val name = ImageStore.importFromUrl(getApplication(), imageUrl)
                    draft = draft.copy(imagePath = name, imageSourceUrl = imageUrl)
                } catch (e: Exception) {
                    note = "The recipe photo couldn't be saved, so it was skipped."
                }
            }
            val existing = draft.sourceUrl?.let { repo.findBySourceUrl(it) }
            if (existing != null) LinkImport.Duplicate(existing, draft, note) else LinkImport.Ready(draft, note)
        } catch (e: SafeFetcher.FetchException) {
            LinkImport.Failed(e.message ?: "Couldn't import that link.")
        } catch (e: Exception) {
            LinkImport.Failed("Couldn't read a recipe from that page. Copy the recipe and use Text instead.")
        }
    }

    /** Throws away a downloaded photo when the user cancels an import. */
    fun discardDraftImage(draft: RecipeEntity) {
        ImageStore.delete(getApplication(), draft.imagePath)
    }

    fun importText(text: String): RecipeEntity = RecipeParser.fromText(text)

    suspend fun importPhoto(uri: Uri): Result<RecipeEntity> =
        runCatching { RecipeParser.fromText(OcrHelper.recognize(getApplication(), uri)) }

    suspend fun storePhoto(uri: Uri): Result<String> =
        withContext(Dispatchers.IO) { runCatching { ImageStore.importFromUri(getApplication(), uri) } }

    // ---------- Household ----------
    val members: StateFlow<List<HouseholdMemberEntity>> =
        repo.members().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Servings for a new calendar entry: the household's total portions, rounded up (4 if nobody is set up). */
    val defaultServings: StateFlow<Int> = members.map { list ->
        if (list.isEmpty()) 4 else ceil(list.sumOf { it.portion } - 1e-9).toInt().coerceAtLeast(1)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 4)

    fun saveMember(member: HouseholdMemberEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveMember(member) }
    }

    fun deleteMember(member: HouseholdMemberEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteMember(member) }
    }

    // ---------- Calendar ----------
    val today: LocalDate get() = LocalDate.now()

    private val _weekStart = MutableStateFlow(Weeks.startOf(LocalDate.now()))
    val weekStart: StateFlow<LocalDate> = _weekStart

    fun shiftWeek(weeks: Long) {
        _weekStart.value = _weekStart.value.plusWeeks(weeks)
    }

    fun goToThisWeek() {
        _weekStart.value = Weeks.startOf(LocalDate.now())
    }

    fun showWeekOf(date: LocalDate) {
        _weekStart.value = Weeks.startOf(date)
    }

    val weekEntries: StateFlow<List<PlanEntryEntity>> = _weekStart.flatMapLatest { start ->
        repo.planBetween(Weeks.iso(start), Weeks.iso(start.plusDays(6)))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Today plus the next 6 days, regardless of which week the calendar shows. */
    val upcomingEntries: StateFlow<List<PlanEntryEntity>> =
        repo.planBetween(Weeks.iso(LocalDate.now()), Weeks.iso(LocalDate.now().plusDays(6)))
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val thisWeekEntries: StateFlow<List<PlanEntryEntity>> = run {
        val start = Weeks.startOf(LocalDate.now())
        repo.planBetween(Weeks.iso(start), Weeks.iso(start.plusDays(6)))
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    }

    fun addToPlan(recipe: RecipeEntity, date: LocalDate, slot: Slot, servings: Int? = null) {
        addToPlan(recipe.id, date, slot, servings)
    }

    /** Adds a recipe or food to a meal; [servings] defaults to the household's usual number. */
    fun addToPlan(recipeId: Long, date: LocalDate, slot: Slot, servings: Int?) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.savePlanEntry(
                PlanEntryEntity(
                    date = Weeks.iso(date),
                    slot = slot.name,
                    recipeId = recipeId,
                    servings = servings ?: defaultServings.value,
                ),
            )
        }
    }

    fun updateEntry(entry: PlanEntryEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.savePlanEntry(entry) }
    }

    fun removeEntry(entry: PlanEntryEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.deletePlanEntry(entry) }
    }

    /** Puts another recipe in a planned slot, e.g. a dessert instead of the planned snack. */
    fun swapEntry(entry: PlanEntryEntity, recipeId: Long, servings: Int? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.swapPlanEntry(if (servings == null) entry else entry.copy(servings = servings), recipeId)
        }
    }

    // ---------- Simple foods ----------
    /** Whether a USDA key is saved (the key itself stays in Settings, on the phone only). */
    var hasUsdaKey by mutableStateOf(repo.settings.usdaApiKey.isNotBlank().also { if (it) UsdaOnline.apiKey = repo.settings.usdaApiKey })
        private set

    /** Saves (or, with a blank value, removes) your api.data.gov key for USDA food search. */
    fun setUsdaKey(raw: String) {
        val key = UsdaOnline.cleanKey(raw)
        repo.settings.usdaApiKey = key
        UsdaOnline.apiKey = key
        hasUsdaKey = key.isNotBlank()
    }

    /** Checks a key with one small USDA search. */
    suspend fun testUsdaKey(): Result<Int> = runCatching { UsdaOnline.search("apple").size }

    /**
     * Your saved foods matching [query], then the built-in list: everyday foods (all of them when
     * the query is blank) and more USDA entries. A problem reading the list never crashes the
     * screen; it's reported in [FoodMatches.listProblem] and your own foods still show.
     */
    suspend fun searchFoods(query: String): FoodMatches {
        val q = query.trim()
        val saved = recipes.value.filter { it.isFood }
        val mine = saved.filter { q.isEmpty() || it.title.contains(q, ignoreCase = true) }
            .sortedWith(compareByDescending<RecipeEntity> { it.favorite }.thenBy { it.title.lowercase() })
        val menus = restaurants()
        val named = Restaurants.named(menus, q)
        val eatingOut = Restaurants.search(menus, q, limit = if (named != null) 20 else 5)
            .map { RestaurantMenus.hit(it.restaurant, it.item) }
        val common = try {
            FoodDatabase.search(getApplication<Application>(), q, limit = 80)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("InstaPrep", "Couldn't read the built-in food list", e)
            return FoodMatches(mine, emptyList(), emptyList(), listProblem = true, eatingOut = eatingOut, restaurant = named)
        }
        // Don't list a food twice when it's already one of yours.
        val have = mine.mapNotNull { FoodInfo.fromJson(it.foodInfo) }
            .filter { it.source == FoodInfo.SOURCE_USDA }.mapNotNull { it.ref }.toSet()
        return FoodMatches(
            mine = mine,
            everyday = common.everyday.filter { it.info.ref !in have },
            // USDA's 2018 entries for these restaurants would only repeat their menus with older numbers.
            more = common.more.filter { it.info.ref !in have && !Restaurants.replaces(menus, it.name) }.take(30),
            eatingOut = eatingOut,
            restaurant = named,
        )
    }

    /** The restaurant menus built into the app. Empty (and logged) if they can't be read. */
    suspend fun restaurants(): List<Restaurant> = try {
        RestaurantMenus.load(getApplication<Application>())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("InstaPrep", "Couldn't read the restaurant menus", e)
        emptyList()
    }

    /**
     * Packaged foods: USDA's branded foods first (when the build has a USDA key), then Open Food
     * Facts. Either source failing doesn't hide the other's results.
     */
    suspend fun searchPackaged(query: String): Result<List<FoodHit>> {
        val usda = runCatching { UsdaOnline.search(query) }
        val off = runCatching { OpenFoodFacts.search(query) }
        if (usda.isFailure && off.isFailure) return Result.failure(off.exceptionOrNull()!!)
        return Result.success(usda.getOrDefault(emptyList()) + off.getOrDefault(emptyList()))
    }

    /** Barcode: USDA branded foods first, then Open Food Facts. Null if neither has it. */
    suspend fun lookupBarcode(code: String): Result<FoodHit?> {
        val usda = runCatching { UsdaOnline.byBarcode(code) }
        usda.getOrNull()?.let { return Result.success(it) }
        val off = runCatching { OpenFoodFacts.byBarcode(code) }
        if (usda.isFailure && off.isFailure) return Result.failure(off.exceptionOrNull()!!)
        return Result.success(off.getOrNull())
    }

    /**
     * Saves a food to your foods (or updates the one you already have from the same source item)
     * and returns its id. [name] and [category] are what you chose on the food sheet.
     */
    suspend fun saveFood(name: String, info: FoodInfo, category: String): Long = withContext(Dispatchers.IO) {
        val existing = info.ref?.let { ref ->
            repo.snapshot().recipes.firstOrNull { r -> r.isFood && FoodInfo.fromJson(r.foodInfo)?.let { it.source == info.source && it.ref == ref } == true }
        }
        repo.saveRecipe(FoodRecipes.toRecipe(name, info, category, existing))
    }

    /** Changes which portion a saved food counts as (e.g. 1 medium apple instead of 1 cup slices). */
    fun setFoodPortion(recipe: RecipeEntity, index: Int) {
        val info = FoodInfo.fromJson(recipe.foodInfo) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val current = repo.recipeOnce(recipe.id) ?: return@launch
            repo.saveRecipe(FoodRecipes.toRecipe(current.title, info.copy(portionIndex = index), current.category, current))
        }
    }

    /**
     * "I just ate this": adds it to today's plan as an unplanned item (kept off the grocery list)
     * and checks it off for the person being tracked.
     */
    fun logEaten(recipeId: Long, slot: Slot, servings: Double) {
        val who = tracked.value
        viewModelScope.launch(Dispatchers.IO) {
            val id = repo.savePlanEntry(
                PlanEntryEntity(
                    date = Weeks.iso(LocalDate.now()),
                    slot = slot.name,
                    recipeId = recipeId,
                    servings = kotlin.math.ceil(servings).toInt().coerceAtLeast(1),
                    unplanned = true,
                ),
            )
            repo.setEaten(id, who.id, servings)
        }
    }

    // ---------- Eaten check-offs ----------
    val eaten: StateFlow<List<EatenEntity>> =
        repo.eaten().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every planned meal (all weeks); used for the eaten tally on any day. */
    val allPlan: StateFlow<List<PlanEntryEntity>> =
        repo.allPlan().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _tracked = MutableStateFlow(repo.settings.trackedMember)

    /** The person whose check-offs and tally are shown: the saved choice, else the first member, else "Me". */
    val tracked: StateFlow<Tracked> = combine(_tracked, members) { id, list ->
        val m = list.firstOrNull { it.id == id } ?: list.firstOrNull()
        if (m == null) Tracked(0L, "Me", 1.0, null, null, null)
        else Tracked(m.id, m.name, m.portion, m.calorieTarget, m.proteinTarget, m.carbTarget)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Tracked(0L, "Me", 1.0, null, null, null))

    fun track(memberId: Long) {
        _tracked.value = memberId
        repo.settings.trackedMember = memberId
    }

    /** Checks a meal off as eaten for the tracked person (their usual portion), or un-checks it. */
    fun toggleEaten(entry: PlanEntryEntity) {
        val who = tracked.value
        val done = eaten.value.any { it.planEntryId == entry.id && it.memberId == who.id }
        viewModelScope.launch(Dispatchers.IO) {
            if (done) repo.clearEaten(entry.id, who.id) else repo.setEaten(entry.id, who.id, who.portion)
        }
    }

    /** Changes how many servings the tracked person ate of a checked-off meal. */
    fun setEatenServings(entry: PlanEntryEntity, servings: Double) {
        val who = tracked.value
        viewModelScope.launch(Dispatchers.IO) { repo.setEaten(entry.id, who.id, servings.coerceIn(0.25, 10.0)) }
    }

    // ---------- Grocery ----------
    val grocery: StateFlow<GroceryState> = _weekStart.flatMapLatest { start ->
        val iso = Weeks.iso(start)
        combine(
            repo.planBetween(iso, Weeks.iso(start.plusDays(6))),
            recipes,
            repo.groceryChecks(iso),
            repo.groceryExtras(iso),
        ) { entries, recipeList, checks, extras ->
            val byId = recipeList.associateBy { it.id }
            val meals = entries.filterNot { it.unplanned }.mapNotNull { e ->
                val r = byId[e.recipeId] ?: return@mapNotNull null
                PlannedMeal(r.title, r.servings, e.servings, r.ingredients)
            }
            GroceryState(
                weekStart = start,
                sections = GroceryBuilder.build(meals),
                checked = checks.filter { it.checked }.map { it.itemKey }.toSet(),
                extras = extras,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, GroceryState(_weekStart.value, emptyList(), emptySet(), emptyList()))

    fun toggleGrocery(key: String, checked: Boolean) {
        val week = Weeks.iso(grocery.value.weekStart)
        viewModelScope.launch(Dispatchers.IO) { repo.setGroceryCheck(week, key, checked) }
    }

    fun clearGroceryChecks() {
        val week = Weeks.iso(grocery.value.weekStart)
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearGroceryChecks(week)
            grocery.value.extras.filter { it.checked }.forEach { repo.saveExtra(it.copy(checked = false)) }
        }
    }

    fun addExtra(text: String) {
        if (text.isBlank()) return
        val week = Weeks.iso(grocery.value.weekStart)
        viewModelScope.launch(Dispatchers.IO) { repo.saveExtra(GroceryExtraEntity(weekStart = week, text = text.trim())) }
    }

    fun toggleExtra(extra: GroceryExtraEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.saveExtra(extra.copy(checked = !extra.checked)) }
    }

    fun deleteExtra(extra: GroceryExtraEntity) {
        viewModelScope.launch(Dispatchers.IO) { repo.deleteExtra(extra) }
    }

    fun groceryText(): String {
        val g = grocery.value
        return "Grocery list, ${Weeks.rangeLabel(g.weekStart)}\n\n" +
            GroceryBuilder.toText(g.sections, { it in g.checked }, g.extras.filterNot { it.checked }.map { it.text })
    }

    // ---------- Backup and export ----------
    val lastBackupAt: Long get() = repo.settings.lastBackupAt

    suspend fun createBackup(): Result<File> = runCatching { BackupManager.createBackup(getApplication(), repo) }

    suspend fun restoreBackup(uri: Uri): Result<Int> = runCatching {
        val snapshot = BackupManager.restore(getApplication(), repo, uri)
        themeMode = repo.settings.themeMode
        snapshot.recipes.size
    }.also { if (it.isSuccess) fillMissingPhotos() }

    /** Adds a backup or JSON export's recipes, meals and people without replacing anything. */
    suspend fun addFromFile(uri: Uri): Result<String> = runCatching {
        BackupManager.merge(getApplication(), repo, uri).summary()
    }.also { if (it.isSuccess) fillMissingPhotos() }

    suspend fun exportJson(): Result<File> = runCatching { BackupManager.exportJson(getApplication(), repo) }

    suspend fun exportCsv(): Result<File> = runCatching {
        val g = grocery.value
        BackupManager.exportCsv(getApplication(), repo, g.sections, Weeks.iso(g.weekStart)) { it in g.checked }
    }

    /** Copies an exported file to a location the user picked (Save to device). */
    suspend fun copyTo(file: File, target: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            getApplication<Application>().contentResolver.openOutputStream(target)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("Couldn't write the file.")
            Unit
        }
    }

    // Runs last, after every property above is initialized (the coroutine reads some of them).
    init {
        viewModelScope.launch(Dispatchers.IO) {
            repo.seedIfNeeded()
            addPendingPackRecipes()
            fillMissingPhotos()
            runCatching {
                val inUse = repo.snapshot().recipes.mapNotNull { it.imagePath }.toSet()
                ImageStore.tidy(getApplication(), inUse, shrinkLarge = !repo.settings.photosShrunk)
                repo.settings.photosShrunk = true
            }
        }
    }
}
