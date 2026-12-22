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
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.TrainingSession
import com.sportssoftw.squadcall.model.TrainingSessionDetails
import com.sportssoftw.squadcall.presentation.ui.components.ExpandedWidth
import com.sportssoftw.squadcall.presentation.ui.components.FiltersButton
import com.sportssoftw.squadcall.presentation.ui.components.MediumWidth
import com.sportssoftw.squadcall.presentation.ui.components.SecondaryButton
import com.sportssoftw.squadcall.presentation.ui.components.SectionBorder
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.FormErrorLine
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.theme.CarbonGray
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenPadding
import com.sportssoftw.squadcall.presentation.ui.theme.SectionBorderColor
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.training.designer.label
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_new
import squadcall.app.shared.generated.resources.btn_saving_changes
import squadcall.app.shared.generated.resources.cd_clear_search
import squadcall.app.shared.generated.resources.cd_edit_exercise
import squadcall.app.shared.generated.resources.cd_ex_view
import squadcall.app.shared.generated.resources.cd_exercise_tags
import squadcall.app.shared.generated.resources.ef_clear_all
import squadcall.app.shared.generated.resources.ex_minutes
import squadcall.app.shared.generated.resources.filter_clear
import squadcall.app.shared.generated.resources.ic_add
import squadcall.app.shared.generated.resources.ic_close
import squadcall.app.shared.generated.resources.ic_edit
import squadcall.app.shared.generated.resources.ic_filter
import squadcall.app.shared.generated.resources.ic_search
import squadcall.app.shared.generated.resources.label_library
import squadcall.app.shared.generated.resources.label_search_exercises
import squadcall.app.shared.generated.resources.label_section_count
import squadcall.app.shared.generated.resources.label_used_n
import squadcall.app.shared.generated.resources.lib_count_of
import squadcall.app.shared.generated.resources.lib_no_results
import squadcall.app.shared.generated.resources.lib_no_results_help
import squadcall.app.shared.generated.resources.msg_library_empty
import squadcall.app.shared.generated.resources.msg_library_no_match
import squadcall.app.shared.generated.resources.btn_add_n_exercises
import squadcall.app.shared.generated.resources.title_add_exercises

/**
 * Add exercises (design 39h): the age group's library, most used first, searchable by name,
 * description and format and filtered by tags, multi-select added in the order picked. "New" draws an exercise
 * in the designer and adds it straight away; the pencil on a row edits it there, which changes it everywhere
 * it's used. Both are [onDesign], a new one with null; [refresh] when the designer saved one. A drawing's
 * thumbnail opens the exercise's details ([onOpen]).
 */
@Composable
fun ExerciseLibraryScreen(
    sessionId: String,
    onNavigateBack: () -> Unit,
    onAdded: () -> Unit,
    onDesign: (exerciseId: String?) -> Unit,
    onOpen: (exerciseId: String) -> Unit,
    refresh: Boolean = false,
    viewModel: ExerciseLibraryViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
        LaunchedEffect(sessionId) { viewModel.start(sessionId) }
        LaunchedEffect(refresh) { if (refresh) viewModel.reload() }
        LaunchedEffect(viewModel) { viewModel.done.collect { onAdded() } }
        ExerciseLibraryContent(
            state = state,
            onNavigateBack = onNavigateBack,
            onRetry = { viewModel.start(sessionId, force = true) },
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refreshContent,
            onNew = { onDesign(null) },
            actions = LibraryActions(
                onQueryChange = viewModel::onQueryChange,
                onToggleFilter = viewModel::toggleFilter,
                onClearFilters = viewModel::clearFilters,
                onToggle = viewModel::toggle,
                onEdit = { onDesign(it.id) },
                onOpen = onOpen
            ),
            onAddSelected = viewModel::addSelected
        )
    }
}

@Composable
private fun ExerciseLibraryContent(
    state: ExerciseLibraryUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onNew: () -> Unit,
    actions: LibraryActions,
    onAddSelected: () -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {}
) {
    val session = state.session
    Scaffold(
        // Top and bottom only: the action bar is in the content, so its white must reach the sides; the
        // content and the bar keep clear of the camera cutout themselves (safeSidesPadding).
        contentWindowInsets = ScreenWindowInsets.only(WindowInsetsSides.Vertical),
        containerColor = ScreenBackground,
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.title_add_exercises),
                subtitle = session?.let { "${it.ageGroup.name} · ${it.clubName}" },
                onNavigateBack = onNavigateBack,
                actions = {
                    if (session != null) {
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
        // Lying down on a phone (TECHNICAL_DECISIONS.md §11.8): the search scrolls away with the list, under a slimmer bar.
        val short = shortWindow()
        Column(modifier) {
            LibraryBody(state, actions, Modifier.weight(1f).safeSidesPadding(), short, isRefreshing, onRefresh)
            FormErrorLine(state.error)
            // The ad, fixed above the bar.
            AdBanner()
            // Hidden while typing in the search lying down.
            if (!keyboardOnShortWindow()) Surface(color = Color.White, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.safeSidesPadding().padding(horizontal = ScreenPadding.Horizontal, vertical = if (short) 8.dp else 14.dp), horizontalAlignment = Alignment.End) {
                    PrimaryLoadingButton(
                        text = if (state.selected.isEmpty()) stringResource(Res.string.title_add_exercises)
                            else pluralStringResource(Res.plurals.btn_add_n_exercises, state.selected.size, state.selected.size),
                        submittingText = stringResource(Res.string.btn_saving_changes),
                        isLoading = state.saving,
                        enabled = state.selected.isNotEmpty() && !state.loading && !state.saving,
                        onClick = onAddSelected,
                        modifier = Modifier.widthIn(max = 420.dp)
                    )
                }
            }
        }
    }
}

/** The search with its filters, and the exercises under it; the filters are a panel beside them on a wide window. */
@Composable
private fun LibraryBody(
    state: ExerciseLibraryUiState,
    actions: LibraryActions,
    modifier: Modifier,
    short: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val session = state.session ?: return
    val library = remember(state.library, session) {
        val inSession = session.exercises.map { it.id }.toSet()
        val groups = tagsInUse(state.library, session.sport)
        // What a tag would show: the session's own exercises never do.
        val available = filterLibrary(state.library, "", inSession)
        ShownLibrary(inSession, groups, groups.values.flatten().associateWith { tag -> available.count { tag.name in it.tags } })
    }
    val shown = filterLibrary(state.library, state.query, library.inSession, state.filters)
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        val panel = library.groups.isNotEmpty() && maxWidth >= ExpandedWidth && !short
        val wideRows = (if (panel) maxWidth - FilterPanelWidth else maxWidth) >= MediumWidth
        Row {
            if (panel) {
                ExerciseFilterPanel(library.groups, library.counts, state.filters, actions.onToggleFilter, actions.onClearFilters, Modifier.width(FilterPanelWidth))
                VerticalDivider(color = SectionBorderColor)
            }
            LibraryList(
                state, session, shown, actions, Modifier.weight(1f),
                // Beside the panel there's no button to open it.
                onOpenFilters = if (library.groups.isNotEmpty() && !panel) ({ sheetOpen = true }) else null,
                wideRows = wideRows, searchInList = short, isRefreshing = isRefreshing, onRefresh = onRefresh
            )
        }
        if (sheetOpen && !panel) {
            ExerciseFilterSheet(library.groups, library.counts, state.filters, shown.size, actions.onToggleFilter, actions.onClearFilters, onDismiss = { sheetOpen = false })
        }
    }
}

private val FilterPanelWidth = 340.dp

/** What the filters need from the library: the session's own exercises, the tags in use and how many exercises each would show. */
private class ShownLibrary(val inSession: Set<String>, val groups: Map<ExerciseTagGroup, List<ExerciseTag>>, val counts: Map<ExerciseTag, Int>)

private class LibraryActions(
    val onQueryChange: (String) -> Unit = {},
    val onToggleFilter: (ExerciseTag) -> Unit = {},
    val onClearFilters: () -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onEdit: (TrainingExercise) -> Unit = {},
    val onOpen: (String) -> Unit = {}
)

@Composable
private fun LibraryList(
    state: ExerciseLibraryUiState,
    session: TrainingSessionDetails,
    shown: List<TrainingExercise>,
    actions: LibraryActions,
    modifier: Modifier,
    onOpenFilters: (() -> Unit)?,
    wideRows: Boolean,
    // Lying down on a phone: the search is the list's first row and scrolls away with it.
    searchInList: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val filtering = state.filters.isNotEmpty()
    val search: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = if (searchInList) 0.dp else 16.dp)) {
            Row(
                Modifier.padding(vertical = if (searchInList) 8.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchField(state.query, actions.onQueryChange, Modifier.weight(1f))
                onOpenFilters?.let { FiltersButton(state.filters.size, it) }
            }
            // Always there, so the list doesn't move when a filter goes on or off.
            ActiveFilters(filtering, shown.size, state.library.size, wideRows, actions)
        }
    }
    Column(modifier) {
        if (!searchInList) search()
        PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = ScreenPadding.Bottom),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Keyed, so the field keeps its focus as the rows under it change with the search.
                if (searchInList) item(key = "search") { search() }
                // The count over the filtered list takes the heading's place.
                if (!filtering) item {
                    StatsHeading(
                        stringResource(Res.string.label_section_count, stringResource(Res.string.label_library, session.ageGroup.name.uppercase()), state.library.size),
                    )
                }
                if (shown.isEmpty()) {
                    item {
                        if (filtering) NoFilterResults(actions.onClearFilters)
                        else Text(
                            if (state.query.isBlank()) stringResource(Res.string.msg_library_empty) else stringResource(Res.string.msg_library_no_match, state.query.trim()),
                            style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                }
                items(shown, key = { it.id }) { exercise -> LibraryRow(exercise, session, exercise.id in state.selected, wideRows, actions) }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(Res.string.label_search_exercises), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null, tint = DeepCarbon.copy(alpha = 0.45f)) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton(onClick = { onQueryChange("") }) {
                Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.cd_clear_search), tint = DeepCarbon.copy(alpha = 0.55f))
            }
        }),
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, disabledContainerColor = Color.White, focusedBorderColor = LocalClubPalette.current.accent, unfocusedBorderColor = CarbonGray.copy(alpha = 0.3f), focusedTextColor = DeepCarbon, unfocusedTextColor = DeepCarbon),
        modifier = modifier
    )
}

/** How many exercises the filters leave, and Clear: on the same line in a [wide] list. The filters themselves show on the Filters button. */
@Composable
private fun ActiveFilters(filtering: Boolean, shown: Int, total: Int, wide: Boolean, actions: LibraryActions) {
    val count: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            stringResource(Res.string.lib_count_of, shown, total), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText,
            modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    val clear: @Composable () -> Unit = {
        // Kept in its place with no filter on, so the row keeps its height.
        TextButton(onClick = actions.onClearFilters, enabled = filtering, modifier = Modifier.alpha(if (filtering) 1f else 0f)) {
            Text(stringResource(Res.string.filter_clear), color = LocalClubPalette.current.accent, fontWeight = FontWeight.Bold)
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (wide) {
            count(Modifier.padding(start = 8.dp))
            clear()
        }
    }
    if (!wide) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            count(Modifier.weight(1f))
            clear()
        }
    }
}

@Composable
private fun NoFilterResults(onClear: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(painterResource(Res.drawable.ic_filter), null, tint = DeepCarbon.copy(alpha = 0.35f), modifier = Modifier.size(44.dp))
        Text(stringResource(Res.string.lib_no_results), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepCarbon, textAlign = TextAlign.Center)
        Text(stringResource(Res.string.lib_no_results_help), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText, textAlign = TextAlign.Center)
        SecondaryButton(stringResource(Res.string.ef_clear_all), onClear, Modifier.padding(top = 6.dp).width(220.dp), neutral = true, height = 48.dp)
    }
}

/**
 * Each exercise is a white section; tapping it ticks it, and its thumbnail opens its details. Its minutes, uses
 * and first tags go under the name, the description only without tags; a [wide] row has room for all of them.
 */
@Composable
private fun LibraryRow(exercise: TrainingExercise, session: TrainingSessionDetails, selected: Boolean, wide: Boolean, actions: LibraryActions) {
    // Another sport's tags are kept but not shown.
    val tags = tagsInUse(listOf(exercise), session.sport).values.flatten()
    val minutes = exercise.durationMinutes?.let { stringResource(Res.string.ex_minutes, it) }
    val used = stringResource(Res.string.label_used_n, exercise.usedCount)
    SectionCard(
        onClick = { actions.onToggle(exercise.id) },
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        spacing = 6.dp,
        border = if (selected) BorderStroke(1.dp, LocalClubPalette.current.accent.copy(alpha = 0.6f)) else SectionBorder
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = { actions.onToggle(exercise.id) }, colors = CheckboxDefaults.colors(checkedColor = LocalClubPalette.current.accent, checkmarkColor = Color.White))
            val diagram = exercise.diagram
            if (diagram != null) {
                val view = stringResource(Res.string.cd_ex_view, exercise.name)
                ExerciseThumbnail(
                    diagram, session.sport,
                    Modifier.clickable(role = Role.Button) { actions.onOpen(exercise.id) }.semantics { contentDescription = view }
                )
            } else {
                NoDrawingTile()
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(exercise.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = DeepCarbon)
                if (!wide) Text(listOfNotNull(minutes, used).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
                if (wide || tags.isEmpty()) exercise.description?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText, maxLines = if (wide) 2 else 1, overflow = TextOverflow.Ellipsis)
                }
                if (wide && tags.isNotEmpty()) TagLine(tags, wide = true)
            }
            if (wide) {
                Column(Modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.End) {
                    minutes?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = DeepCarbon) }
                    Text(used, style = MaterialTheme.typography.labelSmall, color = StatsSecondaryText)
                }
            }
            if (session.canEdit) {
                IconButton(onClick = { actions.onEdit(exercise) }) {
                    Icon(painterResource(Res.drawable.ic_edit), stringResource(Res.string.cd_edit_exercise), tint = DeepCarbon.copy(alpha = 0.45f), modifier = Modifier.size(18.dp))
                }
            }
        }
        // Across the row's width, from where the thumbnail starts.
        if (!wide && tags.isNotEmpty()) TagLine(tags, wide = false, Modifier.padding(start = 48.dp, end = 8.dp))
    }
}

/** The first tags and "+n" for the rest: two on one line, or four in a [wide] row. */
@Composable
private fun TagLine(tags: List<ExerciseTag>, wide: Boolean, modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.cd_exercise_tags, tags.map { it.label() }.joinToString(", "))
    val shown = tags.take(if (wide) 4 else 2)
    val more = tags.size - shown.size
    val line = modifier.clearAndSetSemantics { contentDescription = description }
    if (wide) {
        FlowRow(line, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            shown.forEach { TagLabel(it.label()) }
            if (more > 0) MoreTags(more)
        }
    } else {
        Row(line, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // The first gives way when they don't both fit.
            shown.forEachIndexed { index, tag -> TagLabel(tag.label(), if (index == 0) Modifier.weight(1f, fill = false) else Modifier) }
            if (more > 0) MoreTags(more)
        }
    }
}

@Composable
private fun TagLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = DeepCarbon.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.widthIn(max = 150.dp).background(TagFill, CircleShape).padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun MoreTags(count: Int) {
    Text(
        "+$count", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = StatsSecondaryText, maxLines = 1,
        modifier = Modifier.border(1.dp, CarbonGray.copy(alpha = 0.18f), CircleShape).padding(horizontal = 7.dp, vertical = 4.dp)
    )
}

private val TagFill = Color(0xFFF1F4F1)

// ---- Previews ----

private val previewLibraryState = ExerciseLibraryUiState(
    loading = false,
    session = TrainingSessionDetails(
        session = TrainingSession("s1", "ag1", LocalDate(2026, 10, 15), LocalTime(18, 30), LocalTime(20, 0)),
        ageGroup = AgeGroup("ag1", "c1", "Sub-15", "s1", 2012, 2012),
        clubName = "CD Ribamar", season = previewSeason, poolSize = 18, canEdit = true, canRate = true
    ),
    library = listOf(
        TrainingExercise("e1", "ag1", "Rondo 4v1", "Possession in a 10×10 square, two-touch", 15, usedCount = 14, diagram = previewDrawing(), tags = listOf("ATTACKING_ORGANISATION", "BUILD_UP", "PASSING", "RECEIVING", "MEDIUM")),
        TrainingExercise("e2", "ag1", "Possession 6v3", "Three zones, switch the play", 15, usedCount = 11, tags = listOf("PASSING", "POSSESSION")),
        TrainingExercise("e3", "ag1", "Box to box sprints", "Recovery runs, 6 reps", 8, usedCount = 3)
    ),
    selected = listOf("e2")
)

@Composable
private fun LibraryPreview(state: ExerciseLibraryUiState) {
    SquadcallTheme { ExerciseLibraryContent(state, {}, {}, {}, LibraryActions(), {}) }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseLibraryPreview() = LibraryPreview(previewLibraryState)

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseLibraryFilteredPreview() = LibraryPreview(previewLibraryState.copy(filters = setOf(ExerciseTag.BUILD_UP, ExerciseTag.PASSING)))

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseLibraryNoResultsPreview() = LibraryPreview(previewLibraryState.copy(filters = setOf(ExerciseTag.BUILD_UP, ExerciseTag.HARD), selected = emptyList()))

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseLibraryNoTagsPreview() = LibraryPreview(previewLibraryState.copy(library = previewLibraryState.library.map { it.copy(tags = emptyList()) }))

@Preview(widthDp = 900, heightDp = 480)
@Composable
private fun ExerciseLibraryLandscapePreview() = LibraryPreview(previewLibraryState)

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun ExerciseLibraryWidePreview() = LibraryPreview(previewLibraryState.copy(filters = setOf(ExerciseTag.PASSING)))
