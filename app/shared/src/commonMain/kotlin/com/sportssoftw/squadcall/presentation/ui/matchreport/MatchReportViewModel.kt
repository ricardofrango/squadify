package com.sportssoftw.squadcall.presentation.ui.matchreport

import com.sportssoftw.squadcall.presentation.ui.matchdetails.CallUpSort
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.usecase.GetMatchReportUseCase
import com.sportssoftw.squadcall.domain.usecase.SaveMatchReportUseCase
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.presentation.errorMessage
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.msg_report_load_failed_title
import squadcall.app.shared.generated.resources.msg_report_save_failed
import squadcall.app.shared.generated.resources.player_error_save

class MatchReportViewModel(
    private val getMatchReportUseCase: GetMatchReportUseCase,
    private val saveMatchReportUseCase: SaveMatchReportUseCase,
    private val opponentPlayers: OpponentPlayerRepository,
    private val opponents: OpponentRepository
) : ViewModel() {

    private val _state = MutableStateFlow<MatchReportUiState>(MatchReportUiState.Loading)
    val state: StateFlow<MatchReportUiState> = _state.asStateFlow()

    private var matchId: String = ""

    // Flips to true on the first successful save of this visit, so the screen can tell Match Details /
    // Home to reload straight away -- not only on the way out, since system back can leave without it.
    private val _savedSomething = MutableStateFlow(false)
    val savedSomething: StateFlow<Boolean> = _savedSomething.asStateFlow()

    fun load(matchId: String, startEditing: Boolean, force: Boolean = false) {
        this.matchId = matchId
        if (!force && _state.value is MatchReportUiState.Idle) return
        viewModelScope.launch {
            _state.update { MatchReportUiState.Loading }
            try {
                val details = getMatchReportUseCase(matchId)
                val ratings = details.playerStats.associate { it.player.id to it.stats.rating }
                val editing = startEditing && details.canEdit
                val anyUnrated = details.playerStats.any { it.stats.rating == null }
                _state.update {
                    MatchReportUiState.Idle(
                        details = details,
                        editing = editing,
                        originalFields = ReportFields.from(details.report, details.match.startingFormation),
                        fields = ReportFields.from(details.report, details.match.startingFormation),
                        originalRatings = ratings,
                        ratings = ratings,
                        // Design 24e: the editor opens on Players while anyone is unrated, otherwise Team.
                        // Reading opens on Players, the team's ranking first (the developer, 2026-11-05).
                        tab = if (details.playerStats.isNotEmpty() && (anyUnrated || !editing)) ReportTab.PLAYERS else ReportTab.TEAM
                    )
                }
                // The opponent's logo for the player sheet's header; the report shows without it if this fails.
                val opponent = runCatching { opponents.getOpponentDetails(details.match.opponentId).opponent }.getOrNull()
                updateIdle { it.copy(opponent = opponent) }
            } catch (e: Exception) {
                if (e is ApiException && e.statusCode == HttpStatusCode.Forbidden.value) {
                    _state.update { MatchReportUiState.NoPermission }
                } else {
                    _state.update { MatchReportUiState.Error(errorMessage(e, Res.string.msg_report_load_failed_title)) }
                }
            }
        }
    }

    fun onStartEditing() = updateIdle { if (it.details.canEdit) it.copy(editing = true, openRatingFor = null) else it }

    fun onTabSelected(tab: ReportTab) = updateIdle { it.copy(tab = tab, openRatingFor = null) }

    fun onFieldsChanged(transform: (ReportFields) -> ReportFields) = updateIdle { it.copy(fields = transform(it.fields)) }

    fun onReadSortSelected(sort: ReportPlayerSort) = updateIdle { it.copy(readSort = sort) }

    fun onRatingSortSelected(sort: CallUpSort) = updateIdle { it.copy(ratingSort = sort) }

    /** Tapping a player's rating button opens their grid, or closes it if it's already open. */
    fun onToggleRating(playerId: String) =
        updateIdle { it.copy(openRatingFor = if (it.openRatingFor == playerId) null else playerId) }

    /** Picking a value saves it locally and opens the next unrated player (wrapping), or closes. */
    fun onRate(playerId: String, rating: Int) = updateIdle { state ->
        val ratings = state.ratings + (playerId to rating)
        state.copy(
            ratings = ratings,
            openRatingFor = nextUnrated(state.players.map { it.player.id }, ratings, playerId)
        )
    }

    /** "Clear" empties the rating and doesn't advance. */
    fun onClearRating(playerId: String) = updateIdle { it.copy(ratings = it.ratings + (playerId to null)) }

    /** "Rate next": jump to the first unrated player. */
    fun onRateNext() = updateIdle { state ->
        state.copy(tab = ReportTab.PLAYERS, openRatingFor = nextUnrated(state.players.map { it.player.id }, state.ratings, null))
    }

    fun onToastShown() = updateIdle { it.copy(toast = null, saveErrorMessage = null) }

    fun onSave(action: SaveAction) {
        val current = _state.value as? MatchReportUiState.Idle ?: return
        if (current.saving != null) return
        val wasCompleted = current.isCompleted
        _state.update { current.copy(saving = action, openRatingFor = null) }
        viewModelScope.launch {
            try {
                val saved = saveMatchReportUseCase(matchId, current.toRequest(complete = action == SaveAction.COMPLETE))
                _savedSomething.value = true
                updateIdle { state ->
                    state.copy(
                        details = state.details.copy(
                            report = saved,
                            playerStats = state.details.playerStats.map { row ->
                                row.copy(stats = row.stats.copy(rating = state.ratings[row.player.id]))
                            }
                        ),
                        // The server trims text and turns blanks into nulls -- adopt its version.
                        originalFields = ReportFields.from(saved, state.details.match.startingFormation),
                        fields = ReportFields.from(saved, state.details.match.startingFormation),
                        originalRatings = state.ratings,
                        saving = null,
                        failedAction = null,
                        toast = when {
                            action == SaveAction.DRAFT -> ReportToast.DRAFT_SAVED
                            wasCompleted -> ReportToast.REPORT_UPDATED
                            else -> ReportToast.REPORT_COMPLETED
                        }
                    )
                }
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_report_save_failed)
                updateIdle { it.copy(saving = null, failedAction = action, saveErrorMessage = message) }
            }
        }
    }

    // ---- The game's opponent players (add, edit, and take off this game) ----

    private var suggestionsJob: Job? = null
    private var removeJob: Job? = null

    /** Opens the add sheet: the opponent's saved players first, then the form for a new one. */
    fun openAddPlayer() {
        val current = idle() ?: return
        if (!current.details.canEdit) return
        updateIdle { it.copy(playerSheet = OpponentPlayerSheet()) }
        loadSuggestions("")
    }

    /** Opens the edit sheet for one of the game's players: the form only, pre-filled. */
    fun openEditPlayer(summary: OpponentPlayerSummary) {
        val current = idle() ?: return
        if (!current.details.canEdit) return
        updateIdle { it.copy(playerSheet = OpponentPlayerSheet(editing = summary.player, form = PlayerForm.from(summary.player))) }
    }

    fun closePlayerSheet() = updateIdle { it.copy(playerSheet = null) }

    /** Adding: the pick step's "Novo jogador" row opens the form for a new player. */
    fun onOpenNewPlayerForm() = updateSheet { it.copy(formOpen = true, error = null) }

    /** Adding: the form's back arrow or Cancelar returns to the saved-players list. */
    fun onBackToPicker() = updateSheet { it.copy(formOpen = false, error = null) }

    /** Search by number or name; the list follows each change, and an older search's answer is dropped. */
    fun onPlayerSearchChanged(query: String) {
        updateSheet { it.copy(query = query, error = null) }
        loadSuggestions(query.trim())
    }

    fun onPlayerFormChanged(transform: (PlayerForm) -> PlayerForm) = updateSheet { it.copy(form = transform(it.form), error = null) }

    /** Tapping a saved player adds it to this game: the sheet stays open, its "+" spins, then it shows as in the game. */
    fun onLinkSavedPlayer(playerId: String) {
        val current = idle() ?: return
        val sheet = current.playerSheet ?: return
        if (!current.details.canEdit || sheet.saving || sheet.linkingId != null) return
        updateSheet { it.copy(linkingId = playerId, error = null) }
        viewModelScope.launch {
            try {
                val summary = opponentPlayers.linkToMatch(matchId, LinkOpponentPlayerRequest(opponentPlayerId = playerId))
                updateIdle { state ->
                    state.copy(
                        details = state.details.copy(opponentPlayers = state.details.opponentPlayers.withLinked(summary)),
                        playerSheet = state.playerSheet?.copy(linkingId = null)
                    )
                }
            } catch (e: Exception) {
                updateSheet { it.copy(linkingId = null, error = SheetError.FAILED) }
            }
        }
    }

    /** Saves the form: a new player is added to this game, an edited one is changed everywhere it appears. */
    fun onSavePlayerForm() {
        val current = idle() ?: return
        val sheet = current.playerSheet ?: return
        if (!current.details.canEdit || sheet.saving) return
        val input = when (val result = sheet.form.toInput(currentYear())) {
            is PlayerFormResult.Invalid -> return updateSheet { it.copy(error = result.error) }
            is PlayerFormResult.Valid -> result.input
        }
        updateSheet { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val editing = sheet.editing
                if (editing == null) {
                    val summary = opponentPlayers.linkToMatch(matchId, LinkOpponentPlayerRequest(player = input))
                    // A new player goes into the game and the sheet goes back to the list, with it marked as in the game.
                    updateIdle { state ->
                        state.copy(
                            details = state.details.copy(opponentPlayers = state.details.opponentPlayers.withLinked(summary)),
                            playerSheet = state.playerSheet?.copy(formOpen = false, form = PlayerForm(), query = "", saving = false, error = null, linkingId = null)
                        )
                    }
                    loadSuggestions("")
                } else {
                    val updated = opponentPlayers.update(editing.id, input)
                    updateIdle { state ->
                        state.copy(
                            details = state.details.copy(opponentPlayers = state.details.opponentPlayers.replaced(updated)),
                            playerSheet = null
                        )
                    }
                }
            } catch (e: Exception) {
                failSheet()
            }
        }
    }

    /** Takes a player off this game only (the row's menu); the player stays on the opponent's list. */
    fun removePlayerFromGame(playerId: String) {
        val current = idle() ?: return
        if (!current.details.canEdit || removeJob?.isActive == true) return
        removeJob = viewModelScope.launch {
            try {
                opponentPlayers.unlinkFromMatch(matchId, playerId)
                updateIdle { state ->
                    state.copy(
                        details = state.details.copy(opponentPlayers = state.details.opponentPlayers.withoutPlayer(playerId))
                    )
                }
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.player_error_save)
                updateIdle { it.copy(saveErrorMessage = message) }
            }
        }
    }

    private fun loadSuggestions(query: String) {
        val opponentId = idle()?.details?.match?.opponentId ?: return
        suggestionsJob?.cancel()
        suggestionsJob = viewModelScope.launch {
            try {
                val found = opponentPlayers.suggestions(opponentId, matchId, query.ifEmpty { null })
                updateSheet { it.copy(suggestions = found) }
            } catch (e: Exception) {
                updateSheet { it.copy(error = SheetError.FAILED) }
            }
        }
    }

    private fun failSheet() = updateSheet { it.copy(saving = false, error = SheetError.FAILED) }

    private fun currentYear(): Int = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).year

    private fun idle(): MatchReportUiState.Idle? = _state.value as? MatchReportUiState.Idle

    private fun updateSheet(transform: (OpponentPlayerSheet) -> OpponentPlayerSheet) = updateIdle { state ->
        state.playerSheet?.let { state.copy(playerSheet = transform(it)) } ?: state
    }

    private fun updateIdle(transform: (MatchReportUiState.Idle) -> MatchReportUiState.Idle) {
        _state.update { (it as? MatchReportUiState.Idle)?.let(transform) ?: it }
    }
}
