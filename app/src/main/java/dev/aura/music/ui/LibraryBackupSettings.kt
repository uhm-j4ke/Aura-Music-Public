package dev.aura.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.aura.music.MainViewModel
import dev.aura.music.data.LibraryBackup

@Composable
internal fun LibraryBackupSettings(vm: MainViewModel) {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(vm::exportLibrary)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(vm::previewLibraryBackup)
    }
    BackupSettings(vm.backupBusy, { export.launch("Aura-library-backup.json") },
        { restore.launch(arrayOf("application/json", "text/*", "application/octet-stream")) })
    vm.libraryBackup?.let { backup ->
        RestoreLibraryDialog(backup, vm.backupBusy, vm.backupError, vm::closeBackupPreview, vm::restoreBackup)
    }
}

@Composable
internal fun RestoreLibraryDialog(
    backup: LibraryBackup,
    busy: Boolean,
    error: String?,
    close: () -> Unit,
    restore: (Boolean, Boolean) -> Unit,
) {
    var settings by rememberSaveable { mutableStateOf(backup.settings.isNotEmpty()) }
    var replace by rememberSaveable { mutableStateOf(false) }
    AuraDialog(
        onDismissRequest = { if (!busy) { if (replace) replace = false else close() } },
        title = { Text(if (replace) "Replace playlists and liked songs?" else "Review library backup") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${backup.playlists.size} playlists · ${backup.entries.size} playlist entries · ${backup.likes.size} liked songs")
                if (!replace && backup.playlists.isNotEmpty()) {
                    Text(backup.playlists.take(4).joinToString("\n") { it.title } +
                        if (backup.playlists.size > 4) "\nand ${backup.playlists.size - 4} more" else "",
                        maxLines = 7, color = Muted)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (replace) Text("Removes playlists and likes missing from this backup. Keeps audio files and downloads.")
                else Text("Merge keeps your existing playlists and song order.")
                val local = backup.tracks.count { it.local }
                if (local > 0) Text("$local local songs need matching files on this device.")
                if (backup.settings.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(settings, enabled = !busy, role = Role.Checkbox) { settings = it },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(settings, onCheckedChange = null, enabled = !busy)
                    Text("Apply backup settings")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { restore(!replace, settings) }) {
                Text(if (replace) "Replace library" else "Merge with library")
            }
        },
        dismissButton = {
            Row {
                if (!replace) TextButton(enabled = !busy, onClick = { replace = true }) { Text("Replace…") }
                TextButton(enabled = !busy, onClick = { if (replace) replace = false else close() }) { Text("Cancel") }
            }
        },
    )
}

@Composable
internal fun BackupSettings(busy: Boolean, export: () -> Unit, restore: () -> Unit) {
    SettingsPair(first = {
        SettingsPanel {
            Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(34.dp))
            Text("Backs up playlists, likes and settings. Audio files are excluded.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }, second = {
        SettingsGroup {
            SettingsGroupRow(Icons.Rounded.FileDownload, "Export library backup", enabled = !busy, onClick = export)
            SettingsGroupRow(Icons.Rounded.FileUpload, "Restore from backup", enabled = !busy, onClick = restore)
        }
        if (busy) AuraProgressBar(Modifier.fillMaxWidth())
    })
}
