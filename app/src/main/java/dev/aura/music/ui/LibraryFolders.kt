package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.aura.music.data.PlaylistFolder

@Composable
internal fun LibraryFolderRow(folder: PlaylistFolder, count: Int, open: () -> Unit) {
    TextButton(open, Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(Icons.Rounded.FolderOpen, null)
        Spacer(Modifier.width(12.dp))
        SingleLineLabel(folder.title, Modifier.weight(1f))
        Text(count.toString(), color = Muted)
    }
}

@Composable
internal fun OpenLibraryFolder(folder: PlaylistFolder, close: () -> Unit, rename: () -> Unit, remove: () -> Unit) {
    var actions by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Close folder", close)
        SingleLineLabel(folder.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        Box {
            BrowseAction(Icons.Rounded.MoreVert, "Folder options", { actions = true })
            AuraPopup(actions, { actions = false }) {
                AuraMenuItem(text = { Text("Rename folder") }, onClick = { actions = false; rename() })
                AuraMenuItem(text = { Text("Remove folder") }, onClick = { actions = false; remove() })
            }
        }
    }
}

@Composable
internal fun PlaylistFolderNameDialog(folder: PlaylistFolder?, dismiss: () -> Unit, save: (String) -> Unit) {
    var draft by rememberSaveable(folder?.id) { mutableStateOf(folder?.title.orEmpty()) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (folder == null) "New playlist folder" else "Rename playlist folder") },
        text = {
            OutlinedTextField(draft, { draft = it }, label = { Text("Folder name") }, singleLine = true)
        },
        confirmButton = { TextButton(onClick = { save(draft.trim()) }, enabled = draft.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun MoveToFolderDialog(folders: List<PlaylistFolder>, dismiss: () -> Unit, move: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Move to folder") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 330.dp)) {
                item { TextButton({ move(null) }) { Text("Outside folders") } }
                items(folders, key = { it.id }) { folder -> LibraryFolderRow(folder, folder.playlists.size) { move(folder.id) } }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
