# Edit a Substitution's Minute — Design

Decided with the developer, 2026-12-15.

## Why
A coach sometimes forgets to log a substitution when it happens and logs it later, so it carries the wrong minute (the clock's minute when it was logged). They need to move it to the real minute, during the game and after it, without ever being able to produce a game that couldn't have happened (player B can't go off at 9' if he only came on at 10').

## Goals
- Change the **minute and half** of an existing substitution, while the game is live (including half time) and after full time.
- The substitution moves as one unit: its `SUBSTITUTION_OUT` and `SUBSTITUTION_IN` records always keep the same minute and half.
- An edit is **refused, with the reason named**, when the game would become impossible after it (developer's choice: refuse and explain, never move other records, never allow with a warning).
- After full time, the players' saved minutes played are recalculated from the edited events.
- Server and app use one shared rule, so the app can grey out impossible minutes and the server always has the last word.

## Non-goals
- Adding a substitution after the game (developer: edit only; a possible follow-up).
- Changing who went off or came on (delete it and log it again during the game, as today).
- Editing the minute of goals, cards or position changes from here (goals and cards already have the match record after the game).
- Games entered after the game (`enteredAfterGame`): they have no substitutions.

## Anti-goals
- A substitution whose two records end up at different minutes or halves (the pitch, the timeline and the minutes all pair them by minute).
- An edit that silently changes any other record.
- A rule that blocks every edit in a game because of an old inconsistency the edit didn't cause.
- App and server disagreeing on whether a minute is allowed.

## Approaches
1. **A dedicated server action that moves the pair, checked by a shared rule** (picked). One request carries the two event ids, the new minute and half; the server builds the game as it would be, checks it, saves both records in one transaction (or refuses), recalculates stats after full time, and tells every open screen.
2. A generic "edit any event's minute" action called twice (rejected): between the calls the substitution is split; other devices see a broken pitch.
3. Delete and log again (rejected): logging only works during the live game, and a failure halfway loses the substitution.

## Rules

### The order of things in a game
Everything is placed on one timeline ordered by **(half, minute, then the order it was logged — `createdAt`)**. The moved substitution keeps its `createdAt`, so among records at the same minute and half it keeps its place in the log order. Starters are on the pitch from 0' of the first half; state carries over the break.

### Being on the pitch "during" a minute
Minutes are coarse, so for goals, assists and the other player events a player counts as on the pitch **during minute M of half H** if they were on at any moment of it: they came on at or before (H, M) and had not gone off before (H, M). Coming on at 15' and scoring at 15' is valid; going off at 15' and scoring at 15' is valid too.

For the substitutions themselves the order matters, and the timeline order above is used: at the moment a substitution happens, the player going off must be on the pitch and the player coming on must be off it and not sent off.

### An edit is accepted when
1. **Both records belong together:** the two ids are a `SUBSTITUTION_OUT` and a `SUBSTITUTION_IN` of this match, ours (not the opponent's), with the same minute and half today. Otherwise 404/400.
2. **The half exists:** `period` is 1, or 2 only for a two-half game whose second half has started.
3. **The minute is inside that half** (`matchHalves(match, liveMinute)`): half 1 from 0 to its end (the live clock while it's running, the stored first-half end after it); half 2 from the half length to its end (the live clock while it's running, the stored full-time minute after it). During the live game a minute can never be past the current clock.
4. **No new clash:** the game after the edit has no clash that it didn't have before the edit. The clashes checked:
   - a substitution whose player going off isn't on the pitch at that moment;
   - a substitution whose player coming on is already on the pitch, or was sent off earlier;
   - a goal, own goal, assist, shot, shot on goal or foul by one of our players who isn't on the pitch during that minute (cards are left out: a player on the bench can be booked).

   **Not clashes** (developer, 2026-12-15): what the app saved by itself rather than what the coach entered. A position change saved during the game (`MatchLineupChange`) still showing the player who, after the edit, had already gone off, and an opponent goal's recorded goalkeeper (§86). Otherwise the main case (a substitution forgotten, then a position change, then the late log) could never be fixed. The goalkeeper stays as recorded (correctable in the match record after the game); saved arrangements are adapted when the timeline is replayed (below).

   "No new clash" means each clash is compared before and after: an edit is refused only for clashes it creates. A clash is identified by (kind, player, the offending record's id); one in the after list but not the before list is new. A clash already in the game (for example a goalkeeper picked in the match record who didn't play) neither blocks nor is fixed by the edit.
5. **Who may do it:** the age group's staff with the live-game permission (`requireManageLiveMatch`), the same as the match record. While the game is live, only the person managing it (`requireLiveManager`), as for logging events. A game that is neither live nor finished (scheduled, cancelled) is refused.

A refusal says which clash, in terms the coach knows, for example: "Rodrigo scored at 12' and would only come on at 14'", "Tiago only comes on at 10', so he can't go off at 9'", "Tiago was sent off at 30'". The server returns a structured reason (a code plus the player, the record and its minute) so the app can show it in the user's language.

## How it's built (decided parts)
- **Shared rule** in `common` (next to `MatchMinutes.kt`), a pure function used by the server and the app:
  `checkSubstitutionMove(match, callUps, events, lineupChanges, outEventId, inEventId, minute, period, liveMinute): SubstitutionMoveCheck`, returning either `Allowed` or `Refused(clash)`, where the clash names its kind, the player, the other record (if any) and its minute and half. It works out who is on the pitch over the whole timeline from the starters, substitutions and red cards; it builds the clash list for the game before and after the move and refuses on any clash only in the after list.
- **Server:** `PATCH /v1/matches/{matchId}/substitutions` with `{ outEventId, inEventId, minute, period }`, in `server/web` routes, a use case in `server/core` (`MoveSubstitutionUseCase`). One transaction: load match, call-ups, events, lineup changes; check; update both events; if the game has finished and has stats (`fullTimeMinute != null`), rebuild its stats lines with `MatchPlayerStatsCalculator`, keeping each player's `started` and `rating` and taking the recalculated `minutesPlayed`. After the commit, publish the two changed events on the live socket (`LiveMatchUpdate(event = …)` each) and the club's matches socket as other event changes do. A refusal is a 400 with the structured reason.
- **Order fix:** the timeline replay (`MatchTimeline.kt`) applies changes by (half, minute, `createdAt`) instead of `createdAt` alone, so a substitution moved earlier replays in the right place. When a saved arrangement is replayed and places a player who is no longer on the pitch at that moment, the player who came on for him takes his slot (if he's on the pitch and not already placed); otherwise the slot is left empty. The stored arrangement itself is never changed. `currentPitchSlots` keeps its current behaviour (substitutions logged after the saved arrangement, by `createdAt`), which stays correct for the pitch as it is now.
- **App, during the game:** tapping a substitution in the live game's event list (the paired row that today can be deleted) offers "Change minute": a minute stepper and, in a two-half game, the half. Minutes the shared rule refuses are shown disabled with the reason; Save sends the request and shows the server's refusal if it still comes (another device may have changed the game).
- **App, after the game:** the same action on a substitution in the finished match's events and timeline, for whoever may edit the record.
- **Docs:** TECHNICAL_DECISIONS §70 (substitutions' minutes can now be changed after the game, and minutes played follow), a new section for this feature; PROCESS_FLOWS for the new use case.
- **Clubs impact:** the rule, the use case, the route and the timeline order are shared, so the clubs app and server get the feature too.

## Unit tests (the shared rule — the heart of it)
Each test builds a small game (starters, call-ups, events with half, minute and log order) and calls `checkSubstitutionMove`.

**Allowed moves**
1. Developer's example, valid side: A→B at 10', B→C at 15'; move B→C to 11' → allowed.
2. Move a late-logged substitution back to its real minute when nothing else involves the two players → allowed.
3. Move to the same minute as the substitution that brought the player on (A→B at 10', move B→C to 10'; B→C logged later) → allowed (B plays 0').
4. Move a substitution from half 2 to half 1 when both players' records allow it → allowed.
5. Incoming player scores at 15'; move his entry to 15' → allowed (on during that minute).
6. Outgoing player scores at 15'; move his exit to 15' → allowed.
7. Yellow card on the bench before coming on → allowed (cards don't need the pitch).
8. An old clash in the game unrelated to the move (goalkeeper who didn't play) → still allowed.
9. Rolling substitutions: A off for B at 10', B off for A at 20'; move the second to 12' → allowed.

**Refused moves**
10. Developer's example: A→B at 10', B→C at 15'; move B→C to 9' → refused, "B only comes on at 10'".
11. Move A→B to 16' when B→C is at 15' → refused (B would go off before coming on).
12. Incoming player C scored at 12'; move C's entry to 14' → refused, names the goal.
13. Same for an assist, a shot and a foul by the incoming player.
14. Outgoing player scored at 20'; move his exit to 18' → refused.
15. Player coming on was sent off at 30'; move his entry to 31' → refused.
16. Player going off got a red card at 25' (already off); move his exit to 26' → refused.
17. Our goalkeeper is recorded on an opponent goal at 20'; move the keeper's exit to 18' → **allowed** (the recorded keeper is not a clash), and the goal keeps its recorded keeper.
18. A position change saved at 12' has A in a slot; A's exit (logged late) moves to 8' → **allowed**; replaying the timeline puts B in A's slot in the 12' arrangement.
19. Minute past the live clock (live at 30', move to 31') → refused.
20. Minute outside its half (half 1 ended at 27', move to 28' in half 1; half 2 before the half length) → refused.
21. Half 2 before the second half has started, or in a one-half game → refused.
22. Ids that aren't a pair: two OUTs, records from another match, an opponent's record, a pair with different minutes → refused (not found / not a substitution).

**Ordering and ties**
23. Two substitutions at the same minute and half run in log order: A→B then B→C both at 10' is fine; the reverse log order is refused.
24. Half matters more than minute: a first-half stoppage minute (47', half 1) comes before 46' of half 2 (two-half game, half length 45').

**Server use case** (`MoveSubstitutionUseCase`, with fakes): both records saved together or neither (a refusal changes nothing); permission refused for someone without the live-game permission, and for staff who aren't the live manager during the game; scheduled or cancelled game refused; finished game → stats lines rebuilt with new minutes and the same `started` and `rating`; both events published on the live socket.

**Timeline:** a substitution moved earlier than one logged before it replays in minute order (timeline entries and positions follow); a saved arrangement that lists a player already gone off shows the player who replaced him in that slot, or the slot empty when nobody did.

**App:** the minute picker disables refused minutes using the shared rule; a server refusal shows its reason; a successful edit updates the event list, pitch and minutes.

## Calls made after review (Claude, 2026-12-15; the developer can change them)
- Records without a stored half (`period == null`, from before it existed) are placed the way `minutesFor` already does: compared with `secondHalfStartedAt`.
- A finished game without saved stats (`fullTimeMinute == null`) can still be edited; its minute bounds come from `matchHalves` as usual, and no stats are rebuilt.
- The request must name a pair exactly as the existing pairing finds it (`SUBSTITUTION_OUT` matched to the next `SUBSTITUTION_IN` at the same minute in log order); anything else is refused as not a substitution. The pairing function is shared, so the timeline, the pitch and the check agree.
- Rebuilt stats: a player who had no line gets `started` from the call-up and no rating; everyone else keeps their `started` and `rating`.
- Two devices editing at once: last save wins; the check runs inside the same transaction as the save, so whichever save goes through was valid against the game as it then was.

## Left to the builder
- Exact type names for the clash reasons and their wire format.
- The app's sheet layout (using the shared components).
- How the existing paired sub row opens the edit (long press vs a menu).
