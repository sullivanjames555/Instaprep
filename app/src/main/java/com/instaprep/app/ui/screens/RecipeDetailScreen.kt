@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.Image
import kotlinx.coroutines.launch
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Slot
import com.instaprep.app.data.toShareText
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.Quantities
import com.instaprep.app.domain.Weeks
import com.instaprep.app.ui.components.DietWarnings
import com.instaprep.app.ui.components.Pill
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.Stepper
import com.instaprep.app.ui.components.minutesLabel
import com.instaprep.app.ui.components.whole
import java.time.LocalDate

@Composable
fun RecipeDetailScreen(
    vm: AppViewModel,
    id: Long,
    onBack: () -> Unit,
    onEdit: (RecipeEntity) -> Unit,
) {
    val flow = remember(id) { vm.recipe(id) }
    val recipe by flow.collectAsState(initial = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val members by vm.members.collectAsState()
    var photoBusy by remember { mutableStateOf(false) }
    var photoMessage by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showAddToPlan by remember { mutableStateOf(false) }
    val checked = remember(id) { mutableStateListOf<Int>() }
    var servings by rememberSaveable(id) { mutableIntStateOf(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    val r = recipe
                    if (r != null) {
                        IconButton(onClick = { vm.toggleFavorite(r) }) {
                            Icon(
                                if (r.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (r.favorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, r.title)
                                putExtra(Intent.EXTRA_TEXT, r.toShareText())
                            }
                            context.startActivity(Intent.createChooser(send, "Share recipe"))
                        }) { Icon(Icons.Filled.Share, contentDescription = "Share") }
                        IconButton(onClick = { onEdit(r) }) { Icon(Icons.Filled.Edit, contentDescription = "Edit") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (recipe != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
                    Button(
                        onClick = { showAddToPlan = true },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add to meal plan")
                    }
                }
            }
        },
    ) { padding ->
        val r = recipe
        if (r == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val shownServings = if (servings > 0) servings else r.servings
        val factor = if (r.servings > 0) shownServings.toDouble() / r.servings else 1.0

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            item {
                if (r.imagePath != null) {
                    RecipeImage(
                        r.imagePath, r.title,
                        Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(24.dp)), maxSize = 1200,
                    )
                    Spacer(Modifier.height(16.dp))
                }
                Text(r.title, style = MaterialTheme.typography.headlineMedium)
                if (r.sourceUrl != null) {
                    TextButton(
                        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.sourceUrl))) } },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(r.sourceName?.let { "Original recipe · $it" } ?: "Original recipe")
                    }
                }
                if (r.imagePath == null && !r.sourceUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = {
                            photoBusy = true
                            scope.launch {
                                photoMessage = vm.fetchPhoto(r)
                                photoBusy = false
                            }
                        },
                        enabled = !photoBusy,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (photoBusy) "Getting photo…" else "Get photo from recipe page")
                    }
                }
                photoMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val issues = remember(r, members) { DietCheck.check(r.title, r.ingredients, members) }
                if (issues.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    DietWarnings(issues, anyoneHasLists = true)
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(r.categoryOrDefault, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    r.prepMinutes?.let { Pill("Prep ${minutesLabel(it)}") }
                    r.cookMinutes?.let { Pill("Cook ${minutesLabel(it)}") }
                    r.tagList.forEach { Pill("#$it") }
                }
                Spacer(Modifier.height(16.dp))
                NutritionCard(r)
            }

            if (r.ingredients.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Ingredients", style = MaterialTheme.typography.titleLarge)
                            if (shownServings != r.servings) {
                                Text(
                                    "Scaled from ${r.servings} servings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                        Stepper(value = shownServings, onChange = { servings = it }, label = "servings")
                    }
                }
                itemsIndexed(r.ingredients) { index, ingredient ->
                    val isChecked = index in checked
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { if (isChecked) checked.remove(index) else checked.add(index) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isChecked, onCheckedChange = { if (it) checked.add(index) else checked.remove(index) })
                        Text(
                            Quantities.scaleLine(ingredient, factor),
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (isChecked) TextDecoration.LineThrough else null,
                            color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (r.steps.isNotEmpty()) {
                item { Text("Steps", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)) }
                itemsIndexed(r.steps) { index, step ->
                    Row(Modifier.padding(vertical = 8.dp)) {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(step, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    }
                }
            }

            if (r.notes.isNotBlank()) {
                item {
                    Text("Notes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
                    Text(r.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Delete this recipe?") },
                text = { Text("\"${r.title}\" and its planned meals will be removed. This can't be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDelete = false
                        vm.delete(r)
                        onBack()
                    }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            )
        }

        if (showAddToPlan) {
            AddToPlanDialog(
                recipe = r,
                servings = if (servings > 0) servings else null,
                onDismiss = { showAddToPlan = false },
                onAdd = { date, slot, count ->
                    vm.addToPlan(r, date, slot, count)
                    showAddToPlan = false
                },
                defaultServings = vm.defaultServings.collectAsState().value,
            )
        }
    }
}

@Composable
private fun AddToPlanDialog(
    recipe: RecipeEntity,
    servings: Int?,
    defaultServings: Int,
    onDismiss: () -> Unit,
    onAdd: (LocalDate, Slot, Int) -> Unit,
) {
    val today = LocalDate.now()
    val dates = remember { (0L..13L).map { today.plusDays(it) } }
    var date by remember { mutableStateOf(today) }
    val preferred = Slot.entries.firstOrNull { it.category == recipe.categoryOrDefault } ?: Slot.DINNER
    var slot by remember { mutableStateOf(preferred) }
    var count by remember { mutableIntStateOf(servings ?: defaultServings) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to meal plan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Day", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dates.forEach { d ->
                        FilterChip(
                            selected = d == date,
                            onClick = { date = d },
                            label = { Text(if (d == today) "Today" else "${Weeks.dayShort(d)} ${d.dayOfMonth}") },
                        )
                    }
                }
                Text("Meal", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Slot.entries.forEach { s -> FilterChip(selected = s == slot, onClick = { slot = s }, label = { Text(s.label) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Servings", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Stepper(value = count, onChange = { count = it })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(date, slot, count) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NutritionCard(r: RecipeEntity) {
    if (r.calories == null && r.protein == null && r.carbs == null && r.fat == null) {
        Text(
            "No nutrition info from the source. Tap edit to add it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Per serving", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat("Calories", r.calories?.let { "${it.whole()}" })
                Stat("Protein", r.protein?.let { "${it.whole()} g" })
                Stat("Carbs", r.carbs?.let { "${it.whole()} g" })
                Stat("Fat", r.fat?.let { "${it.whole()} g" })
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value ?: "–", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
