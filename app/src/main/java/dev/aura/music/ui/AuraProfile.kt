package dev.aura.music.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dev.aura.music.MainViewModel
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val AURA_USERNAME = "auraUsername"
internal const val AURA_PROFILE_PHOTO = "auraProfilePhoto"
internal data class AuraProfile(val username: String = "", val photo: String? = null) {
    val shareCredit: String? get() = username.takeIf(String::isNotBlank)?.let { "$it is on Aura!" }
}

internal val LocalAuraProfile = staticCompositionLocalOf { AuraProfile() }

internal fun auraUsername(input: String): String =
    input.replace(Regex("[\\p{Cc}\\p{Z}]+"), " ").trim().profileNameLength().trimEnd()

private fun String.profileNameLength(): String = substring(0, offsetByCodePoints(0, minOf(24, codePointCount(0, length))))

internal fun profilePhotoFile(context: Context, filename: String?): File? =
    filename?.takeIf { Regex("aura-avatar-[a-f0-9-]{36}\\.jpg").matches(it) }?.let { File(context.filesDir, it) }

@Composable
internal fun AuraAvatar(photo: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preview = LocalArtworkPreview.current
    if (photo != null && preview != null) {
        preview(photo, modifier.clip(CircleShape))
        return
    }
    val file = remember(photo, context) { profilePhotoFile(context, photo) }
    var failed by remember(file) { mutableStateOf(false) }
    if (file != null && !failed) AsyncImage(file, null, modifier.clip(CircleShape),
        contentScale = ContentScale.Crop, onError = { failed = true })
    else Icon(Icons.Rounded.PersonOutline, null, modifier)
}

@Composable
internal fun AuraProfileSettings(vm: MainViewModel, profile: AuraProfile) {
    val context = LocalContext.current.applicationContext
    var photoBusy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { image ->
        if (image != null && !photoBusy) {
            photoBusy = true
            vm.task {
                try {
                    val previous = vm.settings.value[AURA_PROFILE_PHOTO]
                    val file = saveProfilePhoto(context, image)
                    vm.graph.preferences.set(AURA_PROFILE_PHOTO, file.name)
                    withContext(Dispatchers.IO) { profilePhotoFile(context, previous)?.delete() }
                } finally {
                    photoBusy = false
                }
            }
        }
    }
    ProfileSettings(profile, choose = { picker.launch("image/*") }, remove = {
        vm.task {
            vm.graph.preferences.set(AURA_PROFILE_PHOTO, "")
            withContext(Dispatchers.IO) { profilePhotoFile(context, profile.photo)?.delete() }
        }
    }, save = { vm.set(AURA_USERNAME, it) }, photoBusy = photoBusy)
}

@Composable
internal fun ProfileSettings(
    profile: AuraProfile, choose: () -> Unit, remove: () -> Unit, save: (String) -> Unit, photoBusy: Boolean = false,
) {
    var draft by rememberSaveable(profile.username) { mutableStateOf(profile.username) }
    SettingsPanel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AuraAvatar(profile.photo, Modifier.size(56.dp))
            if (photoBusy) AuraProgressBar(Modifier.weight(1f))
            else BrowseButton(if (profile.photo == null) "Add photo" else "Change photo", choose, Modifier.weight(1f),
                style = BrowseButtonStyle.Outlined)
            if (profile.photo != null && !photoBusy) IconButton(onClick = remove) {
                Icon(Icons.Rounded.Close, "Remove profile photo")
            }
        }
        OutlinedTextField(draft, { draft = it.replace('\n', ' ').replace('\r', ' ').profileNameLength() },
            singleLine = true, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BrowseButton("Save username", { save(auraUsername(draft)) },
                enabled = auraUsername(draft) != profile.username, style = BrowseButtonStyle.Text)
        }
    }
}

private suspend fun saveProfilePhoto(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    val result = context.imageLoader.execute(ImageRequest.Builder(context).data(uri)
        .size(640).precision(coil.size.Precision.EXACT).allowHardware(false)
        .memoryCachePolicy(coil.request.CachePolicy.DISABLED).diskCachePolicy(coil.request.CachePolicy.DISABLED).build()) as? SuccessResult
    val bitmap = result?.drawable?.toBitmap() ?: error("Couldn’t open that image.")
    val output = checkNotNull(profilePhotoFile(context, "aura-avatar-${UUID.randomUUID()}.jpg"))
    try {
        output.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 89, it)) }
        output
    } catch (error: Exception) {
        output.delete()
        throw error
    }
}
