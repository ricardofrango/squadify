package com.sportssoftw.squadcall.presentation.ui.training

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.exerciseTagsFor
import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.PlayPauseButton
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.SectionBorder
import com.sportssoftw.squadcall.presentation.ui.components.SectionCard
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.StatsHeading
import com.sportssoftw.squadcall.presentation.ui.components.StatsSecondaryText
import com.sportssoftw.squadcall.presentation.ui.components.StepDots
import com.sportssoftw.squadcall.presentation.ui.components.isWide
import com.sportssoftw.squadcall.presentation.ui.components.readableWidth
import com.sportssoftw.squadcall.presentation.ui.theme.DeepCarbon
import com.sportssoftw.squadcall.presentation.ui.theme.DeepGreen
import com.sportssoftw.squadcall.presentation.ui.theme.PitchGreen
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import com.sportssoftw.squadcall.presentation.ui.theme.screenContentPadding
import com.sportssoftw.squadcall.presentation.ui.training.designer.ExerciseDiagramView
import com.sportssoftw.squadcall.presentation.ui.training.designer.boardDescription
import com.sportssoftw.squadcall.presentation.ui.training.designer.label
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_edit
import squadcall.app.shared.generated.resources.ed_ages_from_summary
import squadcall.app.shared.generated.resources.ed_ages_summary
import squadcall.app.shared.generated.resources.ed_ages_to_summary
import squadcall.app.shared.generated.resources.ed_classification
import squadcall.app.shared.generated.resources.ex_area
import squadcall.app.shared.generated.resources.ex_minutes
import squadcall.app.shared.generated.resources.ex_name_only
import squadcall.app.shared.generated.resources.ex_players
import squadcall.app.shared.generated.resources.ex_step_of
import squadcall.app.shared.generated.resources.ex_title
import squadcall.app.shared.generated.resources.ic_area
import squadcall.app.shared.generated.resources.ic_calendar
import squadcall.app.shared.generated.resources.ic_edit
import squadcall.app.shared.generated.resources.ic_formation
import squadcall.app.shared.generated.resources.ic_stat_minutes
import squadcall.app.shared.generated.resources.ic_teams
import squadcall.app.shared.generated.resources.label_exercise_description
import squadcall.app.shared.generated.resources.label_library_subtitle
import squadcall.app.shared.generated.resources.label_objectives
import squadcall.app.shared.generated.resources.msg_library_load_failed

private val TagTint = Color(0xFFE8F5E9)

/** What the drawing's card needs besides the pitch: its padding and the play row, with the screen's own padding. */
private val AroundPitch = 112.dp

/**
 * One exercise: its drawing, played step by step, then its details and its tags by group; what's empty isn't
 * shown. [onEdit] opens the designer, for whoever can manage training; [refresh] when it saved.
 */
@Composable
fun ExerciseDetailsScreen(
    sessionId: String,
    exerciseId: String,
    onNavigateBack: () -> Unit,
    onEdit: () -> Unit,
    refresh: Boolean = false,
    viewModel: ExerciseDetailsViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(sessionId, exerciseId) { viewModel.start(sessionId, exerciseId) }
        LaunchedEffect(refresh) { if (refresh) viewModel.start(sessionId, exerciseId, force = true) }
        ExerciseDetailsContent(
            state = state,
            onNavigateBack = onNavigateBack,
            onRetry = { viewModel.start(sessionId, exerciseId, force = true) },
            onEdit = onEdit,
            onTogglePlay = viewModel::togglePlay,
            onStep = viewModel::goToStep
        )
    }
}

@Composable
private fun ExerciseDetailsContent(
    state: ExerciseDetailsUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onTogglePlay: () -> Unit,
    onStep: (Int) -> Unit
) {
    val exercise = state.exercise
    Scaffold(
        contentWindowInsets = ScreenWindowInsets,
        containerColor = ScreenBackground,
        // The ad, fixed under the content.
        bottomBar = { AdBanner(alone = true) },
        topBar = {
            SquadcallTopBar(
                title = stringResource(Res.string.ex_title),
                subtitle = if (exercise != null) stringResource(Res.string.label_library_subtitle, state.ageGroupName) else null,
                onNavigateBack = onNavigateBack,
                actions = {
                    if (exercise != null && state.canEdit) {
                        TextButton(onClick = onEdit) {
                            Icon(painterResource(Res.drawable.ic_edit), null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.btn_edit), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            )
        }
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        if (exercise == null) {
            if (state.loadFailed) ErrorScreen(title = stringResource(Res.string.msg_library_load_failed), onRetry = onRetry, modifier = modifier)
            else Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PitchGreen) }
            return@Scaffold
        }
        BoxWithConstraints(modifier) {
            val diagram = exercise.diagram
            // Beside its details on a wide window, the drawing takes the height there is.
            val beside = isWide && diagram != null
            val pitchHeight = if (beside) (maxHeight - AroundPitch).coerceIn(200.dp, 560.dp) else 358.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).then(if (beside) Modifier.readableWidth(1104.dp) else Modifier.readableWidth()).screenContentPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val drawing: @Composable (Modifier) -> Unit = { cardModifier ->
                    if (diagram != null) DrawingSection(diagram, state, pitchHeight, onTogglePlay, onStep, cardModifier)
                }
                if (beside) {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        drawing(Modifier.weight(1f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { Details(exercise, state.sport, state.canEdit) }
                    }
                } else {
                    drawing(Modifier)
                    Details(exercise, state.sport, state.canEdit)
                }
            }
        }
    }
}

@Composable
private fun DrawingSection(
    diagram: ExerciseDiagram,
    state: ExerciseDetailsUiState,
    pitchHeight: Dp,
    onTogglePlay: () -> Unit,
    onStep: (Int) -> Unit,
    modifier: Modifier
) {
    val steps = diagram.steps.size
    val step = stepShown(diagram, state.step, state.playing)
    val description = boardDescription(state.sport, diagram, step)
    SectionCard(modifier, contentPadding = PaddingValues(12.dp), spacing = 10.dp) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ExerciseDiagramView(
                diagram, state.sport,
                Modifier.sizeIn(maxHeight = pitchHeight).semantics { contentDescription = description; role = Role.Image },
                step = state.step,
                playing = state.playing,
                showPaths = true
            )
        }
        // One step alone has nothing to play.
        if (steps > 1) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayPauseButton(playing = state.playing, onClick = onTogglePlay)
                StepDots(steps, step, onStep, Modifier.weight(1f))
                Text(stringResource(Res.string.ex_step_of, step + 1, steps), style = MaterialTheme.typography.bodySmall, color = StatsSecondaryText)
            }
        }
    }
}

/** The step to mark: the chosen one, or the one the animation is on, which starts at the first and takes a second for each. */
@Composable
private fun stepShown(diagram: ExerciseDiagram, chosen: Int, playing: Boolean): Int {
    if (!playing) return chosen
    val current by produceState(0, diagram) {
        val start = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { value = ((it - start) / 1000 % diagram.steps.size).toInt() }
    }
    return current
}

@Composable
private fun ColumnScope.Details(exercise: TrainingExercise, sport: SportType, canEdit: Boolean) {
    val facts = facts(exercise)
    // Another sport's tags are kept but not shown.
    val tags = exerciseTagsFor(sport).mapValues { (_, tags) -> tags.filter { it.name in exercise.tags } }.filterValues { it.isNotEmpty() }
    Text(exercise.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = DeepCarbon, modifier = Modifier.semantics { heading() })
    if (facts.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts.forEach { (icon, text) -> FactChip(icon, text) }
        }
    }
    exercise.description?.let { TextSection(stringResource(Res.string.label_exercise_description), it) }
    exercise.objectives?.let { TextSection(stringResource(Res.string.label_objectives), it) }
    if (tags.isNotEmpty()) TagsSection(tags)
    val nameOnly = exercise.diagram == null && facts.isEmpty() && exercise.description == null && exercise.objectives == null && tags.isEmpty()
    if (nameOnly && canEdit) Text(stringResource(Res.string.ex_name_only), style = MaterialTheme.typography.bodyMedium, color = StatsSecondaryText)
}

/** Minutes, players, space, format and ages: the ones filled in. */
@Composable
private fun facts(exercise: TrainingExercise): List<Pair<DrawableResource, String>> {
    val length = exercise.areaLengthM
    val width = exercise.areaWidthM
    val from = exercise.ageFrom
    val to = exercise.ageTo
    return listOfNotNull(
        exercise.durationMinutes?.let { Res.drawable.ic_stat_minutes to stringResource(Res.string.ex_minutes, it) },
        exercise.playersNeeded?.let { Res.drawable.ic_teams to pluralStringResource(Res.plurals.ex_players, it, it) },
        if (length != null && width != null) Res.drawable.ic_area to stringResource(Res.string.ex_area, length, width) else null,
        exercise.format?.let { Res.drawable.ic_formation to it },
        when {
            from != null && to != null -> stringResource(Res.string.ed_ages_summary, from.toString(), to.toString())
            from != null -> stringResource(Res.string.ed_ages_from_summary, from.toString())
            to != null -> stringResource(Res.string.ed_ages_to_summary, to.toString())
            else -> null
        }?.let { Res.drawable.ic_calendar to it }
    )
}

@Composable
private fun FactChip(icon: DrawableResource, text: String) {
    Surface(shape = CircleShape, color = Color.White, border = SectionBorder) {
        Row(
            Modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(painterResource(icon), null, tint = PitchGreen, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = DeepCarbon)
        }
    }
}

@Composable
private fun TextSection(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatsHeading(title, Modifier.semantics { heading() })
        Text(text, style = MaterialTheme.typography.bodyLarge, color = DeepCarbon)
    }
}

@Composable
private fun TagsSection(groups: Map<ExerciseTagGroup, List<ExerciseTag>>) {
    SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), spacing = 12.dp) {
        StatsHeading(stringResource(Res.string.ed_classification), Modifier.semantics { heading() })
        groups.forEach { (group, tags) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(group.label(), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = StatsSecondaryText)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { tag ->
                        Text(
                            tag.label(),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = DeepGreen,
                            modifier = Modifier.background(TagTint, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

// ---- Previews ----

private val previewExercise = TrainingExercise(
    "e1", "ag1", "Saída a três com pressão",
    description = "O GR sai a jogar com os centrais e o médio. Dois avançados pressionam.",
    durationMinutes = 20, objectives = "Sair a jogar sob pressão; apoios ao portador.",
    playersNeeded = 12, areaLengthM = 40, areaWidthM = 30, diagram = previewDrawing(), format = "GR+3v2", ageFrom = 10, ageTo = 12,
    tags = listOf("ATTACKING_ORGANISATION", "BUILD_UP", "HIGH_PRESS", "PASSING", "MEDIUM")
)

@Composable
private fun DetailsPreview(exercise: TrainingExercise, sport: SportType = SportType.FOOTBALL, canEdit: Boolean = true) {
    SquadcallTheme {
        ExerciseDetailsContent(
            ExerciseDetailsUiState(loading = false, exercise = exercise, sport = sport, ageGroupName = "Sub-12", canEdit = canEdit), {}, {}, {}, {}, {}
        )
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseDetailsPreview() = DetailsPreview(previewExercise)

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseDetailsFutsalHalfReadOnlyPreview() =
    DetailsPreview(previewExercise.copy(diagram = previewDrawing(DiagramPitch.HALF)), SportType.FUTSAL, canEdit = false)

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ExerciseDetailsNameOnlyPreview() = DetailsPreview(TrainingExercise("e2", "ag1", "Jogo 5×5 livre"))

@Preview(widthDp = 800, heightDp = 360)
@Composable
private fun ExerciseDetailsLandscapePreview() = DetailsPreview(previewExercise)

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun ExerciseDetailsWidePreview() = DetailsPreview(previewExercise)
