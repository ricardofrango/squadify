package com.sportssoftw.squadcall.presentation.ui.referencedplayers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.OpponentChoice
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.model.Paging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The filters on the list: a search on name or number, and three chips (opponent, position, birth year). */
data class ReferencedFilters(
    val query: String = "",
    val opponent: OpponentChoice? = null,
    val position: OpponentPlayerPosition? = null,
    val birthYear: Int? = null,
    /** "Rating above N": only players rated higher than this. */
    val ratingAbove: Int? = null
) {
    val active: Boolean get() = opponent != null || position != null || birthYear != null || ratingAbove != null
}

sealed class ReferencedPlayersUiState {
    data object Loading : ReferencedPlayersUiState()
    data object Error : ReferencedPlayersUiState()

    /** [players] are the pages loaded so far, for [searched] (the filters the results are for). */
    data class Idle(
        val players: List<OpponentPlayerSummary>,
        val total: Int,
        val hasMore: Boolean,
        val searched: ReferencedFilters,
        val loadingMore: Boolean = false
    ) : ReferencedPlayersUiState()
}

/**
 * The club's referenced players (the design's "Jogadores" list, Adversários › Jogadores): every saved player
 * of the club's opponents, a page at a time, searched and filtered on the server.
 */
class ReferencedPlayersViewModel(
    private val repository: OpponentPlayerRepository
) : ViewModel() {

    private val _state = MutableStateFlow<ReferencedPlayersUiState>(ReferencedPlayersUiState.Loading)
    val state: StateFlow<ReferencedPlayersUiState> = _state.asStateFlow()

    // Kept outside the state, so the chips and the search stay as the user set them while a load runs.
    private val _filters = MutableStateFlow(ReferencedFilters())
    val filters: StateFlow<ReferencedFilters> = _filters.asStateFlow()

    // The choices for the chips, from the server: only the opponents, positions and years the club's players have.
    private val _options = MutableStateFlow(EMPTY_OPTIONS)
    val options: StateFlow<OpponentPlayerFilterOptions> = _options.asStateFlow()

    private var clubId: String? = null
    private var job: Job? = null

    /** The first load for [clubId]; a second call is a no-op unless [force] (returning from a player's screen does not reload). */
    fun load(clubId: String, force: Boolean = false) {
        if (!force && this.clubId == clubId && _state.value is ReferencedPlayersUiState.Idle) return
        this.clubId = clubId
        if (_state.value !is ReferencedPlayersUiState.Idle) _state.value = ReferencedPlayersUiState.Loading
        reload()
        viewModelScope.launch {
            _options.value = try {
                repository.filterOptions(clubId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No choices means the chips stay hidden; the list itself still works.
                EMPTY_OPTIONS
            }
        }
    }

    fun retry() {
        clubId?.let { load(it, force = true) }
    }

    /** Typing in the search: the results follow after a short pause. */
    fun onQueryChange(query: String) {
        _filters.update { it.copy(query = query) }
        reload(debounce = true)
    }

    fun setOpponent(opponent: OpponentChoice?) {
        _filters.update { it.copy(opponent = opponent) }
        reload()
    }

    fun setPosition(position: OpponentPlayerPosition?) {
        _filters.update { it.copy(position = position) }
        reload()
    }

    fun setBirthYear(year: Int?) {
        _filters.update { it.copy(birthYear = year) }
        reload()
    }

    fun setRatingAbove(rating: Int?) {
        _filters.update { it.copy(ratingAbove = rating) }
        reload()
    }

    fun clearFilters() {
        _filters.update { ReferencedFilters(query = it.query) }
        reload()
    }

    /** The next page, as the list nears its end. */
    fun loadMore() {
        val current = _state.value as? ReferencedPlayersUiState.Idle ?: return
        val clubId = clubId ?: return
        if (!current.hasMore || current.loadingMore || job?.isActive == true) return
        job = viewModelScope.launch {
            _state.value = current.copy(loadingMore = true)
            try {
                val page = fetch(clubId, current.searched, current.players.size, Paging.PAGE_SIZE)
                val players = (current.players + page.players).distinctBy { it.player.id }
                _state.value = current.copy(players = players, total = page.total, hasMore = players.size < page.total, loadingMore = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Scrolling back to the end tries again.
                _state.value = current.copy(loadingMore = false)
            }
        }
    }

    /** The first page for the current filters, replacing the list. [debounce] waits for the typing to pause. */
    private fun reload(debounce: Boolean = false) {
        val clubId = clubId ?: return
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(SEARCH_DEBOUNCE_MS)
            val searched = _filters.value
            try {
                val page = fetch(clubId, searched, 0, Paging.PAGE_SIZE)
                _state.value = ReferencedPlayersUiState.Idle(
                    players = page.players,
                    total = page.total,
                    hasMore = page.players.size < page.total,
                    searched = searched
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed search keeps the list on screen; only the first load shows the error.
                if (_state.value !is ReferencedPlayersUiState.Idle) _state.value = ReferencedPlayersUiState.Error
            }
        }
    }

    private suspend fun fetch(clubId: String, filters: ReferencedFilters, offset: Int, limit: Int) = repository.page(
        clubId = clubId,
        opponentId = filters.opponent?.id,
        position = filters.position,
        birthYear = filters.birthYear,
        ratingAbove = filters.ratingAbove,
        query = filters.query.trim(),
        offset = offset,
        limit = limit
    )

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        val EMPTY_OPTIONS = OpponentPlayerFilterOptions(opponents = emptyList(), positions = emptyList(), birthYears = emptyList())
    }
}
