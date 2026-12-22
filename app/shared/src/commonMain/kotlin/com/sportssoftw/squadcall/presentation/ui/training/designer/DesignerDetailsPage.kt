package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sportssoftw.squadcall.model.PLAYERS_NEEDED_MAX
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.exerciseTagsFor
import com.sportssoftw.squadcall.presentation.ui.components.ChoiceSegments
import com.sportssoftw.squadcall.presentation.ui.components.DialogPrimaryButton
import com.sportssoftw.squadcall.presentation.ui.components.DialogSecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.FilterSheetFrame
import com.sportssoftw.squadcall.presentation.ui.components.FormTextField
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallDialog
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallFilterChip
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.components.readableWidth
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import squadcall.app.shared.generated.resources.*

/** How many tags the closed section names before "+n". */
private const val SUMMARY_TAGS = 4

/**
 * The second step: the drawing (tap to go back to it), the details and the classification; only the name
 * is required. Two columns on a wide window. [footer] ends the form, when there's no bar under it.
 */
@Composable
internal fun DesignerDetailsPage(
    state: ExerciseDesignerUiState,
    onFormChange: (ExerciseForm) -> Unit,
    onEditDrawing: () -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null
) {
    val enabled = !state.saving
    BoxWithConstraints(modifier) {
        val wide = isWide
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(if (wide) Modifier.readableWidth(1104.dp) else Modifier).screenContentPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.editing?.let {
                Text(stringResource(Res.string.msg_used_in_sessions, it.usedCount), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
            }
            val details: @Composable ColumnScope.() -> Unit = {
                DrawingCard(state, enabled, onEditDrawing)
                DetailsFields(state.form, enabled, onFormChange)
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), content = details)
                    ClassificationSection(state.form, state.sport, enabled, onFormChange, inDialog = true, Modifier.weight(1f))
                }
            } else {
                details()
                ClassificationSection(state.form, state.sport, enabled, onFormChange, inDialog = false)
            }
            footer?.invoke()
        }
    }
}

@Composable
private fun DrawingCard(state: ExerciseDesignerUiState, enabled: Boolean, onClick: () -> Unit) {
    val diagram = state.board.toDiagramOrNull()
    SectionCard(onClick = { if (enabled) onClick() }, contentPadding = PaddingValues(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(46.dp, 71.dp), contentAlignment = Alignment.Center) {
                if (diagram != null) {
                    ExerciseDiagramView(diagram, state.sport)
                } else {
                    Box(Modifier.fillMaxSize().border(1.5.dp, CarbonGray.copy(alpha = 0.3f), RoundedCornerShape(6.dp)))
                }
            }
            Column(Modifier.weight(1f)) {
                val steps = diagram?.steps?.size ?: 0
                Text(
                    if (diagram != null) pluralStringResource(Res.plurals.ed_drawing_steps, steps, steps) else stringResource(Res.string.ed_no_drawing),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = DeepCarbon
                )
                Text(
                    stringResource(if (diagram != null) Res.string.ed_edit_drawing else Res.string.ed_draw_exercise),
                    style = MaterialTheme.typography.bodySmall,
                    color = StatsSecondaryText
                )
            }
            Icon(painterResource(Res.drawable.ic_edit), null, tint = DeepCarbon.copy(alpha = 0.55f), modifier = Modifier.size(20.dp))
        }
    }
}

private fun digits(text: String, max: Int): String = text.filter { it in '0'..'9' }.take(max)

@Composable
private fun DetailsFields(form: ExerciseForm, enabled: Boolean, onChange: (ExerciseForm) -> Unit) {
    // A name not typed yet isn't an error; one typed and taken out is.
    var nameTouched by rememberSaveable { mutableStateOf(false) }
    val nameMissing = nameTouched && form.name.isBlank()
    FormTextField(
        value = form.name,
        onValueChange = { nameTouched = true; onChange(form.copy(name = it)) },
        label = stringResource(Res.string.label_exercise_name),
        enabled = enabled,
        keyboardType = KeyboardType.Text,
        isError = nameMissing,
        supporting = stringResource(if (nameMissing) Res.string.ed_name_missing else Res.string.ed_name_help)
    )
    FormTextField(
        value = form.description,
        onValueChange = { onChange(form.copy(description = it)) },
        label = stringResource(Res.string.label_exercise_description),
        placeholder = stringResource(Res.string.label_exercise_description_placeholder),
        enabled = enabled,
        keyboardType = KeyboardType.Text,
        singleLine = false,
        imeAction = ImeAction.Default
    )
    val duration: @Composable (Modifier) -> Unit = { fieldModifier ->
        FormTextField(
            value = form.duration,
            onValueChange = { onChange(form.copy(duration = digits(it, 3))) },
            label = stringResource(Res.string.ed_duration),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            isError = !form.durationValid,
            modifier = fieldModifier
        )
    }
    val players: @Composable (Modifier) -> Unit = { fieldModifier ->
        FormTextField(
            value = form.playersNeeded,
            onValueChange = { onChange(form.copy(playersNeeded = it.take(PLAYERS_NEEDED_MAX))) },
            label = stringResource(Res.string.ed_players_needed),
            placeholder = stringResource(Res.string.ed_players_example),
            enabled = enabled,
            keyboardType = KeyboardType.Text,
            modifier = fieldModifier
        )
    }
    BoxWithConstraints {
        // "Jogadores necessários" doesn't fit in half a phone's width.
        if (maxWidth >= 400.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                duration(Modifier.weight(1f))
                players(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                duration(Modifier)
                players(Modifier)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.ed_area), style = MaterialTheme.typography.labelLarge, color = StatsSecondaryText)
        // One side alone: the empty one is what's wrong.
        val oneSide = form.areaLength.isBlank() != form.areaWidth.isBlank()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FormTextField(
                value = form.areaLength,
                onValueChange = { onChange(form.copy(areaLength = digits(it, 3))) },
                label = stringResource(Res.string.ed_length),
                enabled = enabled,
                keyboardType = KeyboardType.Number,
                isError = !form.areaValid && (!oneSide || form.areaLength.isBlank()),
                modifier = Modifier.weight(1f)
            )
            Text("×", style = MaterialTheme.typography.titleMedium, color = StatsSecondaryText)
            FormTextField(
                value = form.areaWidth,
                onValueChange = { onChange(form.copy(areaWidth = digits(it, 3))) },
                label = stringResource(Res.string.ed_width),
                enabled = enabled,
                keyboardType = KeyboardType.Number,
                isError = !form.areaValid && (!oneSide || form.areaWidth.isBlank()),
                modifier = Modifier.weight(1f)
            )
            Text(stringResource(Res.string.ed_metres), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText)
        }
        FieldHelp(
            stringResource(
                when {
                    form.areaValid -> Res.string.ed_area_help
                    oneSide -> Res.string.ed_area_missing
                    else -> Res.string.ed_area_range
                }
            ),
            isError = !form.areaValid
        )
    }
    FormTextField(
        value = form.objectives,
        onValueChange = { onChange(form.copy(objectives = it)) },
        label = stringResource(Res.string.label_objectives),
        placeholder = stringResource(Res.string.label_objectives_placeholder),
        enabled = enabled,
        keyboardType = KeyboardType.Text,
        imeAction = ImeAction.Done
    )
}

/** A line under a pair of fields, where a field's own supporting text would be. */
@Composable
private fun FieldHelp(text: String, isError: Boolean) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = if (isError) MaterialTheme.colorScheme.error else StatsSecondaryText, modifier = Modifier.padding(horizontal = 16.dp))
}

// ---- Classification ----

/**
 * The exercise's tags by group, its format and ages, all optional. Closed at first, with a summary of what's
 * chosen. A group opens its tags in a sheet, or [inDialog] on a wide window.
 */
@Composable
private fun ClassificationSection(form: ExerciseForm, sport: SportType, enabled: Boolean, onChange: (ExerciseForm) -> Unit, inDialog: Boolean, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<ExerciseTagGroup?>(null) }
    val chosen = form.shownTags(sport)
    SectionCard(modifier, contentPadding = PaddingValues(0.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) { open = !open }.padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.ed_classification), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon)
                    Text(stringResource(Res.string.ed_optional), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal), color = StatsSecondaryText)
                }
                ClassificationSummary(form, chosen, open)
            }
            Icon(painterResource(if (open) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more), null, tint = DeepCarbon.copy(alpha = 0.6f))
        }
        if (open) {
            HorizontalDivider(color = CarbonGray.copy(alpha = 0.1f))
            exerciseTagsFor(sport).keys.forEach { group ->
                GroupRow(group, chosen.filter { it.group == group }, enabled) { choosing = group }
                HorizontalDivider(color = CarbonGray.copy(alpha = 0.08f))
            }
            FormatAndAges(form, enabled, onChange)
        }
    }
    choosing?.let { group ->
        TagSheet(group, form, sport, inDialog, onChange, onDismiss = { choosing = null })
    }
}

@Composable
private fun ClassificationSummary(form: ExerciseForm, chosen: List<ExerciseTag>, open: Boolean) {
    val style = MaterialTheme.typography.bodySmall
    // Closed, its fields can't show what keeps Save disabled.
    if (!open && !form.agesValid) {
        Text(stringResource(Res.string.ed_ages_wrong), style = style, color = MaterialTheme.colorScheme.error)
        return
    }
    if (open) {
        val text = if (chosen.isEmpty()) stringResource(Res.string.ed_classification_open) else pluralStringResource(Res.plurals.ed_n_tags, chosen.size, chosen.size)
        Text(text, style = style, color = StatsSecondaryText)
        return
    }
    val ages = when {
        form.ageFrom.isNotBlank() && form.ageTo.isNotBlank() -> stringResource(Res.string.ed_ages_summary, form.ageFrom, form.ageTo)
        form.ageFrom.isNotBlank() -> stringResource(Res.string.ed_ages_from_summary, form.ageFrom)
        form.ageTo.isNotBlank() -> stringResource(Res.string.ed_ages_to_summary, form.ageTo)
        else -> null
    }
    val format = form.format.trim().takeIf { it.isNotEmpty() }?.let { stringResource(Res.string.ed_format_summary, it) }
    val rest = listOfNotNull(format, ages).joinToString(" · ")
    if (chosen.isEmpty() && rest.isEmpty()) {
        Text(stringResource(Res.string.ed_classification_help), style = style, color = StatsSecondaryText)
        return
    }
    if (chosen.isNotEmpty()) {
        val names = chosen.take(SUMMARY_TAGS).map { it.label() }.joinToString(" · ")
        val more = chosen.size - SUMMARY_TAGS
        Text(if (more > 0) "$names +$more" else names, style = style, color = DeepGreen)
    }
    if (rest.isNotEmpty()) Text(rest, style = style, color = StatsSecondaryText)
}

@Composable
private fun GroupRow(group: ExerciseTagGroup, chosen: List<ExerciseTag>, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (chosen.isEmpty()) {
            Text(group.label(), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = DeepCarbon, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(painterResource(Res.drawable.ic_add), null, tint = LocalClubPalette.current.accent, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.ed_add_tags), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = LocalClubPalette.current.accent)
            }
        } else {
            Column(Modifier.weight(1f)) {
                Text(group.label(), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
                Text(chosen.map { it.label() }.joinToString(", "), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = DeepGreen)
            }
            Icon(painterResource(Res.drawable.ic_chevron_right), null, tint = DeepCarbon.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun FormatAndAges(form: ExerciseForm, enabled: Boolean, onChange: (ExerciseForm) -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FormTextField(
                value = form.format,
                onValueChange = { onChange(form.copy(format = it.take(FORMAT_MAX))) },
                label = stringResource(Res.string.ed_format),
                placeholder = stringResource(Res.string.ed_format_placeholder),
                enabled = enabled,
                keyboardType = KeyboardType.Text
            )
            Row {
                Box(Modifier.weight(1f)) { FieldHelp(stringResource(Res.string.ed_format_help), isError = false) }
                FieldHelp("${form.format.length}/$FORMAT_MAX", isError = false)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.ed_ages), style = MaterialTheme.typography.labelLarge, color = StatsSecondaryText)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(
                    value = form.ageFrom,
                    onValueChange = { onChange(form.copy(ageFrom = digits(it, 2))) },
                    label = stringResource(Res.string.ed_age_from),
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    isError = !form.agesValid,
                    modifier = Modifier.weight(1f)
                )
                Text("–", style = MaterialTheme.typography.bodyLarge, color = StatsSecondaryText)
                FormTextField(
                    value = form.ageTo,
                    onValueChange = { onChange(form.copy(ageTo = digits(it, 2))) },
                    label = stringResource(Res.string.ed_age_to),
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    isError = !form.agesValid,
                    imeAction = ImeAction.Done,
                    modifier = Modifier.weight(1f)
                )
                Text(stringResource(Res.string.ed_years), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText)
            }
            FieldHelp(stringResource(if (form.agesValid) Res.string.ed_ages_help else Res.string.ed_ages_wrong), isError = !form.agesValid)
        }
    }
}

/** One group's tags; each choice applies straight away. */
@Composable
private fun TagSheet(group: ExerciseTagGroup, form: ExerciseForm, sport: SportType, inDialog: Boolean, onChange: (ExerciseForm) -> Unit, onDismiss: () -> Unit) {
    val help = stringResource(
        when {
            group.single -> Res.string.ed_choose_one
            sport == SportType.FUTSAL -> Res.string.ed_choose_several_futsal
            else -> Res.string.ed_choose_several
        }
    )
    val buttons: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogSecondaryButton(stringResource(Res.string.filter_clear), Modifier.weight(1f)) { onChange(form.clear(group, sport)) }
            DialogPrimaryButton(stringResource(Res.string.ed_tags_done), Modifier.weight(2f), onClick = onDismiss)
        }
    }
    if (inDialog) {
        SquadcallDialog(title = group.label(), body = help, onDismiss = onDismiss, content = { TagChoices(group, form, sport, onChange) }, buttons = buttons)
    } else {
        FilterSheetFrame(onDismiss, group.label()) {
            Text(help, style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            // Shrinks and scrolls, so the buttons stay on screen on a phone lying down.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { TagChoices(group, form, sport, onChange) }
            Spacer(Modifier.height(16.dp))
            buttons()
        }
    }
}

@Composable
private fun TagChoices(group: ExerciseTagGroup, form: ExerciseForm, sport: SportType, onChange: (ExerciseForm) -> Unit) {
    val tags = exerciseTagsFor(sport)[group].orEmpty()
    val chosen = form.shownTags(sport)
    when {
        group.single -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceSegments(options = tags, selected = chosen.firstOrNull { it.group == group }, label = { it.label() }, onSelected = { onChange(form.toggle(it)) })
            Text(stringResource(Res.string.ed_choose_one_help), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
        }
        // With what each one means, which the names alone don't say.
        group == ExerciseTagGroup.PRINCIPLE -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val (withBall, without) = tags.partition { it in PrinciplesWithBall }
            listOf(Res.string.ed_with_ball to withBall, Res.string.ed_without_ball to without).forEach { (title, principles) ->
                if (principles.isNotEmpty()) Column {
                    StatsHeading(stringResource(title))
                    principles.forEach { tag -> PrincipleRow(tag, tag in chosen) { onChange(form.toggle(tag)) } }
                }
            }
        }
        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            tags.forEach { tag -> SquadcallFilterChip(tag.label(), tag in chosen) { onChange(form.toggle(tag)) } }
        }
    }
}

@Composable
private fun PrincipleRow(tag: ExerciseTag, chosen: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(chosen, role = Role.Checkbox) { onToggle() }.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = chosen, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = LocalClubPalette.current.accent, checkmarkColor = Color.White), modifier = Modifier.padding(horizontal = 4.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(tag.label(), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = DeepCarbon)
            tag.explanation()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText) }
        }
    }
}
