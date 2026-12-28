@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.instaprep.app.AppViewModel
import com.instaprep.app.ui.components.AppCard
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun BackupScreen(vm: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var backupFile by remember { mutableStateOf<File?>(null) }
    var pendingSave by remember { mutableStateOf<File?>(null) }
    var confirmRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickTypes = arrayOf("application/zip", "application/x-zip-compressed", "application/json", "application/octet-stream", "text/plain")
    val addLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                message = vm.addFromFile(uri).fold({ "Added: $it" }, { "Couldn't add that file: ${it.message}" })
                busy = false
            }
        }
    }
    var lastBackup by remember { mutableStateOf(vm.lastBackupAt) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val file = pendingSave
        if (uri != null && file != null) scope.launch {
            message = vm.copyTo(file, uri).fold({ "Saved ${file.name}." }, { "Couldn't save: ${it.message}" })
        }
    }
    val saveJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val file = pendingSave
        if (uri != null && file != null) scope.launch {
            message = vm.copyTo(file, uri).fold({ "Saved ${file.name}." }, { "Couldn't save: ${it.message}" })
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore = uri
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Backup and export") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }

            Section(
                title = "Back up everything",
                body = "One file with your recipes, photos, meal plans, grocery checks, household and settings. " +
                    "Share it to Google Drive or save it on the phone. " +
                    (if (lastBackup > 0) "Last backup: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastBackup))}."
                    else "No backup yet."),
            ) {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            vm.createBackup().fold(
                                { backupFile = it; lastBackup = vm.lastBackupAt; message = "Backup ready: ${it.name}" },
                                { message = "Backup failed: ${it.message}" },
                            )
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Create backup") }
                backupFile?.let { file ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { share(context, file, "application/zip") }, modifier = Modifier.weight(1f)) {
                            Text("Share (Drive…)")
                        }
                        OutlinedButton(onClick = {
                            pendingSave = file
                            saveLauncher.launch(file.name)
                        }, modifier = Modifier.weight(1f)) { Text("Save to phone") }
                    }
                }
            }

            Section(
                title = "Add from a file",
                body = "Add recipes, planned meals and household members from an InstaPrep backup or JSON export, such as a meal plan someone shared with you. Nothing you already have is changed or removed, and recipes you already have aren't added twice.",
            ) {
                Button(
                    onClick = { addLauncher.launch(pickTypes) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Add from a file") }
            }

            Section(
                title = "Restore from a backup",
                body = "Pick an InstaPrep backup file. This replaces everything currently in the app.",
            ) {
                OutlinedButton(
                    onClick = { restoreLauncher.launch(pickTypes) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Choose backup file") }
            }

            Section(
                title = "Export for spreadsheets",
                body = "CSV files (recipes, meal plan, household and the selected week's grocery list) zipped together, " +
                    "or one JSON file with all data.",
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        busy = true
                        scope.launch {
                            vm.exportCsv().fold({ share(context, it, "application/zip") }, { message = "Export failed: ${it.message}" })
                            busy = false
                        }
                    }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Share CSV") }
                    OutlinedButton(onClick = {
                        busy = true
                        scope.launch {
                            vm.exportJson().fold({ share(context, it, "application/json") }, { message = "Export failed: ${it.message}" })
                            busy = false
                        }
                    }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Share JSON") }
                }
                TextButton(onClick = {
                    busy = true
                    scope.launch {
                        vm.exportJson().fold({
                            pendingSave = it
                            saveJsonLauncher.launch(it.name)
                        }, { message = "Export failed: ${it.message}" })
                        busy = false
                    }
                }, enabled = !busy) { Text("Save JSON to phone") }
            }
        }
    }

    confirmRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("Replace all data?") },
            text = { Text("Everything in InstaPrep will be replaced with the backup's contents. Make a backup first if you're unsure.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    busy = true
                    scope.launch {
                        message = vm.restoreBackup(uri).fold({ "Restored $it recipes." }, { "Restore failed: ${it.message}" })
                        busy = false
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, body: String, content: @Composable () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

private fun share(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share ${file.name}"))
}
