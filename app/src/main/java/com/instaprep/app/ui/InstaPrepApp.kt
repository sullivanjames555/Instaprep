package com.instaprep.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.instaprep.app.AppViewModel

@Composable
fun InstaPrepApp(vm: AppViewModel) {
    val nav = rememberNavController()

    // Something was shared into the app: open the import screen.
    LaunchedEffect(vm.sharedText) {
        if (vm.sharedText != null) {
            nav.navigate("import") { launchSingleTop = true }
        }
    }

    NavHost(navController = nav, startDestination = "library") {
        composable("library") {
            LibraryScreen(
                vm = vm,
                onOpen = { id -> nav.navigate("recipe/$id") },
                onAdd = { nav.navigate("import") },
            )
        }
        composable(
            route = "recipe/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entry ->
            val id = entry.arguments?.getLong("id") ?: 0L
            RecipeDetailScreen(
                vm = vm,
                id = id,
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
                onDraft = { draft ->
                    vm.startEdit(draft)
                    nav.navigate("edit") {
                        popUpTo("import") { inclusive = true }
                    }
                },
            )
        }
        composable("edit") {
            EditRecipeScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSaved = { id ->
                    nav.navigate("recipe/$id") {
                        popUpTo("library")
                    }
                },
            )
        }
    }
}
