# Exercise designer — design

**Design source:** Claude Design, still to come; the prompt is in the conversation of 2026-12-21. The visual details of the screens follow it. This spec fixes the behaviour, the data and the rules.

## Intent

Coaches draw their training exercises on paper or in other apps. This brings the drawing into Squadcall, next to the sessions that use the exercise. A coach draws the exercise on a pitch, with players and training material, and can animate it in steps. Then they fill in the details. Everyone who can see the age group's exercises sees the drawing and can play it.

It's for both apps: the screens and the server code are shared. The coach app ships it first, since the clubs app isn't launched.

## Decisions (developer, 2026-12-21)

- **Board:** a full pitch or a half pitch. Player icons, coloured, and training material.
- **Animation:** wanted. It is played **inside the app**.
- **No sharing:** exercises can't be shared out of the app, so there is no Share button and **no GIF**. The developer first thought of making a GIF on save; with no sharing it has no use.
- **Two steps:** the board first, then the details: name, description, time, number of players needed and space required.
- **Phase 2 (not in this spec, but it must not be blocked):** exercises made by the Squadcall team, open to every club and coach in both apps, with the same data. Maybe paid later; the business model is still open.

## Approaches considered

1. **Exercise stored as data (positions and steps); the app draws and plays it** (chosen). Small to store, sharp at any size, can be reopened and changed, works the same on Android, iOS and the web, and Phase 2 can copy it as it is.
2. **Exercise stored as an image or GIF.** Can't be edited after saving. A GIF encoder on three platforms, and files on the bucket for every exercise. Its only advantage, sharing outside the app, isn't wanted.
3. **Data plus a GIF made on save.** The cost of both, for no use now.

## What the coach sees

### Where it lives
The exercise library of an age group (`ExerciseLibraryScreen`): **New** and the pencil on a row open the designer instead of today's form. A new **Exercise details** screen opens from a library row and from an exercise on a session. It shows the drawing with a play button, then the details, with **Edit** for whoever can manage training.

### Step 1: the board
- **Pitch:** a switch for **Full pitch / Half pitch**. The markings follow the sport: a football pitch, or a futsal court for futsal (the space's sport in the coach app, the club's in the clubs app). The drawing code in `PitchView.kt` (`drawPitchLines`, `drawFutsalCourt`) is reused.
- **Tray** with the items to drag onto the pitch:
  - Players: **player** and **goalkeeper**.
  - Material: **ball**, **cone**, **disc marker**, **pole**, **mini goal**, **goal**, **mannequin**, **hurdle**, **ladder**.
- **On the pitch:**
  - Drag an item to move it.
  - Tap an item to select it, then change its **colour** (players, cones, discs and poles), give a player a **label** (up to 3 characters, for example "7" or "GK"), turn it (goals, mini goals, mannequins, hurdles and ladders), or delete it.
- **Colours:** a fixed palette of 8 that reads well on green: red, blue, yellow, orange, white, black, purple and pink.
- **Steps (the animation):**
  - A strip of steps. **Step 1** is the starting picture, and **+** adds a step that starts as a copy of the one before.
  - In each step the coach moves things. The board shows a dashed path from where each item was in the step before.
  - **Play** runs the steps in a loop. Items glide from step to step, one second per step.
  - A step can be deleted, but step 1 can't.
  - An item belongs to the whole exercise. Added while on any step, it is at that spot in every step until moved. Deleted, it goes from every step.
- **Undo** for the last change on the board.
- **Limits:** 10 steps and 40 items.
- **Skip:** the drawing is optional. "Continue" with an empty board saves the exercise without one, which is how every existing exercise stands.

### Step 2: the details
- **Name** (required), **description**, **minutes**, **objectives**. These are today's fields and rules.
- **Players needed:** a whole number from 1 to 99, optional.
- **Space required:** length × width in metres, each from 1 to 200, optional. Both or neither.
- **Save** saves the exercise with its drawing. Editing an exercise that sessions use still says "Used in n sessions", as today.

### Exercise details (view)
- The drawing, with **Play/Pause** and the step dots, then the name, minutes, players needed, space, description and objectives.
- In the library and on a session, each exercise with a drawing shows a small picture of **step 1**, drawn from the data.

## Data

### API (in `common`, `TrainingSessions.kt`)

- `TrainingExercise` gains `playersNeeded: Int?`, `areaLengthM: Int?`, `areaWidthM: Int?` and `diagram: ExerciseDiagram?`.
- `SaveExerciseRequest` gains `extras: ExerciseExtras? = null`, where `ExerciseExtras(playersNeeded, areaLengthM, areaWidthM, diagram)`.
  - **`extras` absent (an app from before this change): the stored players, space and drawing are kept.** Without this, editing an exercise's name in an old app would wipe its drawing.
  - `extras` present: it replaces all four.
- `ExerciseDiagram`:
  - `version: Int = 1`
  - `pitch: FULL | HALF`
  - `items: List<DiagramItem>`
  - `steps: List<DiagramStep>`
- `DiagramItem`:
  - `id: String` (unique in the diagram)
  - `kind`: one of the tray's items
  - `color: DiagramColor?`: one of the 8; only for the kinds that take one
  - `label: String?`: players only, 1–3 characters
- `DiagramStep(positions: Map<itemId, DiagramPosition>)`, with `DiagramPosition(x, y, rotation)`:
  - `x` and `y` run from 0 to 1 across the shown area, which is the full pitch or the half. `(0, 0)` is the top left, with the goal of a half pitch at the top.
  - `rotation` is in degrees, 0 to 359.
  - **Every step gives a position for every item.**

### Database
A migration in **both** servers, since the table is shared (clubs `V44`, coach `V20`): `training_exercises` gains four nullable columns.

| Column | Type | Rule |
|---|---|---|
| `players_needed` | integer | 1–99 |
| `area_length_m` | integer | 1–200, set only together with `area_width_m` |
| `area_width_m` | integer | 1–200, set only together with `area_length_m` |
| `diagram` | text | the JSON of `ExerciseDiagram` |

### Server rules (`TrainingExercisesUseCase.validated`)
- The current rules stay.
- Players needed must be 1–99.
- The space needs both sides or neither, each 1–200.
- The drawing:
  - It has at least one item and one step, and at most 40 items and 10 steps.
  - Item ids are unique.
  - A colour is set only on kinds that take one, and a label only on players, 1–3 characters after trimming.
  - Every step gives a position for every item and for no other id.
  - `x` and `y` are from 0 to 1, and the rotation from 0 to 359.
  - Version 1 only.
- A broken drawing is refused with a `ValidationException` (400), never stored.
- Who may do what is unchanged: `MANAGE_TRAINING` to create and edit, and the training plan rule (Pro in the coach app).

### Age group copy between the apps (§81)
`BundleExercise` gains the same four fields, with defaults. The export writes them and the import stores them.

## Phase 2 (later, only what this spec keeps open for it)
- A drawing refers to nothing outside itself: no player ids, no age group. A Squadcall exercise can be copied into any library as it is.
- The clubs and coach servers have separate databases. Where the Squadcall library is kept, and how both servers read it, is decided in Phase 2. So are payments.

## Out of scope
- Sharing, exporting or printing an exercise. This includes GIFs.
- Free drawing: arrows, lines and zones drawn by hand. The steps show movement instead.
- Real players from the age group on the board.

## Docs to update in the same PR
- **REQUIREMENTS.md:** the TrainingExercise entity, §5b Exercises and the Phase 8/9 roadmap.
- **TECHNICAL_DECISIONS.md:** a new section on the designer, and §81 for the bundle fields.
- **PROCESS_FLOWS.md:** the exercise create and edit flow, the schema and the ER diagram.

## Left to the builder
- How the board state is held in the ViewModel. It must be unit-testable without Compose.
- The look of every screen, from the Claude Design output.
- The drawing of each tray item: simple vector shapes, no image files.
