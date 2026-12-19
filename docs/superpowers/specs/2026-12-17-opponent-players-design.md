# Opponent players (scouting list) — design

**Design source:** Claude Design artifact `Eg2kVde4qhVLWJ36FXRPNK` (version `1797510519-ba42`). Read: `project/Scout.dc.html` (report, Players tab, add/edit sheet, player details, Opponent details) and `project/PreMatch.dc.html` (pre-match). The other files are states of these screens.

## Intent

A coach scouts the opponent's players during a game and wants to remember them for the next one. Players are saved under the **opponent**, which already belongs to the club (clubs app) or the space (coach app). A game links to the players seen in it. The pre-match screen shows the players to be aware of before the next game against that opponent.

## Decisions (developer, 2026-12-17 and earlier)

- One PR, organised into several commits (by me).
- The report's free-text **Best players** box is removed, with its column, API field, bundle field and UI. Alpha: no data kept.
- A player may be picked from those already saved for this opponent, so a second game links the same player.
- Who sees and edits: report readers (clubs: coordinators, admins, age-group staff; coach: space owner and staff). Never players or parents.
- Pre-match on a phone uses the design's **three tabs** (Detalhes | Convocatória | Adversário), default Adversário. On wide screens: Details on the left, right column with Convocatória / Adversário tabs.
- Label everywhere: **Jogadores a observar** (report, pre-match, Players tab).

## Fields

Shirt number (1–99), name, birth year (4 digits), position (Goalkeeper, Defender, Midfielder, Winger, Striker; PT: Guarda-redes, Defesa, Médio, Extremo, Avançado), notes. All optional. A row with every field empty is refused. The opponent comes from the game, never from the input.

## Screens (from the design)

### Report, Opponent tab
- Card "JOGADORES A OBSERVAR" with a count. Rows: number badge (dashed placeholder if none), name (fallback "Jogador sem nome · #n"), "year · position", notes clamped to 2 lines, "Visto em N jogos · último 14 dez" (or "Visto a 14 dez ·" in PT), result chip (V/E/D with score, in PT; W/D/L in EN).
- Row actions: "⋯" menu with "Editar jogador" and "Retirar deste jogo" (sub: "Continua na lista do AD Fontelas"). Removal only unlinks.
- "Adicionar jogador" opens the sheet. Copy: "Guardados de imediato" (saved straight away, outside the report's Save).
- Empty: "Ainda sem jogadores…" hint.
- Read-only viewers: no add, edit, or remove.
- The report's other fields (tactic, strengths, weaknesses, additional info) stay. Best players goes.

### Sheet (add player)
- "JÁ GUARDADOS DO AD FONTELAS": saved players for this opponent, search by number or name. Already linked ones are dimmed with an "Neste jogo" tag. Each row: "Visto em N jogos · último d".
- "Novo jogador" form: Número, Ano de nascimento, Nome, Posição (single select, deselectable), Notas. Primary "Adicionar a este jogo" or "Guardar" when editing. Errors: "É preciso preencher pelo menos um campo." and "Não foi possível guardar…" Saving state.

### Players tab (Opponents screen: Clubes | Jogadores)
- Search (name or number). Chips: Adversário (logo), Posição, Ano. "N jogadores" with "Limpar" when filters are on.
- Rows: number badge, name, "year · position", opponent logo with "{short} · Visto em N jogos · último d", chevron.
- States: loading (skeleton), empty ("Ainda sem jogadores adversários"), no results ("Nenhum jogador com estes filtros", "Limpar filtros"), error ("Não foi possível carregar…", "Tentar outra vez").

### Player details
- Header: badge, name, year · position. Notes card ("NOTAS"; "Sem notas." when empty).
- "VISTO EM N JOGOS": each game with day/month, team, competition type, score, result chip. Tapping opens that report.
- Edit and Delete in the top bar. Delete: confirm "Apagar este jogador?" with "Sai de todos os relatórios onde aparece. Não é possível anular." Read-only viewers see neither.

### Opponent details (existing screen)
- "JOGADORES" section with "Ver todos (n)", showing up to 5 rows. Empty: "Ainda sem jogadores guardados do AD Fontelas…".

### Pre-match (Match details, scheduled game)
- Phone: three tabs (Detalhes | Convocatória | Adversário), default Adversário. Each tab shows one section.
- Wide: Details left; right column with the Convocatória and Adversário tabs.
- Section header "JOGADORES A OBSERVAR · n" with "Ver todos". Up to 5 rows (same row as the report, with the result chip). Rows open the player's details.
- Empty: the section stays, with the hint text (the design shows it, so it is not hidden).
- Hidden entirely for viewers who aren't report readers.
- Loading: skeleton rows.

## Server

- **Tables** (both DBs, so shared): `opponent_players` (id, opponent_id, shirt_number, name, birth_year, position, notes, created_by, created_at, updated_at; index on opponent_id) and `match_opponent_players` (match_id, opponent_player_id; PK on both; cascade on either). Drop `match_reports.opponent_best_players`. Clubs `V42`, coach `V18`.
- **Rules:** a link needs the player's opponent to equal the match's opponent. An all-empty row is refused. Shirt number 1–99. Birth year as a sensible 4-digit year.
- **Report:** `MatchReportDetails` gains `opponentId` and `opponentPlayers` (with each one's last game, games seen, last result).
- **Routes:**
  - `POST /matches/{id}/opponent-players` (existing player id or new fields)
  - `DELETE /matches/{id}/opponent-players/{playerId}` (unlink only)
  - `GET /opponents/{id}/players?q=` (suggestions)
  - `GET /opponent-players` (Players tab: paged, filters: opponent, position, year, search)
  - `GET|PATCH|DELETE /opponent-players/{id}` (details include the games seen)
- **Pre-match:** `MatchDetails` gains `playersToWatch` (at most 5) and `playersToWatchCount`. Filled only before kickoff and only for report readers. A player qualifies when they were seen in a game of this age group, or their birth year is within the age group's years. Ordered by most recently seen. One query with joins.
- **Delete rights:** whoever can delete opponents.

## App

- Shared screens in `app/shared`, so both apps. New view-models for the sheet, Players tab, player details, and the pre-match section.
- Report's Best players is removed from `MatchReportUiState`, the editor, the read view and screen previews.

## Tests

- Server: opponent taken from the game; another opponent's player refused; all-empty row refused; shirt number and year limits; parents and players refused; unlinking keeps the player; deleting an opponent deletes their players; list filters and paging; pre-match inclusion (seen by this age group; year in range, never seen) and exclusion (seen only by another age group, year out of range; no year and not seen here); order and the 5-row cap with full count; empty for parents and players; empty after kickoff.
- App: view-model tests for the sheet, the Players tab, the player details, and the pre-match section (shown, hidden, "Ver todos" target, phone tab default).

## Docs (same PR)

REQUIREMENTS (Opponent entity and a roadmap item), TECHNICAL_DECISIONS §103 (model, rules, who sees it, pre-match rule, tab layout), PROCESS_FLOWS (new use cases, updated `GetMatchDetails`, schema).

## Clubs impact

New tables, a dropped column, and shared screens (report, Opponents, Opponent details, Match details). It all reaches the clubs app and its database.

## Open

- Privacy: other clubs' minors' names and birth years. The data-safety form, the privacy policy, and deletion with the space or account need updating before release.
- Plan tier: Free, as the report is Free.
