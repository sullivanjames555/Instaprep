@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.instaprep.app.AppViewModel
import com.instaprep.app.data.HouseholdMemberEntity
import com.instaprep.app.ui.components.AppCard
import com.instaprep.app.ui.components.EmptyState
import com.instaprep.app.ui.components.Pill

private val portions = listOf(1.0 to "Adult", 0.75 to "Teen (light)", 0.5 to "Child", 0.25 to "Small child")

private fun portionLabel(p: Double): String = portions.firstOrNull { it.first == p }?.second ?: "${p}x portion"

@Composable
fun HouseholdScreen(vm: AppViewModel, onBack: () -> Unit) {
    val members by vm.members.collectAsState()
    val servings by vm.defaultServings.collectAsState()
    var editing by remember { mutableStateOf<HouseholdMemberEntity?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Household") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = HouseholdMemberEntity(name = "") },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text("Add person") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "New meals in the plan start at $servings servings: everyone's portions added up and rounded up. " +
                        "You can still change servings on any meal.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (members.isEmpty()) {
                item { EmptyState("Nobody added yet", "Add the people you cook for to set default servings and personal targets.") }
            }
            items(members, key = { it.id }) { m ->
                AppCard(Modifier.fillMaxWidth(), onClick = { editing = m }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(m.name, style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Pill(portionLabel(m.portion))
                            m.calorieTarget?.let { Pill("$it cal") }
                            m.proteinTarget?.let { Pill("$it g protein") }
                            m.carbTarget?.let { Pill("$it g carbs") }
                        }
                    }
                }
            }
        }
    }

    editing?.let { member ->
        MemberDialog(
            member = member,
            onDismiss = { editing = null },
            onSave = {
                vm.saveMember(it)
                editing = null
            },
            onDelete = if (member.id != 0L) ({
                vm.deleteMember(member)
                editing = null
            }) else null,
        )
    }
}

@Composable
private fun MemberDialog(
    member: HouseholdMemberEntity,
    onDismiss: () -> Unit,
    onSave: (HouseholdMemberEntity) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(member.name) }
    var portion by remember { mutableStateOf(member.portion) }
    var calories by remember { mutableStateOf(member.calorieTarget?.toString().orEmpty()) }
    var protein by remember { mutableStateOf(member.proteinTarget?.toString().orEmpty()) }
    var carbs by remember { mutableStateOf(member.carbTarget?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (member.id == 0L) "Add person" else "Edit person") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                )
                Text("Portion size", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    portions.forEach { (value, label) ->
                        FilterChip(selected = portion == value, onClick = { portion = value }, label = { Text(label) })
                    }
                }
                Text("Daily targets (optional)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Calories", calories, { calories = it }, Modifier.weight(1f))
                    NumberField("Protein g", protein, { protein = it }, Modifier.weight(1f))
                }
                NumberField("Carbs g", carbs, { carbs = it }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        member.copy(
                            name = name.trim(),
                            portion = portion,
                            calorieTarget = calories.toIntOrNull(),
                            proteinTarget = protein.toIntOrNull(),
                            carbTarget = carbs.toIntOrNull(),
                        ),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Remove") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(5)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
    )
}
