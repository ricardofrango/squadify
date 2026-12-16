package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.domain.service.LiveFeedEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.AddMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.GetMatchDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.EditMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.MoveSubstitutionUseCase
import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.model.substitutionPairs
import com.sportssoftw.squadcall.presentation.ui.components.editFailureBody
import com.sportssoftw.squadcall.presentation.ui.components.editRefusalMessage
import com.sportssoftw.squadcall.presentation.ui.components.substitutionClashMessage
import com.sportssoftw.squadcall.domain.usecase.UpdateMatchUseCase
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import com.sportssoftw.squadcall.domain.usecase.GetMatchEventsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetMatchScoreUseCase
import com.sportssoftw.squadcall.domain.usecase.ObserveLiveMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.PauseMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.TakeOverLiveMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.ResumeMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.SetMatchMinuteUseCase
import com.sportssoftw.squadcall.domain.usecase.SetMatchLineupUseCase
import com.sportssoftw.squadcall.domain.usecase.StartMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateMatchStatusUseCase
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.estimateServerClockOffset
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.MatchLineup
import com.sportssoftw.squadcall.model.SetMatchLineupRequest
import com.sportssoftw.squadcall.presentation.errorMessage
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_not_allowed_body
import squadcall.app.shared.generated.resources.msg_failed_to_load_match
import squadcall.app.shared.generated.resources.msg_live_match_action_failed
import squadcall.app.shared.generated.resources.msg_live_match_remove_event_refused
import squadcall.app.shared.generated.resources.msg_live_match_remove_refused
import com.sportssoftw.squadcall.model.MatchEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.getString
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * Backs the whole live match console (LiveMatchScreen): pre-kickoff line-up picker, the live
 * squad/events tabs, and the full-time summary -- one [LiveMatchUiState.Idle] covers all of them,
 * branching on `details.match.status`.
 *
 * Every mutating action here updates local state from its own REST response immediately (so the
 * user driving the action never waits on the WebSocket), while [observeLiveMatchUseCase] is a second
 * listener that folds in changes made elsewhere (another coach's phone, the club office, the person
 * running the game while this phone only watches). The socket reopens itself when it drops (see
 * `keepConnected`), and each time it's back the match, events and score are reloaded, since whatever
 * was sent meanwhile was missed ([reloadAfterReconnect]); [LiveMatchUiState.Idle.reconnecting] shows
 * while it's down. The screen closes it while the app is in the background and reopens it on return
 * ([onBackground], [onForeground]). REST calls keep working regardless.
 *
 * Quick actions in a row stay in step (a de-sync seen in a real game, 2026-10-24: a swap made before
 * the previous one's reply came back started moving the wrong players):
 * - **Lineup saves go one at a time, in order.** Taps made while one is saving collapse into the
 *   latest arrangement, sent when it returns ([drainLineups]).
 * - **Our own echo can't roll the pitch back.** While a save is pending, a socket lineup that isn't
 *   the one we last sent is ignored ([desiredLineup], [awaitingEcho]).
 * - **Actions run one at a time and apply onto the latest state** ([runSubmitting]): each returns a
 *   change, not a snapshot, so a swap or socket update that landed meanwhile isn't wiped out. They
 *   also wait for pending lineup saves, so the server sees everything in the order it was done.
 * - **A refused save reloads the server's pitch**, rather than restoring an older copy over later taps.
 */
/**
 * What the live console can ask of its ViewModel -- an interface so the console's layout can be
 * previewed with a stand-in that does nothing.
 */
interface LiveMatchActions {
    /** How far the device's clock is from the server's; the running clock counts with it. */
    val clockOffset: StateFlow<Duration>
    /** Dismisses the error popup: the server's refusal is gone once the user has read it. */
    fun clearError()
    fun onDeleteEvent(eventId: String)
    fun onDeleteSubstitution(outEventId: String, inEventId: String)
    /** Moves a logged substitution's two records to [minute] of [period] (TECHNICAL_DECISIONS §97). */
    fun onMoveSubstitution(outEventId: String, inEventId: String, minute: Int, period: Int)
    /** Edits a logged goal or card in place (TECHNICAL_DECISIONS §101): only while the game is on, and only for whoever manages it. */
    fun onEditEvent(eventId: String, request: EditMatchEventRequest)
    fun onFullTime()
    fun onHalfTime()
    /** Kicks off with the players placed on the pitch, in its formation. */
    fun onKickOff(halfLengthMinutes: Int)
    /** Before kickoff: how many halves and how long each lasts, kept on the game (its details show it). */
    fun onSetDuration(halves: Int, minutes: Int)
    /**
     * Saves the pitch's formation and who stands in each position (slot -> player id). Before kickoff
     * [teamSize] changes how many a side the match is played; null keeps it.
     */
    fun onSetLineup(formation: String, slots: Map<Int, String>, teamSize: Int? = null)
    fun onSaveLineup(onSaved: () -> Unit)
    fun onLogEvent(type: EventType, playerId: String, minute: Int)
    fun onLogGoal(minute: Int, isOpponent: Boolean)
    // A side's corner, or the opponent's foul: no player (MatchTallies.kt).
    fun onLogTeamEvent(type: EventType, isOpponent: Boolean, minute: Int)
    fun onLogPlayerGoal(scorerId: String, assistPlayerId: String?, minute: Int)
    fun onPauseClock()
    fun onResumeClock()
    fun onResumeSecondHalf()
    fun onSetMinute(minute: Int)
    fun onSubstitute(outPlayerId: String, inPlayerId: String, minute: Int)
    /** Takes the game over from whoever manages it (MatchDetails.liveManagedByOther). */
    fun onTakeOver()
    fun onTabSelected(tab: LiveMatchTab)
    /** The Events tab's filter changed (kept with the game's state, TECHNICAL_DECISIONS §99). */
    fun onEventFilterChange(filter: EventFilter)
}

class LiveMatchViewModel(
    private val getMatchDetailsUseCase: GetMatchDetailsUseCase,
    private val getMatchEventsUseCase: GetMatchEventsUseCase,
    private val getMatchScoreUseCase: GetMatchScoreUseCase,
    private val startMatchUseCase: StartMatchUseCase,
    private val updateMatchStatusUseCase: UpdateMatchStatusUseCase,
    private val pauseMatchUseCase: PauseMatchUseCase,
    private val resumeMatchUseCase: ResumeMatchUseCase,
    private val setMatchMinuteUseCase: SetMatchMinuteUseCase,
    private val addMatchEventUseCase: AddMatchEventUseCase,
    private val deleteMatchEventUseCase: DeleteMatchEventUseCase,
    private val observeLiveMatchUseCase: ObserveLiveMatchUseCase,
    private val setMatchLineupUseCase: SetMatchLineupUseCase,
    private val takeOverLiveMatchUseCase: TakeOverLiveMatchUseCase,
    private val updateMatchUseCase: UpdateMatchUseCase,
    private val moveSubstitutionUseCase: MoveSubstitutionUseCase,
    private val editMatchEventUseCase: EditMatchEventUseCase
) : ViewModel(), LiveMatchActions {

    private val _state = MutableStateFlow<LiveMatchUiState>(LiveMatchUiState.Loading)
    val state: StateFlow<LiveMatchUiState> = _state.asStateFlow()

    private var matchId: String = ""
    // The live socket, while it's wanted (the game has started) and the app is in the foreground.
    private var feedJob: Job? = null
    private var wantsFeed = false
    // Set when the socket drops or the app goes to the background: the next Connected reloads.
    private var missedUpdates = false

    // The arrangement still to send, the running save loop, and the slots of the last one sent until
    // the socket echoes them back. All touched on the main thread only (viewModelScope).
    private var desiredLineup: MatchLineup? = null
    // A team size picked before kickoff, sent with the next lineup.
    private var desiredTeamSize: Int? = null
    private var lineupJob: Job? = null
    // The last lineup save was refused (Save then keeps the coach editing).
    private var lineupRefused = false
    private var awaitingEcho: Map<Int, String>? = null

    // One action at a time: two substitutions sent together could interleave their OUT and IN events
    // and be paired the wrong way round (see currentPitchSlots).
    private val submitMutex = Mutex()
    private var submitsInFlight = 0

    // How far the server's clock is ahead of this device's. Every match timestamp is the server's, so
    // the running clock counts with `now + clockOffset` -- otherwise a device a few seconds behind the
    // server shows the second half starting at 29:4x instead of 30:00. Re-measured on every fetch.
    private val _clockOffset = MutableStateFlow(Duration.ZERO)
    override val clockOffset: StateFlow<Duration> = _clockOffset.asStateFlow()

    /** The server's "now", as best this device can tell. */
    private fun serverNow() = Clock.System.now() + _clockOffset.value

    private suspend fun fetchDetails(): MatchDetails {
        val sent = Clock.System.now()
        val details = getMatchDetailsUseCase(matchId)
        details.serverNow?.let { _clockOffset.value = estimateServerClockOffset(it, sent, Clock.System.now()) }
        return details
    }

    fun load(matchId: String) {
        this.matchId = matchId
        // Loading the same game again (the screen came back after a rotation) keeps its tab and Events filter.
        val previous = (_state.value as? LiveMatchUiState.Idle)?.takeIf { it.details.match.id == matchId }
        viewModelScope.launch {
            _state.update { LiveMatchUiState.Loading }
            try {
                val details = fetchDetails()
                val started = details.match.status != MatchStatus.SCHEDULED
                val events = if (started) getMatchEventsUseCase(matchId) else emptyList()
                val score = if (started) getMatchScoreUseCase(matchId) else MatchScore(matchId, 0, 0)
                _state.update { LiveMatchUiState.Idle(details = details, events = events, score = score, selectedTab = previous?.selectedTab ?: LiveMatchTab.PITCH, eventFilter = previous?.eventFilter ?: EventFilter()) }
                subscribeToLiveUpdates()
            } catch (e: Exception) {
                _state.update { LiveMatchUiState.Error(getString(Res.string.msg_failed_to_load_match)) }
            }
        }
    }

    private fun subscribeToLiveUpdates() {
        wantsFeed = true
        if (feedJob?.isActive == true) return
        feedJob = viewModelScope.launch {
            observeLiveMatchUseCase(matchId).collect { event ->
                when (event) {
                    LiveFeedEvent.Connected -> {
                        setReconnecting(false)
                        if (missedUpdates) {
                            missedUpdates = false
                            reloadAfterReconnect()
                        }
                    }
                    LiveFeedEvent.Disconnected -> {
                        missedUpdates = true
                        setReconnecting(true)
                    }
                    // Not following live on the space's plan: whoever records still sees their own
                    // changes, which never wait on the socket.
                    LiveFeedEvent.NotInPlan -> setReconnecting(false)
                    is LiveFeedEvent.Update -> applyUpdate(event.value)
                }
            }
        }
    }

    private fun applyUpdate(update: LiveMatchUpdate) {
        // A lineup other than the one we last sent, while ours is pending or unechoed, is an
        // older echo: applying it would put the pitch back to a previous arrangement. The
        // socket delivers in order, so once ours comes back nothing older can follow.
        val lineupSlots = update.lineup?.slots
        val staleLineup = lineupSlots != null && (desiredLineup != null || (awaitingEcho != null && lineupSlots != awaitingEcho))
        if (lineupSlots != null && lineupSlots == awaitingEcho) awaitingEcho = null
        // Someone kicked off or took the game over: who may act depends on who's asking, so the
        // details come again (MatchDetails.liveManagedByOther).
        val managerChanged = update.match?.let { match ->
            (_state.value as? LiveMatchUiState.Idle)?.details?.match?.liveManagerUserId != match.liveManagerUserId
        } == true
        _state.update { state ->
            if (state !is LiveMatchUiState.Idle) return@update state
            var next = state.copy(score = update.score)
            update.deletedEventId?.let { id ->
                next = next.copy(events = next.events.filterNot { it.id == id })
            }
            // A new event, or one already shown at its new minute (a substitution moved on another phone):
            // one row per id, re-sorted.
            update.event?.let { event ->
                next = next.copy(events = (next.events.filterNot { it.id == event.id } + event).sortedBy { it.minute })
            }
            update.match?.let { match ->
                val formation = if (staleLineup) next.details.match.formation else match.formation
                next = next.copy(details = next.details.copy(match = match.copy(formation = formation)))
            }
            update.lineup?.takeIf { !staleLineup }?.let { lineup ->
                next = next.copy(details = next.details.withLineup(lineup, update.lineupSavedAt))
            }
            next
        }
        if (managerChanged) reloadAfterReconnect()
    }

    private fun setReconnecting(reconnecting: Boolean) =
        _state.update { (it as? LiveMatchUiState.Idle)?.copy(reconnecting = reconnecting) ?: it }

    /**
     * The match, events and score as the server has them, after the socket was down: what changed
     * meanwhile never reached this phone. Also when someone else kicks off or takes the game over. Waits for this phone's own actions and lineup saves, so it
     * never undoes one, and takes the server's pitch (which has them). A failure keeps what's shown.
     */
    private fun reloadAfterReconnect() {
        viewModelScope.launch {
            submitMutex.withLock {
                lineupJob?.join()
                if (desiredLineup != null) return@withLock
                try {
                    val details = fetchDetails()
                    val events = getMatchEventsUseCase(matchId)
                    val score = getMatchScoreUseCase(matchId)
                    // Our last lineup's echo may have been missed too; the server's pitch has it.
                    awaitingEcho = null
                    _state.update { (it as? LiveMatchUiState.Idle)?.copy(details = details, events = events, score = score) ?: it }
                } catch (e: Exception) {
                    // Still connected: later updates keep coming, and the next reconnect reloads again.
                }
            }
        }
    }

    /** The app went to the background: the socket closes, and what's missed is reloaded on return. */
    fun onBackground() {
        feedJob?.cancel()
        feedJob = null
        if (wantsFeed) missedUpdates = true
    }

    /** Back in the foreground: the socket reopens (and, once open, reloads what was missed). */
    fun onForeground() {
        if (wantsFeed) subscribeToLiveUpdates()
    }

    override fun onTabSelected(tab: LiveMatchTab) {
        _state.update { if (it is LiveMatchUiState.Idle) it.copy(selectedTab = tab) else it }
    }

    override fun onEventFilterChange(filter: EventFilter) {
        _state.update { if (it is LiveMatchUiState.Idle) it.copy(eventFilter = filter) else it }
    }

    override fun clearError() {
        _state.update { if (it is LiveMatchUiState.Idle) it.copy(error = null, editRefusal = null, editFailure = null) else it }
    }

    /**
     * Starts the game with the team shown. A refused kickoff reloads the pitch before the error shows:
     * the team may have changed on another phone (a call-up saved without a starter publishes nothing
     * live), and without the reload every retry would send the same team and be refused again. The
     * server's team, missing that player, puts the screen back to editing on its own.
     */
    override fun onSetDuration(halves: Int, minutes: Int) = runSubmitting { _ ->
        updateMatchUseCase(matchId, UpdateMatchRequest(halves = halves, halfLengthMinutes = minutes))
        val details = fetchDetails()
        ({ it.copy(details = details) })
    }

    override fun onKickOff(halfLengthMinutes: Int) = runSubmitting { current ->
        val lineup = current.details.storedLineup()
        try {
            startMatchUseCase(matchId, StartMatchRequest(lineup.slots.values.toList(), halfLengthMinutes, lineup.formation))
        } catch (e: Exception) {
            runCatching { fetchDetails() }.getOrNull()?.let { details ->
                _state.update { (it as? LiveMatchUiState.Idle)?.copy(details = details) ?: it }
            }
            throw e
        }
        val details = fetchDetails()
        subscribeToLiveUpdates()
        ({ it.copy(details = details, events = emptyList(), score = MatchScore(matchId, 0, 0)) })
    }

    // Refetched rather than patched locally: the server records where the first half ended
    // (firstHalfEndMinute, including stoppage time), which the half-time minutes totals need.
    override fun onHalfTime() = runSubmitting { _ ->
        updateMatchStatusUseCase(matchId, MatchStatus.HALF_TIME)
        withFetchedDetails()
    }

    override fun onResumeSecondHalf() = runSubmitting { _ ->
        updateMatchStatusUseCase(matchId, MatchStatus.LIVE)
        // Mirrors what the server just persisted (UpdateMatchStatusUseCase sets this on the same
        // HALF_TIME -> LIVE transition) so the running clock picks it up immediately rather than
        // waiting on a refetch or the WebSocket echo.
        val startedAt = serverNow()
        ({
            it.copy(details = it.details.copy(match = it.details.match.copy(status = MatchStatus.LIVE, secondHalfStartedAt = startedAt, pausedAt = null)))
        })
    }

    // Refetched for the full-time minute and the match report card the summary links to.
    override fun onFullTime() = runSubmitting { _ ->
        updateMatchStatusUseCase(matchId, MatchStatus.FINISHED)
        withFetchedDetails()
    }

    /**
     * Shown at once and saved in the background: placing players before kickoff is many quick taps,
     * which shouldn't wait on the network. Saves go one at a time; taps made meanwhile are sent as one,
     * the latest, when the save in flight returns. A refused save reloads the server's pitch.
     */
    override fun onSetLineup(formation: String, slots: Map<Int, String>, teamSize: Int?) {
        if (_state.value !is LiveMatchUiState.Idle) return
        val lineup = MatchLineup(formation, slots)
        _state.update {
            (it as? LiveMatchUiState.Idle)?.let { idle ->
                // During the game the arrangement already has every event this phone has: only later
                // ones apply on top (currentPitchSlots) until the server's own time comes back.
                val savedAt = if (idle.details.match.kickoffAt == null) null else idle.events.maxOfOrNull { e -> e.createdAt }
                val details = idle.details.withLineup(lineup, savedAt)
                idle.copy(details = if (teamSize != null) details.withTeamSize(teamSize) else details, error = null)
            } ?: it
        }
        desiredLineup = lineup
        // Kept until sent: a later tap's lineup is already for the new count.
        if (teamSize != null) desiredTeamSize = teamSize
        if (lineupJob?.isActive != true) lineupJob = viewModelScope.launch { drainLineups() }
    }

    /**
     * "Save starting team" before kickoff: every change is already sent as it's made, so this waits for
     * the last one to reach the server (runSubmitting runs after any pending lineup save) and then
     * [onSaved] -- the screen switches to its saved mode. A refused save keeps the coach editing with its
     * error, on the server's pitch.
     * (`current` isn't used: the refusal is [lineupRefused], since its message may not load.)
     */
    override fun onSaveLineup(onSaved: () -> Unit) = runSubmitting { _ ->
        // A second tap, with nothing more pending, saves the server's pitch.
        val refused = lineupRefused
        lineupRefused = false
        if (!refused) onSaved()
        return@runSubmitting { it }
    }

    private suspend fun drainLineups() {
        while (true) {
            val next = desiredLineup ?: return
            desiredLineup = null
            val teamSize = desiredTeamSize
            desiredTeamSize = null
            awaitingEcho = next.slots
            try {
                setMatchLineupUseCase(matchId, SetMatchLineupRequest(next.formation, next.slots, teamSize))
                lineupRefused = false
            } catch (e: Exception) {
                lineupRefused = true
                desiredLineup = null
                desiredTeamSize = null
                awaitingEcho = null
                // The pitch first, so the coach never keeps working on one the server doesn't have.
                runCatching { fetchDetails() }.getOrNull()?.let { details ->
                    _state.update { (it as? LiveMatchUiState.Idle)?.copy(details = details) ?: it }
                }
                val message = runCatching { errorMessage(e, Res.string.msg_live_match_action_failed) }.getOrNull()
                _state.update { (it as? LiveMatchUiState.Idle)?.copy(error = message) ?: it }
                return
            }
        }
    }

    /** The match as the server has it now, applied onto the latest state. */
    private suspend fun withFetchedDetails(): (LiveMatchUiState.Idle) -> LiveMatchUiState.Idle {
        val details = fetchDetails()
        return { it.copy(details = details) }
    }

    /**
     * Freezes the running clock for a mid-half stoppage -- distinct from [onHalfTime], which is a
     * proper status transition. Refetches rather than computing the new state locally: the server is
     * the sole authority on match time (both here and for [onResumeClock] below), so there's no local
     * clock-skew risk from trusting this device's own `now()` for either the pause instant or the
     * resume-time shift math (see PauseMatchUseCase/ResumeMatchUseCase).
     */
    override fun onPauseClock() = runSubmitting { _ ->
        pauseMatchUseCase(matchId)
        withFetchedDetails()
    }

    override fun onResumeClock() = runSubmitting { _ ->
        resumeMatchUseCase(matchId)
        withFetchedDetails()
    }

    /**
     * A manual correction to the running clock -- server-persisted (unlike the local-only "nudge on
     * top of the derived value" this replaced, which never reached the server, the club Matches list,
     * or any other device watching the same match). Refetches for the same reason as [onPauseClock]/
     * [onResumeClock]: the server computes the actual shift, this device's own clock is never trusted.
     */
    override fun onSetMinute(minute: Int) = runSubmitting { _ ->
        setMatchMinuteUseCase(matchId, minute)
        withFetchedDetails()
    }

    /** Our score box (unattributed) or the opponent's -- see LiveMatchScreen's score row. */
    override fun onLogGoal(minute: Int, isOpponent: Boolean) = addEvent(CreateMatchEventRequest(EventType.GOAL, minute, isOpponent = isOpponent))

    override fun onLogTeamEvent(type: EventType, isOpponent: Boolean, minute: Int) = addEvent(CreateMatchEventRequest(type, minute, isOpponent = isOpponent))

    override fun onLogEvent(type: EventType, playerId: String, minute: Int) = addEvent(CreateMatchEventRequest(type, minute, playerId = playerId))

    /** One of our players scored; [assistPlayerId] is optional. The server saves the goal and its assist
     * together, so the event list is refetched to pick up the assist alongside the goal. */
    override fun onLogPlayerGoal(scorerId: String, assistPlayerId: String?, minute: Int) = runSubmitting { _ ->
        val added = addMatchEventUseCase.withState(matchId, CreateMatchEventRequest(EventType.GOAL, minute, playerId = scorerId, assistPlayerId = assistPlayerId))
        ({ it.copy(events = added.events.sortedBy { e -> e.minute }, score = added.score) })
    }

    override fun onSubstitute(outPlayerId: String, inPlayerId: String, minute: Int) = runSubmitting { _ ->
        val outEvent = addMatchEventUseCase(matchId, CreateMatchEventRequest(EventType.SUBSTITUTION_OUT, minute, playerId = outPlayerId))
        val inEvent = addMatchEventUseCase(matchId, CreateMatchEventRequest(EventType.SUBSTITUTION_IN, minute, playerId = inPlayerId))
        ({ it.copy(events = it.events.with(outEvent, inEvent)) })
    }

    // Refetched: the details say who manages the game now, for this phone.
    override fun onTakeOver() = runSubmitting { _ ->
        takeOverLiveMatchUseCase(matchId)
        withFetchedDetails()
    }

    override fun onDeleteEvent(eventId: String) = runSubmitting { current ->
        val after = try {
            deleteMatchEventUseCase(matchId, eventId)
        } catch (e: ApiException) {
            return@runSubmitting removalRefusal(e, current, current.events.any { it.id == eventId && it.type in substitutionTypes })
        }
        // Deleting a goal also removes its linked assist on the server, and a substitution record its pair
        // -- drop them here too.
        ({
            val partner = substitutionPairs(it.events).firstNotNullOfOrNull { p ->
                when (eventId) { p.out.id -> p.into.id; p.into.id -> p.out.id; else -> null }
            }
            it.copy(events = it.events.filterNot { e -> e.id == eventId || e.id == partner || e.relatedEventId == eventId }, score = after.score)
        })
    }

    /**
     * Deletes both halves of a logged substitution together -- see LiveMatchScreen's paired row. One call: the
     * server removes the pair, or refuses (a later substitution needs it) and the rows stay, with the reason.
     */
    override fun onDeleteSubstitution(outEventId: String, inEventId: String) = runSubmitting { current ->
        val after = try {
            deleteMatchEventUseCase(matchId, outEventId)
        } catch (e: ApiException) {
            return@runSubmitting removalRefusal(e, current, true)
        }
        ({ it.copy(events = it.events.filterNot { e -> e.id == outEventId || e.id == inEventId }, score = after.score) })
    }

    private val substitutionTypes = setOf(EventType.SUBSTITUTION_OUT, EventType.SUBSTITUTION_IN)

    /** The server's refusal of a removal (SUB_001) as the error line, prefixed so it reads as the removal being refused; anything else is rethrown. */
    private suspend fun removalRefusal(e: ApiException, current: LiveMatchUiState.Idle, isSubstitution: Boolean): (LiveMatchUiState.Idle) -> LiveMatchUiState.Idle {
        val clash = e.substitutionClash ?: throw e
        val players = current.details.callUps.associate { it.callUp.playerId to it.player }
        val reason = substitutionClashMessage(clash) { id -> players[id]?.let { "${it.firstName} ${it.lastName}" } ?: "-" }
        val message = getString(if (isSubstitution) Res.string.msg_live_match_remove_refused else Res.string.msg_live_match_remove_event_refused, reason)
        return { it.copy(error = message) }
    }

    /**
     * Moves a substitution to another minute (and half): the answer brings the events and the score. A move
     * the server refuses keeps the rows as they are and shows why (the shared rule's clash), as the error line.
     */
    override fun onMoveSubstitution(outEventId: String, inEventId: String, minute: Int, period: Int) = runSubmitting { current ->
        val moved = try {
            moveSubstitutionUseCase(matchId, MoveSubstitutionRequest(outEventId, inEventId, minute, period))
        } catch (e: ApiException) {
            val clash = e.substitutionClash ?: throw e
            val players = current.details.callUps.associate { it.callUp.playerId to it.player }
            val message = substitutionClashMessage(clash) { id -> players[id]?.let { "${it.firstName} ${it.lastName}" } ?: "-" }
            return@runSubmitting { it.copy(error = message) }
        }
        ({ it.copy(events = moved.events.sortedBy { e -> e.minute }, score = moved.score) })
    }

    /**
     * Edits a goal or card: the answer brings the events (the goal's assist rewritten, created or removed with it) and the
     * score. A refusal by the server's rule keeps the rows and shows why in the edit sheet ([LiveMatchUiState.Idle.editRefusal]);
     * any other failure is its own popup ([LiveMatchUiState.Idle.editFailure]) after the game is read again, since the save may have gone through. Not while the game isn't on (half time included), nor for a
     * phone that doesn't manage it.
     */
    override fun onEditEvent(eventId: String, request: EditMatchEventRequest) = runSubmitting { current ->
        val details = current.details
        val on = details.match.status == MatchStatus.LIVE || details.match.status == MatchStatus.HALF_TIME
        if (!on || !details.canManageLiveMatch || details.liveManagedByOther) {
            // Not sent: say so, so the sheet doesn't close as if it had saved.
            val message = getString(Res.string.edit_not_allowed_body)
            return@runSubmitting { s -> s.copy(editFailure = message) }
        }
        val edited = try {
            editMatchEventUseCase(matchId, eventId, request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val clash = (e as? ApiException)?.substitutionClash
            if (clash != null) {
                val players = details.callUps.associate { it.callUp.playerId to it.player }
                val message = editRefusalMessage(details.match, details.callUps.map { it.callUp }, current.events, eventId, request, clash) { id -> players[id]?.let { "${it.firstName} ${it.lastName}" } ?: "-" }
                return@runSubmitting { s -> s.copy(editRefusal = message) }
            }
            val body = getString(editFailureBody(e))
            // The save may have gone through before its answer was lost: read the game again, so the rows are the server's.
            val reloaded = try {
                getMatchEventsUseCase(matchId) to getMatchScoreUseCase(matchId)
            } catch (r: CancellationException) {
                throw r
            } catch (r: Exception) {
                null
            }
            return@runSubmitting { s ->
                val base = if (reloaded != null) s.copy(events = reloaded.first.sortedBy { it.minute }, score = reloaded.second) else s
                base.copy(editFailure = body)
            }
        }
        ({ it.copy(events = edited.events.sortedBy { e -> e.minute }, score = edited.score) })
    }

    private fun addEvent(request: CreateMatchEventRequest) = runSubmitting { _ ->
        val added = addMatchEventUseCase.withState(matchId, request)
        ({ it.copy(events = it.events.with(added.event), score = added.score) })
    }

    /** [added] in the event list once each (the socket may have brought them in already), by minute. */
    private fun List<MatchEvent>.with(vararg added: MatchEvent): List<MatchEvent> {
        val ids = added.map { it.id }.toSet()
        return (filterNot { it.id in ids } + added).sortedBy { it.minute }
    }

    /**
     * Runs one action. [block] gets the state as it is when the action's turn comes and does the network
     * calls; it returns a change to apply onto the state as it is when they finish -- not a snapshot,
     * which would wipe out a swap or socket update that landed in between. Actions run one at a time,
     * after any pending lineup save.
     */
    private fun runSubmitting(block: suspend (LiveMatchUiState.Idle) -> (LiveMatchUiState.Idle) -> LiveMatchUiState.Idle) {
        if (_state.value !is LiveMatchUiState.Idle) return
        submitsInFlight++
        _state.update { (it as? LiveMatchUiState.Idle)?.copy(isSubmitting = true, error = null, editRefusal = null, editFailure = null) ?: it }
        viewModelScope.launch {
            submitMutex.withLock {
                try {
                    lineupJob?.join()
                    val current = _state.value as? LiveMatchUiState.Idle ?: return@withLock
                    // block() makes real network calls (POST/DELETE) -- it must run exactly once. Calling
                    // it directly inside _state.update {} is wrong: update() is a compare-and-swap retry
                    // loop, and any concurrent write to _state (e.g. subscribeToLiveUpdates' WebSocket
                    // handler firing for this same call's own broadcast) makes it retry the lambda, which
                    // would re-run block() and re-send the request -- this is what caused one tap to fire a
                    // burst of duplicate POSTs. Run it once, then apply its change (pure, safe to retry).
                    val change = block(current)
                    _state.update { (it as? LiveMatchUiState.Idle)?.let(change) ?: it }
                } catch (e: Exception) {
                    val message = errorMessage(e, Res.string.msg_live_match_action_failed)
                    _state.update { (it as? LiveMatchUiState.Idle)?.copy(error = message) ?: it }
                } finally {
                    submitsInFlight--
                    _state.update { (it as? LiveMatchUiState.Idle)?.copy(isSubmitting = submitsInFlight > 0) ?: it }
                }
            }
        }
    }
}
