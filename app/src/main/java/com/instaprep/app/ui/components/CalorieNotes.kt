package com.instaprep.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.instaprep.app.domain.CalorieEstimate
import com.instaprep.app.domain.CalorieFinding
import com.instaprep.app.domain.CheckedLine
import com.instaprep.app.domain.RecipeNutrition

/**
 * What the calorie check found for one recipe, with a button to use the estimate (or to go back).
 * The listed numbers are never replaced without a tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalorieNote(
    finding: CalorieFinding,
    estimated: Boolean,
    onUse: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the recipe's ingredients to match them to foods; null where they're already on screen. */
    onMatch: (() -> Unit)? = null,
) {
    var showDetails by remember { mutableStateOf(false) }
    val listed = finding.listed?.whole()
    val canUse = !estimated && finding.estimate.isComplete && finding.verdict != CalorieFinding.Verdict.LOOKS_RIGHT
    Column(modifier) {
        Text(
            when {
                !estimated -> RecipeNutrition.message(finding)
                else -> RecipeNutrition.estimateMessage(finding)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            if (canUse) {
                FilledTonalButton(onClick = onUse) {
                    Text("Use ${RecipeNutrition.calories(finding.estimate)} calories")
                }
            }
            if (estimated) {
                TextButton(onClick = onUndo) { Text(if (listed != null) "Go back to $listed" else "Remove the estimate") }
            }
            if (finding.estimate.counted.isNotEmpty()) {
                TextButton(onClick = { showDetails = true }) { Text("How it adds up") }
            }
            if (onMatch != null && !finding.estimate.isAllMatched) {
                TextButton(onClick = onMatch) { Text("Match foods") }
            }
        }
    }
    if (showDetails) CalorieBreakdownDialog(finding.estimate, onDismiss = { showDetails = false })
}

/** Every ingredient with the weight and calories it was counted as, so anything misread is easy to spot. */
@Composable
fun CalorieBreakdownDialog(estimate: CalorieEstimate, onDismiss: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val total = estimate.total.calories ?: 0.0
    val matched = estimate.matched.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How it adds up") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(estimate.lines.filter { it !is CheckedLine.Nothing }) { line ->
                    Row {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(line.text, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                when (line) {
                                    is CheckedLine.Counted -> "about ${amount(line.grams)} g ${line.food.label}"
                                    is CheckedLine.Matched ->
                                        (line.match.grams?.let { "${amount(it)} g " } ?: "") + line.match.name + ", your match"
                                    is CheckedLine.LeftOut -> "Not counted: ${line.why}"
                                    is CheckedLine.Unknown -> "Not counted: ${line.why}"
                                    is CheckedLine.Nothing -> ""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (line is CheckedLine.Unknown) MaterialTheme.colorScheme.error else soft,
                            )
                        }
                        line.nutrients?.let {
                            Text("${(it.calories ?: 0.0).whole()}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                item {
                    HorizontalDivider()
                    Row(Modifier.padding(top = 8.dp).fillMaxWidth()) {
                        Text("Whole recipe", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text("${total.whole()} cal", style = MaterialTheme.typography.titleSmall)
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            if (estimate.servings == 1) "One serving" else "One of ${estimate.servings} servings",
                            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            (if (estimate.isAllMatched) "" else "about ") + "${RecipeNutrition.calories(estimate)} cal",
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        when {
                            estimate.isAllMatched -> "Every ingredient is matched to the food you picked. Salt, herbs and water aren't shown."
                            else -> (if (matched > 0) "You matched $matched of ${estimate.counted.size}. The rest are" else "Mostly") +
                                " USDA averages, so it's a close estimate, not a lab result. Brands, how lean the meat is and what " +
                                "you drain or trim all change it. Salt, herbs and water aren't shown."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = soft,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun amount(grams: Double): String = if (grams < 1) "under 1" else "${grams.whole()}"
