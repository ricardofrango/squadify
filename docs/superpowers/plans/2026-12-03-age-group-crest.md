# Our Team's Crest in the Coach App: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In the coach app, our side of a game shows the age group's crest everywhere, including push notifications, and the crest can be changed or removed from Edit age group.

**Architecture:** The app picks "our logo" per app through `AppFeatures.spaces`: the age group's crest in the coach app, the club's logo in the clubs app. The server adds three things:
- a crest per age group to Opponent details
- a push lookup from the whole `PushLink`
- a public crest address for notification images

The existing crest endpoints (`PUT`/`DELETE /age-groups/{id}/logo`) do the editing.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Koin, Ktor (server and client), Exposed, JUnit + MockK (server), kotlin.test (app).

**Spec:** `docs/superpowers/specs/2026-12-03-age-group-crest-design.md`

## Global Constraints

- The clubs app's behaviour doesn't change. Every client change is gated by `AppFeatures.spaces` (true only in `CoachKoin.kt`).
- `OpponentDetails.ageGroupLogoUrls: Map<String, String> = emptyMap()` is additive with a default. The client JSON already sets `ignoreUnknownKeys = true` (`app/shared/.../di/Koin.kt:88`).
- Crest paths are `AgeGroupLogos` paths (`/age-groups/{id}/logo/{imageId}.png`). The public address is `"$publicBaseUrl/v1/public$logoUrl"`, on the same pattern as `PublicImageLinks.opponentLogo`.
- With no crest, our side shows initials as today. No placeholder images.
- Changing one age group's crest changes only that age group.
- Branch `feature/age-group-crest` from `develop`. The PR goes to `develop`. Never commit to `develop`.
- Leave `app/iosApp/iosApp.xcodeproj/project.pbxproj` uncommitted. It's the developer's change.

## Review Focus

- **A crest replaced while a notification is in flight.** The public route must 404 the old image id (it only serves the current one), and must never serve another age group's file. Pinned in Task 2.
- **A push link with only `clubId` and `matchId`** (the live-game pushes). The coach lookup must still find the age group through match → team. Pinned in Task 3.
- **An age group whose crest was removed** has no crest, so a push must fall back to the space's logo, not to nothing. Pinned in Task 3.
- **Opponent details with games of an age group that has no crest.** It's absent from the map, so the row shows initials. Pinned in Task 1.
- **Edit age group saved with only a crest change** (no field changed). Save must be enabled, and must not send an empty `UpdateAgeGroupRequest`. Pinned in Task 5.

---

### Task 1: Opponent details carry each age group's crest

**Files:**
- Modify: `common/src/main/kotlin/com/sportssoftw/squadcall/model/Models.kt` (`OpponentDetails`, ~line 976)
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/GetOpponentDetailsUseCase.kt`
- Modify: Koin wiring of `GetOpponentDetailsUseCase` in `server/clubs/.../di/AppModule.kt` and `server/coach/.../coach/di/CoachModule.kt` (find it with `grep -rn "GetOpponentDetailsUseCase(" server`)
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/GetOpponentDetailsUseCaseTest.kt`

**Interfaces:**
- Produces: `OpponentDetails.ageGroupLogoUrls: Map<String, String> = emptyMap()`, keyed by age group id, holding only age groups that have a crest.
- Produces: the `GetOpponentDetailsUseCase` constructor gains `ageGroupRepository: AgeGroupRepository`, placed after `teamRepository`.

- [ ] **Step 1: Write the failing test** `ageGroupCrestsOfTheListedTeams` in `GetOpponentDetailsUseCaseTest`.
  - Stub `ageGroupRepository.getAgeGroupsByClub(clubId)` to return three age groups:
    - `ag1` (crest `/age-groups/ag1/logo/a.png`), the age group of team `t1`
    - `ag2` (no crest), the age group of team `t2`
    - `ag3` (crest), whose team plays no game against this opponent
  - Assert `details.ageGroupLogoUrls == mapOf("ag1" to "/age-groups/ag1/logo/a.png")`.
  - Update the existing `useCase` construction to pass `ageGroupRepository`.
- [ ] **Step 2: Run it and check it fails.** Run `./gradlew :server:clubs:test --tests '*GetOpponentDetailsUseCaseTest*'`. Expected: compilation failure (no `ageGroupLogoUrls`).
- [ ] **Step 3: Implement.**
  - Add the field to `OpponentDetails`, with a KDoc line: "Each listed team's age group crest, by age group id (the coach app's 'our side'); absent without one."
  - In the use case, take the listed teams' `ageGroupId`s, then `getAgeGroupsByClub(opponent.clubId)`, filter to those ids, and keep the age groups with a non-null `logoUrl`.
  - Wire the new constructor argument on both servers.
- [ ] **Step 4: Run it and check it passes.** Same command, then `./gradlew :server:coach:test --tests '*Coach*'` to check the coach wiring. Expected: PASS.
- [ ] **Step 5: Commit** with the message "Opponent details: each age group's crest".

### Task 2: A public address for an age group's crest

**Files:**
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/PublicImageLinks.kt`
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/PublicImageUseCases.kt`
- Modify: `server/web/src/main/kotlin/com/sportssoftw/squadcall/presentation/routes/PublicImageRoutes.kt`
- Modify: Koin in `server/clubs/.../di/AppModule.kt` (~line 150) and `server/coach/.../coach/di/CoachModule.kt` (~line 237), next to `GetPublicOpponentLogoUseCase`
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/PublicImageLinksTest.kt`, `server/coach/src/test/kotlin/com/sportssoftw/squadcall/coach/CoachImagesTest.kt`

**Interfaces:**
- Produces: `PublicImageLinks.ageGroupLogo(ageGroupId: String, logoUrl: String?): String?`. It returns null without a public base URL, without a crest, or when `AgeGroupLogos.keyOf(ageGroupId, logoUrl) == null`.
- Produces: `class GetPublicAgeGroupLogoUseCase(ageGroupRepository: AgeGroupRepository, transactionManager: TransactionManager, imageStorage: ImageStorage)` with `suspend operator fun invoke(ageGroupId: String, imageId: String): ByteArray`. It throws `NotFoundException("Logo not found")` unless `ageGroup.logoUrl == AgeGroupLogos.url(ageGroupId, imageId)`.
- Produces: the route `GET /public/age-groups/{ageGroupId}/logo/{file}`, served as `ContentType.Image.PNG` with `Cache-Control: public, max-age=31536000, immutable`.

- [ ] **Step 1: Write the failing tests.**
  - In `PublicImageLinksTest`, add `aCrestLinkIsItsPublicPath`:
    - `links.ageGroupLogo("ag-1", "/age-groups/ag-1/logo/$imageId.png") == "https://api.example.com/v1/public/age-groups/ag-1/logo/$imageId.png"`
    - null for a `null` crest
    - null for another age group's path (`"/age-groups/ag-2/logo/$imageId.png"`)
  - In `CoachImagesTest`, add `aCrestIsPublicOnlyWhileCurrent`. The owner uploads a crest twice, then:
    - `GET /v1/public{secondUrl}` → 200, PNG bytes
    - `GET /v1/public{firstUrl}` → 404
    - the second image id under another age group's path → 404
- [ ] **Step 2: Run them and check they fail.** Run `./gradlew :server:clubs:test --tests '*PublicImageLinksTest*' :server:coach:test --tests '*CoachImagesTest*'`. Expected: FAIL.
- [ ] **Step 3: Implement** the three pieces above, mirroring the opponent versions next to them. Add the route between the opponent and player routes. Update the comment above `publicImageRoutes` to list the crest. Wire `factory { GetPublicAgeGroupLogoUseCase(get(), get(), get()) }` on both servers.
- [ ] **Step 4: Run them and check they pass.** Same command. Expected: PASS.
- [ ] **Step 5: Commit** with the message "Public address for an age group's crest, for notifications".

### Task 3: Notifications show the age group's crest in the coach app

**Files:**
- Modify: `server/web/src/main/kotlin/com/sportssoftw/squadcall/data/service/FirebaseAdminPushNotificationService.kt`
- Modify: `server/clubs/src/main/kotlin/com/sportssoftw/squadcall/di/AppModule.kt` (~line 95)
- Create: `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/domain/CoachPushTeamLogo.kt`
- Modify: `server/coach/src/main/kotlin/com/sportssoftw/squadcall/coach/di/CoachModule.kt` (~line 180)
- Test: `server/coach/src/test/kotlin/com/sportssoftw/squadcall/coach/domain/CoachPushTeamLogoTest.kt`

**Interfaces:**
- Consumes: `PublicImageLinks.ageGroupLogo` (Task 2).
- Produces: the `FirebaseAdminPushNotificationService` constructor parameter `clubLogoUrl: suspend (clubId: String) -> String?` is renamed and retyped to `teamLogoUrl: suspend (link: PushLink) -> String?`. `send()` calls `teamLogoUrl(message.link)`, and the warning log names the link.
- Produces: `class CoachPushTeamLogo(ageGroupRepository: AgeGroupRepository, teamRepository: TeamRepository, matchRepository: MatchRepository, clubRepository: ClubRepository, transactionManager: TransactionManager, publicImageLinks: PublicImageLinks, publicBaseUrl: String?)` with `suspend operator fun invoke(link: PushLink): String?`.

- [ ] **Step 1: Write the failing tests** in `CoachPushTeamLogoTest`, with MockK repositories and a real `PublicImageLinks("https://api.example.com", "secret")`:
  - `crestOfTheLinksAgeGroup`: a link with `ageGroupId = "ag-1"`, whose crest is `/age-groups/ag-1/logo/x.png` → `"https://api.example.com/v1/public/age-groups/ag-1/logo/x.png"`.
  - `crestFoundThroughTheMatch`: a link with only `clubId` and `matchId = "m-1"`. Match m-1 → team t-1 → age group ag-1 → that crest URL.
  - `crestFoundThroughTheTeam`: a link with `teamId = "t-1"` only → the same crest URL.
  - `spaceLogoWithoutACrest`: ag-1 has no crest, and space s-1 has logo `/clubs/s-1/logo/y.png` → `"https://api.example.com/v1/public/clubs/s-1/logo/y.png"`.
  - `nothingWithoutEither`: no crest and no space logo → null.
- [ ] **Step 2: Run them and check they fail.** Run `./gradlew :server:coach:test --tests '*CoachPushTeamLogoTest*'`. Expected: compilation failure.
- [ ] **Step 3: Implement.**
  - **`CoachPushTeamLogo`:** the age group id is `link.ageGroupId`, else the team's from `link.teamId`, else the match's team's from `link.matchId`. The crest goes through `publicImageLinks.ageGroupLogo`. Otherwise fall back to `GetPublicClubLogoUseCase.publicUrl(publicBaseUrl, link.clubId, space.logoUrl)`. Run the lookups in one `transactionManager.runInTransaction`.
  - **Service:** rename the parameter and update its KDoc.
  - **Clubs wiring:** `teamLogoUrl = { link -> ` the existing club logo lookup with `link.clubId` `}`. The behaviour doesn't change.
  - **Coach wiring:** `teamLogoUrl = CoachPushTeamLogo(get(), get(), get(), get(), get(), get(), CoachConfig.publicBaseUrl)::invoke`. Update the comment "Its picture is the space's logo" to say the age group's crest, then the space's logo.
- [ ] **Step 4: Run them and check they pass.** Run the same command, then `./gradlew :server:clubs:test --tests '*Push*'`. Expected: PASS.
- [ ] **Step 5: Commit** with the message "Notifications: the age group's crest in the coach app".

### Task 4: Game screens draw our side with the crest in the coach app

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/components/OurSideLogo.kt`
- Modify (our side's logo argument only):
  - `presentation/ui/agegroupdetails/AgeGroupTabs.kt:573`
  - `teamdetails/TeamDetailsScreen.kt:424`
  - `matchdetails/MatchDetailsScreen.kt:329`
  - `matchdetails/FinishedMatchBody.kt:146`
  - `livematch/LiveMatchScreen.kt:282,631,632,1285`
  - `opponents/OpponentDetailsScreen.kt:373`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/OurSideLogoTest.kt`

**Interfaces:**
- Consumes: `OpponentDetails.ageGroupLogoUrls` (Task 1).
- Produces: `fun ourSideLogoUrl(features: AppFeatures, ageGroupLogoUrl: String?, clubLogoUrl: String?): String?`, which returns `ageGroupLogoUrl` when `features.spaces` and `clubLogoUrl` otherwise.
- Produces: `@Composable fun ourSideLogoUrl(ageGroupLogoUrl: String?, clubLogoUrl: String?): String?`, which calls the pure function with `koinInject<AppFeatures>()`.

- [ ] **Step 1: Write the failing test** `OurSideLogoTest`, using the `coach` and `clubs` `AppFeatures` as in `AppFeaturesTest`, plus `spaces = true` for coach:
  - coach with a crest → the crest path
  - coach without a crest, but with a club logo → `null` (the space logo is never our side)
  - clubs with both → the club logo
- [ ] **Step 2: Run it and check it fails.** Run `./gradlew :app:shared:testDebugUnitTest --tests '*OurSideLogoTest*'`, or the module's JVM test task if that name differs (`./gradlew :app:shared:tasks --all | grep -i test`). Expected: FAIL.
- [ ] **Step 3: Implement** both functions, then replace each listed argument:
  - Match, Team and Age group details: `ourSideLogoUrl(details.ageGroup.logoUrl, details.clubLogoUrl)` or `ourSideLogoUrl(details.ageGroup.logoUrl, details.club.logoUrl)`.
  - Opponent details row: `ourSideLogoUrl(teams[match.teamId]?.ageGroupId?.let(details.ageGroupLogoUrls::get), details.clubLogoUrl)`.
  - In `LiveMatchScreen`, compute it once per composable that uses it, not per row.
- [ ] **Step 4: Run it and check it passes,** then build both apps: `./gradlew :app:coachAndroidApp:assembleDevDebug :app:androidApp:assembleDevDebug`. Check the variant names with `tasks` if these fail. Expected: PASS / BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** with the message "Coach app: our side shows the age group's crest".

### Task 5: Change or remove the crest from Edit age group

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/components/LogoPicker.kt`. It takes `LogoDraft`, moved out of `OpponentFormViewModel.kt` and renamed from `OpponentLogoDraft`, and `LogoPickerHeader`, extracted from `OpponentFormScreen`'s private `LogoHeader`.
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/components/ClubCrest.kt`. Move `clubInitials`, `clubColor`, `CrestColors` and `ClubCrest` here from `app/coach/.../space/AgeGroupCrest.kt`, which keeps `AgeGroupCrest`, `clubNameOf` and `ageGroupNameFor` and imports the moved ones.
- Modify: `app/shared/.../components/ClubLogo.kt`: add `picked: ByteArray? = null`. The image model is `picked ?: baseUrl + logoUrl`, as in `OpponentLogo`.
- Modify: `app/shared/.../domain/repository/AgeGroupRepository.kt` and `app/shared/.../data/remote/AgeGroupRepositoryImpl.kt`
- Create: `app/shared/.../domain/usecase/AgeGroupLogoUseCases.kt`
- Modify: `app/shared/.../editagegroup/EditAgeGroupViewModel.kt` and `EditAgeGroupScreen.kt`, the shared Koin module (where `EditAgeGroupViewModel` and `UploadOpponentLogoUseCase` are declared), and `opponents/OpponentFormViewModel.kt` and `OpponentFormScreen.kt` (for the rename and extraction)
- Strings: `app/shared/src/commonMain/composeResources/values/strings.xml` and `values-pt/strings.xml`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/EditAgeGroupCrestTest.kt`

**Interfaces:**
- Produces: `AgeGroupRepository.uploadAgeGroupLogo(ageGroupId: String, bytes: ByteArray): String` (`PUT {baseUrl}/age-groups/{id}/logo`, the same body as `SpaceRepositoryImpl.uploadAgeGroupCrest`) and `deleteAgeGroupLogo(ageGroupId: String)` (`DELETE` on the same path).
- Produces: `UploadAgeGroupLogoUseCase(repo)` `(ageGroupId, bytes): String` and `DeleteAgeGroupLogoUseCase(repo)` `(ageGroupId)`.
- Produces: `LogoDraft`, the same members as `OpponentLogoDraft` (`currentUrl`, `picked`, `removed`, `changed`, `shownUrl`, `hasLogo`, `pick`, `remove`).
- Produces: `@Composable fun LogoPickerHeader(logo: LogoDraft, enabled: Boolean, hint: String, onLogoPicked: (ByteArray) -> Unit, onRemoveLogo: () -> Unit, preview: @Composable () -> Unit)`.
- Produces: `EditAgeGroupUiState.Idle` gains `showsCrest: Boolean` (`features.spaces && features.photos`), `crest: LogoDraft` and `crestSaveFailed: Boolean`. `isDirty` also counts `crest.changed`.
- Produces: `EditAgeGroupViewModel.onCrestPicked(bytes: ByteArray)` and `onRemoveCrest()`. The constructor gains `uploadAgeGroupLogoUseCase` and `deleteAgeGroupLogoUseCase`.

- [ ] **Step 1: Write the failing tests** in `EditAgeGroupCrestTest`, with a fake `AgeGroupRepository` (implement the interface, record calls) and the coach `AppFeatures` (`spaces = true, photos = true`). Run the coroutines with `StandardTestDispatcher` + `Dispatchers.setMain`, as other shared ViewModel tests do (`grep -rln "setMain" app/shared/src/commonTest`).
  - `onlyACrestChangeSavesWithoutUpdatingFields`: pick bytes, then `save` → upload called once with those bytes, and `updateAgeGroup` never called.
  - `removingTheCrestDeletesIt`: loaded with a crest, `onRemoveCrest`, `save` → delete called once.
  - `fieldsAndCrestBothSave`: change the name and pick a crest → `updateAgeGroup` with the new name, then upload.
  - `aFailedUploadStillSavesTheFields`: the upload throws → `updateAgeGroup` called, `saved` emits, and `crestSaveFailed == true`.
  - `noCrestInTheClubsApp`: clubs `AppFeatures` → `showsCrest == false`.
  - `tooBigIsRefused`: `onCrestPicked(ByteArray(5 * 1024 * 1024 + 1))` → `crest.changed == false`, and `submitError` set.
- [ ] **Step 2: Run them and check they fail,** with the same test task as Task 4. Expected: compilation failure.
- [ ] **Step 3: Implement.**
  - Do the moves and renames first. `OpponentFormScreen` uses `LogoPickerHeader` with `OpponentLogo(...)` as its `preview`, and keeps the same look.
  - Then the repository and use cases, then the ViewModel. `save` runs `updateAgeGroup` only when the fields changed, then the crest. A crest failure sets `crestSaveFailed` and still emits `saved`.
  - In `EditAgeGroupScreen`, when `showsCrest`, put a `SectionCard` with `LogoPickerHeader` above the name field, with `ClubCrest(ageGroupClubName(form.name) ?: form.name, crest.shownUrl, size = 64.dp, picked = crest.picked)` as the preview.
  - New strings:

    | Key | EN | PT |
    |---|---|---|
    | `edit_age_group_crest_hint` | "The crest of the club this age group plays for." | "O emblema do clube por que este escalão joga." |
    | `edit_age_group_crest_failed` | "Saved, but the crest couldn't be saved. Try again." | "Guardado, mas não foi possível guardar o emblema. Tenta outra vez." |

  - Where the screen handles `saved`, show `edit_age_group_crest_failed` when `crestSaveFailed`. Use the screen's existing snackbar or message pattern; if there is none, keep the screen open with the message in `submitError` instead of navigating back.
  - Keep `canDelete` and the other gates as they are. Only people who may edit the age group reach this screen, so the server's `requireEditAgeGroup` matches.
- [ ] **Step 4: Run them and check they pass,** then build both apps as in Task 4. Expected: PASS.
- [ ] **Step 5: Commit** with the message "Edit age group: change or remove the crest (coach app)".

### Task 6: Docs, full check, PR

**Files:**
- Modify: `TECHNICAL_DECISIONS.md`:
  - §57 (line ~2943): in the coach app the crest is our side, there's a public crest address, and notifications use crest → space logo.
  - §72 (line ~3276): `AppFeatures.spaces` also picks our side's logo and shows the crest on Edit age group.
- Modify: `PROCESS_FLOWS.md`:
  - §6.4 Get Opponent Details (line ~1530): add the `ageGroupLogoUrls` step.
  - The push and image flows, if they name the club logo lookup.
- Modify: `REQUIREMENTS.md`, only if it lists the crest or team icon. Check with `grep -n -i "crest\|emblema" REQUIREMENTS.md`, and tick or add the item.

- [ ] **Step 1: Update the docs** as listed.
- [ ] **Step 2: Run the full check:** `./gradlew :server:clubs:test :server:coach:test :app:shared:allTests :app:coach:allTests :app:coachAndroidApp:assembleDevDebug :app:androidApp:assembleDevDebug :app:shared:compileKotlinIosSimulatorArm64`. Adjust the task names to what `tasks` lists. Expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit the docs, the spec and this plan,** with the message "Docs: our side's crest in the coach app".
- [ ] **Step 4: Push and open the PR to `develop`.** The title is "Coach app: our team's crest on games, notifications and Edit age group". The body lists the three shared server changes and says the clubs app is unchanged.
