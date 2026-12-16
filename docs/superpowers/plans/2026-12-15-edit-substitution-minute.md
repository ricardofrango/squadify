# Edit a Substitution's Minute Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The coach can change the minute and half of a logged substitution, during the live game and after full time. An edit that would make the game impossible is refused, with the reason given.

**Architecture:**
- One pure rule in `common` (`checkSubstitutionMove`) replays the game before and after the move and refuses any clash the move creates. The servers and the app share it.
- The server action is `PATCH /v1/matches/{matchId}/substitutions` (`MoveSubstitutionUseCase`). It runs the rule inside the transaction, moves both events, rebuilds the stats after full time, and publishes on the live socket.
- One shared pairing function (`substitutionPairs`) replaces the three copies of the pairing code. The finished-match timeline replays by (half, minute, log order).

**Tech Stack:**
- Kotlin: the JVM `common` module, re-sourced into `:core` for the apps;
- Ktor and Koin for the servers;
- Compose Multiplatform for the app;
- JUnit with kotlin.test and mockk.

**Spec:** `docs/superpowers/specs/2026-12-15-edit-substitution-minute-design.md` (approved 2026-12-15)

## Global Constraints

- **Pair moves together:** the two records of a substitution always keep the same `minute` and `period`. No other record is ever changed by a move. That includes goals, cards, the goalkeeper on opponent goals (`goalkeeperPlayerId`) and `MatchLineupChange` rows.
- **Timeline order:** (half, minute, `createdAt`). The moved events keep their `createdAt`.
- **"On the pitch during minute M of half H":**
  - came on at or before (H, M), and had not gone off before (H, M);
  - starters are on from the start of half 1;
  - state carries over the break.
- **Clashes:**
  - Checked: the sub-order clashes, plus GOAL, OWN_GOAL, ASSIST, SHOT, SHOT_ON_GOAL and FOUL by one of our players who isn't on the pitch.
  - Never clashes: cards, saved arrangements and the recorded goalkeeper.
- **Minute bounds:** `matchHalves(match, liveMinute)`. During the live game, never past the running clock.
- **Who and when:**
  - Permission: `requireManageLiveMatch`. While LIVE or HALF_TIME, also `requireLiveManager`.
  - Only LIVE, HALF_TIME and FINISHED games (not `enteredAfterGame`) can be edited.
- **After full time** (`fullTimeMinute != null`): the stats lines are rebuilt.
  - Each player keeps their `started` and `rating` and gets the recalculated `minutesPlayed`.
  - A player who had no line gets `started` from the call-up and no rating.
- **Concurrency:** last save wins; the check runs inside the save's transaction.
- **Multiplatform:** code in `common/src/main` is compiled into the apps too (`:core` re-sources it), so it must use no `java.*` APIs.
- **App UI:** controls come from `app/shared/.../presentation/ui/components` (`PrimaryLoadingButton`, `SecondaryButton`, `ChoiceSegments`…). If the developer adds a Claude Design artboard for this sheet before Task 6, it takes precedence over the layout described here (AI_GUIDELINES).
- **Copy:** English and Portuguese strings in `composeResources/values` and `values-pt`. Never "onze".
- **Git:** branch `feature/edit-substitution-minute`, PR to `develop`. Never commit on `develop`. Commit trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Rulings made while planning (deviations from the spec's wording)

1. **`checkSubstitutionMove` takes no `lineupChanges`.** Once saved arrangements stopped being clashes (developer's option 1), the rule no longer reads them.
2. **Pairing also requires the same `period`** (`null == null`), not only the same minute. Otherwise a 46' substitution in half 1 and one at 46' in half 2 could cross-pair. An OUT and an IN logged together always share a period, so existing data pairs the same way.
3. **Match status is checked in the use case, not in the shared rule.** The rule is about timing; the app only offers the action in those states anyway.
4. **The answer is the existing `MatchEventsState`** (events and score), as `DELETE …/events?include=state` returns.
5. **Refusals use a new exception, `SubstitutionClashException`** (code `SUB_001`, HTTP 400). `ErrorResponse` and the app's `ApiException` each gain a nullable `substitutionClash` field. This is backward compatible.
6. **After the game, the edit is offered from the finished match's Events tab only.** Timeline entries carry no event ids; the Timeline tab shows the result. *(Spec said "events and timeline"; flagged to the developer.)*
7. **The sheet uses a minute stepper rather than a grid of minutes.** When the current minute is refused, its reason shows under it and Save is disabled. The spec allows this ("Minutes the shared rule refuses are shown disabled with the reason").

## Review Focus

1. **Old events with `period == null` in a two-half game:** they are placed by `createdAt` vs `secondHalfStartedAt`, the same way as `minutesFor`. Pinned in Task 1, `nullPeriodEventsFallBackToTheSecondHalfStart`.
2. **Moving a pair into a minute that already holds another substitution:** both pairs must still pair correctly afterwards. Pinned in Task 1, `aMovedPairStillPairsWhenAnotherSubstitutionSharesTheMinute`.
3. **Half boundaries:**
   - The first half's stored end minute (stoppage time) is allowed.
   - Half 2 starts at the half length.
   - The live clock minute itself is allowed, and +1 is refused.
   - At half time (no live minute), the first half ends at `firstHalfEndMinute`.

   Pinned in Task 1, tests 19, 20 and `atHalfTimeTheFirstHalfEndsAtItsStoredEnd`.
4. **Another device's move arriving on the live socket:** it must replace the two events by id and re-sort them, not duplicate them. Pinned in Task 6, `aMovedSubstitutionFromTheSocketReplacesTheOldRows`.
5. **A finished game with no stats saved** (`fullTimeMinute == null`): it is editable and nothing is rebuilt. Pinned in Task 3, `aFinishedGameWithoutStatsRebuildsNothing`.

---

## File Structure

| File | Responsibility |
|---|---|
| `common/src/main/kotlin/com/sportssoftw/squadcall/model/SubstitutionMove.kt` (new) | `SubstitutionPair`, `substitutionPairs`, the clash types, `checkSubstitutionMove`, `substitutionMoveOptions`, `MoveSubstitutionRequest` |
| `common/.../model/MatchTimeline.kt` | uses `substitutionPairs`; replays in (half, minute, createdAt) order; puts the replacement into the outgoing player's slot |
| `common/.../model/Formation.kt` | `currentPitchSlots` uses `substitutionPairs` (behaviour otherwise unchanged) |
| `common/.../model/ErrorResponse.kt` | `substitutionClash: SubstitutionClash? = null` |
| `server/core/.../exception/SquadcallException.kt` | `SubstitutionClashException` |
| `server/core/.../domain/usecase/MoveSubstitutionUseCase.kt` (new) | the server action |
| `server/web/.../SquadcallApi.kt` | StatusPages passes the clash into `ErrorResponse` |
| `server/web/.../presentation/routes/GameRoutes.kt` | `patch("/substitutions")` |
| `server/clubs/.../di/AppModule.kt`, `server/coach/.../di/CoachModule.kt` | register the use case |
| `app/shared/.../data/remote/HttpClientExtensions.kt` | `ApiException.substitutionClash` |
| `app/shared/.../domain/repository/MatchRepository.kt`, `data/remote/MatchRepositoryImpl.kt` | `moveSubstitution` |
| `app/shared/.../domain/usecase/MoveSubstitutionUseCase.kt` (new), `di/Koin.kt` | app use case |
| `app/shared/.../presentation/ui/components/SubstitutionMinuteSheet.kt` (new) | the sheet, plus `substitutionClashText` |
| `LiveMatchViewModel.kt`, `LiveMatchScreen.kt` | live entry point; `buildDisplayEvents` uses `substitutionPairs` |
| `MatchDetailsViewModel.kt`, `FinishedMatchBody.kt` | after-game entry point |
| `TECHNICAL_DECISIONS.md`, `PROCESS_FLOWS.md`, `REQUIREMENTS.md` | docs |

---

### Task 1: The shared rule (`SubstitutionMove.kt`)

**Files:**
- Create: `common/src/main/kotlin/com/sportssoftw/squadcall/model/SubstitutionMove.kt`
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/model/SubstitutionMoveTest.kt` (common's tests live here, like `MatchMinutesTest`)

**Interfaces:**
- Produces:
  ```kotlin
  data class SubstitutionPair(val out: MatchEvent, val into: MatchEvent)
  /** Our SUBSTITUTION_OUTs, each matched to the first unpaired SUBSTITUTION_IN (by createdAt) with the same minute and period. Outs taken by (minute, createdAt). */
  fun substitutionPairs(events: List<MatchEvent>): List<SubstitutionPair>

  @Serializable enum class SubstitutionClashKind {
      NOT_A_SUBSTITUTION, HALF_NOT_PLAYED, MINUTE_OUTSIDE_HALF,
      OUT_PLAYER_NOT_ON_PITCH, IN_PLAYER_ALREADY_ON_PITCH, IN_PLAYER_SENT_OFF, EVENT_PLAYER_NOT_ON_PITCH
  }
  /** [eventId]/[eventType]/[minute]/[period]: the record that can't happen (OUT/IN clashes: that substitution event;
   *  IN_PLAYER_SENT_OFF: the red card; EVENT_PLAYER_NOT_ON_PITCH: the goal, assist…). Null for the first three kinds. */
  @Serializable data class SubstitutionClash(
      val kind: SubstitutionClashKind, val playerId: String? = null, val eventId: String? = null,
      val eventType: EventType? = null, val minute: Int? = null, val period: Int? = null
  )
  sealed interface SubstitutionMoveCheck {
      data object Allowed : SubstitutionMoveCheck
      data class Refused(val clash: SubstitutionClash) : SubstitutionMoveCheck
  }
  fun checkSubstitutionMove(
      match: Match, callUps: List<MatchCallUp>, events: List<MatchEvent>,
      outEventId: String, inEventId: String, minute: Int, period: Int, liveMinute: Int? = null
  ): SubstitutionMoveCheck
  /** Every minute of [period]'s range (matchHalves) with its verdict, for the picker. Empty when the half isn't played. */
  fun substitutionMoveOptions(
      match: Match, callUps: List<MatchCallUp>, events: List<MatchEvent>,
      outEventId: String, inEventId: String, period: Int, liveMinute: Int? = null
  ): List<Pair<Int, SubstitutionMoveCheck>>
  @Serializable data class MoveSubstitutionRequest(val outEventId: String, val inEventId: String, val minute: Int, val period: Int)
  ```

**The algorithm** (the signatures don't determine it):
- **Order of the checks:**
  1. **Pair.** Both ids exist in `events`, are ours, are OUT and IN respectively, and `SubstitutionPair(out, in)` is one of `substitutionPairs(events)`. Otherwise `NOT_A_SUBSTITUTION`.
  2. **Half.** `period in 1..matchHalves(match, liveMinute).size`, else `HALF_NOT_PLAYED`.
  3. **Minute.** `minute in halves[period - 1]`, else `MINUTE_OUTSIDE_HALF`.
  4. **Clashes.**
     - Compute `clashes(events)` and `clashes(moved)`, where `moved` has both events copied with the new `minute` and `period`.
     - New clashes are the after-set minus the before-set, keyed by `(kind, playerId, eventId)`.
     - Refuse with the earliest new clash in timeline order; otherwise allow.
- **`clashes(events)`:**
  - **Half of each event:** if `matchHalves(...).size == 1`, half 1. Else `period` if set. Else 1 if `createdAt < secondHalfStartedAt` (or `secondHalfStartedAt` is null), otherwise 2.
  - **Replay:** walk our SUBSTITUTION_OUT, SUBSTITUTION_IN and RED_CARD events one at a time, ordered by (half, minute, createdAt). Start from the starters (`callUp.isStarting`) on the pitch.
    - **OUT:** if the player isn't on the pitch, record `OUT_PLAYER_NOT_ON_PITCH` (the OUT event). Otherwise close their spell at (half, minute).
    - **IN:**
      - If the player is sent off, record `IN_PLAYER_SENT_OFF` (the red card event).
      - Else, if the player is already on the pitch, record `IN_PLAYER_ALREADY_ON_PITCH` (the IN event).
      - Otherwise open a spell at (half, minute).
    - **RED_CARD:** close the spell if the player is on, and mark them sent off. A red card is never a clash itself.
  - **Player events:** for each of our GOAL, OWN_GOAL, ASSIST, SHOT, SHOT_ON_GOAL and FOUL events with a `playerId`, record `EVENT_PLAYER_NOT_ON_PITCH` when no spell covers it. A spell covers (h, m) when it starts at or before (h, m) and ends at or after (h, m), or never ends. Starters' first spell starts before (1, 0).

- [ ] **Step 1: Write the failing tests**

Fixture (copy as is):
```kotlin
private val t0 = Instant.fromEpochMilliseconds(0)
// 25' halves; the first half ended at 27' (stoppage), the second starts at 25' on the clock, full time 52'.
private val firstHalfLive = Match(id = "m", clubId = "c", teamId = "t", opponentId = "o", dateTime = t0,
    status = MatchStatus.LIVE, halfLengthMinutes = 25, kickoffAt = t0)
private val halfTime = firstHalfLive.copy(status = MatchStatus.HALF_TIME, firstHalfEndMinute = 27)
private val secondHalfLive = halfTime.copy(status = MatchStatus.LIVE, secondHalfStartedAt = t0 + 40.minutes)
private val finished = secondHalfLive.copy(status = MatchStatus.FINISHED, fullTimeMinute = 52)
private fun callUp(id: String, starting: Boolean) = MatchCallUp("cu-$id", "m", id, CallUpStatus.CALLED_UP, isStarting = starting)
// a and k start; b and c are on the bench.
private val callUps = listOf(callUp("a", true), callUp("k", true), callUp("b", false), callUp("c", false))
private var seq = 0
// Log order = the order the test creates events in.
private fun ev(type: EventType, player: String?, minute: Int, half: Int? = 1, opponent: Boolean = false) =
    MatchEvent("e${seq}", "m", type, minute, player, isOpponent = opponent, createdAt = t0 + (seq++).seconds, period = half)
private fun sub(out: String, into: String, minute: Int, half: Int? = 1) =
    SubstitutionPair(ev(EventType.SUBSTITUTION_OUT, out, minute, half), ev(EventType.SUBSTITUTION_IN, into, minute, half))
private fun List<SubstitutionPair>.flat() = flatMap { listOf(it.out, it.into) }
private fun check(events: List<MatchEvent>, s: SubstitutionPair, minute: Int, half: Int = 1, match: Match = finished, live: Int? = null) =
    checkSubstitutionMove(match, callUps, events, s.out.id, s.into.id, minute, half, live)
private fun refused(kind: SubstitutionClashKind, player: String? = null, eventId: String? = null) =
    { r: SubstitutionMoveCheck -> val c = (r as SubstitutionMoveCheck.Refused).clash
      assertEquals(kind, c.kind); player?.let { assertEquals(it, c.playerId) }; eventId?.let { assertEquals(it, c.eventId) } }
```

Tests (`s1`, `s2` are built in the order listed, which is their log order):

| # | Name | Setup | Call | Expect |
|---|---|---|---|---|
| 1 | `developersExampleSecondSubstitutionStillAfterTheFirstIsAllowed` | s1=sub(a,b,10), s2=sub(b,c,15) | check(.., s2, 11) | `Allowed` |
| 2 | `aLateLoggedSubstitutionMovesBackToItsRealMinute` | s=sub(a,b,20) | check(.., s, 12) | `Allowed` |
| 3 | `aSubstitutionCanShareTheMinuteThatBroughtThePlayerOn` | s1=sub(a,b,10), s2=sub(b,c,15) | check(.., s2, 10) | `Allowed`; and `playerMinutes(finished, callUps, moved)["b"]!!.minutes == 0` |
| 4 | `movesFromTheSecondHalfToTheFirst` | s=sub(a,b,30,half=2) | check(.., s, 20, half=1) | `Allowed` |
| 5 | `incomingScorerAtTheSameMinuteIsAllowed` | s=sub(a,b,10); ev(GOAL,b,15) | check(.., s, 15) | `Allowed` |
| 6 | `outgoingScorerAtTheSameMinuteIsAllowed` | s=sub(a,b,20); ev(GOAL,a,15) | check(.., s, 15) | `Allowed` |
| 7 | `aCardOnTheBenchDoesNotBlock` | s=sub(a,b,3); ev(YELLOW_CARD,b,5) (b now booked on the bench) | check(.., s, 12) | `Allowed` |
| 8 | `anOldClashTheMoveDidNotCauseDoesNotBlock` | ev(GOAL,c,5) (c never plays); s=sub(a,b,20) | check(.., s, 12) | `Allowed` |
| 9 | `rollingSubstitutionsMove` | s1=sub(a,b,10), s2=sub(b,a,20) | check(.., s2, 12) | `Allowed` |
| 10 | `developersExampleTooEarlyIsRefused` | s1=sub(a,b,10), s2=sub(b,c,15) | check(.., s2, 9) | `refused(OUT_PLAYER_NOT_ON_PITCH, "b", s2.out.id)`, clash.minute == 9 |
| 11 | `theFirstMovedPastTheSecondIsRefused` | same | check(.., s1, 16) | `refused(OUT_PLAYER_NOT_ON_PITCH, "b", s2.out.id)`, clash.minute == 15 |
| 12 | `incomingPlayersGoalBeforeHisNewEntryIsRefused` | s=sub(a,c,10); g=ev(GOAL,c,12) | check(.., s, 14) | `refused(EVENT_PLAYER_NOT_ON_PITCH, "c", g.id)`, eventType GOAL, minute 12 |
| 13 | `everyPlayerEventCountsNotOnlyGoals` | for type in ASSIST, OWN_GOAL, SHOT, SHOT_ON_GOAL, FOUL: as 12 with that type | | refused, eventType == type |
| 14 | `outgoingScorerAfterHisNewExitIsRefused` | s=sub(a,b,25); g=ev(GOAL,a,20) | check(.., s, 18) | `refused(EVENT_PLAYER_NOT_ON_PITCH, "a", g.id)` |
| 15 | `incomingPlayerSentOffBeforeHisNewEntryIsRefused` | s=sub(a,b,35,2); r=ev(RED_CARD,b,40,2) | check(.., s, 41, half=2) | `refused(IN_PLAYER_SENT_OFF, "b", r.id)` |
| 16 | `outgoingPlayerAlreadySentOffIsRefused` | s=sub(a,b,20); ev(RED_CARD,a,25) | check(.., s, 26) | `refused(OUT_PLAYER_NOT_ON_PITCH, "a", s.out.id)` |
| 17 | `theRecordedGoalkeeperIsNotAClash` | s=sub(k,b,25); opponent goal `ev(GOAL,null,20,opponent=true).copy(goalkeeperPlayerId="k")` | check(.., s, 18) | `Allowed` |
| 19 | `notPastTheLiveClock` | s=sub(a,b,29), match=firstHalfLive | live=30: minute 30 → `Allowed`; 31 → `refused(MINUTE_OUTSIDE_HALF)` |
| 20 | `onlyInsideItsHalf` | s=sub(a,b,10), finished | (27,1) and (25,2) and (52,2) `Allowed`; (28,1), (24,2), (53,2) `refused(MINUTE_OUTSIDE_HALF)` |
| 21 | `onlyAHalfThatWasPlayed` | s=sub(a,b,10) | halfTime: (26,2); `finished.copy(halves=1, secondHalfStartedAt=null, firstHalfEndMinute=null, fullTimeMinute=27)`: (5,2); finished: (5,0), (5,3) → all `refused(HALF_NOT_PLAYED)` |
| 22 | `idsThatAreNotAPairAreRefused` | s1=sub(a,b,10), s2=sub(k,c,20); lone `o=ev(SUBSTITUTION_OUT,a,30)` and `i=ev(SUBSTITUTION_IN,b,31)` | (s1.out, s2.into); (s1.out, s2.out); ("nope", s1.into); (o, i); an opponent-flagged copy of s1 | each `refused(NOT_A_SUBSTITUTION)` |
| 23 | `sameMinuteRunsInLogOrder` | s1=sub(a,b,10), s2=sub(b,c,12) → move s2 to 10: `Allowed`. Fresh list where s2'=sub(b,c,12) is logged **before** s1'=sub(a,b,10) → move s2' to 10 | | `refused(OUT_PLAYER_NOT_ON_PITCH, "b")` |
| 24 | `halfMattersMoreThanMinute` | s1=sub(a,b,27,1), s2=sub(b,c,30,2) | check(.., s2, 26, half=2) `Allowed` (26' of half 2 is after 27' of half 1); check(.., s2, 26, half=1) | `refused(OUT_PLAYER_NOT_ON_PITCH, "b")` |
| RF1 | `nullPeriodEventsFallBackToTheSecondHalfStart` | s1=sub(a,b,10,half=null) (createdAt < t0+40min); s2=sub(b,c,30,half=null) with both events' createdAt moved to `t0 + 50.minutes` (+1s for the IN) | check(.., s2, 26, half=2) `Allowed`; check(.., s2, 9, half=1) | `refused(OUT_PLAYER_NOT_ON_PITCH, "b")` |
| RF2 | `aMovedPairStillPairsWhenAnotherSubstitutionSharesTheMinute` | s1=sub(a,b,10), s2=sub(k,c,20) | check(.., s2, 10) `Allowed`; and `substitutionPairs(moved).map { it.out.id to it.into.id }` == `[s1.out.id to s1.into.id, s2.out.id to s2.into.id]` |
| RF3 | `atHalfTimeTheFirstHalfEndsAtItsStoredEnd` | s=sub(a,b,10), match=halfTime, live=null | (27,1) `Allowed`; (28,1) `refused(MINUTE_OUTSIDE_HALF)` |
| P1 | `pairsByMinuteAndHalfInLogOrder` | sub(a,b,46,1), sub(k,c,46,2) | `substitutionPairs` | two pairs, each with its own half's IN |
| P2 | `optionsListEveryMinuteOfTheHalfWithItsVerdict` | s1=sub(a,b,10), s2=sub(b,c,15) | `substitutionMoveOptions(finished, …, s2, period=1)` | minutes == `(0..27).toList()`; minutes 0–9 Refused, 10–27 Allowed |

(Test 18 is a timeline test, in Task 2.)

Every "Allowed" setup that guards a rule (5, 6, 7) has no clash before the move, so a wrong rule would show up as a *new* clash. Keep it that way if you change a setup: a clash that already exists before the move is never refused (that is test 8's point).

- [ ] **Step 2: Run them to verify they fail.** Run `./gradlew :server:clubs:test --tests 'com.sportssoftw.squadcall.model.SubstitutionMoveTest'`. Expected: compilation fails with "Unresolved reference: checkSubstitutionMove".
- [ ] **Step 3: Implement `SubstitutionMove.kt` as described in the Interfaces block and the algorithm above.**
- [ ] **Step 4: Run the tests.** Same command. Expected: all pass.
- [ ] **Step 5: Commit.** `git add -- common/src/main/kotlin/com/sportssoftw/squadcall/model/SubstitutionMove.kt server/clubs/src/test/kotlin/com/sportssoftw/squadcall/model/SubstitutionMoveTest.kt && git commit -m "feat: shared rule for moving a substitution's minute"`

### Task 2: One pairing everywhere; the timeline replays by minute

**Files:**
- Modify: `common/.../model/MatchTimeline.kt`, `common/.../model/Formation.kt` (`currentPitchSlots`), `app/shared/.../livematch/LiveMatchScreen.kt` (`buildDisplayEvents`)
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/model/MatchTimelineTest.kt` (add to it)

**Interfaces:**
- Consumes: `substitutionPairs` (Task 1).
- Produces: `matchTimeline` with the same signature, new order and slot rule.

**What changes:**
- **Replay order:** `matchTimeline` builds its steps from `substitutionPairs(events)`, red cards and arrangements, and sorts them by (half, minute, createdAt).
  - An event's half follows the null-period fallback described in Task 1.
  - An arrangement's half is its `period`.
- **Who replaced whom:** `substitute()` records `replacedBy[outId] = inId`.
- **Filling an arrangement:** in `rearrange()`, before the existing "free slot" fill, each slot whose stored player is off the pitch goes to the first player in that player's `replacedBy` chain who is on the pitch and not yet placed.
- **Unchanged pairing callers:** `currentPitchSlots` and `buildDisplayEvents` call `substitutionPairs` instead of their own loops. Their behaviour is otherwise unchanged.

- [ ] **Step 1: Write the failing tests** in `MatchTimelineTest` (reuse its fixtures):
  - `aSubstitutionMovedEarlierReplaysInMinuteOrder`:
    - B→C at 15' is logged first; A→B at 10' is logged after it.
    - The SUBSTITUTION entries come in the order `(10, playerIn = B)`, `(15, playerIn = C)`.
    - The last entry's slots contain C and not A or B.
  - `aSavedArrangementShowsTheReplacementInTheGonePlayersSlot` (spec test 18):
    - A `MatchLineupChange` at 12' (created after kickoff) has A in slot 3.
    - A's exit to B is logged after that change, at minute 8.
    - The 12' entry's `slots[3] == "b"`.
  - `theReplacementChainIsFollowed`: A→B at 8', B→C at 10', and an arrangement at 12' listing A in slot 3. Then `slots[3] == "c"`.
  - `eachGonePlayerIsReplacedInHisOwnSlot`:
    - The arrangement at 12' has `{3: "a", 5: "x"}`.
    - Before it, a→"z1" and x→"b1" (ids chosen so that sorting by id would cross them).
    - The 12' entry has `slots[3] == "z1"` and `slots[5] == "b1"`.
- [ ] **Step 2: Run them to verify they fail.** Run `./gradlew :server:clubs:test --tests 'com.sportssoftw.squadcall.model.MatchTimelineTest'`. Expected: the 4 new tests FAIL and the existing ones pass.
- [ ] **Step 3: Implement as described in "What changes".**
- [ ] **Step 4: Run the tests.**
  - `./gradlew :server:clubs:test --tests 'com.sportssoftw.squadcall.model.*'`: all pass.
  - `./gradlew :app:shared:jvmTest --tests '*livematch*'`: all pass (`PitchLineupTest` covers `currentPitchSlots`).
- [ ] **Step 5: Commit.** `feat: one substitution pairing; the timeline replays in minute order`

### Task 3: Server action

**Files:**
- Create: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/MoveSubstitutionUseCase.kt`
- Modify:
  - `server/core/.../exception/SquadcallException.kt`
  - `common/.../model/ErrorResponse.kt`
  - `server/web/.../SquadcallApi.kt`
  - `server/web/.../presentation/routes/GameRoutes.kt`
  - `server/clubs/.../di/AppModule.kt`
  - `server/coach/.../coach/di/CoachModule.kt`
- Test:
  - `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/MoveSubstitutionUseCaseTest.kt` (mockk, like `SaveMatchRecordUseCaseTest`)
  - `server/coach/src/test/kotlin/com/sportssoftw/squadcall/coach/CoachSubstitutionMoveTest.kt` (HTTP, like `CoachLiveTest`)

**Interfaces:**
- Consumes: `checkSubstitutionMove`, `MoveSubstitutionRequest`, `SubstitutionClash` (Task 1); `MatchPlayerStatsCalculator.calculate`; `elapsedMatchSeconds`; `requireLiveManager`.
- Produces:
  - `class SubstitutionClashException(val clash: SubstitutionClash) : SquadcallException("This substitution can't be at that minute", "SUB_001")`. It maps to 400.
  - `ErrorResponse(..., substitutionClash: SubstitutionClash? = null)`. StatusPages fills it from `(cause as? SubstitutionClashException)?.clash`.
  - The use case:
    ```kotlin
    class MoveSubstitutionUseCase(matchRepository, matchEventRepository, matchPlayerStatsRepository, liveMatchBus, accessPolicy, clubMatchesBus, transactionManager, now: () -> Instant = { Clock.System.now() })
    suspend operator fun invoke(userId: String, matchId: String, request: MoveSubstitutionRequest): MatchEventsState
    ```
  - The route: `PATCH /v1/matches/{matchId}/substitutions`, body `MoveSubstitutionRequest`, answer 200 with `MatchEventsState`.

**What the use case does, in one transaction:**
1. Loads the match. A missing match is a `NotFoundException`.
2. Checks `requireManageLiveMatch(userId, match.scope, …)`.
3. Checks the status:
   - LIVE or HALF_TIME: also `match.requireLiveManager(userId)`;
   - FINISHED and not `enteredAfterGame`: allowed;
   - anything else: `ValidationException("A substitution's minute can only be changed during the game or after it")`.
4. Sets `liveMinute = if (status == LIVE) elapsedMatchSeconds(match, now()) / 60 else null`.
5. Runs the check. A refusal throws `SubstitutionClashException`.
6. Calls `updateEvent` on both events with the new `minute` and `period`.
7. Rebuilds the stats if the game is FINISHED with `fullTimeMinute != null`: `replaceForMatch` with the calculated lines, merging `started` and `rating` from the previous lines (per the Global Constraints).
8. Publishes `LiveMatchUpdate(movedOut, score)` and `LiveMatchUpdate(movedIn, score)`, then `ClubMatchesUpdate(score = score)`.
9. Returns `MatchEventsState(events after, score)`.

- [ ] **Step 1: Write the failing use-case tests.** Start from `SaveMatchRecordUseCaseTest`'s permission setup (`ClubAccessPolicy` + `CheckUserPermissionUseCase` with its staff fixture). The game: a finished match (25' halves, first half ending at 27', full time 52'), A and K starting, B on the bench, and A→B logged at 30' in half 2.
  - `movesBothEventsToTheNewMinuteAndHalf`:
    - Move to (12, 1).
    - Capture both `updateEvent` calls: each has minute 12, period 1, and its original `createdAt`.
    - No other event is updated.
  - `aRefusalChangesNothing`:
    - A goal by A is at 28', half 2 (A is still on then); move the substitution to (26, 2).
    - The use case throws `SubstitutionClashException` with `clash.kind == EVENT_PLAYER_NOT_ON_PITCH`.
    - `coVerify(exactly = 0)` on `updateEvent`, `replaceForMatch` and `liveMatchBus.publish`.
  - `aFinishedGameRebuildsStatsKeepingStartedAndRating`:
    - Previous lines: A (started, rating 8, 32'), K (started, rating 7, 54'), B (not started, no rating, 22'). The halves are 0–27 and 25–52, so 54' is the whole game.
    - After moving to (12, 1), `replaceForMatch` gets A with 12' and rating 8, K with 54' and rating 7, and B with 42' (27−12 + 52−25), not started, no rating.
  - `aPlayerWithoutAStatsLineGetsOneFromTheCallUp`: B has no previous line. Their rebuilt line has `started == false` and `rating == null`.
  - `aFinishedGameWithoutStatsRebuildsNothing`: with `fullTimeMinute = null`, the move is saved and `replaceForMatch` is never called.
  - `theGoalkeeperOnAnOpponentGoalStaysAsRecorded`:
    - Use a game whose only substitution is K→B, logged at 45', half 2. Add an opponent goal at 40', half 2, with `goalkeeperPlayerId = "k"`.
    - Moving K's exit to (35, 2) is allowed.
    - `updateEvent` is called exactly twice, never for the goal.
  - `bothMovedEventsArePublishedOnTheLiveSocket`: two `LiveMatchUpdate`s whose `event` ids are the out and in ids, with the new minute.
  - `duringTheGameOnlyTheLiveManagerMoves`: the match is LIVE with `liveManagerUserId = "other"`. Expect `ConflictException`.
  - `withoutTheLiveGamePermissionItIsRefused`: a user without MANAGE_LIVE_MATCH gets `ForbiddenException`.
  - `aGameThatIsNotLiveOrFinishedIsRefused`: SCHEDULED, CANCELLED, and FINISHED with `enteredAfterGame = true` each give `ValidationException`.
  - `theLiveClockBoundsTheMinute`:
    - The match is LIVE in the first half, `kickoffAt = now - 30.minutes`, with a sub at 29'.
    - Moving to 31 gives `SubstitutionClashException` with kind `MINUTE_OUTSIDE_HALF`.
    - Moving to 30 is saved.
- [ ] **Step 2: Run to verify they fail.** Run `./gradlew :server:clubs:test --tests '*MoveSubstitutionUseCaseTest'`. Expected: compilation fails ("Unresolved reference: MoveSubstitutionUseCase").
- [ ] **Step 3: Implement** the exception, the `ErrorResponse` field, the StatusPages mapping, the use case, the route next to `put("/record")`, and the Koin `factory { MoveSubstitutionUseCase(get(), get(), get(), get(), get(), get(), get()) }` in both modules.
- [ ] **Step 4: Run the use-case tests.** Same command. Expected: all pass.
- [ ] **Step 5: Write the HTTP test** `CoachSubstitutionMoveTest`, using `CoachLiveTest`'s helpers to kick off a match and log events:
  - `aSubstitutionsMinuteIsChangedOverHttp`:
    - Kick off, log A→B at the current minute, then PATCH it to minute 0.
    - The answer is 200. The `MatchEventsState` events contain both ids at minute 0, period 1.
  - `aRefusedMoveAnswers400WithTheClash`:
    - Log A→B, then B→C, then PATCH B→C to before A→B.
    - The answer is 400. The body has `code == "SUB_001"` and `substitutionClash.kind == "OUT_PLAYER_NOT_ON_PITCH"`.
- [ ] **Step 6: Run all the server tests.** Run `./gradlew :server:coach:test :server:clubs:test`. Expected: all pass (clubs was 748, coach 117, plus the new ones).
- [ ] **Step 7: Commit.** `feat: PATCH /matches/{id}/substitutions moves a substitution's minute`

### Task 4: Docs

**Files:** `TECHNICAL_DECISIONS.md`, `PROCESS_FLOWS.md`, `REQUIREMENTS.md`

- [ ] **Step 1: Write the TECHNICAL_DECISIONS changes:**
  - A new section **§97 Changing a substitution's minute**:
    - the why;
    - the rule (order, "during a minute", which clashes, not-clashes, before/after diff);
    - the route and the refusal format (`SUB_001` + `substitutionClash`);
    - stats rebuilt after full time;
    - the rulings 1–7 above;
    - the clubs impact.
  - §70: substitutions' minutes can be changed (§97), and the minutes played follow; the record itself still doesn't edit substitutions.
  - §86: moving a substitution never changes the recorded goalkeeper.
  - §4's exception-to-code table: `SUB_001`.
  - The section that describes the finished match's Timeline tab (search for `matchTimeline`): the replay order and the replacement-slot rule.
- [ ] **Step 2: Write the PROCESS_FLOWS changes:** a flowchart for `MoveSubstitutionUseCase` (load → permission → status → live manager → check → update both → stats? → publish), next to SaveMatchRecordUseCase's.
- [ ] **Step 3: Write the REQUIREMENTS change:** a ticked line under the live match / match record area: "Change a substitution's minute during and after the game (refused when impossible)".
- [ ] **Step 4: Commit.** `docs: changing a substitution's minute (§97)`

### Task 5: App data layer

**Files:**
- Modify:
  - `app/shared/.../data/remote/HttpClientExtensions.kt`
  - `app/shared/.../domain/repository/MatchRepository.kt`
  - `app/shared/.../data/remote/MatchRepositoryImpl.kt`
  - `app/shared/.../di/Koin.kt`
  - every app test fake that implements `MatchRepository` (e.g. `LiveMatchSyncTest.FakeServer`): add `= error("unused")`
- Create: `app/shared/.../domain/usecase/MoveSubstitutionUseCase.kt`

**Interfaces:**
- Produces:
  - `ApiException(..., val substitutionClash: SubstitutionClash? = null)`, filled from `ErrorResponse.substitutionClash`;
  - `MatchRepository.moveSubstitution(matchId: String, request: MoveSubstitutionRequest): MatchEventsState`, which is a `PATCH matches/$matchId/substitutions`;
  - `class MoveSubstitutionUseCase(repo: MatchRepository) { suspend operator fun invoke(matchId: String, request: MoveSubstitutionRequest): MatchEventsState }`, registered in Koin.

- [ ] **Step 1: Make the edits.**
- [ ] **Step 2: Verify the build.** Run `./gradlew :app:shared:jvmTest`. Expected: it compiles and all tests pass.
- [ ] **Step 3: Commit.** `feat(app): move a substitution through the server`

### Task 6: App sheet and entry points

**Files:**
- Create: `app/shared/.../presentation/ui/components/SubstitutionMinuteSheet.kt`
- Modify:
  - `LiveMatchViewModel.kt` (interface and implementation)
  - `LiveMatchScreen.kt` (the `EventRow` for a substitution, plus the no-op actions object at ~L1238)
  - `MatchDetailsViewModel.kt`
  - `FinishedMatchBody.kt` (Events tab)
  - `MatchDetailsScreen.kt` (wiring)
  - `composeResources/values/strings.xml`, `values-pt/strings.xml`
- Test:
  - `app/shared/src/jvmTest/.../livematch/LiveMatchSyncTest.kt` (add)
  - `app/shared/src/jvmTest/.../matchdetails/MatchDetailsMoveSubstitutionTest.kt` (new)

**Interfaces:**
- Consumes: `substitutionMoveOptions`, `SubstitutionPair`, `SubstitutionClash` (Task 1); `MoveSubstitutionUseCase` and `ApiException.substitutionClash` (Task 5).
- Produces:
  - `LiveMatchActions.onMoveSubstitution(outEventId: String, inEventId: String, minute: Int, period: Int)`. It runs through `runSubmitting`. On success it replaces `events` with the answer's (sorted by minute) and sets `score`. On an `ApiException` that carries a clash, it shows the reason as the screen's existing transient error, via `substitutionClashText`.
  - `MatchDetailsViewModel.onMoveSubstitution(outEventId, inEventId, minute, period)`. It refetches the details on success and sets `transientError` on failure.
  - `@Composable internal fun SubstitutionMinuteSheet(match: Match, callUps: List<MatchCallUp>, events: List<MatchEvent>, pair: SubstitutionPair, outName: String, inName: String, liveMinute: Int?, saving: Boolean, onSave: (minute: Int, period: Int) -> Unit, onDismiss: () -> Unit)`.
  - `@Composable internal fun substitutionClashText(clash: SubstitutionClash, nameOf: (String) -> String): String`.

**The sheet:**
- **Layout:**
  1. Title "Change minute".
  2. Subtitle "{out} → {in}".
  3. In a two-half game whose second half has started, a "1st half / 2nd half" `ChoiceSegments`.
  4. The minute stepper (− value +, as `ClockCorrectionSheet`), bounded to the half's range from `substitutionMoveOptions`.
  5. Under it, when the chosen minute is refused, `substitutionClashText` in the error colour.
  6. `PrimaryLoadingButton` "Save", disabled while refused or unchanged.
  7. `SecondaryButton` "Cancel".
- **Opens on** the substitution's current minute and half.
- **Live entry:** tapping a substitution row in the live Events tab (only when the row offers delete, i.e. this phone manages the game) opens the sheet. The ✕ keeps deleting.
- **After-game entry:** in the finished match's Events tab, a substitution row gets `onClick` when `details.canManageLiveMatch && !details.match.enteredAfterGame`.

**Copy** (en / pt; match `values-pt`'s existing form of address):
| key | en | pt |
|---|---|---|
| `sub_move_title` | Change minute | Alterar minuto |
| `sub_move_save` | Save | Guardar |
| `sub_clash_out_not_on` | %1$s isn't on the pitch at %2$s | %1$s não está em campo aos %2$s |
| `sub_clash_in_already_on` | %1$s is already on the pitch at %2$s | %1$s já está em campo aos %2$s |
| `sub_clash_in_sent_off` | %1$s was sent off at %2$s | %1$s foi expulso aos %2$s |
| `sub_clash_goal` | %1$s scored at %2$s and wouldn't be on the pitch | %1$s marcou aos %2$s e não estaria em campo |
| `sub_clash_assist` | %1$s assisted at %2$s and wouldn't be on the pitch | %1$s fez uma assistência aos %2$s e não estaria em campo |
| `sub_clash_event` | %1$s has a shot or foul at %2$s and wouldn't be on the pitch | %1$s tem um remate ou falta aos %2$s e não estaria em campo |
| `sub_clash_outside_half` | That minute isn't in this half | Esse minuto não pertence a esta parte |
| `sub_clash_half_not_played` | That half hasn't been played | Essa parte ainda não foi jogada |
| `sub_clash_not_a_sub` | This substitution has changed. Reload and try again | Esta substituição mudou. Atualiza e tenta de novo |

Minutes are formatted with `mins()` ("12'"). `sub_clash_goal` covers GOAL and OWN_GOAL; `sub_clash_event` covers SHOT, SHOT_ON_GOAL and FOUL.

- [ ] **Step 1: Write the failing tests.**
  - In `LiveMatchSyncTest`, make `FakeServer.moveSubstitution` return the events with the two ids moved:
    - `movingASubstitutionReplacesBothRowsFromTheAnswer`: after `onMoveSubstitution(out, in, 3, 1)`, `state.events` has each id once, both at minute 3, sorted by minute.
    - `aMovedSubstitutionFromTheSocketReplacesTheOldRows` (Review Focus 4): the socket emits `LiveMatchUpdate(event = out.copy(minute = 3))`, then the same for in. The state holds one row per id, at minute 3.
    - `aRefusedMoveShowsTheReasonAndKeepsTheRows`: the fake throws `ApiException(400, "SUB_001", "…", substitutionClash = SubstitutionClash(OUT_PLAYER_NOT_ON_PITCH, "b", minute = 9, period = 1))`. The events are unchanged and the transient error is set.
  - `MatchDetailsMoveSubstitutionTest`:
    - `aMoveAfterTheGameRefetchesTheDetails`: after the move, the details are read again and the state holds the new events.
    - `aRefusalSetsTheTransientError`.
- [ ] **Step 2: Run them to verify they fail.** Run `./gradlew :app:shared:jvmTest --tests '*LiveMatchSyncTest' --tests '*MatchDetailsMoveSubstitutionTest'`. Expected: compilation fails ("Unresolved reference: onMoveSubstitution").
- [ ] **Step 3: Implement** the view-model functions, the sheet, the entry points, the strings, and `substitutionClashText`.
- [ ] **Step 4: Run the tests.** Run `./gradlew :app:shared:jvmTest`. Expected: all pass.
- [ ] **Step 5: Check on a device.** Run the coach app on the developer's Fold5 against a local server (`/run`). Log A→B and B→C in a live game, then:
  - move B→C to before A→B: refused, with the reason shown;
  - move it to a valid minute: saved;
  - the Minutes tab and the pitch update.
- [ ] **Step 6: Commit, push, open the PR** to `develop`. The PR body lists the clubs impact (the shared rule, the route, and the timeline order change clubs too).

---

## Self-review notes
- **Spec coverage:** goals (Tasks 1, 3, 6), rules 1–5 (Tasks 1, 3), order fix (Task 2), app during and after the game (Task 6), docs (Task 4), clubs impact (Tasks 3, 6 PR).
  - Tests 1–24 are in Task 1, except test 18, which is in Task 2.
  - The server use-case list matches the spec's, plus the Review Focus items.
- **Not covered by the spec's wording:** Timeline tab entry (ruling 6); grid vs stepper (ruling 7).
