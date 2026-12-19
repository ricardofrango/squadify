package com.sportssoftw.squadcall.presentation.ui.matchreport

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.presentation.ui.components.FormTextField
import com.sportssoftw.squadcall.presentation.ui.components.PillPrimaryButton
import com.sportssoftw.squadcall.presentation.ui.opponents.OpponentLogo
import com.sportssoftw.squadcall.presentation.ui.components.PillSecondaryButton
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import androidx.compose.material3.CircularProgressIndicator
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_add_new_player
import squadcall.app.shared.generated.resources.btn_cancel
import squadcall.app.shared.generated.resources.ic_back
import squadcall.app.shared.generated.resources.label_position_defender
import squadcall.app.shared.generated.resources.label_position_goalkeeper
import squadcall.app.shared.generated.resources.label_position_midfield
import squadcall.app.shared.generated.resources.label_position_striker
import squadcall.app.shared.generated.resources.label_position_winger
import squadcall.app.shared.generated.resources.player_action_add_to_game
import squadcall.app.shared.generated.resources.player_action_save
import squadcall.app.shared.generated.resources.player_action_saving
import squadcall.app.shared.generated.resources.player_error_no_fields
import squadcall.app.shared.generated.resources.player_error_number
import squadcall.app.shared.generated.resources.player_error_save
import squadcall.app.shared.generated.resources.player_error_rating
import squadcall.app.shared.generated.resources.player_error_year
import squadcall.app.shared.generated.resources.player_field_birth_year
import squadcall.app.shared.generated.resources.player_field_rating
import squadcall.app.shared.generated.resources.player_field_rating_hint
import squadcall.app.shared.generated.resources.player_field_name
import squadcall.app.shared.generated.resources.player_field_notes
import squadcall.app.shared.generated.resources.player_field_number
import squadcall.app.shared.generated.resources.player_field_optional
import squadcall.app.shared.generated.resources.player_field_position
import squadcall.app.shared.generated.resources.player_sheet_back
import squadcall.app.shared.generated.resources.player_sheet_in_game
import squadcall.app.shared.generated.resources.player_sheet_saved_section
import squadcall.app.shared.generated.resources.player_sheet_search
import squadcall.app.shared.generated.resources.player_sheet_title_add
import squadcall.app.shared.generated.resources.player_sheet_title_edit
import squadcall.app.shared.generated.resources.report_observed_empty

/**
 * What the sheet does: search and link a saved player, open the form for a new one, go back to the
 * list, type the form, save it, or dismiss. The screen owns the state.
 */
internal data class PlayerSheetActions(
    val onDismiss: () -> Unit,
    val onSearchChanged: (String) -> Unit,
    val onFormChanged: ((PlayerForm) -> PlayerForm) -> Unit,
    val onLinkSaved: (String) -> Unit,
    /** Tapping a saved player's row opens its edit form; only its "+" adds it to the game. */
    val onEditSaved: (OpponentPlayerSummary) -> Unit,
    val onSave: () -> Unit,
    val onNewPlayer: () -> Unit,
    val onBackToPicker: () -> Unit,
    /** The "−" on a player already in this game: takes him out of the report. */
    val onUnlinkSaved: (String) -> Unit = {}
)

/**
 * The add-or-edit sheet for the report's players (design: "Folha · passo 1: já guardados" and
 * "Folha · Novo jogador"). Adding has two steps: the opponent's saved players, with a search and a
 * "Novo jogador" row; then the form. Editing opens the form only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSheet(
    sheet: OpponentPlayerSheet,
    opponentName: String,
    opponent: Opponent?,
    playersInGame: List<OpponentPlayerSummary>,
    actions: PlayerSheetActions
) {
    val editing = sheet.editing
    val showForm = editing != null || sheet.formOpen
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.White
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                // Pulls the back arrow close to the sheet edge, as the design does (its button sits at -14 dp).
                modifier = Modifier.offset(x = if (showForm && editing == null) (-21).dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showForm && editing == null) {
                    IconButton(onClick = actions.onBackToPicker, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(Res.drawable.ic_back), stringResource(Res.string.player_sheet_back), tint = DeepCarbon)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    stringResource(
                        when {
                            editing != null -> Res.string.player_sheet_title_edit
                            showForm -> Res.string.btn_add_new_player
                            else -> Res.string.player_sheet_title_add
                        }
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            OpponentChip(opponentName, opponent)

            if (showForm) PlayerFormFields(sheet, actions) else SavedPlayers(sheet, opponentName, playersInGame, actions)

            // The rating error is shown under its own field (see PlayerFormFields).
            sheet.error?.takeIf { it != SheetError.INVALID_RATING }?.let {
                Text(
                    stringResource(it.messageRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (showForm) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillSecondaryButton(
                        text = Res.string.btn_cancel,
                        onClick = { if (editing != null) actions.onDismiss() else actions.onBackToPicker() },
                        modifier = Modifier.weight(1f),
                        enabled = !sheet.saving
                    )
                    PillPrimaryButton(
                        text = if (editing == null) Res.string.player_action_add_to_game else Res.string.player_action_save,
                        submittingText = Res.string.player_action_saving,
                        isLoading = sheet.saving,
                        onClick = actions.onSave,
                        modifier = Modifier.weight(1.4f),
                        enabled = !sheet.saving
                    )
                }
            }
        }
    }
}

/** The opponent's name in a grey pill, as on the design's sheet header. */
@Composable
private fun OpponentChip(opponentName: String, opponent: Opponent?) {
    Row(
        modifier = Modifier
            .background(CarbonGray.copy(alpha = 0.07f), RoundedCornerShape(16.dp))
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OpponentLogo(opponent?.name ?: opponentName, opponent?.shortName, opponent?.logoUrl, size = 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(opponentName, style = MaterialTheme.typography.labelLarge, color = DeepCarbon, fontWeight = FontWeight.Medium)
    }
}

/** Step 1: search the opponent's saved players, the "Novo jogador" row, then the list with "Neste jogo" tags. */
@Composable
private fun SavedPlayers(
    sheet: OpponentPlayerSheet,
    opponentName: String,
    playersInGame: List<OpponentPlayerSummary>,
    actions: PlayerSheetActions
) {
    val inGame = playersInGame.map { it.player.id }.toSet()
    FormTextField(
        value = sheet.query,
        onValueChange = actions.onSearchChanged,
        label = stringResource(Res.string.player_sheet_search),
        enabled = !sheet.saving,
        keyboardType = KeyboardType.Text
    )
    SectionLabel(stringResource(Res.string.player_sheet_saved_section, opponentName).uppercase())
    if (sheet.suggestions.isEmpty()) {
        Text(stringResource(Res.string.report_observed_empty), style = MaterialTheme.typography.bodyMedium, color = SecondaryText)
    } else {
        sheet.suggestions.forEach { summary ->
            val linked = summary.player.id in inGame
            ObservedPlayerRow(
                summary = summary,
                modifier = Modifier.clickable(enabled = !sheet.saving) { actions.onEditSaved(summary) },
                trailing = when {
                    // In this game: "−" takes him out, the same circle as the "+" that adds him.
                    linked -> { {
                        Box(
                            modifier = Modifier.clickable(enabled = !sheet.saving) { actions.onUnlinkSaved(summary.player.id) }
                        ) { MinusCircle() }
                    } }
                    sheet.linkingId == summary.player.id -> { { CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp, color = PitchGreen) } }
                    else -> { {
                        Box(
                            modifier = Modifier.clickable(enabled = !sheet.saving && sheet.linkingId == null) { actions.onLinkSaved(summary.player.id) }
                        ) { PlusCircle() }
                    } }
                }
            )
        }
    }
    val density = LocalDensity.current
    val corner = with(density) { 12.dp.toPx() }
    val strokeW = with(density) { 1.5.dp.toPx() }
    val green = PitchGreen
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(enabled = !sheet.saving, onClick = actions.onNewPlayer)
            .drawBehind {
                drawRoundRect(
                    color = green.copy(alpha = 0.55f),
                    cornerRadius = CornerRadius(corner),
                    style = Stroke(width = strokeW, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            "+  " + stringResource(Res.string.btn_add_new_player),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = green
        )
    }
}

/** Step 2: number and year side by side, then name, position chips, and notes. Every field is optional, but one is required. */
@Composable
private fun PlayerFormFields(sheet: OpponentPlayerSheet, actions: PlayerSheetActions) {
    val form = sheet.form
    val enabled = !sheet.saving
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FormTextField(
            value = form.shirtNumber,
            onValueChange = { v -> actions.onFormChanged { it.copy(shirtNumber = v) } },
            label = stringResource(Res.string.player_field_number),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            isError = sheet.error == SheetError.NO_FIELDS || sheet.error == SheetError.INVALID_NUMBER,
            modifier = Modifier.width(112.dp)
        )
        FormTextField(
            value = form.birthYear,
            onValueChange = { v -> actions.onFormChanged { it.copy(birthYear = v) } },
            label = stringResource(Res.string.player_field_birth_year),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            isError = sheet.error == SheetError.NO_FIELDS || sheet.error == SheetError.INVALID_YEAR,
            modifier = Modifier.weight(1f)
        )
    }
    FormTextField(
        value = form.name,
        onValueChange = { v -> actions.onFormChanged { it.copy(name = v) } },
        label = stringResource(Res.string.player_field_name),
        enabled = enabled,
        keyboardType = KeyboardType.Text,
        isError = sheet.error == SheetError.NO_FIELDS
    )
    // Posição and Avaliação share a row, so the sheet does not grow by a whole field.
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PositionPicker(
            form.position,
            enabled,
            error = sheet.error == SheetError.NO_FIELDS,
            modifier = Modifier.weight(1f)
        ) { picked -> actions.onFormChanged { it.copy(position = picked) } }
        Column(Modifier.width(148.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Same header as Posição, so the two boxes start at the same line. No floating label: it wraps in 148 dp.
            Text(stringResource(Res.string.player_field_rating), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = SecondaryText)
            FormTextField(
                value = form.rating,
                onValueChange = { v -> actions.onFormChanged { it.copy(rating = v) } },
                label = null,
                placeholder = stringResource(Res.string.player_field_rating_hint),
                enabled = enabled,
                keyboardType = KeyboardType.Decimal,
                isError = sheet.error == SheetError.NO_FIELDS || sheet.error == SheetError.INVALID_RATING,
                modifier = Modifier.fillMaxWidth()
            )
            // The rating's own error sits under its field, as in the design, not at the foot of the sheet.
            if (sheet.error == SheetError.INVALID_RATING) {
                Text(
                    stringResource(Res.string.player_error_rating),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
    FormTextField(
        value = form.notes,
        onValueChange = { v -> actions.onFormChanged { it.copy(notes = v) } },
        label = stringResource(Res.string.player_field_notes),
        enabled = enabled,
        keyboardType = KeyboardType.Text,
        singleLine = false,
        minLines = 2,
        isError = sheet.error == SheetError.NO_FIELDS
    )
    }
}

/** Position as a picker: a 56 dp box, the same height as the form's text fields, showing the choice, "Opcional" when empty. */
@Composable
private fun PositionPicker(
    position: OpponentPlayerPosition?,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier = Modifier,
    onPicked: (OpponentPlayerPosition?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.player_field_position), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = SecondaryText)
        Box {
            Surface(
                onClick = { open = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = BorderStroke(if (error) 1.5.dp else 1.dp, if (error) Color(0xFFC62828) else Color(0xFF1C1C1E).copy(alpha = 0.16f))
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 10.dp).fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        position?.let { stringResource(positionRes(it)) } ?: stringResource(Res.string.player_field_optional),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (position != null) DeepCarbon else SecondaryText
                    )
                    Text("▾", color = SecondaryText)
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(Color.White)) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.player_field_optional), color = DeepCarbon) },
                    onClick = { open = false; onPicked(null) }
                )
                OpponentPlayerPosition.entries.forEach { choice ->
                    DropdownMenuItem(
                        text = { Text(stringResource(positionRes(choice)), color = DeepCarbon) },
                        onClick = { open = false; onPicked(choice) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlusCircle() {
    Box(
        modifier = Modifier.size(32.dp).border(1.5.dp, PitchGreen.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text("+", color = PitchGreen, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MinusCircle() {
    Box(
        modifier = Modifier.size(32.dp).border(1.5.dp, PitchGreen.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text("−", color = PitchGreen, fontWeight = FontWeight.Bold)
    }
}

private fun SheetError.messageRes() = when (this) {
    SheetError.NO_FIELDS -> Res.string.player_error_no_fields
    SheetError.INVALID_NUMBER -> Res.string.player_error_number
    SheetError.INVALID_YEAR -> Res.string.player_error_year
    SheetError.INVALID_RATING -> Res.string.player_error_rating
    SheetError.FAILED -> Res.string.player_error_save
}

private fun positionRes(position: OpponentPlayerPosition) = when (position) {
    OpponentPlayerPosition.GOALKEEPER -> Res.string.label_position_goalkeeper
    OpponentPlayerPosition.DEFENDER -> Res.string.label_position_defender
    OpponentPlayerPosition.MIDFIELD -> Res.string.label_position_midfield
    OpponentPlayerPosition.WINGER -> Res.string.label_position_winger
    OpponentPlayerPosition.STRIKER -> Res.string.label_position_striker
}
