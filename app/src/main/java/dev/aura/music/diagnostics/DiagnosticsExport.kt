package dev.aura.music.diagnostics

import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun PlaybackDiagnostics.saveTo(context: Context, uri: Uri) {
    val webViewVersion =
        withContext(Dispatchers.Main) {
            runCatching { WebView.getCurrentWebViewPackage()?.versionName }.getOrNull().orEmpty()
        }
    withContext(Dispatchers.IO) {
        val text =
            export(
                DiagnosticDevice(
                    Build.MANUFACTURER,
                    Build.MODEL,
                    Build.VERSION.RELEASE,
                    Build.VERSION.SDK_INT,
                    webViewVersion,
                )
            )
        val stream =
            context.contentResolver.openOutputStream(uri, "wt")
                ?: throw java.io.IOException("Could not open the selected diagnostic file.")
        stream.bufferedWriter().use { it.write(text) }
    }
}
