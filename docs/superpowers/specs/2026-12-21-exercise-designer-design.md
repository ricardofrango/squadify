# Exercise designer — design

**Design source:** Claude Design artifact `WxbfuFrdjTUkFM8Qzxr8Hc` ("Squadcall — Desenhador de exercícios", version `1797888652-a249`, 2026-12-21). Its screens are in `project/*.dc.html` (board and its states, details, classification and tag sheets, library and filters, details view, wide layouts). This spec fixes the behaviour, the data and the rules; the look follows the design.

## Intent

Coaches draw their training exercises on paper or in other apps. This brings the drawing into Squadcall, next to the sessions that use the exercise. A coach draws the exercise on a pitch, with players and training material, and can animate it in steps. Then they fill in the details. Everyone who can see the age group's exercises sees the drawing and can play it.

It's for both apps: the screens and the server code are shared. The coach app ships it first, since the clubs app isn't launched.

## Decisions (developer, 2026-12-21)

- **Board:** a full pitch or a half pitch. Player icons, coloured, and training material.
- **Animation:** wanted. It is played **inside the app**.
- **No sharing:** exercises can't be shared out of the app, so there is no Share button and **no GIF**. The developer first thought of making a GIF on save; with no sharing it has no use.
- **Two steps:** the board first, then the details: name, description, time, number of players needed and space required.
- **Tags:** exercises are classified with football's own concepts: moments of the game, principles of play, phases and pressing, technical actions, physical qualities, type of exercise and difficulty, plus the format (4v4, 3v2) and the recommended ages.
- **Tags belong to a sport.** A sport shows only its own tags, so a sport added later brings its own list.
- **Nothing here is mandatory.** An exercise only needs a name.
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
- **Classification** (all optional), in one section that starts closed when creating, with a row for each group. A row shows what is chosen, or "Add"; tapping it opens a sheet with that group's tags as chips. Several can be chosen in each group, except difficulty (one).
  - The section also has the **format**, a short text of up to 20 characters ("4v4", "GR+3v2", "4v4+2"), and the **recommended ages**, from and to, each 3 to 99. Either can be left empty.
- **Save** saves the exercise with its drawing. Editing an exercise that sessions use still says "Used in n sessions", as today.

### Finding exercises
- The library gets a **Filters** button, opening a sheet with the sport's groups. Only the tags some exercise in the library uses are listed.
- Within a group, an exercise matches **any** of the tags picked. Across groups, it must match **every** group: "Defensive transition" + "Delay" or "Balance".
- The filters on are shown as chips under the search, with "Clear".
- The search also looks at the format, so "4v4" finds it.
- The ages are shown but have no filter yet: a library belongs to one age group. The filter comes with Phase 2.

### Exercise details (view)
- The drawing, with **Play/Pause** and the step dots, then the name, minutes, players needed, space, format, ages, description, objectives and the tags by group. Empty fields and groups aren't shown.
- In the library and on a session, each exercise with a drawing shows a small picture of **step 1**, drawn from the data.

## Tags

A code constant in `common`, like `SportType.teamSizes`: each tag has its group and the sports it belongs to, always written out. A new sport starts with no tags until its own are added, and the classification section leaves out groups with none.

| Group | Tags (Portuguese / English) |
|---|---|
| **Momento do jogo** / Moment of the game | Organização ofensiva / Attacking organisation · Transição defensiva / Defensive transition · Organização defensiva / Defensive organisation · Transição ofensiva / Attacking transition · Bolas paradas / Set pieces · Guarda-redes avançado (5x4) / Flying goalkeeper (5v4) *(futsal only)* |
| **Fase e pressão** / Phase and pressing | Construção / Build-up · Criação / Chance creation · Finalização / Finishing · Pressão alta / High press · Bloco médio / Mid block · Bloco baixo / Low block |
| **Princípio de jogo** / Principle of play | *With the ball:* Penetração / Penetration · Cobertura ofensiva / Attacking support · Mobilidade / Mobility · Espaço / Width and depth · Unidade ofensiva / Attacking unity. *Without it:* Contenção / Delay · Cobertura defensiva / Defensive cover · Equilíbrio / Balance · Concentração / Concentration · Unidade defensiva / Defensive unity |
| **Ação técnica** / Technical action | Passe / Passing · Receção / Receiving · Condução / Running with the ball · Drible / Dribbling · Remate / Shooting · Cruzamento / Crossing *(football only)* · Cabeceamento / Heading *(football only)* · Desarme / Tackling · Interceção / Interception |
| **Qualidade física** / Physical quality | Resistência / Endurance · Velocidade / Speed · Força / Strength · Coordenação / Coordination |
| **Tipo de exercício** / Type of exercise | Aquecimento / Warm-up · Técnico / Technical drill · Posse de bola / Possession · Jogo reduzido / Small-sided game · Jogo formal / Full game · Físico / Fitness · Guarda-redes / Goalkeeping |
| **Dificuldade** / Difficulty *(one only)* | Fácil / Easy · Média / Medium · Difícil / Hard |

- **A space or club that changes sport** keeps the tags its exercises had. The ones of the other sport are hidden, not deleted, and saving the exercise keeps them.
- **A tag added later** needs an app update to be seen. An older app doesn't show a tag it doesn't know, and sends it back untouched when the exercise is saved.
- **The plans' focus** stays free text.

## Data

### API (in `common`, `TrainingSessions.kt`)

- `TrainingExercise` gains `playersNeeded: Int?`, `areaLengthM: Int?`, `areaWidthM: Int?`, `diagram: ExerciseDiagram?`, `tags: List<String>` (tag codes), `format: String?`, `ageFrom: Int?` and `ageTo: Int?`.
- `SaveExerciseRequest` gains `extras: ExerciseExtras? = null`, where `ExerciseExtras(playersNeeded, areaLengthM, areaWidthM, diagram, tags, format, ageFrom, ageTo)`.
  - **`extras` absent (an app from before this change): all the stored extras are kept.** Without this, editing an exercise's name in an old app would wipe its drawing and its tags.
  - `extras` present: it replaces them all.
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
A migration in **both** servers, since the table is shared (clubs `V44`, coach `V20`): `training_exercises` gains eight columns. All are nullable except `tags`, which is an empty list by default.

| Column | Type | Rule |
|---|---|---|
| `players_needed` | integer | 1–99 |
| `area_length_m` | integer | 1–200, set only together with `area_width_m` |
| `area_width_m` | integer | 1–200, set only together with `area_length_m` |
| `diagram` | text | the JSON of `ExerciseDiagram` |
| `tags` | text, not null, default `[]` | a JSON list of tag codes, as `training_plans.objectives` |
| `format` | varchar(20) | |
| `age_from` | integer | 3–99 |
| `age_to` | integer | 3–99, not below `age_from` when both are set |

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
- Tags: every code is known, none is repeated, and there is at most one difficulty. The server doesn't check the tag's sport: the app offers only the sport's own, and an exercise may carry another sport's after a change.
- The format is trimmed, empty means none, and it has at most 20 characters.
- Ages are 3–99, and "from" isn't above "to".
- A broken drawing is refused with a `ValidationException` (400), never stored.
- Who may do what is unchanged: `MANAGE_TRAINING` to create and edit, and the training plan rule (Pro in the coach app).

### Age group copy between the apps (§81)
`BundleExercise` gains the same eight fields, with defaults. The export writes them and the import stores them.

## Phase 2 (later, only what this spec keeps open for it)
- A drawing refers to nothing outside itself: no player ids, no age group. A Squadcall exercise can be copied into any library as it is.
- A Squadcall exercise will need its **sport**, so each club or space sees only its own sport's exercises, with that sport's tags. The recommended ages and the difficulty matter most there, where a coach looks through exercises for every age.
- The clubs and coach servers have separate databases. Where the Squadcall library is kept, and how both servers read it, is decided in Phase 2. So are payments.

## Out of scope
- Sharing, exporting or printing an exercise. This includes GIFs.
- Free drawing: arrows, lines and zones drawn by hand. The steps show movement instead.
- Real players from the age group on the board.
- Tags written by the coach. Fixed lists keep the filters working, translate, and will be the same in Squadcall's own exercises.
- Reports on how much of a month went to each moment or principle. The tags make them possible later.

## Docs to update in the same PR
- **REQUIREMENTS.md:** the TrainingExercise entity, §5b Exercises and the Phase 8/9 roadmap.
- **TECHNICAL_DECISIONS.md:** a new section on the designer, and §81 for the bundle fields.
- **PROCESS_FLOWS.md:** the exercise create and edit flow, the schema and the ER diagram.

## Left to the builder
- How the board state is held in the ViewModel. It must be unit-testable without Compose.
- The look of every screen, from the Claude Design output.
- The drawing of each tray item: simple vector shapes, no image files.
