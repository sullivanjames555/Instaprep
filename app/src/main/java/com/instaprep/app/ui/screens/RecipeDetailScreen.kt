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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.instaprep.app.AppViewModel
import com.instaprep.app.domain.FoodRecipes
import com.instaprep.app.domain.FoodInfo
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.Slot
import com.instaprep.app.data.toShareText
import com.instaprep.app.domain.CalorieCheck
import com.instaprep.app.domain.CalorieFinding
import com.instaprep.app.domain.DietCheck
import com.instaprep.app.domain.RecipeNutrition
import com.instaprep.app.domain.Quantities
import com.instaprep.app.domain.Weeks
import com.instaprep.app.ui.components.CalorieNote
import com.instaprep.app.ui.components.DietWarnings
import com.instaprep.app.ui.components.Pill
import com.instaprep.app.ui.components.PhotoButtons
import com.instaprep.app.ui.components.RecipeImage
import com.instaprep.app.ui.components.rememberPhotoPicker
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
    val currentRecipe by rememberUpdatedState(recipe)
    val picker = rememberPhotoPicker(onError = { photoMessage = it }) { uri ->
        val r = currentRecipe ?: return@rememberPhotoPicker
        photoBusy = true
        scope.launch {
            photoMessage = vm.setOwnPhoto(r, uri).fold({ "Photo saved." }, { it.message ?: "Couldn't use that photo." })
            photoBusy = false
        }
    }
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
                        Text(
                            when {
                                r.isRestaurant -> "${r.sourceName ?: "Restaurant"} nutrition info"
                                r.isFood -> r.sourceName ?: "Nutrition source"
                                else -> r.sourceName?.let { "Original recipe · $it" } ?: "Original recipe"
                            },
                        )
                    }
                }
                // Your own photo of the dish (gallery or camera), or the recipe page's photo.
                Text(
                    if (r.imagePath == null) "Add a photo of the dish" else "Change photo",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PhotoButtons(picker, enabled = !photoBusy)
                    if (!r.isFood && r.imagePath == null && !r.sourceUrl.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                photoBusy = true
                                scope.launch {
                                    photoMessage = vm.fetchPhoto(r)
                                    photoBusy = false
                                }
                            },
                            enabled = !photoBusy,
                        ) { Text(if (photoBusy) "Getting photo…" else "Use recipe page photo") }
                    }
                    if (r.imagePath != null) {
                        TextButton(onClick = { vm.removePhoto(r); photoMessage = null }, enabled = !photoBusy) { Text("Remove") }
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
                RatingRow(r.rating) { vm.setRating(r, it) }
                Spacer(Modifier.height(16.dp))
                val finding by produceState<CalorieFinding?>(null, r) { value = vm.checkCalories(r) }
                NutritionCard(r, finding, onUseEstimate = { vm.useEstimate(r) }, onUseListed = { vm.useListedNutrition(r) }, onMatch = { onEdit(r) })
                if (r.isFood) {
                    FoodInfo.fromJson(r.foodInfo)?.let { info ->
                        if (info.portions.size > 1) {
                            Spacer(Modifier.height(14.dp))
                            Text("Count one serving as", style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                info.portions.forEachIndexed { i, p ->
                                    FilterChip(
                                        selected = i == info.portionIndex,
                                        onClick = { vm.setFoodPortion(r, i) },
                                        label = { Text(FoodRecipes.portionText(p)) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Nutrition from ${info.sourceLabel}" + (info.brand?.let { " · $it" } ?: "") +
                                (if (info.source == FoodInfo.SOURCE_OFF) ". Community-entered; check it against the label." else ".") +
                                (info.nutrientsFor()?.sodium?.let { " ${"%,d".format(it.whole())} mg sodium." } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (r.ingredients.isNotEmpty() && !r.isFood) {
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
private fun NutritionCard(r: RecipeEntity, finding: CalorieFinding?, onUseEstimate: () -> Unit, onUseListed: () -> Unit, onMatch: () -> Unit) {
    val nothingListed = r.calories == null && r.protein == null && r.carbs == null && r.fat == null
    if (nothingListed && finding == null) {
        Text(
            "One serving: ${r.servingLabel}",
            style = MaterialTheme.typography.titleSmall,
        )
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
            Text(
                when {
                    !r.isEstimated -> "Per serving"
                    finding?.estimate?.isAllMatched == true -> "Per serving (from your foods)"
                    else -> "Per serving (estimate)"
                }, style = MaterialTheme.typography.labelLarge)
            Text("One serving: ${r.servingLabel}", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            if (!nothingListed) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stat("Calories", r.calories?.let { "${it.whole()}" })
                    Stat("Protein", r.protein?.let { "${it.whole()} g" })
                    Stat("Carbs", r.carbs?.let { "${it.whole()} g" })
                    Stat("Fat", r.fat?.let { "${it.whole()} g" })
                }
                Spacer(Modifier.height(12.dp))
            }
            if (!r.isEstimated && !r.isFood) {
                CalorieCheck.macroMismatch(r.calories, r.protein, r.carbs, r.fat)?.let {
                    Text(
                        "The listed protein, carbs and fat come to about ${RecipeNutrition.roundCalories(it)} calories, " +
                            "so one of these numbers is probably wrong.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
            }
            if (finding != null) CalorieNote(finding, r.isEstimated, onUseEstimate, onUseListed, onMatch = onMatch)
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

/** Your own 1-10 rating. Tap a number to set it; tap the same number again to clear it. */
@Composable
private fun RatingRow(rating: Int?, onRate: (Int?) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your rating", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                when (rating) {
                    null -> "Not rated yet"
                    in 9..10 -> "$rating/10 · Family favorite"
                    in 7..8 -> "$rating/10 · Make again"
                    in 4..6 -> "$rating/10 · It was OK"
                    else -> "$rating/10 · Skip it"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (1..10).forEach { n ->
                val filled = rating != null && n <= rating
                Surface(
                    onClick = { onRate(if (rating == n) null else n) },
                    shape = CircleShape,
                    color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp).semantics { contentDescription = "Rate $n out of 10" },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("$n", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
