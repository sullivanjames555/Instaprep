package com.instaprep.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.instaprep.app.Tracked
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.domain.DayIntake
import com.instaprep.app.domain.Intake

/** Round check for "eaten". */
@Composable
fun EatenCheck(eaten: Boolean, who: String, onToggle: () -> Unit, tint: Color = MaterialTheme.colorScheme.primary) {
    IconButton(onClick = onToggle) {
        Icon(
            if (eaten) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = if (eaten) "Eaten by $who. Tap to undo" else "Mark eaten by $who",
            tint = if (eaten) tint else tint.copy(alpha = 0.6f),
        )
    }
}

/**
 * Asks how many servings someone ate, when a meal is checked off or changed. One tap on an amount answers it;
 * [current] (what's logged, or their usual portion) is highlighted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServingsEatenDialog(
    who: Tracked,
    recipe: RecipeEntity?,
    current: Double,
    onPick: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How many servings did ${if (who.id == 0L) "you" else who.name} eat?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (recipe != null) {
                    Text(recipe.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "One serving: ${recipe.servingLabel}" + (recipe.calories?.let { " · ${it.whole()} cal" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    (Intake.servingChoices + current).distinct().sorted().forEach { s ->
                        FilterChip(
                            selected = current == s,
                            onClick = { onPick(s) },
                            label = {
                                Text(
                                    Intake.servingsLabel(s) + (recipe?.calories?.let { " · ${(it * s).whole()} cal" } ?: ""),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier.semantics { contentDescription = "Ate ${Intake.servingsText(s)}" },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "Checking off for": whose check-offs are shown. Hidden with fewer than two people; wraps for bigger households. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonPicker(members: List<HouseholdMemberEntity>, trackedId: Long, onPick: (Long) -> Unit, onDark: Boolean = false) {
    if (members.size < 2) return
    val content = if (onDark) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurface
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Checking off for",
            style = MaterialTheme.typography.labelMedium,
            color = content.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.CenterVertically),
        )
        members.forEach { m ->
            FilterChip(
                selected = m.id == trackedId,
                onClick = { onPick(m.id) },
                label = { Text(m.name, maxLines = 1, softWrap = false) },
                colors = if (onDark) {
                    FilterChipDefaults.filterChipColors(
                        labelColor = content,
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                } else FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

/** Calories, protein and carbs eaten so far against the person's targets. */
@Composable
fun IntakeSummary(intake: DayIntake, who: Tracked, onDark: Boolean = false, modifier: Modifier = Modifier) {
    val content = if (onDark) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurface
    val track = content.copy(alpha = 0.2f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Eaten today${if (who.id != 0L) " · ${who.name}" else ""}",
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
        Bar("Calories", intake.calories, who.calorieTarget, "", content, track)
        Bar("Protein", intake.protein, who.proteinTarget, " g", content, track)
        Bar("Carbs", intake.carbs, who.carbTarget, " g", content, track)
        val notes = buildList {
            if (intake.unknown > 0) {
                add("${intake.unknown} checked-off meal${if (intake.unknown == 1) " has" else "s have"} no nutrition listed, so ${if (intake.unknown == 1) "it isn't" else "they aren't"} counted")
            }
            if (intake.stillToEat.isNotEmpty() && intake.plannedRemaining > 0) {
                add("about ${intake.plannedRemaining.whole()} cal still planned today")
            }
        }
        if (notes.isNotEmpty()) {
            Text(
                notes.joinToString("; ").replaceFirstChar { it.uppercase() } + ".",
                style = MaterialTheme.typography.bodySmall,
                color = content.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun Bar(label: String, value: Double, target: Int?, unit: String, content: Color, track: Color) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.bodySmall, color = content, modifier = Modifier.weight(1f))
            Text(
                if (target != null) "${value.whole()} of $target$unit" else "${value.whole()}$unit",
                style = MaterialTheme.typography.bodySmall,
                color = content,
            )
        }
        if (target != null && target > 0) {
            LinearProgressIndicator(
                progress = { (value / target).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = if (value > target * 1.05) MaterialTheme.colorScheme.secondary else content,
                trackColor = track,
            )
        }
    }
}

/**
 * "Room for about 420 cal today" with snacks or desserts that fit; [onAdd] puts one on today's plan.
 * Shown only when the person has a calorie target.
 */
@Composable
fun SnackSuggestions(
    left: Double,
    suggestions: List<com.instaprep.app.data.RecipeEntity>,
    onAdd: (com.instaprep.app.data.RecipeEntity) -> Unit,
    onOpen: (Long) -> Unit,
    onDark: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val content = if (onDark) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurface
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            when {
                left < 60 -> "Today's planned meals use up the calorie target, so no snack suggestions."
                suggestions.isEmpty() -> "Room for about ${left.whole()} cal, but no snacks or desserts in your library fit. Add some with listed calories."
                else -> "Room for about ${left.whole()} cal after today's meals. Snacks that fit:"
            },
            style = MaterialTheme.typography.bodySmall,
            color = content.copy(alpha = 0.85f),
        )
        suggestions.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpen(r.id) }
                        .padding(vertical = 4.dp),
                ) {
                    Text(r.title, style = MaterialTheme.typography.bodyMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(r.calories?.let { "${it.whole()} cal" }, r.protein?.let { "${it.whole()} g protein" }, r.categoryOrDefault)
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.75f),
                    )
                }
                TextButton(onClick = { onAdd(r) }) { Text("Add", color = content) }
            }
        }
    }
}
