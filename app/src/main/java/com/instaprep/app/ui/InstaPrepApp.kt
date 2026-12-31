@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.instaprep.app.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.instaprep.app.AppViewModel
import com.instaprep.app.ui.screens.BackupScreen
import com.instaprep.app.ui.screens.CalorieCheckScreen
import com.instaprep.app.ui.screens.EditRecipeScreen
import com.instaprep.app.ui.screens.FoodSearchScreen
import com.instaprep.app.ui.screens.HomeScreen
import com.instaprep.app.ui.screens.HouseholdScreen
import com.instaprep.app.ui.screens.ImportScreen
import com.instaprep.app.ui.screens.MoreScreen
import com.instaprep.app.ui.screens.PlanScreen
import com.instaprep.app.ui.screens.RecipeDetailScreen
import com.instaprep.app.ui.screens.RecipesScreen
import com.instaprep.app.ui.screens.RemindersScreen
import com.instaprep.app.ui.screens.ShopScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("plan", "Plan", Icons.Filled.CalendarMonth),
    Tab("recipes", "Recipes", Icons.Filled.RestaurantMenu),
    Tab("shop", "Shop", Icons.Filled.ShoppingCart),
    Tab("more", "More", Icons.Filled.MoreHoriz),
)

fun NavHostController.goTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun InstaPrepApp(vm: AppViewModel) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    LaunchedEffect(vm.sharedText, vm.sharedImage) {
        if (vm.sharedText != null || vm.sharedImage != null) nav.navigate("import") { launchSingleTop = true }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.goTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { outer ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier
                // Keep every screen below the status bar and above the navigation bar.
                .padding(outer)
                .consumeWindowInsets(outer),
            enterTransition = { fadeIn(tween(180)) },
            exitTransition = { fadeOut(tween(120)) },
        ) {
            val openRecipe: (Long) -> Unit = { id -> nav.navigate("recipe/$id") }
            composable("home") {
                HomeScreen(
                    vm = vm,
                    onOpenRecipe = openRecipe,
                    onGoPlan = { nav.goTab("plan") },
                    onLogFood = { nav.navigate("foods?log=true") },
                    onGoShop = { nav.goTab("shop") },
                    onImport = { nav.navigate("import") },
                )
            }
            composable("plan") { PlanScreen(vm = vm, onOpenRecipe = openRecipe) }
            composable("recipes") {
                RecipesScreen(
                    vm = vm, onOpenRecipe = openRecipe, onImport = { nav.navigate("import") },
                    onAddFood = { nav.navigate("foods?log=false") },
                )
            }
            composable("shop") { ShopScreen(vm = vm, onGoPlan = { nav.goTab("plan") }) }
            composable("more") {
                MoreScreen(
                    vm = vm,
                    onHousehold = { nav.navigate("household") },
                    onBackup = { nav.navigate("backup") },
                    onReminders = { nav.navigate("reminders") },
                    onCalories = { nav.navigate("calories") },
                )
            }
            composable("calories") {
                CalorieCheckScreen(vm = vm, onBack = { nav.popBackStack() }, onOpenRecipe = openRecipe)
            }
            composable("household") { HouseholdScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable("backup") { BackupScreen(vm = vm, onBack = { nav.popBackStack() }) }
            composable("reminders") { RemindersScreen(onBack = { nav.popBackStack() }) }
            composable(
                "foods?log={log}",
                arguments = listOf(navArgument("log") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                FoodSearchScreen(
                    vm = vm,
                    logMode = entry.arguments?.getBoolean("log") ?: false,
                    onBack = { nav.popBackStack() },
                    onOpenFood = openRecipe,
                )
            }
            composable(
                route = "recipe/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                RecipeDetailScreen(
                    vm = vm,
                    id = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onEdit = { recipe ->
                        vm.startEdit(recipe)
                        nav.navigate("edit")
                    },
                )
            }
            composable("import") {
                ImportScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onOpenRecipe = { id -> nav.navigate("recipe/$id") { popUpTo("import") { inclusive = true } } },
                    onDraft = { draft ->
                        vm.startEdit(draft)
                        nav.navigate("edit") { popUpTo("import") { inclusive = true } }
                    },
                )
            }
            composable("edit") {
                EditRecipeScreen(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onSaved = { id ->
                        nav.navigate("recipe/$id") {
                            popUpTo("edit") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
        }
    }
}
