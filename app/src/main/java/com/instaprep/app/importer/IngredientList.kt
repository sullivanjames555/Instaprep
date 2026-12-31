package com.instaprep.app.importer

import android.content.Context
import com.instaprep.app.domain.IngredientTable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The bundled ingredient calories, read once on first use. */
object IngredientList {
    private val lock = Mutex()
    private var table: IngredientTable? = null

    suspend fun load(context: Context): IngredientTable = lock.withLock {
        table ?: withContext(Dispatchers.IO) {
            IngredientTable.parse(context.assets.open(IngredientTable.ASSET).use { it.readBytes().decodeToString() })
        }.also { table = it }
    }
}
