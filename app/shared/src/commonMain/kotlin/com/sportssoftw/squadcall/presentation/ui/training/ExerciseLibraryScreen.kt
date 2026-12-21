package com.sportssoftw.squadcall.presentation.ui.training

import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.sportssoftw.squadcall.presentation.ui.components.keyboardOnShortWindow
import com.sportssoftw.squadcall.presentation.ui.components.shortWindow
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import com.sportssoftw.squadcall.presentation.ui.components.safeSidesPadding
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.TrainingSession
import com.sportssoftw.squadcall.model.TrainingSessionDetails
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.FormErrorLine
import com.sportssoftw.squadcall.presentation.ui.components.FormTextField
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_add_n_exercises
import squadcall.app.shared.generated.resources.btn_new
import squadcall.app.shared.generated.resources.btn_save_and_add
import squadcall.app.shared.generated.resources.btn_save_changes
import squadcall.app.shared.generated.resources.btn_saving_changes
import squadcall.app.shared.generated.resources.cd_clear_search
import squadcall.app.shared.generated.resources.cd_edit_exercise
import squadcall.app.shared.generated.resources.ic_add
import squadcall.app.shared.generated.resources.ic_close
import squadcall.app.shared.generated.resources.ic_edit
import squadcall.app.shared.generated.resources.ic_search
import squadcall.app.shared.generated.resources.label_duration
import squadcall.app.shared.generated.resources.label_exercise_description
import squadcall.app.shared.generated.resources.label_exercise_description_placeholder
import squadcall.app.shared.generated.resources.label_exercise_name
import squadcall.app.shared.generated.resources.label_library
import squadcall.app.shared.generated.resources.label_library_subtitle
import squadcall.app.shared.generated.resources.label_minutes
import squadcall.app.shared.generated.resources.label_objectives
import squadcall.app.shared.generated.resources.label_objectives_placeholder
import squadcall.app.shared.generated.resources.label_search_exercises
import squadcall.app.shared.generated.resources.label_section_count
import squadcall.app.shared.generated.resources.label_used_n
import squadcall.app.shared.generated.resources.msg_library_empty
import squadcall.app.shared.generated.resources.msg_library_no_match
import squadcall.app.shared.generated.resources.msg_used_in_sessions
import squadcall.app.shared.generated.resources.title_add_exercises
import squadcall.app.shared.generated.resources.title_edit_exercise
import squadcall.app.shared.generated.resources.title_new_exercise

/**
 * Add exercises (design 39h): the age group's library, most used first, searchable by name and
 * description, multi-select added in the order picked. "New" creates an exercise and adds it straight
 * away; the pencil on a row edits it in the library, which changes it everywhere it's used.
 */
@Composable
fun ExerciseLibraryScreen(
    sessionId: String,
    onNavigateBack: () -> Unit,
    onAdded: () -> Unit,
    viewModel: ExerciseLibraryViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
        LaunchedEffect(sessionId) { viewModel.start(sessionId) }
        LaunchedEffect(viewModel) { viewModel.done.collect { onAdded() } }
        ExerciseLibraryContent(
            state = state,
            onNavigateBack = { if (state.form != null) viewModel.closeForm() else onNavigateBack() },
            onRetry = { viewModel.start(sessionId, force = true) },
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refreshContent,
            onQueryChange = viewModel::onQueryChange,
            onToggle = viewModel::toggle,
            onNew = viewModel::newExercise,
            onEdit = viewModel::edit,
            onFormChange = viewModel::onFormChange,
            onSaveForm = viewModel::saveForm,
            onAddSelected = viewModel::addSelected
        )
    }
}

@Composable
private fun ExerciseLibraryContent(
    state: ExerciseLibraryUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onNew: () -> Unit,
    onEdit: (TrainingExercise) -> Unit,
    onFormChange: (ExerciseForm) -> Unit,
    onSaveForm: () -> Unit,
    onAddSelected: () -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {}
) {
    val session = state.session
    val form = state.form
    val ageGroupName = session?.ageGroup?.name.orEmpty()
    Scaffold(
        // Top and bottom only: the action bar is in the content, so its white must reach the sides; the
        // content and the bar keep clear of the camera cutout themselves (safeSidesPadding).
        contentWindowInsets = ScreenWindowInsets.only(WindowInsetsSides.Vertical),
        containerColor = ScreenBackground,
        topBar = {
            SquadcallTopBar(
                title = stringResource(
                    when {
                        form == null -> Res.string.title_add_exercises
                        state.editing != null -> Res.string.title_edit_exercise
                        else -> Res.string.title_new_exercise
                    }
                ),
                subtitle = if (state.editing != null) stringResource(Res.string.label_library_subtitle, ageGroupName) else session?.let { "${it.ageGroup.name} · ${it.clubName}" },
                onNavigateBack = onNavigateBack,
                actions = {
                    if (form == null && session != null) {
                        TextButton(onClick = onNew) {
                            Icon(painterResource(Res.drawable.ic_add), null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(Res.string.btn_new), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            )
        }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().background(ScreenBackground)
        if (session == null) {
            PlanLoadingOrError(state.loading, modifier, onRetry)
            return@Scaffold
        }
        // Lying down on a phone (TECHNICAL_DECISIONS.md §11.8): the form's button ends the form and scrolls
        // with it, and the list's search scrolls away with the list, under a slimmer bar.
        val short = shortWindow()
        val saveForm: @Composable (Modifier) -> Unit = { buttonModifier ->
            if (form != null) {
                PrimaryLoadingButton(
                    text = stringResource(if (state.editing != null) Res.string.btn_save_changes else Res.string.btn_save_and_add),
                    submittingText = stringResource(Res.string.btn_saving_changes),
                    isLoading = state.saving,
                    enabled = form.valid && !state.saving && (state.editing == null || form != state.editing.toForm()),
                    onClick = onSaveForm,
                    modifier = buttonModifier
                )
            }
        }
        Column(modifier) {
            if (form != null) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).safeSidesPadding().screenContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.editing?.let { Text(stringResource(Res.string.msg_used_in_sessions, it.usedCount), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText) }
                    ExerciseFormFields(form, !state.saving, onFormChange)
                    if (short) {
                        FormErrorLine(state.error)
                        saveForm(Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                }
            } else {
                LibraryList(state, onQueryChange, onToggle, onEdit, Modifier.weight(1f).safeSidesPadding(), searchInList = short, isRefreshing = isRefreshing, onRefresh = onRefresh)
            }
            if (!(short && form != null)) FormErrorLine(state.error)
            // The ad, fixed above the bar.
            AdBanner()
            // The list's bar still hides while typing in the search lying down.
            if (!(short && form != null) && !keyboardOnShortWindow()) Surface(color = Color.White, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.safeSidesPadding().padding(horizontal = ScreenPadding.Horizontal, vertical = if (short) 8.dp else 14.dp), horizontalAlignment = Alignment.End) {
                    if (form != null) {
                        saveForm(Modifier.widthIn(max = 420.dp))
                    } else {
                        PrimaryLoadingButton(
                            text = stringResource(Res.string.btn_add_n_exercises, state.selected.size),
                            submittingText = stringResource(Res.string.btn_saving_changes),
                            isLoading = state.saving,
                            enabled = state.selected.isNotEmpty() && !state.saving,
                            onClick = onAddSelected,
                            modifier = Modifier.widthIn(max = 420.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryList(
    state: ExerciseLibraryUiState,
    onQueryChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onEdit: (TrainingExercise) -> Unit,
    modifier: Modifier,
    // Lying down on a phone: the search is the list's first row and scrolls away with it.
    searchInList: Boolean = false,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {}
) {
    val session = state.session ?: return
    val inSession = session.exercises.map { it.id }.toSet()
    val shown = filterLibrary(state.library, state.query, inSession)
    val search: @Composable () -> Unit = {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(Res.string.label_search_exercises)) },
            leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null, tint = DeepCarbon.copy(alpha = 0.45f)) },
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.cd_clear_search), tint = DeepCarbon.copy(alpha = 0.55f))
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, disabledContainerColor = Color.White, focusedBorderColor = PitchGreen, unfocusedBorderColor = CarbonGray.copy(alpha = 0.3f), focusedTextColor = DeepCarbon, unfocusedTextColor = DeepCarbon),
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (searchInList) 0.dp else 16.dp, vertical = if (searchInList) 8.dp else 12.dp)
        )
    }
    Column(modifier) {
        if (!searchInList) search()
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = ScreenPadding.Bottom),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Keyed, so the field keeps its focus as the rows under it change with the search.
                if (searchInList) item(key = "search") { search() }
                item {
                    StatsHeading(
                        stringResource(Res.string.label_section_count, stringResource(Res.string.label_library, session.ageGroup.name.uppercase()), state.library.size),
                    )
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (state.query.isBlank()) stringResource(Res.string.msg_library_empty) else stringResource(Res.string.msg_library_no_match, state.query.trim()),
                            style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                }
                items(shown, key = { it.id }) { exercise ->
                    val selected = exercise.id in state.selected
                    // Each exercise is a white section; tapping it ticks it.
                    SectionCard(onClick = { onToggle(exercise.id) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp, horizontal = 4.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = selected, onCheckedChange = { onToggle(exercise.id) }, colors = CheckboxDefaults.colors(checkedColor = PitchGreen))
                            Column(Modifier.weight(1f)) {
                                Text(exercise.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = DeepCarbon)
                                exercise.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText, maxLines = 2) }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                exercise.durationMinutes?.let { Text("$it'", style = MaterialTheme.typography.labelLarge, color = DeepCarbon) }
                                Text(stringResource(Res.string.label_used_n, exercise.usedCount), style = MaterialTheme.typography.labelSmall, color = StatsSecondaryText)
                            }
                            if (session.canEdit) {
                                IconButton(onClick = { onEdit(exercise) }) {
                                    Icon(painterResource(Res.drawable.ic_edit), stringResource(Res.string.cd_edit_exercise), tint = DeepCarbon.copy(alpha = 0.45f), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseFormFields(form: ExerciseForm, enabled: Boolean, onChange: (ExerciseForm) -> Unit) {
    FormTextField(
        value = form.name,
        onValueChange = { onChange(form.copy(name = it)) },
        label = stringResource(Res.string.label_exercise_name),
        enabled = enabled,
        keyboardType = KeyboardType.Text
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        FormTextField(
            value = form.duration,
            onValueChange = { v -> onChange(form.copy(duration = v.filter { it.isDigit() }.take(3))) },
            label = stringResource(Res.string.label_duration),
            enabled = enabled,
            keyboardType = KeyboardType.Number,
            modifier = Modifier.width(140.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(stringResource(Res.string.label_minutes), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText)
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

// ---- Previews ----

private val previewLibraryState = ExerciseLibraryUiState(
    loading = false,
    session = TrainingSessionDetails(
        session = TrainingSession("s1", "ag1", LocalDate(2026, 10, 15), LocalTime(18, 30), LocalTime(20, 0)),
        ageGroup = AgeGroup("ag1", "c1", "Sub-15", "s1", 2012, 2012),
        clubName = "CD Ribamar", season = previewSeason, poolSize = 18, canEdit = true, canRate = true
    ),
    library = listOf(
        TrainingExercise("e1", "ag1", "Rondo 4v1", "Possession in a 10×10 square, two-touch", 15, usedCount = 14),
        TrainingExercise("e2", "ag1", "Possession 6v3", "Three zones, switch the play", 15, usedCount = 11),
        TrainingExercise("e3", "ag1", "Box to box sprints", "Recovery runs, 6 reps", 8, usedCount = 3)
    ),
    selected = listOf("e2")
)

@Preview
@Composable
private fun ExerciseLibraryPreview() {
    SquadcallTheme { ExerciseLibraryContent(previewLibraryState, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
}

@Preview
@Composable
private fun NewExercisePreview() {
    SquadcallTheme { ExerciseLibraryContent(previewLibraryState.copy(form = ExerciseForm(name = "Pressing triggers", duration = "20")), {}, {}, {}, {}, {}, {}, {}, {}, {}) }
}

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun ExerciseLibraryLandscapePreview() {
    SquadcallTheme { ExerciseLibraryContent(previewLibraryState, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
}
