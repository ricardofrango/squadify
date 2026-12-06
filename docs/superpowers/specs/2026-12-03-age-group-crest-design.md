# Our team's crest in the coach app — design

**Status:** proposed 2026-12-03. Topic 1 of the spaces discussion. Topic 2, a Home made only of age groups, goes to a design prompt first.

## Why

In the coach app, our side of a game has no picture. The age group has a crest: the club it plays for, set in the age-group wizard (`age_groups.logo_url`) and shown on Home. But the shared game screens draw our side with the club's logo (`club.logoUrl` / `clubLogoUrl`). In the coach app that's the space's logo, which is never set, so our side always shows initials. The coach can't change an age group's crest after the wizard either.

## Decision context

We're keeping the space, the coach database's `clubs` row. It owns the opponents, plan and Play subscription, ads, sport and seasons. Every alternative either rebuilt it under another name or duplicated the opponents. We're not renaming the table either, because the clubs server shares it. See the conversation of 2026-12-03.

## Goals

- In the coach app, our side shows the **age group's crest** wherever it appears:
  - the game lists (Age group details, Team details)
  - Match details, including a finished game's body
  - the live game (scoreboard, action sheet, summary)
  - Opponent details' game rows
  - push notifications
- The owner, and whoever may edit the age group, can **change or remove the crest** from Edit age group.

## Non-goals

- The Home redesign (topic 2), which goes through the design prompt first.
- Any change to the clubs app: it keeps the club's logo everywhere.
- Copying a new crest to the other age groups of the same club. Each age group's crest is its own (see "My calls").

## Approaches considered

1. **Choose the logo per app on the client, through `AppFeatures.spaces`.** *(Picked.)* `MatchDetails`, `AgeGroupDetails` and `TeamDetails` already carry `ageGroup`, whose `logoUrl` is the crest. The screens pick `ageGroup.logoUrl` in the coach app and the club's logo in the clubs app. No API change for these screens.
2. **The coach server puts the crest in the club logo fields** (`clubLogoUrl`, `club.logoUrl`). No client change, but the field would lie about what it holds, and the space's own logo would have nowhere to go. Rejected.
3. **Fall back from the crest to the club logo in both apps** (`ageGroup.logoUrl ?: club logo`). This is simpler, but an age group imported from the coach app into a club would then show its coach crest in the clubs app. Rejected.

## Design

### App (shared screens)

- One helper decides "our logo" for a game's side: `ageGroup.logoUrl` when `AppFeatures.spaces`, otherwise the club's logo as today. The screens that draw our side use it:
  - `AgeGroupTabs`, `TeamDetailsScreen` (the match lists)
  - `MatchDetailsScreen`, `FinishedMatchBody`
  - `LiveMatchScreen` (the scoreboard, the team action sheet, the summary)
  - `OpponentDetailsScreen`
- With no crest, the side shows initials as it does today.
- **Opponent details** lists games from several age groups, so a single `clubLogoUrl` can't serve it. `OpponentDetails` gains `ageGroupLogoUrls: Map<String, String>` (age group id → crest path, default empty). The row finds its team's age group through `teams`.

### Edit age group

- A crest header like the Opponent form's `LogoHeader`, with "Change" and "Remove". It shows only in the coach app (`spaces && photos`), for users who can edit the age group.
- The image is sent with Save through the existing `POST`/`DELETE /age-groups/{id}/logo` endpoints (`UploadAgeGroupLogoUseCase`, gated by `requireEditAgeGroup`).
- When an upload fails, the rest of the form still saves, and the user is told the crest wasn't saved, the same way the wizard handles it.

### Server

- **`GetOpponentDetailsUseCase`** (shared) fills `ageGroupLogoUrls` from the age groups of the listed teams. The clubs server fills it too, and the clubs app ignores it.
- **Push notifications:** the shared `FirebaseAdminPushNotificationService` currently looks up "our" picture by `clubId`. It changes to look it up from the whole `PushLink`.
  - The clubs server passes `link.clubId` and keeps the club logo, so nothing changes for clubs.
  - The coach server uses the crest of the link's age group. When the link has only a match, it finds the age group through the match's team. With no crest, it falls back to the space logo.
- **A public address for a crest:** `/v1/public/age-groups/{id}/logo/{imageId}.png`, on the same pattern as the opponent logo (`PublicImageLinks`, `PublicImageUseCases`). Only the current image is served. Without it, a crest can't be shown in a notification.

## Constraints

- Older app builds must keep working with the new server. `ageGroupLogoUrls` is additive and has a default. The client JSON must ignore unknown keys; check this during the build.
- Clubs app behaviour doesn't change. These pieces touch shared code: the shared screens (gated by `spaces`), `OpponentDetails`, `GetOpponentDetailsUseCase`, the push service's lookup, and the new public route.

## My calls (correct any)

- Changing one age group's crest changes **only that age group**, even when others play for the same club. The wizard gives each age group its own copy, so they're independent.
- Removing the crest goes back to the initials.
- Tests:
  - server use-case tests for `ageGroupLogoUrls`, the coach push lookup (age group → crest → space logo fallback) and the public crest route
  - a shared test that the logo helper picks per `AppFeatures`
- Docs:
  - TECHNICAL_DECISIONS §57 (images): the crest is our side in the coach app, plus the public crest address
  - §72 (AppFeatures): what `spaces` now also decides
  - PROCESS_FLOWS: Get opponent details

## Left to the builder

- The exact helper's name and where it sits in `app/shared`.
- The order of the files changed in each screen.
