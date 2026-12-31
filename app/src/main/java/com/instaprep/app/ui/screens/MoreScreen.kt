@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import kotlinx.coroutines.launch
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Search
import com.instaprep.app.reminders.Reminders
import com.instaprep.app.BuildConfig
import com.instaprep.app.data.ThemeMode
import com.instaprep.app.domain.CalorieFinding
import com.instaprep.app.ui.components.AppCard
import com.instaprep.app.ui.components.EyebrowText

@Composable
fun MoreScreen(vm: AppViewModel, onHousehold: () -> Unit, onBackup: () -> Unit, onReminders: () -> Unit, onCalories: () -> Unit) {
    val members by vm.members.collectAsState()
    val servings by vm.defaultServings.collectAsState()
    val context = LocalContext.current

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                EyebrowText("Settings")
                Text("More", style = MaterialTheme.typography.headlineSmall)
            }
            item {
                NavRow(
                    icon = Icons.Filled.Groups,
                    title = "Household, allergies and servings",
                    subtitle = if (members.isEmpty()) "Set who you cook for (now: $servings servings a meal)"
                    else "${members.size} people · $servings servings a meal",
                    onClick = onHousehold,
                )
            }
            if (vm.packRunning || vm.packStatus != null || vm.packWaiting > 0) {
                item {
                    NavRow(
                        icon = Icons.Filled.FitnessCenter,
                        title = "40 high-protein recipes",
                        subtitle = vm.packStatus ?: "${vm.packWaiting} recipes waiting to be added. Tap to add them now",
                        onClick = { vm.addPendingPackRecipes() },
                    )
                }
            }
            item {
                val checks = vm.calorieChecks.collectAsState().value
                val recipes = vm.recipes.collectAsState().value
                val open = recipes.filterNot { it.isEstimated }.mapNotNull { checks?.get(it.id) }
                val off = open.count { it.looksOff }
                val none = open.count { it.verdict == CalorieFinding.Verdict.NOT_LISTED }
                NavRow(
                    icon = Icons.Filled.Calculate,
                    title = "Calorie check",
                    subtitle = when {
                        checks == null -> "Compares each recipe's calories with its ingredients"
                        off == 0 && none == 0 -> "Every recipe that can be checked looks right"
                        else -> listOfNotNull(
                            if (off > 0) "$off ${if (off == 1) "recipe looks" else "recipes look"} off" else null,
                            if (none > 0) "$none ${if (none == 1) "doesn't" else "don't"} list any" else null,
                        ).joinToString(", ") + ". Tap to see why"
                    },
                    onClick = onCalories,
                )
            }
            item {
                val missing = vm.recipes.collectAsState().value.count { !it.isFood && it.imagePath == null && !it.sourceUrl.isNullOrBlank() }
                NavRow(
                    icon = Icons.Filled.Image,
                    title = "Get recipe photos",
                    subtitle = when {
                        vm.photosRunning -> "Getting photos from recipe pages…"
                        vm.photoStatus != null -> vm.photoStatus!!
                        missing == 0 -> "Every recipe with a link has a photo"
                        else -> "$missing recipes with a link have no photo yet. Tap to get the main photo from each page"
                    },
                    onClick = { if (!vm.photosRunning) vm.fillMissingPhotos(retryAll = true) },
                )
            }
            item {
                var editKey by remember { mutableStateOf(false) }
                NavRow(
                    icon = Icons.Filled.Search,
                    title = "USDA food search",
                    subtitle = if (vm.hasUsdaKey) "Key saved on this phone. Brand-name foods and barcodes include USDA's database"
                    else "Optional: add your free api.data.gov key to also search USDA's brand-name foods",
                    onClick = { editKey = true },
                )
                if (editKey) UsdaKeyDialog(vm, onDismiss = { editKey = false })
            }
            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                val on = remember { Reminders.load(context).enabled }
                NavRow(
                    icon = Icons.Filled.NotificationsActive,
                    title = "Meal reminders",
                    subtitle = if (on) "On. Change times, days or turn them off" else "Off. Get a notification at meal times",
                    onClick = onReminders,
                )
            }
            item {
                NavRow(
                    icon = Icons.Filled.Backup,
                    title = "Backup, restore and export",
                    subtitle = "Save everything to a file, Google Drive or a spreadsheet",
                    onClick = onBackup,
                )
            }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("Appearance", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                            listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (mode, label) ->
                                FilterChip(
                                    selected = vm.themeMode == mode,
                                    onClick = { vm.setTheme(mode) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("InstaPrep ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Everything is stored on this phone. No account, no servers.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/sullivanjames555/Instaprep/blob/main/CHANGELOG.md")),
                                    )
                                }
                            },
                            contentPadding = PaddingValues(0.dp),
                        ) { Text("What's new (changelog)") }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

/** Paste, test or remove the api.data.gov key. It's stored only on this phone. */
@Composable
private fun UsdaKeyDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("USDA food search") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Paste your api.data.gov key to add USDA's brand-name foods to packaged-food search and barcode " +
                        "lookups. It's saved only on this phone and isn't included in backup or export files.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { uri.openUri("https://api.data.gov/signup") }) { Text("Get a free key") }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it.take(100); status = null },
                    label = { Text(if (vm.hasUsdaKey) "Replace key" else "API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (vm.hasUsdaKey) {
                    TextButton(onClick = { vm.setUsdaKey(""); status = "Key removed." }) { Text("Remove saved key") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && key.isNotBlank(),
                onClick = {
                    vm.setUsdaKey(key)
                    busy = true
                    scope.launch {
                        status = vm.testUsdaKey().fold(
                            { "Saved. Test search worked ($it results)." },
                            { "Saved, but the test search failed. Check the key and your connection." },
                        )
                        key = ""
                        busy = false
                    }
                },
            ) { Text(if (busy) "Testing…" else "Save and test") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
