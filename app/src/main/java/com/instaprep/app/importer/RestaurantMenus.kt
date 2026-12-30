package com.instaprep.app.importer

import android.content.Context
import com.instaprep.app.domain.MenuItem
import com.instaprep.app.domain.Restaurant
import com.instaprep.app.domain.Restaurants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The restaurant menus bundled with the app, read once on first use. */
object RestaurantMenus {
    private val lock = Mutex()
    private var menus: List<Restaurant>? = null

    suspend fun load(context: Context): List<Restaurant> = lock.withLock {
        menus ?: withContext(Dispatchers.IO) {
            Restaurants.parse(context.assets.open(Restaurants.ASSET).use { it.readBytes().decodeToString() })
        }.also { menus = it }
    }

    /** "U.S. menu, Dec 30, 2026" */
    fun edition(r: Restaurant): String {
        val date = runCatching { LocalDate.parse(r.asOf).format(DateTimeFormatter.ofPattern("MMM d, yyyy")) }.getOrDefault(r.asOf)
        return "${r.region}, $date"
    }

    fun hit(r: Restaurant, item: MenuItem) = FoodHit(
        name = r.title(item),
        detail = edition(r),
        info = r.food(item),
        category = Restaurants.category(item),
    )
}
