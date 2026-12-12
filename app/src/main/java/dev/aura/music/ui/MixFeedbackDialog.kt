package dev.aura.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.Track
import dev.aura.music.home.MIX_FEEDBACK
import dev.aura.music.home.MixFeedback

@Composable
internal fun MixFeedbackDialog(track: Track, vm: MainViewModel, onClose: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    MixFeedbackOptions(track.title, MixFeedback.from(settings[MIX_FEEDBACK + track.id]), onClose) {
        vm.setMixFeedback(track, it)
        onClose()
    }
}

@Composable
internal fun MixFeedbackOptions(
    title: String, current: MixFeedback?, onClose: () -> Unit, onChoose: (MixFeedback?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Tune Your Mix") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title)
                Text("Changes apply to future mixes.")
                MixFeedback.entries.forEach { feedback ->
                    OutlinedButton(onClick = { onChoose(feedback) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (feedback == current) "✓  ${feedback.label}" else feedback.label)
                    }
                }
                if (current != null) TextButton(onClick = { onChoose(null) }) { Text("Clear feedback") }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
