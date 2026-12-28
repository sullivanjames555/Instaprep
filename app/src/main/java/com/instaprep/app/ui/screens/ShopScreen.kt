package com.instaprep.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.domain.Weeks
import com.instaprep.app.ui.components.EmptyState
import com.instaprep.app.ui.components.EyebrowText

@Composable
fun ShopScreen(vm: AppViewModel, onGoPlan: () -> Unit) {
    val g by vm.grocery.collectAsState()
    val context = LocalContext.current
    var newItem by rememberSaveable { mutableStateOf("") }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        ) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        EyebrowText("Grocery list")
                        Text(Weeks.rangeLabel(g.weekStart), style = MaterialTheme.typography.headlineSmall)
                    }
                    FilledTonalIconButton(onClick = { vm.shiftWeek(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous week")
                    }
                    FilledTonalIconButton(onClick = { vm.shiftWeek(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next week")
                    }
                }
                if (g.total > 0) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${g.done} of ${g.total} in the cart", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.clearGroceryChecks() }, enabled = g.done > 0) { Text("Uncheck all") }
                        IconButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, vm.groceryText())
                            }
                            context.startActivity(Intent.createChooser(send, "Share grocery list"))
                        }) { Icon(Icons.Filled.Share, contentDescription = "Share list") }
                    }
                    LinearProgressIndicator(
                        progress = { if (g.total == 0) 0f else g.done.toFloat() / g.total },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text(
                        "Amounts are combined from this week's planned meals and scaled to each meal's servings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            if (g.sections.isEmpty() && g.extras.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "Nothing to buy yet",
                        body = "Plan meals for this week and their ingredients will be combined here.",
                        action = { Button(onClick = onGoPlan) { Text("Open plan") } },
                    )
                }
            }

            g.sections.forEach { section ->
                item(key = "h-${section.name}") {
                    Text(
                        section.name.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                    )
                }
                items(section.lines, key = { it.key }) { line ->
                    val checked = line.key in g.checked
                    CheckRow(
                        title = line.name,
                        subtitle = if (line.mealCount > 1) "${line.mealCount} meals" else line.sources.firstOrNull().orEmpty(),
                        amount = line.amount,
                        checked = checked,
                        onToggle = { vm.toggleGrocery(line.key, !checked) },
                    )
                }
            }

            item(key = "extras-header") {
                Text(
                    "ADDED BY YOU",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newItem,
                        onValueChange = { newItem = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Add an item, e.g. coffee") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            vm.addExtra(newItem)
                            newItem = ""
                        }),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledTonalIconButton(onClick = {
                        vm.addExtra(newItem)
                        newItem = ""
                    }, enabled = newItem.isNotBlank()) { Icon(Icons.Filled.Add, contentDescription = "Add item") }
                }
            }
            items(g.extras, key = { "extra-${it.id}" }) { extra ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        CheckRow(title = extra.text, subtitle = "", amount = "", checked = extra.checked, onToggle = { vm.toggleExtra(extra) })
                    }
                    IconButton(onClick = { vm.deleteExtra(extra) }) { Icon(Icons.Filled.Close, contentDescription = "Delete item") }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(title: String, subtitle: String, amount: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (checked) TextDecoration.LineThrough else null,
                color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        if (amount.isNotBlank()) {
            Text(amount, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp, end = 4.dp))
        }
    }
}
