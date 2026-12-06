# Age group Home tab (open items), open-items badge on the age groups list, and tappable teams in Stats

## Context
The clubs app shows what is still open on its club Home tab ("Needs you", built by `GetClubHomeUseCase` on the clubs server). The coach app has no such overview, and the coach server has no `/home` endpoint. The age group screen (shared, `app/shared/.../agegroupdetails/`, used by both apps) opens on Stats and its Teams tab shows nothing open. Also, Stats' "Results by team" rows (`AgeGroupTabs.kt` L265-310) can't be tapped to open the team.

Outcome:
1. A **Home** tab on the age group, in **both apps**, first and default: the teams list plus a **"Por resolver" / "Open items"** card. It replaces the Teams tab.
2. The age groups lists (coach home, clubs Age groups tab) show a count badge per age group with open items.
3. Team names in Stats open the team.

## Decisions (developer)
- Home holds the teams list and the open items; the Teams tab goes. Both apps.
- Item kinds on the age group Home: **call-ups unsent**, **match report / result missing**, **training ratings pending**. Clubs also keeps **no coach assigned** (coach never needs it: the owner is on every age group with no staff row, `StaffUseCases.kt` L209/L221). Plan-missing items stay on the club Home only.
- Heading copy is neutral: "Por resolver" / "Open items"; empty state "Nada por resolver" / "Nothing open". Neutral avoids the tu/você split (shared PT strings are formal, the coach app is informal, and there's no per-app override of shared strings).

## Changes from the review (why the plan changed)
- **The rules can't move to server/core as they are.** `GetClubHomeUseCase` depends on `ClubPermissionRepository` and `CheckUserPermissionUseCase`, which are clubs-only (the coach database has no permission table). Fix: extract only the rule computation; visibility is injected.
- **Training applies to coach.** The coach app has training on (`CoachKoin.kt` L78) but it's Pro-only (`Plans.kt` L52). Ratings items on a space without training would point at a locked screen, so they're filtered by plan.
- **The two list screens use different models.** Coach home uses `SpaceAgeGroup` (`GET /v1/spaces`); clubs uses `List<AgeGroup>` (`GET /age-groups?clubId=`). One field can't serve both.
- **Call-up items open the match, not the call-up screen** (as clubs does, `HomeTab.kt` L200/211); the call-up is opened from match details.
- **No tab is passed in navigation** (`Screen.AgeGroupDetails(ageGroupId)` only), so there's no deep-link mapping to do; but the "Go to teams" button on the Stats empty state and the strip's Teams cell must point at Home.
- **Cost on the coach home list:** the clubs rules load a club's full match history with no limit (`ExposedMatchRepository.kt` L58-61) and look up call-ups one match at a time. Scope and batch them before running them per space.

## Approach
**Server: one rule set, injected visibility**
- New `server/core` function, e.g. `AgeGroupOpenItems.compute(input, visible)`: pure rules over already-loaded data (matches, completed report ids, call-up match ids, sessions and ratings) returning `ClubHomeAlert`s (`common/.../model/Models.kt` L1529). `visible(type, ageGroupId)` decides who sees what.
  - Clubs supplies the current permission logic (`seesWholeClub` L142, `alertTeamIds` L153-161, MANAGE_CALL_UPS / MANAGE_LIVE_MATCH / MANAGE_MATCH defaults and overrides). `GetClubHomeUseCase` calls the function; its 15 tests (`GetClubHomeUseCaseTest.kt`) must stay green unchanged.
  - Coach supplies `CoachAccessPolicy` rules: owner sees all; staff see their age groups; skip plan-locked age groups and locked staff (`CoachAccessPolicy.kt` L63-73, L170-172); drop ratings items when the space's plan has no training.
- Loading, shared by both callers: matches for the **current season only**; call-ups for the scheduled matches in the 5-day window in **one batched query** (new repository method, e.g. `getMatchIdsWithCallUps(matchIds)`); completed reports already batched (`getCompletedMatchIds`); sessions and pool players only for age groups with ratings open.
- Endpoints: `GET /age-groups/{id}/home` on both servers (coach `StructureRoutes.kt` ~L129, clubs `AgeGroupRoutes.kt` ~L97), access-checked like `/details`.
- Coach list: add `openItems: Int` to `SpaceAgeGroup` (`common/.../model/CoachSpace.kt` L229), filled in `GetSpacesUseCase` (`SpaceUseCases.kt` L208-241) by one computation per space, counted by age group. `SpaceDetails` reuses `SpaceAgeGroup`, so it gets it too.
- Clubs list: no server change. `ClubDetailsViewModel` already loads the club Home; count its alerts by `ageGroupId` (only the age-group kinds) for the badge.
- Timezone: one zone for the "today" and 5-day window (coach seasons use UTC, `CoachSeasons.kt` L19; clubs uses the system default, L81). Use the same as today on each server; note it in TECHNICAL_DECISIONS.
- A space with no season yet returns no items.

**Shared app (`app/shared`)**
- `AgeGroupTab` (`AgeGroupDetailsUiState.kt` L54-55): add `HOME` first, remove `TEAMS`; the ViewModel opens on `HOME` (`AgeGroupDetailsViewModel.kt` L101-103). Update the tab icon and label (`AgeGroupDetailsScreen.kt` L227/236), the dispatch (L369-373), the strip's Teams cell (L464), the Stats empty state's `onGoToTeams` (L364, `AgeGroupTabs.kt` L168/198/209), the previews (L574/589) and the KDocs (L63-65, UiState L54).
- New `AgeGroupHomeTab`: teams (reuse `AgeGroupTeamsTab`'s `TeamCard` and "Create team", `AgeGroupTabs.kt` L450-531), then the open-items card.
- Move `NeedsYouSection`, `AlertRowContent` and their private helpers (`alertText`, `reportDotColor`, `reportPlayedLine`, `weekdayLabel`, `SectionTitle`, `REPORT_GROUP_THRESHOLD`, …, `HomeTab.kt` L161-509) from `app/clubs` to `app/shared`; the club Home keeps using them. Make `onEditPlan` optional (age group Home has no plan items). Give the section a title parameter so the age group Home passes "Por resolver" while the club Home keeps "Precisa de si".
- ViewModel: load open items in `load` (L113-132) as its own launch, and in `refresh` (L138-167) as an `async`, best-effort like clubs' Home.
- Tap targets: report, result and call-up items open `MatchDetails`; ratings open `RateTraining` (both registered in `SharedScreens.kt`, so both apps have them); "no coach" (clubs) opens the Members tab.
- Stats: add `onOpenTeam` to `ResultsByTeamCard` and make the team name tappable; rows carry `teamId` (`TeamSeasonRecord`, `SeasonStats.kt` L182-192).
- Badge: no shared count badge exists. Add one in `components/` (e.g. `CountBadge`), and use it in coach `HomeAgeGroupCard` (`HomeAgeGroupCard.kt` L76) and clubs `AgeGroupCard` (`ClubDetailsScreen.kt` L461).
- Clean up the stale "training is false in the coach app" comments (`AgeGroupDetailsScreen.kt` L248, `SharedScreens.kt` L43-45, `AppFeatures` KDoc).

**Copy** (`app/shared/src/commonMain/composeResources/values{,-pt}`)
- Reuse `msg_home_*` for item text.
- New: tab "Home" / "Início"; heading "Open items" / "Por resolver"; empty "Nothing open" / "Nada por resolver"; badge "%1$d open" / "%1$d por resolver".

## Tests
- Server core: `AgeGroupOpenItems` per rule (call-up within 5 days, result missing after kickoff, finished match with no report, ratings pending) and "resolved item disappears".
- Clubs: the 15 `GetClubHomeUseCaseTest` tests unchanged and green.
- Coach: owner sees all; staff see only their age groups; ratings hidden when the plan has no training; locked age groups skipped; no "no coach" item; `/age-groups/{id}/home` 200 and 403; `GET /v1/spaces` carries `openItems`.
- Shared jvmTest: Home is first and opens by default; badge hidden at zero; clubs badge counts only age-group kinds.

## Docs (same change)
- `REQUIREMENTS.md`: age group Home, list badge, Stats-to-team link.
- `PROCESS_FLOWS.md`: `/age-groups/{id}/home`, `GET /v1/spaces` `openItems`, the shared open-items computation.
- `TECHNICAL_DECISIONS.md`: one rule set with injected visibility; season-scoped and batched loading; neutral heading copy.

## Clubs impact (flag)
- Clubs age groups lose the Teams tab and get Home; open items appear on both the club Home and the age group Home (developer accepted).
- `GetClubHomeUseCase` is refactored onto the shared rules (behaviour unchanged, guarded by its tests).
- New clubs endpoint `/age-groups/{id}/home`; clubs Age groups tab gets the badge.

## Verification
- `./gradlew :server:core:test :server:clubs:test :server:coach:test`.
- `./gradlew :app:shared:compileKotlinWasmJs :app:shared:jvmTest` and compile both apps (`:app:coachAndroidApp:compileDevDebugKotlin`, clubs Android).
- Fold5, coach app on the local coach server: Home opens first; teams open; open items match what's pending (a scheduled match within 5 days with no call-up, a finished match with no report); a Free space hides ratings items; the home list badge shows the count; a Stats team name opens the team.
- Clubs app on the local clubs server: club Home "Needs you" unchanged; age group Home shows the same age-group items; the Age groups tab badge matches.

## Critical files
- `server/clubs/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/GetClubHomeUseCase.kt`
- `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/` (new `AgeGroupOpenItems`)
- `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/domain/SpaceUseCases.kt` (`GetSpacesUseCase`), `.../coach/routes/StructureRoutes.kt`, `CoachAccessPolicy.kt`
- `common/src/main/kotlin/com/sportssoftw/squadcall/model/CoachSpace.kt` (`SpaceAgeGroup`), `Models.kt` (`ClubHomeAlert`)
- `app/shared/.../agegroupdetails/AgeGroupDetailsUiState.kt`, `AgeGroupDetailsScreen.kt`, `AgeGroupDetailsViewModel.kt`, `AgeGroupTabs.kt`
- `app/clubs/.../clubdetails/HomeTab.kt`, `ClubDetailsScreen.kt`; `app/coach/.../HomeAgeGroupCard.kt`

---

## Design prompt for Claude Design

> Design three things for Squadcall's age group screens, used by both the coach app and the clubs app (Android, Material 3 look, Portuguese and English). Use the app's existing components and colours (PitchGreen accent, white cards with a grey outline, carbon header). Copy must read naturally whether the app speaks informally or formally, so keep it neutral.
>
> **1. Age group screen, new Home tab (first, opens by default).** Replaces the Teams tab. Two sections, top to bottom:
> - **Teams:** heading "Equipas · N" ("Teams · N") with "+ Criar equipa" for staff. Each team is a card: name, "N jogadores utilizados", W/D/L, goals, a "PRÓXIMO" chip with the next fixture. Tapping a team opens it.
> - **Por resolver** ("Open items"): one card of rows, each a short sentence and a chevron. Examples: "3 convocatórias por enviar para sáb 14 dez"; "Relatório do jogo por preencher: Sporting vs Benfica"; "Resultado em falta: Benfica vs Porto"; "4 treinos precisam de avaliações". Rows separated by hairlines. Three or more of one kind collapse into one expandable row. Empty state, calm: "Nada por resolver". On wide screens or landscape, teams and open items side by side.
>
> **2. Age groups lists** (coach home grid card, clubs age group card). A small badge with the open-items count when there are any ("2 por resolver" / "2 open"), in an accent that reads as a notice, not an error. No badge at zero. The card's existing content stays as is.
>
> **3. Stats tab, "Results by team".** Team names become tappable: a clear affordance (a chevron, or a pressed state) without changing the card's look. The last-five result squares keep opening their match.
>
> Deliver: Home tab in portrait and landscape, with items and empty; both list cards with and without a badge; the Stats team row. Give spacing, type styles (the app's existing ones) and touch targets (at least 48 dp). Show the Portuguese copy and check the longest strings fit.

---

## Design
Claude Design artifact "Squadcall Coach — Escalões, espaço e assistente": `AgeGroupHome`, `AGHomeSpec`, `AgeGroupListCards`, `ResultsByTeam` (2026-12-06).
