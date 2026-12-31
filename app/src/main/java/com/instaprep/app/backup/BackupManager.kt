package com.instaprep.app.backup

import android.content.Context
import android.net.Uri
import com.instaprep.app.BuildConfig
import com.instaprep.app.data.AppDatabase
import com.instaprep.app.data.GroceryCheckEntity
import com.instaprep.app.data.EatenEntity
import com.instaprep.app.data.GroceryExtraEntity
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.data.PlanEntryEntity
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Repository
import com.instaprep.app.data.Snapshot
import com.instaprep.app.domain.GrocerySection
import com.instaprep.app.domain.MergeResult
import com.instaprep.app.importer.ImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup archive (.zip), format version 1:
 *   manifest.json        format name, format version, app version, schema version, created time, counts
 *   data.json            every table as JSON (this is what restore reads)
 *   settings.json        user settings
 *   database/instaprep.db  a copy of the SQLite file, for recovery by hand
 *   images/<name>.webp   recipe photos
 * Restore accepts any archive with the same format name and a format version it understands.
 */
object BackupManager {
    const val FORMAT = "instaprep-backup"
    const val FORMAT_VERSION = 1
    private const val MAX_ENTRY = 50 * 1024 * 1024
    private const val MAX_JSON = 20 * 1024 * 1024
    private val safeImageName = Regex("^[A-Za-z0-9._-]{1,100}$")

    private fun stamp(): String = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())

    fun exportDir(context: Context): File = File(context.cacheDir, "exports").apply {
        mkdirs()
        listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.delete() }
    }

    suspend fun createBackup(context: Context, repo: Repository): File = withContext(Dispatchers.IO) {
        val snapshot = repo.snapshot()
        repo.checkpoint()
        val file = File(exportDir(context), "InstaPrep-backup-${stamp()}.zip")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            val manifest = JSONObject()
                .put("format", FORMAT)
                .put("formatVersion", FORMAT_VERSION)
                .put("appVersion", BuildConfig.VERSION_NAME)
                .put("appVersionCode", BuildConfig.VERSION_CODE)
                .put("schemaVersion", AppDatabase.VERSION)
                .put("createdAt", System.currentTimeMillis())
                .put("recipes", snapshot.recipes.size)
                .put("mealPlanEntries", snapshot.plan.size)
            zip.putText("manifest.json", manifest.toString(2))
            zip.putText("data.json", JsonMapping.snapshotToJson(snapshot).toString())
            zip.putText("settings.json", repo.settings.toJson().toString(2))
            val dbFile = repo.databaseFile()
            if (dbFile.exists()) zip.putFile("database/${AppDatabase.NAME}", dbFile)
            snapshot.recipes.mapNotNull { it.imagePath }.distinct().forEach { name ->
                val img = ImageStore.file(context, name)
                if (img.exists() && safeImageName.matches(name)) zip.putFile("images/$name", img)
            }
        }
        repo.settings.lastBackupAt = System.currentTimeMillis()
        file
    }

    /** Contents of an InstaPrep file, read and checked but not yet applied. */
    class Archive(val snapshot: Snapshot, val images: Map<String, ByteArray>, val settings: JSONObject?)

    /**
     * Reads and validates an InstaPrep backup (.zip) or a JSON export (.json). Nothing is changed.
     * Accepting the JSON export means a plan someone shares as JSON can also be added.
     */
    suspend fun read(context: Context, uri: Uri): Archive = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri)?.buffered()
            ?: throw IllegalArgumentException("Couldn't open that file.")
        input.mark(4)
        val isZip = input.read() == 0x50 && input.read() == 0x4B
        input.reset()
        if (!isZip) return@withContext input.use { readJson(it.readCapped(MAX_JSON)) }

        var manifest: JSONObject? = null
        var data: JSONObject? = null
        var settings: JSONObject? = null
        val images = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                when {
                    name == "manifest.json" -> manifest = JSONObject(zip.readLimited().decodeToString())
                    name == "data.json" -> data = JSONObject(zip.readLimited().decodeToString())
                    name == "settings.json" -> settings = JSONObject(zip.readLimited().decodeToString())
                    name.startsWith("images/") -> {
                        val file = name.removePrefix("images/")
                        // Only plain file names: blocks "../" paths in a tampered archive.
                        if (safeImageName.matches(file) && !file.contains("..")) images[file] = zip.readLimited()
                    }
                }
            }
        }
        val m = manifest ?: throw IllegalArgumentException("This isn't an InstaPrep backup (no manifest).")
        checkFormat(m)
        val snapshot = JsonMapping.snapshotFromJson(data ?: throw IllegalArgumentException("The backup has no data."))
        Archive(snapshot, images, settings)
    }

    private fun readJson(bytes: ByteArray): Archive {
        val root = try {
            JSONObject(bytes.decodeToString())
        } catch (e: Exception) {
            throw IllegalArgumentException("That file isn't an InstaPrep backup or export.")
        }
        if (root.has("format")) checkFormat(root)
        val data = root.optJSONObject("data") ?: root
        if (!data.has("recipes")) throw IllegalArgumentException("That file has no InstaPrep recipes in it.")
        return Archive(JsonMapping.snapshotFromJson(data), emptyMap(), null)
    }

    private fun checkFormat(m: JSONObject) {
        val format = m.optString("format")
        if (format != FORMAT) throw IllegalArgumentException("This isn't an InstaPrep backup.")
        if (m.optInt("formatVersion", 0) > FORMAT_VERSION) {
            throw IllegalArgumentException("This file was made by a newer InstaPrep. Update the app first.")
        }
    }

    /** Restores a backup. Replaces all current data. */
    suspend fun restore(context: Context, repo: Repository, uri: Uri): Snapshot = withContext(Dispatchers.IO) {
        val archive = read(context, uri)
        archive.images.forEach { (name, bytes) ->
            if (ImageStore.hasImageSignature(bytes)) ImageStore.file(context, name).writeBytes(bytes)
        }
        repo.replaceAll(archive.snapshot)
        archive.settings?.let { repo.settings.applyJson(it) }
        archive.snapshot
    }

    /**
     * Adds a file's recipes, meals and people to what's already in the app. Nothing is replaced or
     * deleted, and the file's settings are ignored. Photos of newly added recipes are saved under
     * fresh names so they can never overwrite an existing photo.
     */
    suspend fun merge(context: Context, repo: Repository, uri: Uri): MergeResult = withContext(Dispatchers.IO) {
        val archive = read(context, uri)
        val renamed = mutableMapOf<String, String>()
        val recipes = archive.snapshot.recipes.map { r ->
            val old = r.imagePath ?: return@map r
            val bytes = archive.images[old]
            if (bytes == null || !ImageStore.hasImageSignature(bytes)) return@map r.copy(imagePath = null)
            val fresh = renamed.getOrPut(old) {
                val name = "${java.util.UUID.randomUUID()}.webp"
                ImageStore.file(context, name).writeBytes(bytes)
                name
            }
            r.copy(imagePath = fresh)
        }
        val result = repo.mergeIn(archive.snapshot.copy(recipes = recipes))
        // Photos written for recipes that turned out to be duplicates aren't referenced; remove them.
        val used = repo.snapshot().recipes.mapNotNull { it.imagePath }.toSet()
        renamed.values.filterNot { it in used }.forEach { ImageStore.file(context, it).delete() }
        result
    }

    suspend fun exportJson(context: Context, repo: Repository): File = withContext(Dispatchers.IO) {
        val file = File(exportDir(context), "InstaPrep-data-${stamp()}.json")
        file.writeText(JsonMapping.snapshotToJson(repo.snapshot()).toString(2))
        file
    }

    /** CSV files for spreadsheets (recipes, meal plan, household, this week's grocery list), zipped together. */
    suspend fun exportCsv(
        context: Context,
        repo: Repository,
        grocery: List<GrocerySection>,
        groceryWeek: String,
        isChecked: (String) -> Boolean,
    ): File = withContext(Dispatchers.IO) {
        val s = repo.snapshot()
        val titles = s.recipes.associate { it.id to it.title }
        val file = File(exportDir(context), "InstaPrep-csv-${stamp()}.zip")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putText("recipes.csv", Csv.table(
                listOf("id", "title", "type", "category", "favorite", "rating", "servings", "serving_size", "prep_minutes", "cook_minutes", "calories",
                    "protein_g", "carbs_g", "fat_g", "tags", "source_url", "ingredients", "steps", "notes"),
                s.recipes.map { r ->
                    listOf(r.id, r.title, if (r.isFood) "food" else "recipe", r.categoryOrDefault, r.favorite, r.rating, r.servings, r.servingSize, r.prepMinutes, r.cookMinutes, r.calories,
                        r.protein, r.carbs, r.fat, r.tags, r.sourceUrl, r.ingredients.joinToString(" | "),
                        r.steps.joinToString(" | "), r.notes)
                },
            ))
            zip.putText("meal_plan.csv", Csv.table(
                listOf("date", "slot", "recipe", "servings", "locked"),
                s.plan.map { listOf(it.date, it.slot, titles[it.recipeId] ?: "", it.servings, it.locked) },
            ))
            val names = s.members.associate { it.id to it.name }
            val entries = s.plan.associateBy { it.id }
            val recipesById = s.recipes.associateBy { it.id }
            zip.putText("meals_eaten.csv", Csv.table(
                listOf("date", "slot", "recipe", "person", "servings_eaten", "calories", "protein_g", "carbs_g"),
                s.eaten.mapNotNull { e ->
                    val entry = entries[e.planEntryId] ?: return@mapNotNull null
                    val r = recipesById[entry.recipeId]
                    listOf(entry.date, entry.slot, r?.title ?: "", names[e.memberId] ?: "Me", e.servings,
                        r?.calories?.times(e.servings)?.let { Math.round(it) }, r?.protein?.times(e.servings)?.let { Math.round(it) },
                        r?.carbs?.times(e.servings)?.let { Math.round(it) })
                }.sortedBy { it[0].toString() },
            ))
            zip.putText("household.csv", Csv.table(
                listOf("name", "portion", "calorie_target", "protein_target_g", "carb_target_g", "allergies", "dislikes"),
                s.members.map { listOf(it.name, it.portion, it.calorieTarget, it.proteinTarget, it.carbTarget, it.allergies, it.dislikes) },
            ))
            zip.putText("grocery_list_$groceryWeek.csv", Csv.table(
                listOf("section", "item", "amount", "meals", "checked"),
                grocery.flatMap { sec -> sec.lines.map { listOf(sec.name, it.name, it.amount, it.mealCount, isChecked(it.key)) } },
            ))
        }
        file
    }

    private fun ZipOutputStream.putText(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.putFile(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }

    private fun ZipInputStream.readLimited(): ByteArray = readCapped(MAX_ENTRY)

    private fun java.io.InputStream.readCapped(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw IllegalArgumentException("That file is too large.")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

object Csv {
    fun table(header: List<String>, rows: List<List<Any?>>): String = buildString {
        appendLine(header.joinToString(",") { cell(it) })
        rows.forEach { row -> appendLine(row.joinToString(",") { cell(it) }) }
    }

    fun cell(value: Any?): String {
        val text = when (value) {
            null -> ""
            is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
            else -> value.toString()
        }
        // Quote when needed; prefix formula-like text so spreadsheets don't run it.
        val safe = if (text.startsWith("=") || text.startsWith("+") || text.startsWith("@")) "'$text" else text
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }
}

/** JSON mapping for the backup and export formats. Field names are part of the format: keep them stable. */
object JsonMapping {
    fun snapshotToJson(s: Snapshot): JSONObject = JSONObject()
        .put("recipes", JSONArray(s.recipes.map { recipe(it) }))
        .put("mealPlan", JSONArray(s.plan.map { plan(it) }))
        .put("household", JSONArray(s.members.map { member(it) }))
        .put("groceryChecks", JSONArray(s.groceryChecks.map { JSONObject().put("weekStart", it.weekStart).put("itemKey", it.itemKey).put("checked", it.checked) }))
        .put("groceryExtras", JSONArray(s.groceryExtras.map { JSONObject().put("id", it.id).put("weekStart", it.weekStart).put("text", it.text).put("checked", it.checked) }))
        .put("eaten", JSONArray(s.eaten.map {
            JSONObject().put("planEntryId", it.planEntryId).put("memberId", it.memberId).put("servings", it.servings).put("eatenAt", it.eatenAt)
        }))

    fun snapshotFromJson(o: JSONObject): Snapshot = Snapshot(
        recipes = o.optJSONArray("recipes").objects().map { recipeFrom(it) },
        plan = o.optJSONArray("mealPlan").objects().map { planFrom(it) },
        members = o.optJSONArray("household").objects().map { memberFrom(it) },
        groceryChecks = o.optJSONArray("groceryChecks").objects().map {
            GroceryCheckEntity(it.getString("weekStart"), it.getString("itemKey"), it.optBoolean("checked"))
        },
        groceryExtras = o.optJSONArray("groceryExtras").objects().map {
            GroceryExtraEntity(it.optLong("id"), it.getString("weekStart"), it.getString("text"), it.optBoolean("checked"))
        },
        eaten = o.optJSONArray("eaten").objects().map {
            EatenEntity(it.getLong("planEntryId"), it.optLong("memberId"), it.optDouble("servings", 1.0).coerceIn(0.0, 20.0), it.optLong("eatenAt"))
        },
    )

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.optNullableString(key: String): String? = if (isNull(key) || !has(key)) null else optString(key)
    private fun JSONObject.optNullableInt(key: String): Int? = if (isNull(key) || !has(key)) null else optInt(key)
    private fun JSONObject.optNullableDouble(key: String): Double? = if (isNull(key) || !has(key)) null else optDouble(key)

    private fun recipe(r: RecipeEntity) = JSONObject()
        .put("id", r.id).put("title", r.title).put("sourceUrl", r.sourceUrl ?: JSONObject.NULL)
        .put("sourceName", r.sourceName ?: JSONObject.NULL).put("servings", r.servings)
        .put("prepMinutes", r.prepMinutes ?: JSONObject.NULL).put("cookMinutes", r.cookMinutes ?: JSONObject.NULL)
        .put("calories", r.calories ?: JSONObject.NULL).put("protein", r.protein ?: JSONObject.NULL)
        .put("carbs", r.carbs ?: JSONObject.NULL).put("fat", r.fat ?: JSONObject.NULL)
        .put("ingredients", JSONArray(r.ingredients)).put("steps", JSONArray(r.steps)).put("notes", r.notes)
        .put("createdAt", r.createdAt).put("imagePath", r.imagePath ?: JSONObject.NULL)
        .put("imageSourceUrl", r.imageSourceUrl ?: JSONObject.NULL).put("favorite", r.favorite)
        .put("rating", r.rating ?: JSONObject.NULL)
        .put("servingSize", r.servingSize ?: JSONObject.NULL)
        .put("kind", r.kind ?: JSONObject.NULL).put("foodInfo", r.foodInfo ?: JSONObject.NULL)
        .put("listedNutrition", r.listedNutrition ?: JSONObject.NULL)
        .put("ingredientMatches", r.ingredientMatches ?: JSONObject.NULL)
        .put("category", r.category ?: JSONObject.NULL).put("tags", r.tags ?: JSONObject.NULL).put("updatedAt", r.updatedAt)

    private fun recipeFrom(o: JSONObject): RecipeEntity {
        fun strings(key: String): List<String> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }
        }
        return RecipeEntity(
            id = o.optLong("id"), title = o.optString("title"), sourceUrl = o.optNullableString("sourceUrl"),
            sourceName = o.optNullableString("sourceName"), servings = o.optInt("servings", 4),
            prepMinutes = o.optNullableInt("prepMinutes"), cookMinutes = o.optNullableInt("cookMinutes"),
            calories = o.optNullableDouble("calories"), protein = o.optNullableDouble("protein"),
            carbs = o.optNullableDouble("carbs"), fat = o.optNullableDouble("fat"),
            ingredients = strings("ingredients"), steps = strings("steps"), notes = o.optString("notes"),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()), imagePath = o.optNullableString("imagePath"),
            imageSourceUrl = o.optNullableString("imageSourceUrl"), favorite = o.optBoolean("favorite"),
            rating = o.optNullableInt("rating")?.coerceIn(1, 10),
            servingSize = o.optNullableString("servingSize")?.take(120),
            kind = o.optNullableString("kind")?.takeIf { it == "food" },
            foodInfo = o.optNullableString("foodInfo")?.take(20_000),
            listedNutrition = o.optNullableString("listedNutrition")?.take(100),
            ingredientMatches = o.optNullableString("ingredientMatches")?.takeIf { it.length <= 200_000 },
            category = o.optNullableString("category"), tags = o.optNullableString("tags"),
            updatedAt = o.optLong("updatedAt", 0L),
        )
    }

    private fun plan(p: PlanEntryEntity) = JSONObject().put("id", p.id).put("date", p.date).put("slot", p.slot)
        .put("recipeId", p.recipeId).put("servings", p.servings).put("locked", p.locked).put("position", p.position)
        .put("unplanned", p.unplanned)

    private fun planFrom(o: JSONObject) = PlanEntryEntity(
        id = o.optLong("id"), date = o.getString("date"), slot = o.getString("slot"), recipeId = o.getLong("recipeId"),
        servings = o.optInt("servings", 1), locked = o.optBoolean("locked"), position = o.optInt("position"),
        unplanned = o.optBoolean("unplanned"),
    )

    private fun member(m: HouseholdMemberEntity) = JSONObject().put("id", m.id).put("name", m.name).put("portion", m.portion)
        .put("calorieTarget", m.calorieTarget ?: JSONObject.NULL).put("proteinTarget", m.proteinTarget ?: JSONObject.NULL)
        .put("carbTarget", m.carbTarget ?: JSONObject.NULL)
        .put("allergies", m.allergies ?: JSONObject.NULL).put("dislikes", m.dislikes ?: JSONObject.NULL)

    private fun memberFrom(o: JSONObject) = HouseholdMemberEntity(
        id = o.optLong("id"), name = o.optString("name"), portion = o.optDouble("portion", 1.0),
        calorieTarget = o.optNullableInt("calorieTarget"), proteinTarget = o.optNullableInt("proteinTarget"),
        carbTarget = o.optNullableInt("carbTarget"),
        allergies = o.optNullableString("allergies"), dislikes = o.optNullableString("dislikes"),
    )
}
