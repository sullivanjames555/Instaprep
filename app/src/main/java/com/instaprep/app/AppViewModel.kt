package com.instaprep.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.instaprep.app.data.AppDatabase
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.SeedRecipes
import com.instaprep.app.importer.OcrHelper
import com.instaprep.app.importer.RecipeParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = AppDatabase.get(app).recipeDao()

    val recipes: StateFlow<List<RecipeEntity>> =
        dao.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The recipe open in the editor: an existing one, an import draft, or a blank one. */
    var editTarget by mutableStateOf<RecipeEntity?>(null)
        private set

    /** Text or a link shared into the app from another app (for example Chrome). */
    var sharedText by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            if (dao.count() == 0) dao.insertAll(SeedRecipes.all)
        }
    }

    fun recipe(id: Long): Flow<RecipeEntity?> = dao.byId(id)

    fun startEdit(recipe: RecipeEntity) {
        editTarget = recipe
    }

    suspend fun save(recipe: RecipeEntity): Long = withContext(Dispatchers.IO) { dao.upsert(recipe) }

    fun delete(recipe: RecipeEntity) {
        viewModelScope.launch(Dispatchers.IO) { dao.delete(recipe) }
    }

    suspend fun importUrl(url: String): Result<RecipeEntity> =
        runCatching { RecipeParser.fromUrl(url.trim()) }

    fun importText(text: String): RecipeEntity = RecipeParser.fromText(text)

    suspend fun importPhoto(uri: Uri): Result<RecipeEntity> =
        runCatching { RecipeParser.fromText(OcrHelper.recognize(getApplication(), uri)) }
}
