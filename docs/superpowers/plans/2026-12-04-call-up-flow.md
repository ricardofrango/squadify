# Call-up flow Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Before kickoff, a game goes Convocar → Fechar convocatória → Definir equipa inicial → Iniciar jogo, one button per step. What each person sees depends on their rights, in both apps.

**Architecture:**
- **Shared screens.** Everything lives in `app/shared`, so the clubs and coach apps both get it.
- **The game screen** (Match details) loses its in-place call-up editor. It shows the details, the closed call-up, and one button, chosen by a pure `preKickoffView(...)`.
- **The new call-up screen** (`Screen.CallUp`) edits a local draft. It ranks the players from the age group's Full stats data, filtered on the device by the period, and saves with the existing call-up request.
- **The starting team screen** is today's pre-kickoff `LiveMatch` screen, restructured into an editing mode and a saved mode.
- **No server production code changes.** One server test pins the existing rule that a starter left out of the call-up leaves the team.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Navigation 3 (`Screen`, `AppNavigator`), Koin, kotlin.test; Ktor `testApplication` on the coach server.

**Spec:** `docs/superpowers/specs/2026-12-04-call-up-flow-design.md`.
**Design:** the Claude Design artifact "Squadcall — Convocatória e equipa inicial" (slug `e66415f0-b283-4bb0-9553-deb9f41317fb`):
- **Boards:** `GameScreen.dc.html` (a–f, wide), `CallUpScreen.dc.html` (sheets, confirm, no ratings, wide), `StartingTeam.dc.html` (editing, full, saved, landscape).
- **Which wins:** the design decides the layout; the spec decides the behaviour.

## Global Constraints

- **Branch and files:** work on `feature/call-up-flow` and never commit to `develop`. Never stage `app/iosApp/iosApp.xcodeproj/project.pbxproj`.
- **Both apps:** change `app/shared` only, plus one test in `server/coach`. No server production code changes.
- **Copy:**
  - Never write "onze" or "XI". The starting team is "equipa inicial" ("starting team").
  - Use the exact PT copy from each task's string table, with EN alongside in `values/strings.xml`.
- **Shared components:** build every control from the existing shared components (`PrimaryLoadingButton`, `ConfirmDialog`, `PlayerBadge`, `RatingPill`, `SquadcallTopBar`, `SectionHeader`, the filter chip and sheets extracted in Task 3). Add a shared component when one is missing.
- **Rankings:** show them with `Double.twoDecimals()` ("8.40"), not with the comma the design draws (§78). Colour them with `RatingPill`'s bands.
- **"Closed" and "saved":**
  - A call-up is closed when it has at least the game's team size (`callUps.size >= match.teamSize`).
  - The starting team is saved when every slot `0 until match.teamSize` holds a called-up player.
- **Rights:** the existing `canManageCallUps` (can call up), `canManageLiveMatch` (can start the game), and neither (view only).
- **Tests:**
  - Shared tests run with `./gradlew :app:shared:jvmTest`. A test that reads resource strings goes in `jvmTest`; pure logic goes in `commonTest`.
  - Server: `./gradlew :server:coach:test`.
- **Finish gate:** `./gradlew :app:shared:testAndroidHostTest :app:shared:jvmTest :app:coach:testAndroidHostTest` and `./gradlew :app:androidApp:assembleDevDebug :app:coachAndroidApp:assembleDevDebug` pass.

## Review Focus

1. **Another phone empties a position while this phone shows the saved team.** The screen must drop to editing, and INICIAR JOGO must never show with an incomplete team. Covered by Task 7's `aTeamThatLosesAPlayerGoesBackToEditing`.
2. **The game's team size changes after the team was saved** (the formation sheet, or Edit match). Completeness is counted against the current size, so slots past it don't count. Covered by Task 2's `slotsPastTheTeamSizeDontCount`.
3. **A saved call-up falls below the minimum** (a player disabled afterwards). It reads as not closed, and CONVOCAR opens it with its players ticked. Covered by Task 2's `aCallUpUnderTheMinimumIsNotClosed` and Task 5's `opensWithTheSavedCallUpTicked`.
4. **The position filter hides ticked players.** They stay in the count, in the minimum check and in what's saved. Covered by Task 5's `aFilteredOutPlayerIsStillSaved`.
5. **Rankings unavailable** (network error, coach plan without Full stats, no ratings permission). The call-up still works, with no ranking column or period chip, sorted by position. Covered by Task 5's `withoutFullStatsTheCallUpStillWorks`.

---

### Task 1: Server: a starter left out of the call-up leaves the starting team

**Files:**
- Create: `server/coach/src/test/kotlin/com/sportssoftw/squadcall/coach/CoachCallUpStarterTest.kt`

**Interfaces:**
- Consumes: the routes `POST /v1/matches/{id}/call-up` (`ManageCallUpRequest`), `PUT /v1/matches/{id}/lineup` (`SetMatchLineupRequest(formation, slots)`) and `GET /v1/matches/{id}` (`MatchDetails`). Set up like `CoachGameTest`.
- Produces: nothing.

This test pins existing behaviour (`ExposedMatchRepository.manageCallUps` deletes the call-up row, and the row carries `pitchSlot`), so it passes on the first run. Its first assertion proves the team was stored, so the second can't pass by accident.

- [ ] **Step 1: Write the test `aStarterLeftOutOfTheCallUpLeavesTheStartingTeam`**
  - Set up a 4-a-side age group (as `CoachGameTest`) with 5 players.
  - Call up all 5, then `PUT` the lineup with the formation `matchFormation(null, 4).formationText()` and slots `{0: p0, 1: p1, 2: p2, 3: p3}`.
  - `GET` the match. Assert `callUps.mapNotNull { it.callUp.pitchSlot }.toSet() == setOf(0, 1, 2, 3)`.
  - Save the call-up as `[p0, p2, p3, p4]`, then `GET` again. Assert:
    - no call-up has `playerId == p1`;
    - the pitch slots are `setOf(0, 2, 3)`;
    - p4's `pitchSlot` is null.
- [ ] **Step 2: Run it.** `./gradlew :server:coach:test --tests '*CoachCallUpStarterTest*'`. Expected: PASS. If it fails, stop and report: the spec's assumption is wrong.
- [ ] **Step 3: Commit.** Message: "Server test: a starter left out of the call-up leaves the starting team".

---

### Task 2: The game screen's rules (pure)

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/matchdetails/MatchSteps.kt`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/PreKickoffViewTest.kt`

**Interfaces:**
- Consumes: `MatchDetails`; `storedSlots()` (`livematch/PitchLineup.kt`, internal, same module).
- Produces:
  ```kotlin
  enum class PreKickoffSection { NONE, NO_CALL_UP_YET, CALL_UP_NOT_MADE, PLAYERS }
  enum class PreKickoffButton { CALL_UP, SET_TEAM, VIEW_TEAM, ENTER_LIVE_MATCH, NONE }
  data class PreKickoffView(val section: PreKickoffSection, val canEditCallUp: Boolean, val button: PreKickoffButton)
  fun preKickoffView(status: MatchStatus, canManageCallUps: Boolean, canManageLiveMatch: Boolean, callUpClosed: Boolean, teamComplete: Boolean): PreKickoffView
  fun MatchDetails.callUpClosed(): Boolean
  fun MatchDetails.startingTeamComplete(): Boolean
  fun MatchDetails.preKickoffView(): PreKickoffView
  ```

**The rules:**
- **SCHEDULED, not closed:**
  - Can call up: `NO_CALL_UP_YET` + `CALL_UP`.
  - Can start the game only: `CALL_UP_NOT_MADE` + `NONE`.
  - Neither: `NONE` + `NONE`.
- **SCHEDULED, closed:** `PLAYERS`, with `canEditCallUp = canManageCallUps`. The button is `VIEW_TEAM` or `SET_TEAM` (by `teamComplete`) for someone who can start the game, `NONE` otherwise.
- **LIVE / HALF_TIME:** `PLAYERS` if closed, else `NONE`; never editable. `ENTER_LIVE_MATCH` if they can start the game. (Rarely seen: `load` redirects a live game.)
- **CANCELLED / FINISHED:** `PLAYERS` if closed, else `NONE`, with no button. (FINISHED is drawn by `FinishedMatchBody`.)
- **Code comment on `callUpClosed()`:** saving closes the call-up for now. When parents can see call-ups, a draft mode is needed so they aren't notified of one still being built (spec, "Later").

- [ ] **Step 1: Write the failing tests** in `PreKickoffViewTest`:
  - `canCallUpWithNoCallUp`: `preKickoffView(SCHEDULED, true, true, false, false) == PreKickoffView(NO_CALL_UP_YET, false, CALL_UP)`.
  - `canStartOnlyWithNoCallUp`: `(SCHEDULED, false, true, false, false)` → `(CALL_UP_NOT_MADE, false, NONE)`.
  - `viewOnlyWithNoCallUpSeesNothing`: `(SCHEDULED, false, false, false, false)` → `(NONE, false, NONE)`.
  - `viewOnlySeesAClosedCallUp`: `(SCHEDULED, false, false, true, false)` → `(PLAYERS, false, NONE)`.
  - `bothRightsClosedNoTeam`: `(SCHEDULED, true, true, true, false)` → `(PLAYERS, true, SET_TEAM)`.
  - `bothRightsTeamSaved`: `(SCHEDULED, true, true, true, true)` → `(PLAYERS, true, VIEW_TEAM)`.
  - `canCallUpOnlyClosed`: `(SCHEDULED, true, false, true, true)` → `(PLAYERS, true, NONE)`.
  - `liveGame`: `(LIVE, true, true, true, true)` → `(PLAYERS, false, ENTER_LIVE_MATCH)`.
  - `cancelledViewOnlyClosed`: `(CANCELLED, false, false, true, false)` → `(PLAYERS, false, NONE)`.
  - `aCallUpUnderTheMinimumIsNotClosed`: a 7-a-side game with 6 call-ups → `callUpClosed() == false`; with 7 → true.
  - `aFullTeamIsComplete`: 7-a-side, slots 0–6 filled → `startingTeamComplete() == true`; slot 4 missing → false.
  - `slotsPastTheTeamSizeDontCount`: team size 5 (a game changed from 7), slots 0–3 and 5–6 filled → false.
  - Build `MatchDetails` with `previewFinishedDetails(...)` as `CallUpDraftReloadTest` does, adjusting `match.teamSize`, `status` and each `callUp.pitchSlot`.
- [ ] **Step 2: Run them.** `./gradlew :app:shared:jvmTest --tests '*PreKickoffViewTest*'`. Expected: FAIL (unresolved references).
- [ ] **Step 3: Implement** `MatchSteps.kt` per the interfaces and the rules above.
- [ ] **Step 4: Run them.** Same command. Expected: PASS.
- [ ] **Step 5: Commit.** Message: "Game screen rules before kickoff".

---

### Task 3: Shared filter chip and sheets (from Full stats)

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/components/FilterSheets.kt`
- Modify: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/fullstats/FullStatsScreen.kt`. Move out `FilterSheetChip`, `OptionsSheet`, `CustomRangeSheet` and `CalendarIcon`, and use the shared ones.

**Interfaces:**
- Produces (internal, `ui/components`):
  ```kotlin
  @Composable fun FilterSheetChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = true, icon: (@Composable (Color) -> Unit)? = null)
  @Composable fun <T> OptionsSheet(title: String, options: List<T>, selected: T, label: @Composable (T) -> String, onSelected: (T) -> Unit, onDismiss: () -> Unit, subtitle: String? = null, sublabel: (@Composable (T) -> String?)? = null)
  @Composable fun DateRangeSheet(seasonStart: LocalDate, seasonEnd: LocalDate, today: LocalDate, from: LocalDate?, to: LocalDate?, onApply: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit)
  @Composable fun CalendarIcon(color: Color)
  ```
- **The chip's two looks:** `active = true` is today's dark chip (`ClubChrome`, white text); Full stats always passes it. `active = false` is the design's white chip with a grey border (`#D6D6D6`) and dark text. The icon gets the text colour.
- **`DateRangeSheet`** is today's `CustomRangeSheet` body, with the `FullStatsUiState.Loaded` reads replaced by the parameters.

A pure move: Full stats must look and behave exactly as before.

- [ ] **Step 1: Move the four composables and generalise `CustomRangeSheet`** into `DateRangeSheet`. Full stats calls the shared ones with its current values.
- [ ] **Step 2: Run** `./gradlew :app:shared:jvmTest --tests '*FullStats*'`. Expected: PASS (`FullStatsSortTest`, `FullStatsPeriodTest`, unchanged).
- [ ] **Step 3: Commit.** Message: "Shared filter chip and sheets, from Full stats".

---

### Task 4: The call-up table's logic (pure)

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/callup/CallUpTable.kt`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/CallUpTableTest.kt`

**Interfaces:**
- Consumes: `FullStatsData.table(FullStatsQuery)` and `FullStatsRow.finalRating` (`common/.../FullStats.kt`); `Player`, `PlayerPosition`.
- Produces:
  ```kotlin
  enum class CallUpPeriod { LAST_7_DAYS, LAST_MONTH, SEASON, CUSTOM }
  fun CallUpPeriod.range(today: LocalDate, customFrom: LocalDate?, customTo: LocalDate?): Pair<LocalDate?, LocalDate?>
  enum class CallUpColumn { NAME, POSITION, RANKING }
  data class CallUpOrder(val column: CallUpColumn, val descending: Boolean)
  fun defaultCallUpOrder(showRankings: Boolean): CallUpOrder
  fun CallUpOrder.tapped(column: CallUpColumn): CallUpOrder
  data class CallUpTableRow(val player: Player, val ranking: Double?, val starter: Boolean)
  fun FullStatsData.finalRankings(from: LocalDate?, to: LocalDate?): Map<String, Double?>
  fun callUpRows(candidates: List<Player>, rankings: Map<String, Double?>, starterIds: Set<String>, position: PlayerPosition?, order: CallUpOrder): List<CallUpTableRow>
  fun startersLeaving(starterIds: Set<String>, selectedIds: Set<String>): Set<String>
  ```

**The rules:**
- **Periods:**
  - `LAST_7_DAYS` = `today − 6 … today`.
  - `LAST_MONTH` = `today − 29 … today` (the spec's rolling 30 days).
  - `SEASON` = `null … null` (the data is one season).
  - `CUSTOM` = `customFrom … customTo`.
- **Sorting:**
  - Default: `RANKING` descending with rankings, `POSITION` ascending without.
  - `tapped` on the current column flips `descending`. On another column it starts `RANKING` descending, and `NAME` and `POSITION` ascending.
  - Ties sort by full name.
  - An unrated player is last in both directions, and so is a player with no position.
  - Sorting never depends on who is ticked.
- **Position filter:** `position == null` shows everyone. Otherwise only that position shows, so players with no position show only under "all".
- **Rankings:** `finalRankings` maps each row's `player.id` to its `finalRating` for `FullStatsQuery(from, to)` (age group wide, all types).

- [ ] **Step 1: Write the failing tests** in `CallUpTableTest`:
  - `lastSevenDaysEndsToday`: today 2026-12-04 → `2026-11-28 to 2026-12-04`.
  - `lastMonthIsThirtyDays`: → `2026-11-05 to 2026-12-04`.
  - `seasonIsOpen`: → `null to null`.
  - `opensOnRankingWhenShown`: `defaultCallUpOrder(true) == CallUpOrder(RANKING, true)`, `defaultCallUpOrder(false) == CallUpOrder(POSITION, false)`.
  - `tappingTheSameColumnReverses`; `tappingNameStartsAscending`.
  - `unratedStayLastBothWays`: 8.4, null and 6.1 → 8.4, 6.1, null; reversed → 6.1, 8.4, null.
  - `positionFilterShowsOnlyThatPosition`: a defender, a goalkeeper and a no-position player, filter DEFENDER → only the defender; `null` → all three.
  - `aStarterIsMarked`: `starterIds` contains p1 → that row's `starter == true`.
  - `startersLeavingAreTheUntickedStarters`: starters {a, b}, selected {a, c} → {b}.
  - `rankingsComeFromTheFinalRating`: a `FullStatsData` with one match line rating 8 and one training rating 6 for p1, in range → `finalRankings(...)[p1] == 7.0`. Build the data the way `FullStatsPeriodTest` does.
- [ ] **Step 2: Run them.** `./gradlew :app:shared:jvmTest --tests '*CallUpTableTest*'`. Expected: FAIL (unresolved).
- [ ] **Step 3: Implement** `CallUpTable.kt`.
- [ ] **Step 4: Run them.** Expected: PASS.
- [ ] **Step 5: Commit.** Message: "Call-up table: periods, sorting, filter, rankings".

---

### Task 5: The call-up screen

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/callup/CallUpUiState.kt`, `CallUpViewModel.kt`, `CallUpScreen.kt`
- Modify:
  - `presentation/navigation/Screen.kt`: add `@Serializable data class CallUp(val matchId: String) : Screen()`, and register it wherever `Screen` subclasses are listed (grep for how `Screen.MatchReport` is registered).
  - `presentation/navigation/SharedScreens.kt`: the `Screen.CallUp` entry.
  - `di/Koin.kt`: `viewModelOf(::CallUpViewModel)`.
  - `composeResources/values-pt/strings.xml`, `values/strings.xml`.
- Test: `app/shared/src/jvmTest/kotlin/com/sportssoftw/squadcall/presentation/ui/callup/CallUpViewModelTest.kt`

**Interfaces:**
- Consumes:
  - (Task 2's helpers aren't needed: starters are `storedSlots().values`.)
  - Task 3's `FilterSheetChip`, `OptionsSheet`, `DateRangeSheet`, `CalendarIcon`.
  - Task 4's API.
  - `ViewMatchDetailsUseCase`, `ManageCallUpsUseCase`, `GetFullStatsUseCase.ageGroup(id)`; `isNotInPlan`.
- Produces:
  - The screen and the callbacks Task 6 wires up:
    ```kotlin
    @Composable fun CallUpScreen(matchId: String, onNavigateBack: () -> Unit, onClosed: () -> Unit, viewModel: CallUpViewModel = koinViewModel())
    ```
  - `CallUpViewModel`:
    - Actions: `load(matchId)`, `onToggle(playerId)`, `onColumnTapped(CallUpColumn)`, `onPosition(PlayerPosition?)`, `onPeriod(CallUpPeriod)`, `onCustomRange(from, to)`, `onClose()`, `onConfirmClose()`, `onDismissConfirm()`.
    - `val closed: Flow<Unit>`: a `Channel(BUFFERED)` with `receiveAsFlow()`, as `AgeGroupDetailsViewModel._left`.
  - `CallUpUiState`: `Loading` | `Error(message)` | `Ready(...)`.
    - `Ready` fields: `details`, `stats: FullStatsData?`, `period`, `customFrom`, `customTo`, `position`, `order`, `selectedIds`, `isSaving`, `error: String?`, `confirmLeaving: Set<String>?`, `today`.
    - Derived from them: `showRankings` (`stats?.canSeeRatings == true`), `rows`, `count`, `canClose` (`selectedIds.size >= details.match.teamSize && !isSaving`), `hasChanges` (vs the saved call-up).

**Behaviour:**
- **Loading:**
  - Load the match details first. A failure is `Error`, using the existing `msg_failed_to_load_match`.
  - Then load Full stats for `details.ageGroup.id`. Any failure, `isNotInPlan` included, leaves `stats = null`, and the table shows no rankings.
  - The candidates and the starters both come from the details:
    - **Candidates:** `callUps` players + `poolPlayers`, distinct by id.
    - **Starters:** `storedSlots().values`.
- **Closing:**
  - `onClose()` with `startersLeaving` non-empty sets `confirmLeaving`; otherwise it saves.
  - Saving calls `manageCallUpsUseCase(matchId, selectedIds)` and emits `closed`.
  - A failed save keeps the draft and sets `error` to `msg_callup_save_failed`.
- **Back with `hasChanges`:** the existing discard dialog (`club_discard_title`, `msg_callup_discard`, `club_discard_confirm`, `btn_keep_editing`), as Match details does today.
- **Layout, per `CallUpScreen.dc.html`:**
  - Top bar: title "Convocatória" and subtitle "{short date} · vs {opponent}".
  - Chips: the period (white, calendar icon; hidden without rankings) and the position (dark only when filtered).
  - The table: header ✓ · Jogador · Posição · Ranking with ↓/↑ on the sorted header, then the rows. Each row has a checkbox, `PlayerBadge`, the name with an "Equipa inicial" tag, the position, and a `RatingPill` or an outlined "—".
  - A fixed footer: "{n} convocados · mínimo {m}" (the count in red below the minimum) and `PrimaryLoadingButton` "FECHAR CONVOCATÓRIA".
  - Confirmation: `ConfirmDialog` with title "Fechar convocatória?", the body by count, confirm "Fechar convocatória" and dismiss "Voltar". It is not destructive: `destructive = false`.
  - From `isWide`: the table and footer at most 808dp wide and centred, wider Posição and Ranking columns, and the footer in a row with the button 380dp wide.
- **Period sheet:**
  - Title "Período", with the subtitle "O ranking é a classificação final dos jogos e treinos deste período."
  - Each option's sublabel is its range ("{from} – hoje").
  - "Personalizado" opens `DateRangeSheet`.
- **Position sheet:** "Todas as posições", then each position label (`labelRes()`).
- **Navigation:** in `SharedScreens`, `onClosed` sets `KEY_CLUB_STRUCTURE_CHANGED` on the previous entry (`navigator.setIfAlive`) and pops. Match details already reloads on that flag.

**Strings** (key = PT / EN):

| key | PT | EN |
|---|---|---|
| `cu_title` | Convocatória | Call-up |
| `cu_player` | Jogador | Player |
| `cu_ranking` | Ranking | Ranking |
| `cu_period` | Período | Period |
| `cu_period_hint` | O ranking é a classificação final dos jogos e treinos deste período. | The ranking is the final ranking of this period's games and trainings. |
| `cu_last_7_days` | Últimos 7 dias | Last 7 days |
| `cu_last_month` | Último mês | Last month |
| `cu_this_season` | Esta época | This season |
| `cu_custom` | Personalizado | Custom |
| `cu_starter_tag` | Equipa inicial | Starting team |
| `cu_count` | %1$d convocados · mínimo %2$d | %1$d called up · minimum %2$d |
| `cu_close` | Fechar convocatória | Close call-up |
| `cu_close_title` | Fechar convocatória? | Close the call-up? |
| `cu_starter_leaving_one` | %1$s está na equipa inicial. Ao sair da convocatória, a posição fica vazia. | %1$s is in the starting team. Leaving the call-up empties their position. |
| `cu_starter_leaving_many` | %1$d jogadores estão na equipa inicial. Ao saírem da convocatória, as posições ficam vazias. | %1$d players are in the starting team. Leaving the call-up empties their positions. |
| (reuse `label_back`) | Voltar | Back |

The position chip's "all" label reuses `fs_position_all`.

- [ ] **Step 1: Write the failing VM tests** in `CallUpViewModelTest`. Use a fake `MatchRepository` (as `LiveMatchSyncTest`) and a fake `AgeGroupRepository` (as `LeaveAgeGroupTest`), and set `Dispatchers.setMain`.
  - `opensWithTheSavedCallUpTicked`: 6 saved call-ups on a 7-a-side game → `selectedIds` == those 6, `canClose == false`.
  - `aFilteredOutPlayerIsStillSaved`: tick a defender, filter `GOALKEEPER`, close → the repository receives the defender's id, and `count` counted them while filtered.
  - `closingWithoutAStarterAsksFirst`: the saved team has p1, untick p1, `onClose()` → `confirmLeaving == setOf(p1)` and nothing sent. Then `onConfirmClose()` → sent, and `closed` emits.
  - `aFailedSaveKeepsTheDraft`: the repository throws → the state keeps `selectedIds`, `error != null`, and `closed` doesn't emit.
  - `withoutFullStatsTheCallUpStillWorks`: `getAgeGroupFullStats` throws → `Ready`, `showRankings == false`, `order == CallUpOrder(POSITION, false)`.
  - `rankingsFollowThePeriod`: a rating dated 20 days ago counts under `LAST_MONTH` and not under `LAST_7_DAYS`. Inject `today` through a constructor parameter `clock: Clock = Clock.System` (the VM computes `today` from it).
- [ ] **Step 2: Run them.** `./gradlew :app:shared:jvmTest --tests '*CallUpViewModelTest*'`. Expected: FAIL (unresolved).
- [ ] **Step 3: Implement** the state, the view model and the screen. Register the route, the Koin entry and the strings.
- [ ] **Step 4: Run them.** Same command. Expected: PASS. Then run `./gradlew :app:shared:jvmTest` (the whole suite) and expect PASS.
- [ ] **Step 5: Commit.** Message: "Call-up screen: rankings, period and position filters, sorting".

---

### Task 6: The game screen before kickoff

**Files:**
- Modify:
  - `ui/matchdetails/MatchDetailsScreen.kt`
  - `MatchDetailsUiState.kt`
  - `MatchDetailsViewModel.kt`
  - `navigation/SharedScreens.kt`
  - strings
- Delete:
  - `ui/matchdetails/CallUpRules.kt`
  - `commonTest/.../CallUpRulesTest.kt`, `CallUpDraftReloadTest.kt`, `CallUpCandidatesTest.kt`
  - `CallUpSortTest.kt`, if `playerComparator` and `CallUpSort` go (see below)

**Interfaces:**
- Consumes: Task 2's `preKickoffView()`, `PreKickoffSection`, `PreKickoffButton`; Task 5's `Screen.CallUp`.
- Produces: `MatchDetailsScreen(..., onOpenCallUp: (matchId: String) -> Unit, ...)`, with SharedScreens passing `navigator.navigate(Screen.CallUp(matchId))`.

**Behaviour, per `GameScreen.dc.html`:**
- **The view model and state lose the draft:**
  - `selectedIds`, `isSavingCallUp`, `keepingDraftOf`, `hasUnsavedCallUp`, `candidates`, `selectedPlayers`, `sort`.
  - `onAddToCallUp`, `onRemoveFromCallUp`, `onSaveCallUp`, `onSortSelected`.
  - The discard dialog and its back handler.
- **The body:**
  - "Detalhes" and the details card are unchanged. Then, by `section`:
    - `NONE`: nothing.
    - `NO_CALL_UP_YET` / `CALL_UP_NOT_MADE`: a "Convocatória" header, then a white card with the people icon and the message.
    - `PLAYERS`: the header "Convocatória · {n}", with "Editar" when `canEditCallUp`. Then one white card listing the called-up players sorted goalkeeper to striker, then by name. Each row has `PlayerBadge`, the name and the position, with dividers between rows.
  - `playerComparator(CallUpSort.POSITION)` may stay as the list's order. If `CallUpSort` keeps only that use, replace it with a plain position comparator and drop `CallUpSortTest`'s NAME cases.
- **The bottom button** by `button`:
  - `CALL_UP` → "CONVOCAR" → `onOpenCallUp`.
  - `SET_TEAM` → "DEFINIR EQUIPA INICIAL" and `VIEW_TEAM` → "VER EQUIPA INICIAL"; both → `onEnterLiveMatch`.
  - `ENTER_LIVE_MATCH`: as today.
  - "Introduzir resultado" shows when `details.canEnterResult(now)`; the draft condition goes.
- **From `isWide`:** Detalhes and Convocatória side by side (two equal columns, max 808dp, centred). The bottom button is right-aligned, 380dp wide.
- **Editar in the Convocatória header** → `onOpenCallUp`.

**Strings:**

| key | PT | EN |
|---|---|---|
| `md_call_up_count` | Convocatória · %1$d | Call-up · %1$d |
| `md_no_call_up_yet` | Ainda não há convocatória | No call-up yet |
| `md_call_up_not_made` | A convocatória ainda não foi feita | The call-up hasn't been made yet |
| `btn_call_up` | Convocar | Call up |
| `btn_set_starting_team` | Definir equipa inicial | Set starting team |
| `btn_view_starting_team` | Ver equipa inicial | View starting team |

- [ ] **Step 1: Add `aClosedCallUpShowsOnlyItsPlayers`** to the jvmTest suite (`MatchDetailsBodyTest` in `jvmTest/.../ui/matchdetails/`). Make the list's player source a small internal function, `calledUpForDisplay(details): List<Player>`. Assert that for a details object with call-ups plus pool players, only the call-up players come back, goalkeeper first.
- [ ] **Step 2: Run it.** `./gradlew :app:shared:jvmTest --tests '*MatchDetailsBodyTest*'`. Expected: FAIL (unresolved).
- [ ] **Step 3: Implement** the screen, state and view model changes, the navigation and the strings, and delete the old rules and tests.
- [ ] **Step 4: Run** `./gradlew :app:shared:jvmTest` (whole suite). Expected: PASS.
- [ ] **Step 5: Commit.** Message: "Game screen: one step at a time before kickoff".

---

### Task 7: The starting team screen's two modes

**Files:**
- Create:
  - `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/livematch/StartingTeamContent.kt` (moved from `PreKickoffContent` in `LiveMatchScreen.kt`)
  - `livematch/StartingTeamMode.kt`
- Modify: `LiveMatchScreen.kt` (`IdleBody` calls the new content), `LiveMatchUiState.kt` (drop `openedLineup` and `lineupChanged` if unused), strings.
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/StartingTeamModeTest.kt`

**Interfaces:**
- Consumes: Task 2's `startingTeamComplete()`; the existing `LiveMatchActions.onSetLineup`, `onSaveLineup(onSaved)`, `onKickOff(halfLength)`; `PitchPanel`, `HalfLengthChip`, `FormationSheet`, `PitchPickSheet`.
- Produces:
  ```kotlin
  enum class StartingTeamMode { EDITING, SAVED }
  fun startingTeamMode(complete: Boolean, editRequested: Boolean): StartingTeamMode  // SAVED only when complete && !editRequested
  ```

**Behaviour, per `StartingTeam.dc.html`:**
- **Mode:**
  - `editRequested` is `rememberSaveable`, starting at `!details.startingTeamComplete()`. The mode is `startingTeamMode(complete, editRequested)`.
  - "GUARDAR EQUIPA INICIAL" calls `actions.onSaveLineup { editRequested = false }`. It waits for pending lineup saves; a refused save stays in editing.
  - "EDITAR" sets `editRequested = true`.
- **Header:**
  - Top bar: "Equipa inicial", the subtitle "{short date} · {hh:mm} · vs {opponent}" (portrait only), and a mode pill: "A editar" in amber `rgba(255,179,0,.16)` / `#FFC94D`, or "Guardada" in green `rgba(76,175,80,.18)` / `#81C784`.
  - Then the matchup strip, and a row with "FORMAÇÃO" plus the formation chip (opens `FormationSheet`; disabled when saved) and "Futebol de {teamSize}".
- **Pitch:** `PitchPanel` as today. Drag, taps and the formation are only enabled in editing with `canManageLiveMatch`. The half-length chip leaves `besideKeeper`.
- **Bench:** "SUPLENTES · {n}".
- **Footer, editing:**
  - "Faltam {n} posições" in amber with the warning icon, or "Todas as posições preenchidas" in green with a check.
  - "GUARDAR EQUIPA INICIAL", enabled only when complete and not submitting.
- **Footer, saved:**
  - "Duração da parte" ("Duração do jogo" when `match.halves == 1`) with `HalfLengthChip`.
  - Two buttons in a grid: "EDITAR" (outlined, `PitchGreenLight` border and text) and "INICIAR JOGO" (filled `PitchGreen`; the existing kickoff action and spinner).
- **Without `canManageLiveMatch`:** the saved look, read-only, with no footer buttons, plus the existing `msg_live_match_read_only`.
- **Landscape:** the existing side column (matchup, formation, bench grid) with this footer at its bottom. The top bar is 48dp.
- **Removed:** today's "Guardar" (leave keeping the team) and its `btn_save_lineup` string, if unused elsewhere.

**Strings:**

| key | PT | EN |
|---|---|---|
| `st_title` | Equipa inicial | Starting team |
| `st_editing` | A editar | Editing |
| `st_saved` | Guardada | Saved |
| `st_formation` | Formação | Formation |
| `st_format` | Futebol de %1$d | %1$d-a-side |
| `st_bench` | Suplentes · %1$d | Bench · %1$d |
| `st_positions_left` | Faltam %1$d posições | %1$d positions left |
| `st_positions_left_one` | Falta 1 posição | 1 position left |
| `st_all_filled` | Todas as posições preenchidas | Every position filled |
| `st_save` | Guardar equipa inicial | Save starting team |
| `st_edit` | Editar | Edit |
| `st_half_length` | Duração da parte | Half length |
| `st_game_length` | Duração do jogo | Game length |
| (existing `btn_kick_off`) | Iniciar jogo | Kick off → change EN to "Start game" |

- [ ] **Step 1: Write the failing tests** in `StartingTeamModeTest`:
  - `aCompleteTeamOpensSaved`: `startingTeamMode(true, false) == SAVED`.
  - `editingStaysEditingWhenComplete`: `(true, true) == EDITING`.
  - `aTeamThatLosesAPlayerGoesBackToEditing`: `(false, false) == EDITING`.
- [ ] **Step 2: Run them.** `./gradlew :app:shared:jvmTest --tests '*StartingTeamModeTest*'`. Expected: FAIL.
- [ ] **Step 3: Implement** `StartingTeamMode.kt` and `StartingTeamContent.kt`, and rewire `IdleBody`.
- [ ] **Step 4: Run** `./gradlew :app:shared:jvmTest` (whole suite, including `PitchLineupTest`, `LiveMatchSyncTest` and `BenchOrderTest`). Expected: PASS.
- [ ] **Step 5: Commit.** Message: "Starting team screen: editing and saved modes".

---

### Task 8: Docs, the draft-mode note, unused strings, final gate

**Files:**
- Modify: `REQUIREMENTS.md`, `TECHNICAL_DECISIONS.md`, `PROCESS_FLOWS.md`, both `strings.xml`.

- [ ] **Step 1: REQUIREMENTS.**
  - Rewrite the Phase 4 "Call-up management" bullet:
    - the four steps;
    - who sees what (the spec's table, in prose);
    - the call-up screen (rankings, the period with "Últimos 7 dias" default, position, header sorting);
    - the starting team's two modes.
  - Tick it `[x]` and point to the new TECHNICAL_DECISIONS section.
  - Under "Parent/Player Notifications", add the draft-mode note: a call-up draft saved on the server and not yet published, so parents aren't notified of one still being built; today saving closes it.
- [ ] **Step 2: TECHNICAL_DECISIONS.**
  - Add `## 90. The Call-up Flow` (the developer, 2026-12-04), covering:
    - saving closes the call-up;
    - "closed" and "saved" worked out from data the server already sends;
    - the ranking source (age group Full stats, final ranking, filtered on the device);
    - `CallUpPeriod`;
    - the starter removed with the call-up row (Task 1's test);
    - the starting team's modes (each change still sent live);
    - the decisions marked "my call" in the spec;
    - the draft mode for parents, later.
  - Add a line to §62 that §90 replaces who sees what.
- [ ] **Step 3: PROCESS_FLOWS §7.** Update the call-up flowchart: Convocar → call-up screen → save = closed → the game screen; a starter removed with the row empties their position.
- [ ] **Step 4: Remove unused strings.** For each string dropped by Tasks 5–7 (`btn_save_callup`, `btn_saving_callup`, `msg_squad_hint`, `msg_callup_not_ready`, `btn_start_match`, `btn_save_lineup`, `label_sort_name`), grep for it under `app/` and remove it from both `strings.xml` files only if nothing else uses it.
- [ ] **Step 5: Final gate.**
  - Run `./gradlew :app:shared:testAndroidHostTest :app:shared:jvmTest :app:coach:testAndroidHostTest`, then `./gradlew :app:androidApp:assembleDevDebug :app:coachAndroidApp:assembleDevDebug`, then `./gradlew :server:coach:test`.
  - Expected: all PASS.
- [ ] **Step 6: Commit.** Message: "Docs: the call-up flow; a draft mode for parents later".
