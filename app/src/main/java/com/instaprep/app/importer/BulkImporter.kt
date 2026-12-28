package com.instaprep.app.importer

import android.content.Context
import com.instaprep.app.data.Repository
import com.instaprep.app.domain.MergeRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Imports several recipe links in a row and saves them straight to the library (no review step).
 * Recipes already in the library (same link or name) are skipped. Used by "Add several links"
 * and by the built-in link packs.
 */
object BulkImporter {
    sealed interface Outcome {
        data object Added : Outcome
        data object AlreadyHad : Outcome
        data class Failed(val reason: String, val canRetry: Boolean = false) : Outcome
    }

    data class Summary(val added: Int, val alreadyHad: Int, val failed: List<Pair<String, String>>) {
        fun text(): String = buildList {
            add(if (added == 1) "Added 1 recipe" else "Added $added recipes")
            if (alreadyHad > 0) add("$alreadyHad already in your library")
            if (failed.isNotEmpty()) add("${failed.size} couldn't be imported")
        }.joinToString(", ") + "."
    }

    private val lock = Mutex()

    /** Imports one link. [category] and [tags] fill in what the page doesn't say. */
    suspend fun importOne(
        context: Context,
        repo: Repository,
        url: String,
        category: String? = null,
        tags: String? = null,
    ): Outcome = withContext(Dispatchers.IO) {
        try {
            val result = RecipeParser.fromUrl(url.trim())
            var draft = result.draft
            if (draft.ingredients.isEmpty() && draft.steps.isEmpty()) return@withContext Outcome.Failed("No recipe found on that page.")
            if (draft.title.isBlank()) return@withContext Outcome.Failed("The page has no recipe name.")
            if (MergeRules.findMatch(draft, repo.snapshot().recipes) != null) return@withContext Outcome.AlreadyHad
            draft = draft.copy(category = category ?: draft.category, tags = listOfNotNull(draft.tags, tags).joinToString(", ").ifBlank { null })
            result.imageUrl?.let { imageUrl ->
                runCatching { ImageStore.importFromUrl(context, imageUrl) }.onSuccess { name ->
                    draft = draft.copy(imagePath = name, imageSourceUrl = imageUrl)
                }
            }
            repo.saveRecipe(draft)
            Outcome.Added
        } catch (e: SafeFetcher.FetchException) {
            Outcome.Failed(e.message ?: "Couldn't reach that page.", canRetry = true)
        } catch (e: java.io.IOException) {
            Outcome.Failed("Couldn't reach that page.", canRetry = true)
        } catch (e: Exception) {
            Outcome.Failed("Couldn't read a recipe from that page.")
        }
    }

    /** Imports [links] one after another, reporting progress as (done, total). */
    suspend fun importAll(
        context: Context,
        repo: Repository,
        links: List<Pair<String, String?>>,
        tags: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onEach: (String, Outcome) -> Unit = { _, _ -> },
    ): Summary = lock.withLock {
        var added = 0
        var had = 0
        val failed = mutableListOf<Pair<String, String>>()
        links.forEachIndexed { i, (url, category) ->
            val outcome = importOne(context, repo, url, category, tags)
            when (outcome) {
                Outcome.Added -> added++
                Outcome.AlreadyHad -> had++
                is Outcome.Failed -> failed += url to outcome.reason
            }
            onEach(url, outcome)
            onProgress(i + 1, links.size)
        }
        Summary(added, had, failed)
    }

    /** Pulls http(s) links out of pasted text, one per line or separated by spaces. */
    fun extractLinks(text: String): List<String> =
        Regex("https?://[^\\s<>\"']+").findAll(text).map { it.value.trimEnd('.', ',', ')', ';') }.distinct().toList()
}
