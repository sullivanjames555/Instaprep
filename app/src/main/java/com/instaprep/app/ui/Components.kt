package com.instaprep.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.instaprep.app.data.RecipeEntity
import kotlin.math.roundToInt

/** Small rounded label, used for nutrition and times. */
@Composable
fun Pill(
    text: String,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

fun minutesLabel(minutes: Int): String = when {
    minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60} hr"
    minutes >= 60 -> "${minutes / 60} hr ${minutes % 60} min"
    else -> "$minutes min"
}

fun Double.whole(): Int = roundToInt()

/** Short nutrition labels for a card, e.g. "505 cal", "39 g protein". */
fun RecipeEntity.nutritionLabels(): List<String> = listOfNotNull(
    calories?.let { "${it.whole()} cal" },
    protein?.let { "${it.whole()} g protein" },
    carbs?.let { "${it.whole()} g carbs" },
)

fun String.toLines(): List<String> = lines().map { it.trim() }.filter { it.isNotEmpty() }
