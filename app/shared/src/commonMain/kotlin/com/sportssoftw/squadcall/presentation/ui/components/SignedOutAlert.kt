package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.sportssoftw.squadcall.data.remote.ApiException
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_ok
import squadcall.app.shared.generated.resources.msg_signed_out_wrong_passwords
import squadcall.app.shared.generated.resources.title_signed_out

/** A message the user reads and dismisses with OK ([onDismiss]); also by tapping outside or Back. */
@Composable
fun MessageDialog(title: String, body: String, onDismiss: () -> Unit) {
    SquadcallDialog(title = title, body = body, onDismiss = onDismiss) {
        DialogPrimaryButton(stringResource(Res.string.btn_ok), Modifier.fillMaxWidth(), onClick = onDismiss)
    }
}

/** The server's "current password is incorrect" (Change password / Change email): a plain form error. */
fun Throwable.isWrongCurrentPassword() = this is ApiException && code == "AUTH_003"

/** The third wrong current password in a row: the server has signed the user out everywhere. */
fun Throwable.isSignedOutForWrongPasswords() = this is ApiException && code == "AUTH_004"

/**
 * Shown after the third wrong current password: the session is over, so the only way out is OK, which
 * signs out locally and goes to Sign in ([onConfirm]). Not dismissable by tapping outside or Back.
 */
@Composable
fun SignedOutAlert(onConfirm: () -> Unit) {
    SquadcallDialog(
        title = stringResource(Res.string.title_signed_out),
        body = stringResource(Res.string.msg_signed_out_wrong_passwords),
        onDismiss = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        DialogPrimaryButton(stringResource(Res.string.btn_ok), Modifier.fillMaxWidth(), onClick = onConfirm)
    }
}
