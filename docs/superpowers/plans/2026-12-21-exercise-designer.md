# Exercise designer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Coaches draw a training exercise on a pitch (players, material, colours, steps played as an animation in the app), then give it its details, in both apps.

**Architecture:** The drawing is data (`ExerciseDiagram`, JSON in a new `training_exercises.diagram` column), checked by one set of rules in `common` that the server enforces. The app holds the board in a pure-Kotlin state (`DesignerBoard`), draws it with one composable (`ExerciseDiagramView`) used by the designer, the details screen and the thumbnails, and plays the steps by interpolating positions.

**Tech Stack:** Kotlin, kotlinx.serialization, Ktor, Exposed, Flyway, Compose Multiplatform (Android, iOS, web), Koin, kotlin.test, MockK.

**Spec:** `docs/superpowers/specs/2026-12-21-exercise-designer-design.md`

## Global Constraints

- No sharing and no GIF: no Share button, no export, no image of the drawing stored anywhere.
- Limits: at most **10 steps** and **40 items**; a player label is **1–3 characters** after trimming; positions `x`, `y` in **0..1**, rotation **0..359**; players needed **1–99**; space sides **1–200** m, **both or neither**.
- Palette (8): `RED, BLUE, YELLOW, ORANGE, WHITE, BLACK, PURPLE, PINK`.
- Kinds: `PLAYER, GOALKEEPER, BALL, CONE, DISC, POLE, MINI_GOAL, GOAL, MANNEQUIN, HURDLE, LADDER`. Colour on `PLAYER, GOALKEEPER, CONE, DISC, POLE`; label on `PLAYER, GOALKEEPER`; rotation used by `MINI_GOAL, GOAL, MANNEQUIN, HURDLE, LADDER`.
- Playback: **1 second per step**, looping.
- `SaveExerciseRequest.extras` **absent keeps** the stored players, space and drawing; present **replaces all four**.
- Who may do what is unchanged: `MANAGE_TRAINING` to create/edit, `requireTrainingInPlan` (Pro in the coach app).
- The tables are shared: every schema change goes in **both** servers (clubs `V44`, coach `V20`). Flag the clubs impact in the PR.
- UI from shared components only (`PrimaryLoadingButton`, `SecondaryButton`, `FormTextField`, …); add one to `app/shared/.../components` when missing. Don't change `FormTextField`'s size.
- Every screen after sign-in gets the ad banner per `AdSlot.kt` (`AdOverBar` above bottom buttons, else `AdBanner(alone = true)`).
- Copy in English and Portuguese (`values/strings.xml`, `values-pt/strings.xml`).
- **Tasks 5–7 wait for the Claude Design output.** Record its artifact id in the spec's "Design source" line before Task 5.

## Review Focus

1. An item dragged past the pitch edge (finger or mouse on the web): it stays inside, clamped to 0..1, and is never saved outside. Test in Task 4.
2. An item added while on step 4 of 6: it shows at that spot in steps 1–6 and doesn't jump during playback. Test in Task 4.
3. Leaving the designer with unsaved changes (back, system back): the coach is asked before the work is thrown away. Test in Task 6.
4. A label typed with spaces or an emoji ("  7 ", "👍👍"): trimmed, counted as characters the user sees, refused over 3 on the server and stopped at 3 in the app. Tests in Tasks 1 and 4.
5. A half pitch on a futsal space: the court's half, with the goal at the top, not a football half. Checked on the device in Task 8.

---

### Task 1: Diagram model and its rules (`common`)

**Files:**
- Create: `common/src/main/kotlin/com/sportssoftw/squadcall/model/ExerciseDiagram.kt`
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/model/ExerciseDiagramTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class ExerciseDiagram(val version: Int = 1, val pitch: DiagramPitch, val items: List<DiagramItem>, val steps: List<DiagramStep>)`
  - `enum class DiagramPitch { FULL, HALF }`
  - `enum class DiagramItemKind { PLAYER, GOALKEEPER, BALL, CONE, DISC, POLE, MINI_GOAL, GOAL, MANNEQUIN, HURDLE, LADDER }` with `val takesColor: Boolean`, `val takesLabel: Boolean`, `val turns: Boolean`
  - `enum class DiagramColor { RED, BLUE, YELLOW, ORANGE, WHITE, BLACK, PURPLE, PINK }`
  - `@Serializable data class DiagramItem(val id: String, val kind: DiagramItemKind, val color: DiagramColor? = null, val label: String? = null)`
  - `@Serializable data class DiagramStep(val positions: Map<String, DiagramPosition>)`
  - `@Serializable data class DiagramPosition(val x: Float, val y: Float, val rotation: Int = 0)`
  - `const val DIAGRAM_MAX_STEPS = 10`, `const val DIAGRAM_MAX_ITEMS = 40`, `const val DIAGRAM_LABEL_MAX = 3`
  - `fun ExerciseDiagram.problem(): String?`: the first broken rule as an English sentence, or `null` when valid
  - `fun String.visibleLength(): Int`: user-perceived characters (count code points, treating a surrogate pair as one)

- [ ] **Step 1: Write the failing tests.** In `ExerciseDiagramTest`, use a valid two-player, two-step diagram as the base:
  - `aValidDiagramHasNoProblem`: `assertNull(valid.problem())`.
  - `needsAnItemAndAStep`: no items → not null; no steps → not null.
  - `refusesMoreThanTenStepsOrFortyItems`: 11 steps → not null; 41 items → not null; exactly 10 and 40 → null.
  - `itemIdsAreUnique`: two items with id `"a"` → not null.
  - `colourOnlyOnKindsThatTakeOne`: `BALL` with `RED` → not null; `CONE` with `RED` → null.
  - `labelOnlyOnPlayersAndAtMostThreeCharacters`: label on `CONE` → not null; `"  7 "` → null; `"GK12"` → not null; `"👍👍👍"` → null; `"👍👍👍👍"` → not null; `"   "` → not null.
  - `everyStepPlacesEveryItemAndNoOther`: a step missing `"b"` → not null; a step with an extra `"z"` → not null.
  - `positionsInsideThePitch`: `x = 1.01f` → not null; `y = -0.01f` → not null; `x = 0f, y = 1f` → null; `rotation = 360` → not null; `rotation = -1` → not null.
  - `onlyVersionOne`: `version = 2` → not null.
  - `roundTripsAsJson`: `Json.decodeFromString<ExerciseDiagram>(Json.encodeToString(valid)) == valid`.

- [ ] **Step 2: Run them to see them fail.** Run: `./gradlew :server:clubs:test --tests '*ExerciseDiagramTest*'`. Expected: compilation failure, `ExerciseDiagram` unresolved.

- [ ] **Step 3: Implement `ExerciseDiagram.kt`** with the types and rules above. `problem()` checks the rules in the order of the tests.

- [ ] **Step 4: Run them to see them pass.** Same command. Expected: PASS.

- [ ] **Step 5: Commit.** `git commit -m "feat(training): exercise diagram model and rules"`

### Task 2: Exercise fields on the server (players, space, drawing)

**Files:**
- Modify: `common/src/main/kotlin/com/sportssoftw/squadcall/model/TrainingSessions.kt` (`TrainingExercise`, `SaveExerciseRequest`, new `ExerciseExtras`)
- Create: `server/clubs/src/main/resources/db/migration/V44__exercise_designer.sql`, `server/coach/src/main/resources/db/migration/V20__exercise_designer.sql` (same SQL)
- Modify: `server/data/src/main/kotlin/com/sportssoftw/squadcall/data/database/Tables.kt` (`TrainingExercisesTable`), `server/data/src/main/kotlin/com/sportssoftw/squadcall/data/repository/ExposedTrainingExerciseRepository.kt`
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/TrainingExercisesUseCase.kt`, `GetTrainingSessionUseCase.kt` (fills `sport` from the club)
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/TrainingExercisesUseCaseTest.kt` (new, MockK like `TrainingSessionUseCasesTest`), `server/coach/src/test/kotlin/com/sportssoftw/squadcall/coach/CoachTrainingTest.kt`

**Interfaces:**
- Consumes: Task 1's `ExerciseDiagram`, `problem()`.
- Produces:
  - `TrainingExercise` gains `playersNeeded: Int? = null`, `areaLengthM: Int? = null`, `areaWidthM: Int? = null`, `diagram: ExerciseDiagram? = null`
  - `@Serializable data class ExerciseExtras(val playersNeeded: Int? = null, val areaLengthM: Int? = null, val areaWidthM: Int? = null, val diagram: ExerciseDiagram? = null)`
  - `SaveExerciseRequest` gains `val extras: ExerciseExtras? = null`
  - `TrainingSessionDetails` gains `val sport: SportType = SportType.FOOTBALL`, the club's sport (the space's in the coach app). The designer and the details screen draw the pitch from it.

- [ ] **Step 1: Write the failing use case tests** in `TrainingExercisesUseCaseTest`:
  - `createStoresTheExtras`: create with extras (players 12, 30 × 20, a valid diagram); the repository's `create` receives them all.
  - `editWithoutExtrasKeepsThemAsStored`: the stored exercise has players 12 and a diagram; `update` with `extras = null` passes them through unchanged.
  - `editWithExtrasReplacesAllFour`: `update` with `ExerciseExtras(playersNeeded = 8)` stores players 8 and clears the space and the drawing.
  - `refusesPlayersOutsideOneToNinetyNine`: 0 and 100 → `ValidationException`; 1 and 99 pass.
  - `refusesHalfASpaceOrASideOutsideOneToTwoHundred`: length without width → `ValidationException`; 0 × 20 and 201 × 20 → `ValidationException`.
  - `refusesABrokenDiagram`: a step missing an item → `ValidationException` with `problem()`'s message; the repository is never called.

- [ ] **Step 2: Run them to see them fail.** Run: `./gradlew :server:clubs:test --tests '*TrainingExercisesUseCaseTest*'`. Expected: compilation failure on `extras`.

- [ ] **Step 3: Add the model fields, the migration and the table columns.** Migration, the same in both servers:
  ```sql
  ALTER TABLE public.training_exercises
      ADD COLUMN players_needed integer,
      ADD COLUMN area_length_m integer,
      ADD COLUMN area_width_m integer,
      ADD COLUMN diagram text,
      ADD CONSTRAINT training_exercises_players_check CHECK (players_needed IS NULL OR players_needed BETWEEN 1 AND 99),
      ADD CONSTRAINT training_exercises_area_check CHECK (
          (area_length_m IS NULL AND area_width_m IS NULL)
          OR (area_length_m BETWEEN 1 AND 200 AND area_width_m BETWEEN 1 AND 200));
  ```
  The repository writes `diagram` as `Json.encodeToString` and reads it back with `Json { ignoreUnknownKeys = true }`.

- [ ] **Step 4: Change `TrainingExercisesUseCase`.** `validated(request, existing: TrainingExercise?)`:
  - `extras == null`: take the four fields from `existing`, or nulls when creating.
  - `extras != null`: check the three number rules, then `diagram?.problem()?.let { throw ValidationException(it) }`.

- [ ] **Step 5: Run the use case tests.** Expected: PASS.

- [ ] **Step 6: Add the route round trip** to `CoachTrainingTest`, as a new `@Test fun anExerciseKeepsItsDrawing()` on Pro:
  - POST an exercise with extras.
  - GET the library: it has the same diagram, players and space.
  - PATCH with only the name (no `extras`): the GET still has the diagram.
  - POST a diagram with 11 steps: 400.
  - On a `SportType.FUTSAL` space, `GET /v1/training-sessions/{id}` has `sport == FUTSAL`.

- [ ] **Step 7: Run them.** Run: `./gradlew :server:coach:test --tests '*CoachTrainingTest*' :server:clubs:test`. Expected: PASS.

- [ ] **Step 8: Commit.** `git commit -m "feat(training): players needed, space and drawing on exercises (both servers)"`

### Task 3: The new fields in the age group copy (§81)

**Files:**
- Modify: `common/src/main/kotlin/com/sportssoftw/squadcall/model/AgeGroupBundle.kt` (`BundleExercise`)
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/AgeGroupExportUseCases.kt:236`, `AgeGroupImportUseCase.kt` (where it builds `TrainingExercise`)
- Test: `server/coach/src/test/kotlin/com/sportssoftw/squadcall/coach/CoachAgeGroupImportTest.kt`

**Interfaces:**
- Consumes: Task 2's `TrainingExercise` fields.
- Produces: `BundleExercise` gains `playersNeeded: Int? = null`, `areaLengthM: Int? = null`, `areaWidthM: Int? = null`, `diagram: ExerciseDiagram? = null`.

- [ ] **Step 1: Write the failing test.** `@Test fun anExercisesDrawingIsCopied()`: export an age group whose exercise has a diagram, players 10 and 25 × 15, then import it. The imported library's exercise has the same four values.
- [ ] **Step 2: Run it to see it fail.** Run: `./gradlew :server:coach:test --tests '*CoachAgeGroupImportTest*'`. Expected: FAIL, the diagram is null.
- [ ] **Step 3: Implement.** Write the four fields on export and store them on import.
- [ ] **Step 4: Run it.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(import): exercise drawings travel with the age group copy"`

### Task 4: The board's state and playback (app, pure Kotlin)

**Files:**
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/designer/DesignerBoard.kt`
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/designer/DiagramPlayback.kt`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/DesignerBoardTest.kt`

**Interfaces:**
- Consumes: Task 1's types and limits.
- Produces:
  - `data class DesignerBoard(val diagram: ExerciseDiagram, val step: Int = 0, val selectedId: String? = null, private val history: List<ExerciseDiagram> = emptyList())`
  - `companion object { fun empty(pitch: DiagramPitch = DiagramPitch.FULL): DesignerBoard }`: no items, one empty step
  - `fun from(diagram: ExerciseDiagram?): DesignerBoard`
  - Operations, each returning a new board and pushing the old diagram to `history`:
    - `setPitch(pitch: DiagramPitch)`
    - `add(kind: DiagramItemKind, at: DiagramPosition, id: String = Uuid.random().toString())`: the default colour is `BLUE` for players, `YELLOW` for goalkeepers and `ORANGE` for cones, discs and poles. Returns the same board when at 40 items.
    - `move(id: String, to: DiagramPosition)`
    - `setColor(id, color)`
    - `setLabel(id, label)`: trimmed, cut to 3 visible characters, blank → null
    - `rotate(id, degrees: Int)`
    - `delete(id)`
    - `addStep()`: a copy of the current step, inserted after it; becomes current. Returns the same board at 10.
    - `deleteStep(index)`: not for index 0
  - Selection and navigation, without history: `select(id: String?)`, `goToStep(index: Int)`
  - `undo(): DesignerBoard`, `val canUndo: Boolean`
  - `val isEmpty: Boolean` (no items)
  - `fun toDiagramOrNull(): ExerciseDiagram?` (null when empty)
  - `fun DiagramPosition.clamped(): DiagramPosition`
  - `fun ExerciseDiagram.positionsAt(seconds: Float): Map<String, DiagramPosition>`:
    - Step `i` sits at second `i`, and the loop length is `steps.size` seconds.
    - Between steps, items move in a straight line, and the rotation takes the shortest way round.
    - From the last step it goes straight back to step 0.
  - `fun ExerciseDiagram.pathsInto(step: Int): List<Pair<DiagramPosition, DiagramPosition>>`: for each item that moved, from its position in `step - 1`; empty for step 0

- [ ] **Step 1: Write the failing tests** in `DesignerBoardTest`:
  - `addingOnALaterStepPlacesTheItemInEveryStep`: three steps, current step 2, add at (0.3, 0.4). All three steps have it at (0.3, 0.4).
  - `movingChangesOnlyTheCurrentStep`.
  - `positionsAreClampedToThePitch`: `move` to (1.4, -0.2) stores (1.0, 0.0).
  - `aNewStepCopiesTheCurrentOne`; `stepOneCantBeDeleted`; `noMoreThanTenStepsOrFortyItems`.
  - `deletingAnItemRemovesItFromEveryStep`.
  - `labelsAreTrimmedAndCutToThreeCharacters`: `"  7 "` → `"7"`; `"GK12"` → `"GK1"`; `"👍👍👍👍"` → `"👍👍👍"`; `"  "` → null.
  - `undoRestoresTheBoardBeforeTheLastChange`: add, move, undo → the item is back where it was added.
  - `anEmptyBoardSavesNoDiagram`: `empty().toDiagramOrNull() == null`.
  - `everyBoardMadeHereIsValid`: after a long run of operations, `toDiagramOrNull()!!.problem() == null`.
  - `playbackGlidesBetweenSteps`: x 0.0 at step 0 and 1.0 at step 1. Then `positionsAt(0.5f)` gives x 0.5, and `positionsAt(1.5f)` with 2 steps gives x 0.5, heading back to step 0.
  - `rotationTurnsTheShortWay`: from 350 to 10, the middle is 0, not 180.
  - `pathsShowWhatMovedSinceTheStepBefore`.

- [ ] **Step 2: Run them to see them fail.** Run: `./gradlew :app:shared:jvmTest --tests '*DesignerBoardTest*'`. Expected: compilation failure.
- [ ] **Step 3: Implement** `DesignerBoard.kt` and `DiagramPlayback.kt`. Keep the history to the last 50 diagrams.
- [ ] **Step 4: Run them.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(training): designer board state and playback"`

### Task 5: Drawing a diagram (`ExerciseDiagramView`)

*Waits for the Claude Design output: item shapes, colours, the tray and the step strip follow it.*

**Files:**
- Modify: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/livematch/PitchView.kt`: make `drawPitchLines` and `drawFutsalCourt` `internal`, and give them a `half: Boolean = false` that draws the half with its goal at the top
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/designer/ExerciseDiagramView.kt`
- Create: `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/designer/DiagramItemShapes.kt`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/DiagramGeometryTest.kt`

**Interfaces:**
- Consumes: Task 4's `positionsAt`, `pathsInto`.
- Produces:
  - `@Composable fun ExerciseDiagramView(diagram: ExerciseDiagram, sport: SportType, modifier: Modifier = Modifier, step: Int = 0, playing: Boolean = false, showPaths: Boolean = false, selectedId: String? = null, onItemDrag: ((id: String, to: DiagramPosition) -> Unit)? = null, onItemTap: ((id: String) -> Unit)? = null, onEmptyTap: (() -> Unit)? = null)`
    - The pitch keeps its proportions: 68 × 105 full and 68 × 52.5 half for football, 20 × 40 and 20 × 20 for futsal, portrait.
    - `playing` runs `positionsAt` on an infinite transition.
  - `internal fun pitchAspect(sport: SportType, pitch: DiagramPitch): Float` (width / height)
  - `internal fun DiagramPosition.toOffset(size: Size): Offset` and `internal fun Offset.toPosition(size: Size): DiagramPosition` (clamped)
  - `fun DrawScope.drawDiagramItem(item: DiagramItem, at: DiagramPosition, selected: Boolean)`: vector shapes only, no image files
  - `val DiagramColor.color: Color`

- [ ] **Step 1: Write the failing tests** in `DiagramGeometryTest`:
  - `aspects`: football full ≈ 0.648, football half ≈ 1.295, futsal full 0.5, futsal half 1.0.
  - `offsetsRoundTrip`: (0.25, 0.75) on 400 × 600 → (100, 450) and back.
  - `aTouchOutsideIsClamped`: (−20, 700) on 400 × 600 → (0, 1).
- [ ] **Step 2: Run them to see them fail.** Run: `./gradlew :app:shared:jvmTest --tests '*DiagramGeometryTest*'`.
- [ ] **Step 3: Implement** the view and the item shapes from the design.
- [ ] **Step 4: Run the tests, then compile all targets.** Run: `./gradlew :app:shared:jvmTest :app:coach:compileKotlinWasmJs :app:coach:compileKotlinIosSimulatorArm64 :app:coachAndroidApp:assembleDevDebug`. Expected: PASS and BUILD SUCCESSFUL.
- [ ] **Step 5: Commit.** `git commit -m "feat(training): draw an exercise diagram"`

### Task 6: The designer screen (board, then details)

*Waits for the Claude Design output.*

**Files:**
- Create:
  - `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/designer/ExerciseDesignerViewModel.kt`
  - `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/designer/ExerciseDesignerScreen.kt`
- Modify:
  - `presentation/ui/training/ExerciseLibraryViewModel.kt`: move `ExerciseForm` to the designer and drop the inline form; keep `filterLibrary`
  - `presentation/ui/training/ExerciseLibraryScreen.kt`: New and the pencil navigate to the designer; reload the library on return
  - `presentation/navigation/Screen.kt`: `data class ExerciseDesigner(val sessionId: String, val exerciseId: String? = null) : Screen()`
  - `presentation/navigation/SharedScreens.kt`
  - `di/Koin.kt`
  - Both `strings.xml`
- Test:
  - `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/ExerciseDesignerTest.kt` (new)
  - `ExerciseLibraryTest.kt` (move the form tests to the new file)

**Interfaces:**
- Consumes: Task 4's `DesignerBoard`, Task 5's `ExerciseDiagramView`, Task 2's `ExerciseExtras`. Existing: `GetTrainingSessionUseCase`, `TrainingExercisesUseCase.create/update/library/setForSession`.
- Produces:
  - `ExerciseForm` gains `playersNeeded: String`, `areaLength: String`, `areaWidth: String`.
    - `valid` adds: players blank or 1–99; space both blank, or both 1–200.
    - `toRequest(diagram: ExerciseDiagram?)` always sends `extras`.
  - `ExerciseDesignerViewModel` with:
    - `state: StateFlow<ExerciseDesignerUiState>`, where the state is `(loading, loadFailed, sport, board, form, page: DesignerPage { BOARD, DETAILS }, saving, error, hasChanges, playing)`
    - `done: SharedFlow<Unit>`
    - `start(sessionId, exerciseId?)`, `onBoard(transform: (DesignerBoard) -> DesignerBoard)`, `next()`, `back()`, `onFormChange(form)`, `save()`, `togglePlay()`

- [ ] **Step 1: Write the failing tests** in `ExerciseDesignerTest` (MockK on the use cases, as in the other ViewModel tests):
  - `newExerciseIsCreatedAndAddedToTheSession`: `create` with the diagram in `extras`, then `setForSession` with the session's exercises plus the new one; `done` emits.
  - `editingSendsTheExtrasAndStaysOutOfTheSession`: `update` with extras; `setForSession` never called.
  - `anEmptyBoardSavesWithoutADrawing`: `extras.diagram == null`.
  - `aSpaceNeedsBothSides`: length 30 and width blank → `valid == false`; 30 and 20 → true; 0 and 20 → false.
  - `playersNeededIsOneToNinetyNine`.
  - `unsavedChangesAreTracked`: `hasChanges` is false after `start` and true after a move.
  - `editingStartsFromTheStoredDrawing`: `start` with an exercise id loads its diagram into the board.
- [ ] **Step 2: Run them to see them fail.** Run: `./gradlew :app:shared:jvmTest --tests '*ExerciseDesignerTest*' --tests '*ExerciseLibraryTest*'`.
- [ ] **Step 3: Implement the ViewModel, then the screen from the design.**
  - Page 1: the board, tray, step strip, Play and Undo.
  - Page 2: the details.
  - Back on page 2 returns to page 1.
  - Leaving with `hasChanges` asks first: a confirmation dialog, copy from the design.
  - The ad banner sits above the bottom buttons (`AdOverBar`).
- [ ] **Step 4: Run the tests and compile all targets** (the command from Task 5, Step 4). Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(training): exercise designer screen"`

### Task 7: Exercise details and thumbnails

*Waits for the Claude Design output.*

**Files:**
- Create:
  - `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/ExerciseDetailsViewModel.kt`
  - `app/shared/src/commonMain/kotlin/com/sportssoftw/squadcall/presentation/ui/training/ExerciseDetailsScreen.kt`
- Modify:
  - `Screen.kt`: `data class ExerciseDetails(val sessionId: String, val exerciseId: String) : Screen()`
  - `SharedScreens.kt`, `Koin.kt`
  - `SessionDetailsScreen.kt`: exercise rows show the step 1 thumbnail and open the details
  - `ExerciseLibraryScreen.kt`: rows with a drawing show the thumbnail; tapping it opens the details
  - Both `strings.xml`
- Test: `app/shared/src/commonTest/kotlin/com/sportssoftw/squadcall/presentation/ExerciseDetailsTest.kt`

**Interfaces:**
- Consumes: Task 5's `ExerciseDiagramView` (thumbnails with `step = 0`, `playing = false`), Task 6's `Screen.ExerciseDesigner`.
- Produces: `ExerciseDetailsViewModel.start(sessionId, exerciseId)`. It loads the session (`TrainingSessionDetails`: `ageGroup.id`, `sport`, `canEdit`), then the library, and picks the exercise. State: `(loading, loadFailed, exercise, sport, canEdit, playing)`.

- [ ] **Step 1: Write the failing tests:**
  - `loadsTheExerciseFromItsAgeGroupsLibrary`.
  - `editIsOnlyForWhoeverCanManageTraining`: from the session's `canEdit` flag.
  - `anExerciseThatIsGoneShowsTheLoadError`.
- [ ] **Step 2: Run them to see them fail.** Run: `./gradlew :app:shared:jvmTest --tests '*ExerciseDetailsTest*'`.
- [ ] **Step 3: Implement the ViewModel and the screen from the design.** The screen has Play/Pause, the step dots, the details, and Edit opening the designer. The ad banner sits at the bottom (`AdBanner(alone = true)`, or above Edit with `AdOverBar`).
- [ ] **Step 4: Run the tests and compile all targets.** Expected: PASS.
- [ ] **Step 5: Commit.** `git commit -m "feat(training): exercise details and drawing thumbnails"`

### Task 8: Docs and device check

**Files:** `REQUIREMENTS.md`, `TECHNICAL_DECISIONS.md`, `PROCESS_FLOWS.md`

- [ ] **Step 1: Update REQUIREMENTS.md:**
  - The `TrainingExercise` entity: a drawing, players needed, space.
  - §5b Exercises: the designer, steps, no sharing.
  - The roadmap: a ticked item for the designer, and an open Phase 2 item for Squadcall's own exercises, with the open questions: where they're kept across the two databases, and payment.
- [ ] **Step 2: Update TECHNICAL_DECISIONS.md:**
  - A new section: data not image, the rules in `common`, `extras` absent keeps, playback, limits, no GIF and why.
  - §81: the bundle fields.
- [ ] **Step 3: Update PROCESS_FLOWS.md:** the exercise create/edit flowchart (extras, diagram check), the `training_exercises` columns and checks in the schema and ER diagram.
- [ ] **Step 4: Run the full suites.** Run: `./gradlew :server:clubs:test :server:coach:test :app:shared:jvmTest :app:shared:testAndroidHostTest :app:coach:testAndroidHostTest`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Check on the Fold 5, cover and inner screens.** Install with `./gradlew :app:coachAndroidApp:installDevDebug`, then go through:
  - Draw on a full pitch, then a half pitch, on a football space and on a futsal space.
  - Add 3 steps and play them.
  - Edit an exercise used in sessions.
  - Open the details from a session.
  - The web app: dragging with the mouse.
- [ ] **Step 6: Commit and open the PR to develop.** In the body, flag the clubs impact: shared screens, and the `V44` migration on the clubs database.
