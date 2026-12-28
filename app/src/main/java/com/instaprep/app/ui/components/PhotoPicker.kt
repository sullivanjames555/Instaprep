package com.instaprep.app.ui.components

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File

/** Opens the gallery or the camera for a photo of the food. */
class PhotoPicker(val fromGallery: () -> Unit, val fromCamera: () -> Unit)

/**
 * Remembers a gallery picker and a camera launcher that both hand back a content Uri.
 * Camera shots go to a temporary file in the app's cache; [onPicked] should copy it into storage.
 */
@Composable
fun rememberPhotoPicker(onError: (String) -> Unit, onPicked: (Uri) -> Unit): PhotoPicker {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pending?.let(Uri::parse)
        pending = null
        if (ok && uri != null) onPicked(uri)
    }
    return remember(gallery, camera) {
        PhotoPicker(
            fromGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            fromCamera = {
                try {
                    val dir = File(context.cacheDir, "images").apply { mkdirs() }
                    val file = File(dir, "dish_${System.currentTimeMillis()}.jpg")
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    pending = uri.toString()
                    camera.launch(uri)
                } catch (e: ActivityNotFoundException) {
                    onError("No camera app found. Choose a photo from your gallery instead.")
                }
            },
        )
    }
}

/** "Gallery" and "Camera" buttons side by side. */
@Composable
fun PhotoButtons(picker: PhotoPicker, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = picker.fromGallery, enabled = enabled, shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Gallery")
        }
        OutlinedButton(onClick = picker.fromCamera, enabled = enabled, shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Camera")
        }
    }
}
