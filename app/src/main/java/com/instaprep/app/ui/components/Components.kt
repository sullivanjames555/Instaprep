package com.instaprep.app.ui.components

import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.instaprep.app.data.RecipeEntity
import com.instaprep.app.importer.ImageStore
import com.instaprep.app.ui.theme.Eyebrow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val imageCache = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/** Soft color per recipe so cards without photos still look distinct. */
@Composable
fun placeholderColor(seed: String): Color {
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.surfaceVariant,
    )
    return palette[(seed.hashCode() and 0x7FFFFFFF) % palette.size]
}

/** Shows a stored recipe photo, or a colored tile with the recipe's first letter. */
@Composable
fun RecipeImage(
    path: String?,
    title: String,
    modifier: Modifier = Modifier,
    maxSize: Int = 800,
    letterSize: Dp = 28.dp,
) {
    val context = LocalContext.current
    val key = path?.let { "$it@$maxSize" }
    val bitmap by produceState(initialValue = key?.let { imageCache.get(it) }, key) {
        if (path == null || key == null) {
            value = null
            return@produceState
        }
        imageCache.get(key)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) { runCatching { ImageStore.load(context, path, maxSize) }.getOrNull() }
            ?.also { imageCache.put(key, it) }
    }
    Box(modifier.background(placeholderColor(title)), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) {
            Image(bitmap = b, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                text = title.firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize * (letterSize.value / 28f)),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
fun Pill(
    text: String,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EyebrowText(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(text.uppercase(), style = Eyebrow, color = color)
}

/** A rounded card on the "surface container" color with a hairline border. */
@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val shape = RoundedCornerShape(20.dp)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, border = border) { content() }
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, border = border) { content() }
    }
}

@Composable
fun MetricTile(label: String, value: String, note: String, modifier: Modifier = Modifier) {
    AppCard(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** − n + control with 48 dp touch targets. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, min: Int = 1, max: Int = 48, label: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalIconButton(onClick = { if (value > min) onChange(value - 1) }, enabled = value > min) {
            Icon(Icons.Filled.Remove, contentDescription = "Fewer")
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (label != null) Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalIconButton(onClick = { if (value < max) onChange(value + 1) }, enabled = value < max) {
            Icon(Icons.Filled.Add, contentDescription = "More")
        }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text("✳", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp), textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (action != null) Box(Modifier.padding(top = 14.dp)) { action() }
    }
}

fun minutesLabel(minutes: Int): String = when {
    minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60} hr"
    minutes >= 60 -> "${minutes / 60} hr ${minutes % 60} min"
    else -> "$minutes min"
}

fun Double.whole(): Int = roundToInt()

fun RecipeEntity.totalMinutes(): Int? = listOfNotNull(prepMinutes, cookMinutes).takeIf { it.isNotEmpty() }?.sum()

fun RecipeEntity.shortStats(): String = listOfNotNull(
    totalMinutes()?.let { minutesLabel(it) },
    calories?.let { "${it.whole()} cal" },
    protein?.let { "${it.whole()} g protein" },
).joinToString(" · ")

fun String.toLines(): List<String> = lines().map { it.trim() }.filter { it.isNotEmpty() }

/**
 * Allergy and dislike warnings for a recipe. Allergies use the error colors; dislikes are softer.
 * [showAllClear] adds a quiet "no matches" line (used while reviewing an import).
 */
@Composable
fun DietWarnings(
    issues: List<com.instaprep.app.domain.DietIssue>,
    anyoneHasLists: Boolean,
    modifier: Modifier = Modifier,
    showAllClear: Boolean = false,
) {
    val allergies = issues.filter { it.kind == com.instaprep.app.domain.DietIssue.Kind.ALLERGY }
    val dislikes = issues.filter { it.kind == com.instaprep.app.domain.DietIssue.Kind.DISLIKE }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (allergies.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text("  Allergy warning", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    allergies.forEach { issue ->
                        Text("${issue.label()}: ${issue.found.joinToString("; ")}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        "Checked against the recipe's words only. Always read labels: broth, sauces and mixes can contain allergens.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (dislikes.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Not everyone's favorite", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    dislikes.forEach { issue ->
                        Text("${issue.label()}: ${issue.found.joinToString("; ")}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (showAllClear && issues.isEmpty() && anyoneHasLists) {
            Text(
                "No household allergies or disliked foods found in this recipe's ingredients. Still check labels.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
