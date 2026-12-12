package dev.aura.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.Graph
import dev.aura.music.playback.PlaybackRecoveryAction
import dev.aura.music.playback.PlaybackRecoveryDecision

@Composable
internal fun PlaybackRecoveryDialog(graph: Graph, allowDownload: Boolean = true) {
    val current by graph.playbackRecoveryOffer.collectAsStateWithLifecycle()
    val offer = current ?: return
    fun choose(action: PlaybackRecoveryAction) {
        graph.playbackRecoveryDecisions.tryEmit(PlaybackRecoveryDecision(offer, action))
    }
    AlertDialog(
        onDismissRequest = { choose(PlaybackRecoveryAction.Dismiss) },
        title = { Text("Couldn’t play the song") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (offer.title.isNotEmpty()) Text(offer.title)
                Text(offer.reason)
            }
        },
        confirmButton = {
            Column {
                if (allowDownload && offer.download != null) TextButton(
                    onClick = { choose(PlaybackRecoveryAction.Download) }, modifier = Modifier.fillMaxWidth(),
                ) { Text("Download and resume") }
                TextButton(onClick = { choose(PlaybackRecoveryAction.Retry) }, modifier = Modifier.fillMaxWidth()) { Text("Retry") }
                if (offer.canSkip) TextButton(
                    onClick = { choose(PlaybackRecoveryAction.Skip) }, modifier = Modifier.fillMaxWidth(),
                ) { Text("Skip song") }
                TextButton(onClick = { choose(PlaybackRecoveryAction.Dismiss) }, modifier = Modifier.fillMaxWidth()) { Text("Dismiss") }
            }
        },
    )
}
