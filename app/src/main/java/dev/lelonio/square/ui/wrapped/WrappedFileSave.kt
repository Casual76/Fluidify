package dev.lelonio.square.ui.wrapped

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mounted with the activity's content so the picker can return after the stories close. */
@Composable
internal fun rememberWrappedFileSave(): (FluidShareItem) -> Boolean {
    val context = LocalContext.current
    val labels = LocalFluidLabels.current.viewer.share
    val save: WrappedFileSave = viewModel()
    val contract = remember { ActivityResultContracts.CreateDocument(WrappedShare.MIME) }
    var pending by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(contract) { destination ->
        val source = pending
        pending = null
        if (source != null && destination != null) {
            save.copy(context.contentResolver, source, destination) { copied ->
                val message = if (copied) labels.saved else labels.saveFailed
                // The app's notice host (COMPONENTI.md, the seven toasts), the toast only without one. The
                // picker's answer comes before the app is in front again: it waits a moment for it.
                dev.lelonio.square.ui.AppNotices.sayOnReturn(context, message)
            }
        }
    }
    return { item ->
        val source = item.uris.singleOrNull()
        if (source == null || pending != null) {
            false
        } else {
            pending = source
            if (runCatching { picker.launch(item.saveName) }.isSuccess) {
                true
            } else {
                pending = null
                dev.lelonio.square.ui.AppNotices.say(context, labels.saveFailed)
                false
            }
        }
    }
}

internal class WrappedFileSave : ViewModel() {
    fun copy(resolver: ContentResolver, source: Uri, destination: Uri, onResult: suspend (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(copyWrappedFile(resolver, source, destination))
        }
    }
}

internal suspend fun copyWrappedFile(resolver: ContentResolver, source: Uri, destination: Uri): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val input = resolver.openInputStream(source) ?: throw IOException("Missing share image")
            input.use {
                val output = resolver.openOutputStream(destination, "wt") ?: throw IOException("Missing document")
                output.use { input.copyTo(it) }
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
