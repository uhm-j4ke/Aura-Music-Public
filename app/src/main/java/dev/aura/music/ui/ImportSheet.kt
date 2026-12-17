@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.aura.music.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aura.music.MainViewModel
import dev.aura.music.importing.PlaylistFiles
import dev.aura.music.importing.PlaylistImportPreview
import kotlinx.coroutines.launch

@Composable
internal fun ImportSheet(vm: MainViewModel, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    // The draft can be megabytes long. Keep it in the retained model, out of saved-instance state.
    val text = vm.importDraft ?: vm.sharedImportText.orEmpty()
    val isSpotifyLink = remember(text) { PlaylistFiles.containsSpotifyLink(text) }
    val previews = vm.importPreviews
    var selectedIndex by rememberSaveable(previews) { mutableIntStateOf(0) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::previewImportFile)
    }
    AuraBottomSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Import playlist", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            when {
                vm.importBusy -> {
                    AuraProgressBar(Modifier.fillMaxWidth())
                    Text(vm.importProgress ?: "Preparing playlist…", color = Muted)
                    BrowseButton(if (vm.importedId != null) "Pause matching" else "Cancel import",
                        vm::cancelImport, style = BrowseButtonStyle.Text)
                }
                vm.importedId != null -> {
                    vm.importProgress?.let { Text(it) }
                    BrowseButton("Open saved playlist", { vm.importedId?.let(onOpen) })
                }
                previews.isNotEmpty() -> {
                    if (previews.size > 1) {
                        var choosing by remember { mutableStateOf(false) }
                        Box {
                            BrowseButton("Choose playlist", { choosing = true }, style = BrowseButtonStyle.Outlined)
                            AuraPopup(expanded = choosing, onDismissRequest = { choosing = false }) {
                                previews.forEachIndexed { index, preview ->
                                    AuraMenuItem(
                                        text = { Text("${preview.name} · ${trackCount(preview.recordings.size)}") },
                                        onClick = {
                                            selectedIndex = index
                                            choosing = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                    ImportPreviewDetails(previews.getOrElse(selectedIndex) { previews.first() }, vm::clearImportPreview, vm::importPlaylist)
                }
                else -> {
                    if (isSpotifyLink) SpotifyLinkHelp()
                    else Text("Import a Spotify export, CSV or text file, or paste a track list.", color = Muted)
                    BrowseButton(
                        label = "Choose file",
                        onClick = {
                            filePicker.launch(arrayOf("application/json", "application/zip", "application/x-zip-compressed",
                                "text/*", "application/csv", "application/octet-stream"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (isSpotifyLink) {
                        BrowseButton("Use a different track list", { vm.importDraft = "" }, style = BrowseButtonStyle.Text)
                    } else {
                        OutlinedTextField(
                            text,
                            onValueChange = { vm.importDraft = it },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 220.dp),
                            label = { Text("Paste track list") },
                            placeholder = { Text("Title — Artist, one per line") },
                        )
                        BrowseButton("Preview track list", { vm.previewImportText(text) },
                            style = BrowseButtonStyle.Outlined, enabled = text.isNotBlank())
                    }
                    vm.importProgress?.let { Text(it, color = Muted) }
                }
            }
            vm.importError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun SpotifyLinkHelp() {
    Text("Import from a file", style = MaterialTheme.typography.titleMedium)
    Text(
        "Spotify requires authorized access to read the songs behind a playlist link, even when the link is public.",
        color = Muted,
    )
    Text(
        "In Spotify account Privacy settings, request your Account data. Choose the downloaded ZIP or its Playlist JSON file here. A CSV or pasted track list also works.",
        color = Muted,
    )
}

@Composable
private fun ImportPreviewDetails(
    preview: PlaylistImportPreview,
    onBack: () -> Unit,
    onImport: (PlaylistImportPreview, String) -> Unit,
) {
    var name by remember(preview) { mutableStateOf(preview.name) }
    OutlinedTextField(
        name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Playlist name") }, singleLine = true,
    )
    Text(trackCount(preview.recordings.size), style = MaterialTheme.typography.titleMedium)
    if (preview.skipped > 0) {
        Text("${preview.skipped} entries without song details were skipped, including any podcast episodes.", color = Muted)
    }
    Text("Aura will keep the song order and repeats. Uncertain matches stay in the playlist for review.", color = Muted)
    BrowseButton("Import and match songs", { onImport(preview, name) },
        enabled = name.isNotBlank() && preview.recordings.isNotEmpty())
    BrowseButton("Back to import options", onBack, style = BrowseButtonStyle.Text)
}

private fun trackCount(count: Int): String = if (count == 1) "1 track" else "$count tracks"

@Composable
internal fun SourceDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var audius by remember { mutableStateOf(false) }
    var audiusUrl by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var allowed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AuraDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add an audio source") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceStrip("Audio source", listOf("HTTPS audio", "Audius"), if (audius) "Audius" else "HTTPS audio",
                    onSelect = { if (!loading) { audius = it == "Audius"; error = null } })
                if (audius) {
                    OutlinedTextField(audiusUrl, { audiusUrl = it }, label = { Text("Public Audius track link") },
                        singleLine = true, enabled = !loading)
                } else {
                    OutlinedTextField(url, { url = it }, label = { Text("Direct HTTPS audio URL") })
                    OutlinedTextField(title, { title = it }, label = { Text("Title") })
                    OutlinedTextField(artist, { artist = it }, label = { Text("Artist") })
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(allowed, role = Role.Checkbox) { allowed = it },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(allowed, onCheckedChange = null)
                        Text("This source permits me to save its audio offline.", fontSize = 13.sp)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !loading,
                onClick = {
                    if (audius) {
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                vm.openAudius(audiusUrl)
                                onDismiss()
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (e: java.io.IOException) {
                                error = e.message ?: "Couldn’t open the Audius track."
                            } catch (_: Exception) {
                                error = "Couldn’t add the Audius track."
                            } finally {
                                loading = false
                            }
                        }
                        return@TextButton
                    }
                    val uri = Uri.parse(url.trim())
                    if (uri.scheme != "https" || uri.host.isNullOrBlank() || title.isBlank())
                        error = "Enter a valid HTTPS audio URL and title."
                    else {
                        vm.openUri(uri, title, artist.ifBlank { "Unknown artist" }, allowed)
                        onDismiss()
                    }
                }
            ) {
                Text(if (loading) "Opening…" else "Add & play")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
