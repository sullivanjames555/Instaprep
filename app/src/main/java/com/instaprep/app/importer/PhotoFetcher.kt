package com.instaprep.app.importer

import android.content.Context
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Gets the main photo for recipes that have a source link but no photo (starter recipes, recipes
 * added from a file, typed-in recipes with a link). Uses the same rules as link import: the page's
 * own recipe image or og:image, skipped when the site asks search engines not to index its images.
 */
object PhotoFetcher {
    sealed interface Outcome {
        data class Saved(val name: String) : Outcome
        data object NoPhoto : Outcome
        data class Failed(val message: String) : Outcome
    }

    data class Summary(val saved: Int, val noPhoto: Int, val failed: Int) {
        fun text(): String = buildList {
            add(if (saved == 1) "Added 1 photo" else "Added $saved photos")
            if (noPhoto > 0) add("$noPhoto ${if (noPhoto == 1) "site doesn't" else "sites don't"} offer one")
            if (failed > 0) add("$failed couldn't be reached (try again later)")
        }.joinToString(", ") + "."
    }

    private val lock = Mutex()

    /** Fetches the photo for one recipe and saves it, unless the recipe got a photo meanwhile. */
    suspend fun fetch(context: Context, repo: Repository, recipe: RecipeEntity): Outcome = withContext(Dispatchers.IO) {
        val link = recipe.sourceUrl?.takeIf { it.isNotBlank() } ?: return@withContext Outcome.NoPhoto
        try {
            val imageUrl = RecipeParser.fromUrl(link).imageUrl ?: return@withContext Outcome.NoPhoto
            val name = ImageStore.importFromUrl(context, imageUrl)
            val current = repo.recipeOnce(recipe.id)
            if (current == null || current.imagePath != null) {
                ImageStore.delete(context, name)
                return@withContext Outcome.NoPhoto
            }
            repo.saveRecipe(current.copy(imagePath = name, imageSourceUrl = imageUrl))
            Outcome.Saved(name)
        } catch (e: SafeFetcher.FetchException) {
            Outcome.Failed(e.message ?: "Couldn't reach that site.")
        } catch (e: Exception) {
            Outcome.Failed("Couldn't get a photo from that page.")
        }
    }

    /**
     * Fills in photos for every recipe that's missing one. Each link is tried automatically only once
     * (so a photo you remove isn't fetched again); [retryAll] (the "Get recipe photos" button) tries all.
     */
    suspend fun fillMissing(context: Context, repo: Repository, retryAll: Boolean): Summary = lock.withLock {
        val noPhotoSites = if (retryAll) mutableSetOf() else repo.settings.photoNotAvailable.toMutableSet()
        var saved = 0
        var none = 0
        var failed = 0
        for (r in repo.recipesMissingPhoto()) {
            val link = r.sourceUrl ?: continue
            val key = RecipeParser.normalizeUrl(link)
            if (key in noPhotoSites) continue
            when (fetch(context, repo, r)) {
                is Outcome.Saved -> {
                    saved++
                    noPhotoSites += key
                }
                Outcome.NoPhoto -> {
                    none++
                    noPhotoSites += key
                }
                is Outcome.Failed -> failed++
            }
        }
        repo.settings.photoNotAvailable = noPhotoSites
        Summary(saved, none, failed)
    }
}
