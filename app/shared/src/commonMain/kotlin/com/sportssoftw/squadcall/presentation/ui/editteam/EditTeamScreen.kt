package com.sportssoftw.squadcall.presentation.ui.editteam

import com.sportssoftw.squadcall.presentation.ui.components.AdOverBar
import com.sportssoftw.squadcall.presentation.ui.components.ConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.components.DestructiveButton
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.theme.ChromeAccent
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import com.sportssoftw.squadcall.presentation.ui.components.submitKeyboardActions
import com.sportssoftw.squadcall.presentation.navigation.collectSettledState
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import com.sportssoftw.squadcall.presentation.ui.theme.AlertRed
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import org.jetbrains.compose.resources.pluralStringResource
import squadcall.app.shared.generated.resources.btn_delete
import squadcall.app.shared.generated.resources.btn_delete_team
import squadcall.app.shared.generated.resources.msg_delete_team_matches
import squadcall.app.shared.generated.resources.msg_delete_team_no_matches
import squadcall.app.shared.generated.resources.title_delete_team
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.sportssoftw.squadcall.presentation.ui.components.readableWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.presentation.ui.components.PinnedBottomBar
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.createagegroups.TeamSizeField
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_save_changes
import squadcall.app.shared.generated.resources.edit_team_size_helper
import squadcall.app.shared.generated.resources.ic_check
import squadcall.app.shared.generated.resources.label_edit_team
import squadcall.app.shared.generated.resources.label_team_name_field
import squadcall.app.shared.generated.resources.label_team_size

/**
 * Edit team, from Team Details' ⋮ (coordinators, or this team's coach): the name and the team size,
 * with the ✓ save in the header like Edit Player / Club settings. The age group and season are fixed
 * -- a team belongs to them -- so they're shown as the subtitle, not as fields.
 */
@Composable
fun EditTeamScreen(
    teamId: String,
    onNavigateBack: () -> Unit,
    onTeamUpdated: () -> Unit,
    // Leaves Team Details too: the team no longer exists.
    onTeamDeleted: () -> Unit,
    viewModel: EditTeamViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state = viewModel.state.collectSettledState()
        LaunchedEffect(teamId) { viewModel.load(teamId) }
        LaunchedEffect(Unit) { viewModel.saved.collect { onTeamUpdated() } }
        LaunchedEffect(Unit) { viewModel.deleted.collect { onTeamDeleted() } }

        EditTeamContent(
            state = state,
            onNavigateBack = onNavigateBack,
            onRetry = { viewModel.load(teamId) },
            onNameChange = { value -> viewModel.updateForm { it.copy(name = value) } },
            onTeamSizeSelected = { value -> viewModel.updateForm { it.copy(teamSize = value) } },
            onSave = { viewModel.save(teamId) },
            onDelete = { viewModel.delete(teamId) }
        )
    }
}

@Composable
private fun EditTeamContent(
    state: EditTeamUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onNameChange: (String) -> Unit,
    onTeamSizeSelected: (Int) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit
) {
    val idle = state as? EditTeamUiState.Idle
    var confirmDelete by remember { mutableStateOf(false) }
    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.label_edit_team),
                subtitle = idle?.let { "${it.ageGroupName} · ${it.seasonName}" },
                onNavigateBack = onNavigateBack,
                actions = {
                    if (idle?.busy == true) {
                        CircularProgressIndicator(color = ChromeAccent, strokeWidth = 2.dp, modifier = Modifier.padding(end = 16.dp).size(20.dp))
                    } else {
                        IconButton(onClick = onSave, enabled = idle?.canSave == true) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_check),
                                contentDescription = stringResource(Res.string.btn_save_changes),
                                tint = if (idle?.canSave == true) ChromeAccent else Color.White.copy(alpha = 0.3f)
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            // Pinned, as every form's main action; it only asks first (the dialog below). The ad above it.
            AdOverBar(
                if (idle?.canDelete == true) ({
                    PinnedBottomBar {
                        DestructiveButton(stringResource(Res.string.btn_delete_team), onClick = { confirmDelete = true }, enabled = !idle.busy)
                    }
                }) else null
            )
        }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding).background(ScreenBackground)
        when (state) {
            EditTeamUiState.Loading -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PitchGreen) }
            is EditTeamUiState.Error -> ErrorScreen(title = state.message, body = null, onRetry = onRetry, modifier = modifier)
            is EditTeamUiState.Idle -> Column(
                modifier.verticalScroll(rememberScrollState()).readableWidth().screenContentPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SectionCard {
                    OutlinedTextField(
                        value = state.form.name,
                        onValueChange = onNameChange,
                        label = { Text(stringResource(Res.string.label_team_name_field)) },
                        isError = state.form.name.isBlank(),
                        singleLine = true,
                        // The only text field: the keyboard key saves, like the top bar's check.
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = submitKeyboardActions { if (state.canSave) onSave() },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, disabledContainerColor = Color.White, 
                            focusedTextColor = DeepCarbon, unfocusedTextColor = DeepCarbon,
                            focusedBorderColor = PitchGreen, unfocusedBorderColor = CarbonGray.copy(alpha = 0.3f),
                            focusedLabelColor = PitchGreen, unfocusedLabelColor = CarbonGray
                        )
                    )
                    Spacer(Modifier.height(16.dp))
                    Column {
                        TeamSizeField(
                            label = stringResource(Res.string.label_team_size),
                            selectedTeamSize = state.form.teamSize,
                            options = state.teamSizeOptions,
                            onTeamSizeSelected = onTeamSizeSelected
                        )
                        Text(
                            stringResource(Res.string.edit_team_size_helper),
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = DeepCarbon.copy(alpha = 0.5f)
                        )
                    }
                }
                if (state.submitError != null) {
                    Text(state.submitError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (confirmDelete && idle != null) {
        ConfirmDialog(
            title = stringResource(Res.string.title_delete_team, idle.teamName),
            body = if (idle.matchCount > 0) pluralStringResource(Res.plurals.msg_delete_team_matches, idle.matchCount, idle.matchCount)
                else stringResource(Res.string.msg_delete_team_no_matches),
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
            confirmLabel = stringResource(Res.string.btn_delete)
        )
    }
}

@Composable
private fun EditTeamPreviewFrame() {
    SquadcallTheme {
        val fields = TeamFormFields("Sub-15 B", 7)
        EditTeamContent(
            state = EditTeamUiState.Idle("Sub-15", "2025/26", listOf(4, 5, 7, 9, 11), fields, fields.copy(teamSize = 9), canDelete = true, matchCount = 12),
            onNavigateBack = {}, onRetry = {}, onNameChange = {}, onTeamSizeSelected = {}, onSave = {}, onDelete = {}
        )
    }
}

@Preview
@Composable
private fun EditTeamPreview() = EditTeamPreviewFrame()

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun EditTeamLandscapePreview() = EditTeamPreviewFrame()
