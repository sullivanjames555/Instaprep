@file:OptIn(ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.Intake
import com.instaprep.app.domain.LighterPicks
import com.instaprep.app.domain.MenuItem
import com.instaprep.app.domain.Restaurant
import com.instaprep.app.domain.Restaurants
import com.instaprep.app.domain.Weeks
import com.instaprep.app.importer.RestaurantMenus
import com.instaprep.app.ui.components.whole
import java.time.LocalDate

/**
 * Lighter picks from the open menu for the person being tracked, or null when no menu is open.
 * [today] counts what they've already eaten today; planning ahead uses a third of the daily target.
 */
@Composable
internal fun rememberLighterPicks(vm: AppViewModel, menu: Restaurant?, today: Boolean, morning: Boolean): LighterView? {
    val who by vm.tracked.collectAsState()
    val members by vm.members.collectAsState()
    val plan by vm.allPlan.collectAsState()
    val eaten by vm.eaten.collectAsState()
    val recipes by vm.recipes.collectAsState()
    return remember(menu, who, members, plan, eaten, recipes, today, morning) {
        if (menu == null) return@remember null
        val name = if (who.id == 0L) "you" else who.name
        val soFar = if (!today) 0.0 else Intake.forDay(
            Weeks.iso(LocalDate.now()), who.id, who.portion, plan, eaten, recipes.associateBy { it.id },
        ).calories
        val member = members.filter { it.id == who.id }
        LighterView(
            name = name,
            picks = LighterPicks.pick(menu, LighterPicks.budget(who.calorieTarget, soFar, name), morning) { item ->
                DietCheck.check(item.name, listOf(item.portion), member).isNotEmpty()
            },
        )
    }
}

internal data class LighterView(val name: String, val picks: LighterPicks.Picks)

/** "Eating out?" with a button for each restaurant. */
internal fun LazyListScope.restaurantChips(lookup: FoodLookup) {
    if (lookup.restaurants.isEmpty()) return
    item(key = "h-eating-out") {
        Column {
            SectionLabel("Eating out?")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                lookup.restaurants.forEach { r -> AssistChip(onClick = { lookup.openMenu(r) }, label = { Text(r.name) }) }
            }
        }
    }
}

/** The restaurants as a list, for the plan's "Eating out" tab. */
internal fun LazyListScope.restaurantList(lookup: FoodLookup) {
    itemsIndexed(lookup.restaurants, key = { _, r -> "rest-${r.id}" }) { _, r ->
        ResultRow(r.name, "${r.items.size} items · ${RestaurantMenus.edition(r)}") { lookup.openMenu(r) }
    }
}

/** Search results from restaurant menus, with a link to the whole menu when the search names one. */
internal fun LazyListScope.restaurantMatches(lookup: FoodLookup) {
    val hits = lookup.matches.eatingOut
    val named = lookup.matches.restaurant
    if (hits.isEmpty() && named == null) return
    item(key = "h-restaurants") { SectionLabel("Restaurants") }
    if (named != null) {
        item(key = "open-menu") {
            ResultRow("${named.name} menu", "${named.items.size} items, with lighter picks") { lookup.openMenu(named) }
        }
    }
    itemsIndexed(hits, key = { i, _ -> "x$i" }) { _, hit -> HitRow(hit) { lookup.picked = Picked.Hit(hit) } }
}

private fun itemDetail(item: MenuItem): String = listOfNotNull(
    item.portion,
    item.nutrients.calories?.let { "${it.whole()} cal" },
    item.nutrients.protein?.let { "${it.whole()} g protein" },
    item.nutrients.carbs?.let { "${it.whole()} g carbs" },
).joinToString(" · ")

/** One restaurant's menu: lighter picks first, then every section. The search box filters it. */
internal fun LazyListScope.restaurantMenu(lookup: FoodLookup, menu: Restaurant, lighter: LighterView?) {
    fun open(item: MenuItem) { lookup.picked = Picked.Hit(RestaurantMenus.hit(menu, item)) }
    item(key = "menu-top") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { lookup.closeMenu() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to all foods")
                }
                Column {
                    Text(menu.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "From ${menu.source}: ${RestaurantMenus.edition(menu)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    val searching = lookup.query.isNotBlank()
    if (!searching && lighter != null) {
        val p = lighter.picks
        item(key = "h-lighter") {
            Column {
                SectionLabel("Lighter picks for ${lighter.name}")
                Text(
                    p.budget.reason + if (p.mains.isEmpty()) " Nothing on the main menu fits that, so check the full menu below."
                    else " More protein, less fat and salt come first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(p.mains, key = { i, _ -> "lm$i" }) { _, item -> ResultRow(item.name, itemDetail(item)) { open(item) } }
        if (p.sides.isNotEmpty()) {
            item(key = "h-light-sides") { SectionLabel("Lighter sides") }
            itemsIndexed(p.sides, key = { i, _ -> "ls$i" }) { _, item -> ResultRow(item.name, itemDetail(item)) { open(item) } }
        }
        if (p.sweets.isNotEmpty()) {
            item(key = "h-light-sweets") { SectionLabel("Something small and sweet") }
            itemsIndexed(p.sweets, key = { i, _ -> "lw$i" }) { _, item -> ResultRow(item.name, itemDetail(item)) { open(item) } }
        }
        item(key = "menu-note") {
            Text(
                "Allergens aren't in this list, so check with the restaurant. Menus and recipes change and vary by location.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
    val shown = Restaurants.filter(menu, lookup.query)
    if (shown.isEmpty()) {
        item(key = "menu-none") {
            Text(
                "Nothing on the ${menu.name} menu matches \"${lookup.query.trim()}\".",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
    shown.groupBy { it.section }.forEach { (section, items) ->
        item(key = "s-$section") { SectionLabel(section) }
        itemsIndexed(items, key = { _, item -> "i-${Restaurants.slug(item.name)}" }) { _, item ->
            ResultRow(item.name, itemDetail(item)) { open(item) }
        }
    }
}
