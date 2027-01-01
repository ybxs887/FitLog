package com.personal.fitlog.ui.common

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

class CameraCaptureState {
    var file: File? = null
    var uri: Uri? = null
}

/** Remembers a launcher function that opens the native camera app and returns compressed private photo filename via onSaved. */
@Composable
fun rememberCameraCapture(onSaved: (String) -> Unit, onError: (String) -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val holder = remember { CameraCaptureState() }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val f = holder.file
        if (success && f != null) {
            Thread {
                runCatching { com.personal.fitlog.data.PhotoStorage.importFromCacheFile(context, f) }
                    .onSuccess { name -> android.os.Handler(android.os.Looper.getMainLooper()).post { onSaved(name) } }
                    .onFailure { e -> android.os.Handler(android.os.Looper.getMainLooper()).post { onError(e.message ?: "照片保存失败") } }
            }.start()
        }
    }

    return {
        runCatching {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val f = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            holder.file = f
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            holder.uri = uri
            launcher.launch(uri)
        }.onFailure { onError("无法启动相机：${it.message}") }
    }
}

@Composable
fun rememberGalleryMultiPicker(maxCount: Int = 6, onPicked: (List<Uri>) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        onPicked(uris.take(maxCount))
    }
    return { launcher.launch("image/*") }
}
