package com.sportssoftw.squadcall.presentation.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.label_password

/** Why a step confirmed with the password didn't go through, shown under its field. */
enum class PasswordConfirmError { WRONG_PASSWORD, FAILED }

/**
 * A step the user confirms with their own password (leaving a space or an age group): [title] and [body], the
 * password field, then Cancel and [confirmLabel] (red when [destructive]), enabled by [confirmEnabled]. While
 * [isWorking] the field is locked. [error] shows [wrongPasswordMessage] (the field in red) or [failedMessage].
 */
@Composable
fun PasswordConfirmDialog(
    title: String,
    body: String,
    password: String,
    onPasswordChanged: (String) -> Unit,
    confirmLabel: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    wrongPasswordMessage: String,
    failedMessage: String,
    isWorking: Boolean = false,
    error: PasswordConfirmError? = null,
    passwordLabel: String = stringResource(Res.string.label_password),
    destructive: Boolean = true
) {
    SquadcallDialog(
        title = title,
        body = body,
        onDismiss = onDismiss,
        content = {
            Spacer(Modifier.height(12.dp))
            FormTextField(
                value = password,
                onValueChange = onPasswordChanged,
                label = passwordLabel,
                enabled = !isWorking,
                isError = error == PasswordConfirmError.WRONG_PASSWORD,
                keyboardType = KeyboardType.Password,
                hidden = true,
                imeAction = ImeAction.Done,
                onImeAction = { if (confirmEnabled) onConfirm() }
            )
            FormErrorLine(
                when (error) {
                    PasswordConfirmError.WRONG_PASSWORD -> wrongPasswordMessage
                    PasswordConfirmError.FAILED -> failedMessage
                    null -> null
                }
            )
        },
        buttons = {
            DialogButtons(
                confirmLabel = confirmLabel,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                destructive = destructive,
                confirmEnabled = confirmEnabled
            )
        }
    )
}

@Preview
@Composable
private fun PasswordConfirmDialogPreview() {
    SquadcallTheme {
        PasswordConfirmDialog(
            title = "Leave this age group?",
            body = "You lose access to it. Your account stays.",
            password = "secret",
            onPasswordChanged = {},
            confirmLabel = "Leave",
            confirmEnabled = true,
            onConfirm = {},
            onDismiss = {},
            wrongPasswordMessage = "Wrong password.",
            failedMessage = "Couldn't leave. Try again.",
            error = PasswordConfirmError.WRONG_PASSWORD
        )
    }
}
