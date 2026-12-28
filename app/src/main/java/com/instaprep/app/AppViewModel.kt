package com.instaprep.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.instaprep.app.backup.BackupManager
import com.instaprep.app.data.GroceryExtraEntity
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Repository
import com.instaprep.app.data.Slot
import com.instaprep.app.data.ThemeMode
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.DietIssue
import com.instaprep.app.domain.GroceryBuilder
import com.instaprep.app.domain.GrocerySection
import com.instaprep.app.domain.PlannedMeal
import com.instaprep.app.domain.Weeks
import com.instaprep.app.importer.ImageStore
import com.instaprep.app.importer.OcrHelper
import com.instaprep.app.importer.PhotoFetcher
import com.instaprep.app.importer.RecipeParser
import com.instaprep.app.importer.SafeFetcher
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

    suspend fun save(recipe: RecipeEntity): Long = withContext(Dispatchers.IO) { repo.saveRecipe(recipe) }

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
        viewModelScope.launch(Dispatchers.IO) {
            repo.savePlanEntry(
                PlanEntryEntity(
                    date = Weeks.iso(date),
                    slot = slot.name,
                    recipeId = recipe.id,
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
            val meals = entries.mapNotNull { e ->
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
            fillMissingPhotos()
        }
    }
}
