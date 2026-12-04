# The game screen, call-up and starting team: design

Approved in conversation with the developer, 2026-12-04. Both apps (clubs and coach): the screens are
shared (`app/shared`), so every change lands in both.

## Why

The game screen before kickoff is one long list: the whole squad with ticks, "Save call-up", then
"Start match". It doesn't say where the game stands or what the next step is, and people who can only
view the game see no players at all. The developer wants clear steps, each with its own button:
**call up → close the call-up → set the starting team → start the game**, and a view that depends on
what the person may do.

## Goals

- The game screen shows where the game stands and offers the one next step the person may take.
- The call-up gets its own screen, a table with the players' final ranking, a period filter, a
  position filter and sorting by tapping a header, as in Full stats.
- A closed call-up shows only the called-up players, to everyone who can open the game.
- The starting team screen (today's pre-kickoff pitch) has an editing mode and a saved mode, with
  "Iniciar jogo" and "Editar" in the saved one.

## Non-goals

- No server changes: "closed" and "saved" are worked out from data the server already sends.
- No draft call-up kept on the server (see "Later" below).
- The live game, a finished game's tabs, "Introduzir resultado" and the match edit sheet don't change.
- The pre-kickoff pitch's own interactions (tap a position, hold to drag, formation and team size
  sheets, flipping the pitch) don't change.

## Anti-goals

- The word "onze" (or "XI") anywhere: games are 5, 7, 9 or 11-a-side. The starting team is the
  "equipa inicial".
- A view-only person seeing a half-made call-up, rankings, or any button.

## Approaches considered

1. **Its own call-up screen (picked).** The game screen keeps the details, the closed call-up and one
   button; "Convocar" / "Editar convocatória" open a full-screen call-up table. Room for filters and
   rankings, a clear way in and out of editing, and the rankings load only for people who edit.
2. **A second tab on the game screen (Detalhes | Convocatória).** No new screen, but a finished game
   already has bottom-bar tabs, the filters and rankings crowd a tab, and a half-done call-up is easy
   to lose between tabs.

Closing the call-up, also decided: **saving it closes it** (option A). The alternative, a draft kept on
the server and a separate "publish" step, needs a new state on both servers and isn't needed while
parents aren't notified of call-ups.

## States, from existing data

- **Call-up closed:** the saved call-up has at least the game's team size (`savedIds.size >=
  minimumCallUp()`), as "ready" is today. Below that, or none: not closed.
- **Starting team saved:** every position of the game's team size is filled in the stored line-up
  (`storedSlots()` resolved against the call-up has `teamSize` players). Otherwise: not saved.
- A starting team is only possible once the call-up is closed. If the call-up is reopened and saved
  without a starter, that player's position empties (below), so the team is no longer saved.

## The game screen (Match details), before kickoff

Rights are the existing flags: **can call up** = `canManageCallUps`, **can start the game** =
`canManageLiveMatch`, **view only** = neither. In the coach app everyone in the age group has both
(`CoachAccessPolicy`), so the other views only occur in the clubs app.

The header, status band and details card stay as they are. Below the details, the call-up section and
one bottom button:

| Who | Call-up not closed | Call-up closed, no starting team | Starting team saved |
|---|---|---|---|
| View only | details only (no message) | called-up players, read-only | same |
| Can call up | "Ainda não há convocatória" + **CONVOCAR** | players + "Editar" in the section header | same |
| Can start the game | "A convocatória ainda não foi feita" | players + **DEFINIR EQUIPA INICIAL** | players + **VER EQUIPA INICIAL** |
| Both | "Ainda não há convocatória" + **CONVOCAR** | players + "Editar" + **DEFINIR EQUIPA INICIAL** | players + "Editar" + **VER EQUIPA INICIAL** |

- The called-up players are listed read-only, sorted by position (goalkeeper to striker), with the
  section title "Convocatória · {n}". The player row is the app's usual one (photo/number badge, name,
  position). No rankings on this screen.
- "Editar" opens the call-up screen with the saved call-up ticked.
- **DEFINIR / VER EQUIPA INICIAL** open the starting team screen (today's `Screen.LiveMatch` in its
  SCHEDULED phase). Kickoff happens there, because the half length is picked there.
- View-only people don't see the starting team before kickoff (unchanged: they have no button to it).
- "Introduzir resultado" stays where it is today, for whoever has it today.
- LIVE / HALF_TIME, FINISHED and CANCELLED: unchanged. A finished game keeps its tabs.

This replaces the rule of 2026-10-23 (TECHNICAL_DECISIONS §62, `CallUpSection.HIDDEN`) that a
view-only person sees no players.

## The call-up screen (new)

A new shared screen, `Screen.CallUp(matchId)`, for people who can call up. Opened by **CONVOCAR** and
by "Editar". Title "Convocatória", subtitle the game ("Sáb 14 nov · vs Benfica").

- **Filters** (chips in one row, each opening a bottom sheet, as in Full stats):
  - **Período:** "Últimos 7 dias" (the default), "Último mês" (the last 30 days, a rolling window
    like the 7 days: the developer's examples, the 30 days my call), "Esta época" (the season's first
    day to today), "Personalizado" (from / to, Full stats' date pickers). Only the ranking uses it.
  - **Posição:** "Todas as posições" (default), then each `PlayerPosition` (Guarda-redes, Defesa, Médio, Extremo, Avançado). It only filters the rows shown: a
    ticked player hidden by the filter stays called up, and the footer count still counts them.
  - No season filter: the age group is in one season.
- **The table:** columns ✓ · Jogador · Posição · Ranking.
  - The ranking is the **final ranking** only (games and trainings together, an absent training as 0,
    two decimals, in the ranking colour bands), worked out with Full stats' own code from the age
    group's Full stats data (`GET /age-groups/{id}/full-stats`, filtered on the device by the period).
    No games or training ranking columns. An unrated player shows "—".
  - **Sorting:** tap Jogador, Posição or Ranking to sort by it, tap again to reverse, with the arrow by
    the header, as in Full stats. Opens on Ranking, highest first; unrated players always last; the
    position sorts goalkeeper to striker first.
  - Tapping a row ticks or unticks the player. Rows don't move when ticked.
  - A player in the saved starting team carries a small "Equipa inicial" tag (my call), so it's clear
    unticking them changes the team.
  - Disabled players can't be newly ticked (the server already refuses them).
- **Where the ranking can't be shown:** someone who can call up but may not see ratings (a clubs-app
  permission setup), or a coach-app plan without Full stats: the Ranking column and the period chip
  aren't shown, and the table opens sorted by position. The server decides, as it does today.
- **Footer:** "{n} convocados · mínimo {teamSize}" and **FECHAR CONVOCATÓRIA**, disabled below the
  minimum or while saving. It saves the call-up (the existing `ManageCallUpsUseCase` request), and on
  success goes back to the game screen, which reloads.
  - If the save unticks players in the saved starting team, a confirmation first (my call): "{Nome}
    está na equipa inicial. Ao sair da convocatória, a posição fica vazia." with "Fechar convocatória"
    and "Voltar". One player named; several: "{n} jogadores estão na equipa inicial…".
- **Leaving without closing** (back, with changes): the existing "discard changes?" dialog.
- The "call-up ready" notification is unchanged (sent by the server on a ready save).

## Removing a starter from the call-up

The starting team is stored on each player's call-up row (`pitch_slot`). Saving a call-up without a
player deletes their row (`ExposedMatchRepository.manageCallUps`), so their position empties on the
server and the pitch shows it empty. This already works; the build adds a server test that pins it
(a call-up saved without a starter leaves that slot empty in `GET` match details) and the app's
"starting team saved" check follows from it: the team is incomplete, so the game screen shows
**DEFINIR EQUIPA INICIAL** again and the starting team screen opens in editing.

## The starting team screen (today's pre-kickoff pitch)

Two modes. Only people who can start the game reach it before kickoff.

- **Editing:** the pitch as today. Each change is still saved as it's made (today's behaviour, so other
  staff phones see it live). "Faltam {n} posições" while positions are empty. One button,
  **GUARDAR EQUIPA INICIAL**, enabled once every position is filled; it switches to the saved mode.
- **Saved:** the pitch read-only with the players in place, the bench ("Suplentes") under it, the
  half-length picker ("Duração da parte"), and two buttons: **EDITAR** (back to editing) and
  **INICIAR JOGO** (kicks off as today's "Iniciar jogo").
- **Which mode opens:** saved if the stored team is complete, editing otherwise. A half-done team stays
  on the server, so leaving and coming back carries on.
- Back from either mode returns to the game screen. Today's separate "Guardar" (leave keeping the
  team) goes: every change is already stored.
- Lying down (landscape), the existing two-pane layout stays, with these buttons in place of today's.

## Later (to note in the same PR)

In the clubs app, players and parents who can open a game already see its call-up once it's closed
(saved with at least the game's team size): view-only people see the call-up once it's done. The
**draft mode** matters when parents are *notified* of call-ups (REQUIREMENTS "Parent/Player
Notifications", not started): saved on the server but not yet published, so they aren't told about a
call-up still being built. Today saving closes it. The build adds this note to REQUIREMENTS (under
the parent notifications item), to TECHNICAL_DECISIONS, and as a comment by the "closed" rule in the
code.

## Copy (PT, the app's language; EN alongside)

| PT | EN |
|---|---|
| Convocar | Call up |
| Convocatória · {n} | Call-up · {n} |
| Editar | Edit |
| Ainda não há convocatória | No call-up yet |
| A convocatória ainda não foi feita | The call-up hasn't been made yet |
| Fechar convocatória | Close call-up |
| {n} convocados · mínimo {m} | {n} called up · minimum {m} |
| Período / Posição | Period / Position |
| Últimos 7 dias / Último mês / Esta época / Personalizado | Last 7 days / Last month / This season / Custom |
| Equipa inicial | Starting team |
| Definir equipa inicial | Set starting team |
| Ver equipa inicial | View starting team |
| Guardar equipa inicial | Save starting team |
| Faltam {n} posições | {n} positions left |
| Iniciar jogo | Start game |

The confirmation's text, and the EN copy, are for the developer to check.

## Docs to update in the build

- REQUIREMENTS: the Phase 4 call-up bullet (who sees what, the call-up screen, the starting team
  modes) and the parent-notifications note.
- TECHNICAL_DECISIONS: a new section superseding §62's "who sees what" and describing the call-up
  screen, the ranking source, and the starting team's two modes; §62 gets a pointer to it.
- PROCESS_FLOWS: §7's call-up flow (closing = saving; the starter removed with the call-up row).

## Left to the builder

- The pre-kickoff code lives in `LiveMatchScreen.kt` (1,600+ lines): splitting the starting team
  screen's modes into their own file is fine.
- Reusing Full stats' table, chips and period sheet as shared components rather than copying them.
- How the call-up screen hands "saved" back to the game screen (the existing
  `KEY_CLUB_STRUCTURE_CHANGED`-style savedStateHandle flag or a reload on return).
- The design (Claude Design, prompt in `2026-12-04-call-up-flow-design-prompt.md`) fixes the look;
  where it differs from this document on layout, the design wins; on behaviour, this document does.
