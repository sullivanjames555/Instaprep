@file:OptIn(ExperimentalMaterial3Api::class)

package com.instaprep.app.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.instaprep.app.AppViewModel
import com.instaprep.app.importer.BulkImporter
import com.instaprep.app.LinkImport
import androidx.compose.material3.AlertDialog
import com.instaprep.app.data.RecipeEntity
import kotlinx.coroutines.launch
import java.io.File

private val urlRegex = Regex("https?://\\S+")

@Composable
fun ImportScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onDraft: (RecipeEntity) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by rememberSaveable { mutableIntStateOf(0) }
    var url by rememberSaveable { mutableStateOf("") }
    var pasted by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var duplicate by remember { mutableStateOf<LinkImport.Duplicate?>(null) }
    var bulkStatus by remember { mutableStateOf<String?>(null) }

    val runLink: suspend (String) -> Unit = { link ->
        busy = true
        error = null
        when (val result = vm.importUrl(link)) {
            is LinkImport.Ready -> onDraft(result.draft)
            is LinkImport.Duplicate -> duplicate = result
            is LinkImport.Failed -> error = result.message + " You can also copy the recipe and use Text."
        }
        busy = false
    }

    val runPhoto: suspend (Uri) -> Unit = { uri ->
        busy = true
        error = null
        vm.importPhoto(uri)
            .onSuccess { draft ->
                if (draft.title.isBlank() && draft.ingredients.isEmpty()) {
                    error = "Couldn't find any text in that photo. Try a brighter, straight-on shot."
                } else {
                    onDraft(draft)
                }
            }
            .onFailure { error = "Couldn't read that photo. Try again or use Text." }
        busy = false
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { runPhoto(uri) }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) scope.launch { runPhoto(uri) }
    }

    // A photo or screenshot shared into InstaPrep: read the recipe text from it.
    LaunchedEffect(vm.sharedImage) {
        val image = vm.sharedImage ?: return@LaunchedEffect
        vm.sharedImage = null
        mode = 2
        runPhoto(image)
    }

    // A link or recipe text shared into InstaPrep from another app.
    LaunchedEffect(vm.sharedText) {
        val shared = vm.sharedText ?: return@LaunchedEffect
        vm.sharedText = null
        val link = urlRegex.find(shared)?.value
        if (shared.trim().contains('\n') || link == null) {
            mode = 1
            pasted = shared
        } else {
            mode = 0
            url = link
            runLink(link)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Add a recipe", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            TabRow(
                selectedTabIndex = mode,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                listOf("Link", "Text", "Photo").forEachIndexed { index, label ->
                    Tab(
                        selected = mode == index,
                        onClick = { mode = index; error = null },
                        text = { Text(label) },
                    )
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (mode) {
                    0 -> {
                        Hint(
                            Icons.Filled.Link,
                            "Paste a recipe link. Works best with recipe sites like Budget Bytes, Skinnytaste or Allrecipes. " +
                                "Tip: in Chrome, tap Share and pick InstaPrep to skip this step.",
                        )
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it; bulkStatus = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Recipe link, or several (one per line)") },
                            placeholder = { Text("https://…") },
                            maxLines = 8,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            shape = RoundedCornerShape(14.dp),
                        )
                        val links = remember(url) { BulkImporter.extractLinks(url) }
                        if (links.size > 1) {
                            Text(
                                "${links.size} links found. They'll be saved straight to your library without a review " +
                                    "step; open any of them afterwards to check or edit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PrimaryButton(text = "Add all ${links.size} recipes", enabled = !busy) {
                                busy = true
                                scope.launch {
                                    val summary = vm.importLinks(links) { done, total -> bulkStatus = "Importing $done of $total…" }
                                    bulkStatus = summary.text() + summary.failed.joinToString("") { (link, why) -> "\n• $link: $why" }
                                    if (summary.failed.isEmpty()) url = ""
                                    busy = false
                                }
                            }
                        } else {
                            PrimaryButton(
                                text = "Import recipe",
                                enabled = !busy && urlRegex.containsMatchIn(url),
                            ) {
                                val link = urlRegex.find(url)?.value ?: return@PrimaryButton
                                scope.launch { runLink(link) }
                            }
                        }
                        bulkStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }

                    1 -> {
                        Hint(
                            Icons.Filled.ContentPaste,
                            "Paste a whole recipe: name, ingredients and steps. Headings like \"Ingredients\" and " +
                                "\"Instructions\" help it sort things correctly.",
                        )
                        OutlinedTextField(
                            value = pasted,
                            onValueChange = { pasted = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Recipe text") },
                            minLines = 10,
                            shape = RoundedCornerShape(14.dp),
                        )
                        PrimaryButton(text = "Sort into a recipe", enabled = pasted.isNotBlank()) {
                            onDraft(vm.importText(pasted))
                        }
                    }

                    else -> {
                        Hint(
                            Icons.Filled.PhotoCamera,
                            "Take or choose a photo of a cookbook page or recipe card. Hold the phone straight above it " +
                                "in good light. Printed text works best; handwriting may need fixing.",
                        )
                        PrimaryButton(text = "Take a photo", enabled = !busy) {
                            try {
                                val dir = File(context.cacheDir, "images").apply { mkdirs() }
                                val file = File(dir, "recipe_${System.currentTimeMillis()}.jpg")
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                cameraUri = uri
                                takePhoto.launch(uri)
                            } catch (e: ActivityNotFoundException) {
                                error = "No camera app found. Choose a photo instead."
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                pickPhoto.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Choose from gallery")
                        }
                    }
                }

                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }

                TextButton(onClick = { onDraft(RecipeEntity(title = "")) }) {
                    Text("Or type a recipe in by hand")
                }
            }
        }
    }

    duplicate?.let { dup ->
        AlertDialog(
            onDismissRequest = {
                vm.discardDraftImage(dup.draft)
                duplicate = null
            },
            title = { Text("Already in your library") },
            text = { Text("\"${dup.existing.title}\" was imported from this page before. Open it, or import a second copy?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.discardDraftImage(dup.draft)
                    duplicate = null
                    onOpenRecipe(dup.existing.id)
                }) { Text("Open existing") }
            },
            dismissButton = {
                TextButton(onClick = {
                    duplicate = null
                    onDraft(dup.draft)
                }) { Text("Import again") }
            },
        )
    }
}

@Composable
private fun Hint(icon: ImageVector, text: String) {
    androidx.compose.foundation.layout.Row {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
    ) { Text(text) }
}
