package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.AlertRed
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_remove_logo
import squadcall.app.shared.generated.resources.label_add_logo
import squadcall.app.shared.generated.resources.label_change_logo

// A logo picked on a form and saved with it: an opponent's logo, an age group's crest.

/**
 * The logo on a form: the one it has ([currentUrl], a server path) and what saving will do to it, upload
 * [picked] or delete the current one ([removed]). Saved with the form, after the fields.
 */
data class LogoDraft(
    val currentUrl: String? = null,
    val picked: ByteArray? = null,
    val removed: Boolean = false
) {
    val changed: Boolean get() = picked != null || removed
    /** The server logo to show, unless it's been replaced or removed. */
    val shownUrl: String? get() = currentUrl.takeIf { picked == null && !removed }
    val hasLogo: Boolean get() = picked != null || shownUrl != null

    fun pick(bytes: ByteArray) = copy(picked = bytes, removed = false)
    fun remove() = copy(picked = null, removed = currentUrl != null)
}

// The server's limit (LogoImage.MAX_UPLOAD_BYTES): checked here too, so a big image isn't sent for nothing.
const val MAX_LOGO_BYTES = 5 * 1024 * 1024

/**
 * The logo ([preview]) with "Add logo" / "Change logo" and "Remove", and a [hint] under them. The picker
 * opens the platform's gallery; the image is shown straight away and saved with the form.
 */
@Composable
fun LogoPickerHeader(
    logo: LogoDraft,
    enabled: Boolean,
    hint: String,
    onLogoPicked: (ByteArray) -> Unit,
    onRemoveLogo: () -> Unit,
    preview: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val picker = rememberFilePickerLauncher(type = FileKitType.Image) { file ->
        if (file != null) scope.launch { onLogoPicked(file.readBytes()) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        preview()
        Spacer(Modifier.width(16.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (logo.hasLogo) Res.string.label_change_logo else Res.string.label_add_logo),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (enabled) PitchGreen else PitchGreen.copy(alpha = 0.4f),
                    modifier = Modifier.clickable(enabled = enabled) { picker.launch() }.padding(vertical = 4.dp)
                )
                if (logo.hasLogo) {
                    Text(" · ", color = DeepCarbon.copy(alpha = 0.3f))
                    Text(
                        stringResource(Res.string.btn_remove_logo),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (enabled) AlertRed else AlertRed.copy(alpha = 0.4f),
                        modifier = Modifier.clickable(enabled = enabled, onClick = onRemoveLogo).padding(vertical = 4.dp)
                    )
                }
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = DeepCarbon.copy(alpha = 0.5f))
        }
    }
}
