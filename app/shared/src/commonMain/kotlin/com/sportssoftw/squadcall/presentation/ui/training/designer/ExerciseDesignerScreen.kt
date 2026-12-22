package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.components.AdBanner
import com.sportssoftw.squadcall.presentation.ui.components.ConfirmDialog
import com.sportssoftw.squadcall.presentation.ui.components.ErrorScreen
import com.sportssoftw.squadcall.presentation.ui.components.ExpandedWidth
import com.sportssoftw.squadcall.presentation.ui.components.FormErrorLine
import com.sportssoftw.squadcall.presentation.ui.components.MediumWidth
import com.sportssoftw.squadcall.presentation.ui.components.PinnedBottomBar
import com.sportssoftw.squadcall.presentation.ui.components.PrimaryLoadingButton
import com.sportssoftw.squadcall.presentation.ui.components.ScreenWindowInsets
import com.sportssoftw.squadcall.presentation.ui.components.SquadcallTopBar
import com.sportssoftw.squadcall.presentation.ui.components.safeBottomPadding
import com.sportssoftw.squadcall.presentation.ui.components.shortWindow
import com.sportssoftw.squadcall.presentation.ui.theme.LocalClubPalette
import com.sportssoftw.squadcall.presentation.ui.theme.ScreenBackground
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallClubTheme
import com.sportssoftw.squadcall.presentation.ui.theme.SquadcallTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.btn_discard
import squadcall.app.shared.generated.resources.btn_keep_editing
import squadcall.app.shared.generated.resources.btn_save
import squadcall.app.shared.generated.resources.btn_saving_changes
import squadcall.app.shared.generated.resources.cd_undo
import squadcall.app.shared.generated.resources.ed_continue
import squadcall.app.shared.generated.resources.ed_discard_body
import squadcall.app.shared.generated.resources.ed_step_board
import squadcall.app.shared.generated.resources.ed_step_details
import squadcall.app.shared.generated.resources.ic_undo
import squadcall.app.shared.generated.resources.label_library_subtitle
import squadcall.app.shared.generated.resources.msg_library_load_failed
import squadcall.app.shared.generated.resources.title_discard_changes
import squadcall.app.shared.generated.resources.title_edit_exercise
import squadcall.app.shared.generated.resources.title_new_exercise

/**
 * The exercise designer, in two steps: draw it on a pitch ([DesignerBoardPage], which can be skipped), then
 * its details ([DesignerDetailsPage]). [exerciseId] null makes a new one, added to the session. Back on the
 * details goes to the board; leaving with something unsaved asks first.
 */
@Composable
fun ExerciseDesignerScreen(
    sessionId: String,
    exerciseId: String?,
    onNavigateBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: ExerciseDesignerViewModel = koinViewModel()
) {
    SquadcallClubTheme {
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) { viewModel.done.collect { onSaved() } }
        LaunchedEffect(sessionId, exerciseId) { viewModel.start(sessionId, exerciseId) }
        ExerciseDesignerContent(
            state = state,
            onNavigateBack = onNavigateBack,
            onRetry = { viewModel.start(sessionId, exerciseId, force = true) },
            onBoard = viewModel::onBoard,
            onTogglePlay = viewModel::togglePlay,
            onNext = viewModel::next,
            onBackToBoard = viewModel::back,
            onFormChange = viewModel::onFormChange,
            onSave = viewModel::save
        )
    }
}

@Composable
private fun ExerciseDesignerContent(
    state: ExerciseDesignerUiState,
    onNavigateBack: () -> Unit,
    onRetry: () -> Unit,
    onBoard: ((DesignerBoard) -> DesignerBoard) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onBackToBoard: () -> Unit,
    onFormChange: (ExerciseForm) -> Unit,
    onSave: () -> Unit
) {
    val onDetails = state.page == DesignerPage.DETAILS
    var askDiscard by remember { mutableStateOf(false) }
    val back = {
        when {
            // It goes back by itself once saved.
            state.saving -> Unit
            onDetails -> onBackToBoard()
            state.hasChanges -> askDiscard = true
            else -> onNavigateBack()
        }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = onDetails || state.hasChanges || state.saving,
        onBackCompleted = back
    )
    val loaded = !state.loading && !state.loadFailed
    // Lying down on a phone (TECHNICAL_DECISIONS.md §11.8) there's no height for a bar: the button goes with the content.
    val short = shortWindow()
    val button: @Composable () -> Unit = {
        if (onDetails) {
            PrimaryLoadingButton(
                text = stringResource(Res.string.btn_save),
                submittingText = stringResource(Res.string.btn_saving_changes),
                isLoading = state.saving,
                enabled = state.canSave,
                onClick = onSave
            )
        } else {
            PrimaryLoadingButton(text = stringResource(Res.string.ed_continue), submittingText = "", isLoading = false, onClick = onNext)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panes = maxWidth >= ExpandedWidth || (short && maxWidth >= MediumWidth)
        val buttonInContent = short && (onDetails || panes)
        // Typing an item's label: the pitch needs the height the bar takes.
        val typingOnBoard = !onDetails && WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Scaffold(
            contentWindowInsets = ScreenWindowInsets,
            containerColor = ScreenBackground,
            topBar = {
                val step = stringResource(if (onDetails) Res.string.ed_step_details else Res.string.ed_step_board)
                SquadcallTopBar(
                    title = stringResource(if (state.editing != null) Res.string.title_edit_exercise else Res.string.title_new_exercise),
                    subtitle = if (panes && loaded) "$step · ${stringResource(Res.string.label_library_subtitle, state.ageGroupName)}" else step,
                    onNavigateBack = back,
                    height = if (short) 48.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                    actions = {
                        if (loaded && !onDetails) {
                            val canUndo = state.board.canUndo
                            // The selection goes too: a label being typed would otherwise keep its text.
                            IconButton(onClick = { onBoard { it.undo().select(null) } }, enabled = canUndo) {
                                Icon(painterResource(Res.drawable.ic_undo), stringResource(Res.string.cd_undo), tint = Color.White.copy(alpha = if (canUndo) 1f else 0.4f))
                            }
                        }
                        // Save (or Continue) in the bar, so the bottom keeps its height for the ad.
                        if (loaded && !buttonInContent) {
                            TextButton(
                                onClick = if (onDetails) onSave else onNext,
                                enabled = !state.saving && (!onDetails || state.canSave)
                            ) {
                                if (state.saving) {
                                    CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                } else {
                                    Text(stringResource(if (onDetails) Res.string.btn_save else Res.string.ed_continue), color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (loaded && !typingOnBoard) AdBanner(spaceId = state.clubId, alone = true)
            }
        ) { padding ->
            val modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).safeBottomPadding()
            when {
                state.loading -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = LocalClubPalette.current.accent) }
                state.loadFailed -> ErrorScreen(title = stringResource(Res.string.msg_library_load_failed), onRetry = onRetry, modifier = modifier)
                onDetails -> DesignerDetailsPage(
                    state, onFormChange, onEditDrawing = onBackToBoard, modifier = modifier,
                    footer = if (buttonInContent) ({ Column { FormErrorLine(state.error); button() } }) else if (state.error != null) ({ FormErrorLine(state.error) }) else null
                )
                else -> DesignerBoardPage(state, panes, onBoard, onTogglePlay, modifier, action = if (buttonInContent) button else null)
            }
        }
    }
    if (askDiscard) {
        ConfirmDialog(
            title = stringResource(Res.string.title_discard_changes),
            body = stringResource(Res.string.ed_discard_body),
            onConfirm = { askDiscard = false; onNavigateBack() },
            onDismiss = { askDiscard = false },
            confirmLabel = stringResource(Res.string.btn_discard),
            dismissLabel = stringResource(Res.string.btn_keep_editing)
        )
    }
}

// ---- Previews ----

private val previewBoard = DesignerBoard.empty()
    .add(DiagramItemKind.GOAL, DiagramPosition(0.5f, 0.015f), id = "goal")
    .add(DiagramItemKind.GOALKEEPER, DiagramPosition(0.5f, 0.1f), id = "gk")
    .add(DiagramItemKind.CONE, DiagramPosition(0.3f, 0.5f), id = "cone")
    .add(DiagramItemKind.PLAYER, DiagramPosition(0.3f, 0.8f), id = "p7")
    .setLabel("p7", "7")
    .addStep()
    .move("p7", DiagramPosition(0.6f, 0.6f))

private val previewState = ExerciseDesignerUiState(loading = false, ageGroupName = "Sub-12", board = previewBoard.select("p7"))

private val previewDetails = previewState.copy(
    page = DesignerPage.DETAILS,
    form = ExerciseForm(name = "Saída a três com pressão", duration = "20", playersNeeded = "12", areaLength = "40", format = "GR+3v2", ageFrom = "10", tags = listOf("BUILD_UP", "PASSING"))
)

@Composable
private fun DesignerPreview(state: ExerciseDesignerUiState) {
    SquadcallTheme { ExerciseDesignerContent(state, {}, {}, {}, {}, {}, {}, {}, {}) }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun DesignerBoardPreview() = DesignerPreview(previewState)

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun DesignerEmptyFutsalHalfPreview() =
    DesignerPreview(previewState.copy(sport = SportType.FUTSAL, board = DesignerBoard.empty(DiagramPitch.HALF)))

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun DesignerBoardWidePreview() = DesignerPreview(previewState)

@Preview(widthDp = 800, heightDp = 360)
@Composable
private fun DesignerBoardLandscapePreview() = DesignerPreview(previewState)

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun DesignerDetailsPreview() = DesignerPreview(previewDetails)

@Preview(widthDp = 1280, heightDp = 800)
@Composable
private fun DesignerDetailsWidePreview() = DesignerPreview(previewDetails)
