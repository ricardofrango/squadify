# Technical Decisions - Squadcall Platform

This document records the architectural patterns, libraries, and design principles adopted in this project.

## 1. Architectural Pattern: Clean Architecture
We follow a layered architecture to ensure separation of concerns, testability, and independence from frameworks.

### Layers:
- **Domain**: The core of the application. Contains **Entities**, **Repository Interfaces**, and **Use Cases**. It has no dependencies on external libraries (except for core language features).
    - *Use Cases*: Represent a single business action. Each Use Case class MUST have only one public operation, typically using the `operator fun invoke`.
- **Data**: Responsible for data persistence and external API communication. Contains **Repository Implementations**, **Exposed Tables**, and **Database Configuration**.
- **Presentation**: The entry point for users. In the `:server`, this means **Ktor Routes**. In the `:app`, it will be **Compose UI** and **ViewModels**.
- **Core**: A shared module (`:core`) containing models and utilities used by both the Backend and Frontend. Exceptions (`SquadcallException` and subtypes) are server-only and live in `:server`, not here -- the client never catches them, it uses `ApiException` (keyed off the HTTP status code) instead. The actual shared model source files live in `:common`, a plain-JVM module with no Kotlin Multiplatform targets (see section 9) -- `:core` sources those same files into its `commonMain` rather than duplicating them, so client apps still see identical types.

## 2. Dependency Injection: Koin
We use **Koin** for dependency injection because it is lightweight, KMP-friendly, and uses a DSL-based configuration that fits perfectly with Kotlin.
- Modules are defined in `di/AppModule.kt`.
- Use Cases and Repositories are registered and injected into Routes/Controllers.

## 3. Database Layer: JetBrains Exposed (v1)
We use **Exposed** as our SQL ORM.
- **Version 1.4.0+**: We use the latest stable version (using the `v1` package structure).
- **DSL Approach**: We prefer the Type-safe DSL for building queries.
- **Aggregation Efficiency**: When fetching lists that depend on multiple conditions (e.g., getting clubs where a user is either a member OR a parent), we use the `exists` operator with subqueries to perform the logic in a single SQL command. This avoids multiple round-trips to the database and improves performance.
- **PostgreSQL, dev and production alike**: H2 has been removed entirely -- both environments now connect to a real PostgreSQL instance via HikariCP, differing only in *which* database they point at. `ServerConfig.kt` resolves the connection from environment variables (`DATABASE_HOST`, `DATABASE_PORT`, `DATABASE_USER`, `DATABASE_PASSWORD`, `DATABASE_NAME`): `DATABASE_HOST`/`DATABASE_PASSWORD` are required explicitly when `APP_ENV=production` (the server refuses to start rather than fall back to a local default), while `DATABASE_NAME` defaults per environment -- `squadcall_dev` locally, `squadcall_production` in production -- so the two never collide even against the same Postgres server. `docker-compose.yml` at the repo root spins up a local Postgres matching the dev defaults (`docker compose up -d`), so `./gradlew :server:clubs:run` still works with no further setup.
- **Multi-Tenancy**: Every club-specific table contains a `clubId` to ensure data isolation.
- **Atomic Transactions**: We use a `TransactionManager` service in the Domain layer to orchestrate complex operations spanning multiple repositories. This ensures that a Use Case is either fully committed or completely rolled back in case of failure, maintaining data integrity (e.g., creating a player and their invitations must be an atomic unit).
- **Concurrency**: All database operations are wrapped in a `dbQuery` utility using `suspendTransaction` to ensure they don't block the Ktor threads.

## 4. Shared Models & Serialization
- **kotlinx.serialization**: Used for all JSON encoding/decoding. All status and type fields use Enums for type safety.
- **kotlinx-datetime**: Used for handling dates and times. Logical dates (like season start/end) use `LocalDate`, while audit timestamps use `kotlin.time.Instant`.
- **Error Handling**: A standardized system based on a custom `SquadcallException` hierarchy. 
    - **Exception Types**:
        - `UnauthorizedException` (AUTH_001 -> 401): Authentication failures.
        - `ForbiddenException` (AUTH_002 -> 403): RBAC/Permission violations.
        - `WrongPasswordException` (AUTH_003 -> 400): the current password asked for by Change password / Change email is wrong. Deliberately not a 401, since the client treats any 401 as an expired session (§50).
        - `TooManyPasswordAttemptsException` (AUTH_004 -> 403): the third wrong current password in a row; the user has been signed out everywhere (§50).
        - `ValidationException` (VAL_001 -> 400): Business rule or request format violations.
        - `ConflictException` (DATA_001 -> 409): Duplicate resources or state conflicts.
        - `DatabaseException` (DATA_002 -> 500): Persistence layer failures.
        - `IllegalIdFormatException` (VAL_002 -> 400): A path/body value that should be a UUID isn't
          one (stale client, typo'd URL, malformed request). Thrown by `String.toUuid()`
          (`server/.../util/UuidParsing.kt`), which every repository uses instead of calling
          `Uuid.parse` directly -- see `ISSUES TO FIX.md`, "Unguarded `Uuid.parse(...)` everywhere".
        - `SubstitutionClashException` (SUB_001 -> 400): moving a substitution to that minute would make the game impossible (§97). Its `ErrorResponse` carries `substitutionClash` (the kind, the player, the record and its minute and half) so the app can say why in the user's language; the field is null on every other error.
        - `NotFoundException` (DATA_003 -> 404): An entity looked up by ID doesn't exist -- the
          primary resource in the request, or one it references (e.g. a `clubId`/`ageGroupId` on a
          create payload). See `PROCESS_FLOWS.md` §11 for the standardization pass that made this
          consistent across every use case.
    - **Mapping**: Ktor's `StatusPages` plugin converts these to a consistent `ErrorResponse` JSON body.
    - **Security**: Unhandled exceptions (`Throwable`) are masked as "An internal server error occurred" to avoid leaking system internals.

## 5. Security & Authentication
- **JWT (JSON Web Tokens)**: Used for stateless authentication.
    - **Access Tokens**: 48 hours (raised from 1 hour, see §38), with automatic refresh-and-retry on a 401 client-side.
    - **Refresh Tokens**: Long-lived (30 days) stored in the database for session renewal. `RefreshTokenUseCase` treats "not past its stored expiry" as a business rule it owns: the repository (`findRefreshToken`) just returns the row, and the use case rejects (and deletes) a token whose `expires_at` has passed, the same way it rejects an unknown one. Each successful refresh rotates the token (old row deleted, new 30-day row saved).
    - **Signing Secret**: The HMAC signing key is **not** in source. `JwtConfig` reads it from `ServerConfig.jwtSecret` (see *Environment Configuration* below), which sources the `JWT_SECRET` environment variable. In `PRODUCTION` the server refuses to start if it is unset; in `DEV` it falls back to a clearly-labelled placeholder so a plain `./gradlew run` works with no setup. The `issuer` (`JwtTokens.ISSUER`, `com.sportssoftw.squadcall` since §87) and `audience` claims remain compile-time constants — they are not secret and do not vary by environment.
- **BCrypt**: Used for hashing passwords before storage.
- **Platform-Admin Seeding (startup)**: `SeedPlatformAdminUseCase` runs once when the Ktor module boots (invoked from `Application.module()` right after Koin is installed) and guarantees a platform-admin ("superuser") account exists, so a freshly-created or wiped **dev** database is usable immediately with no manual bootstrapping step. It is **idempotent**: it only creates the account when no user with the configured email exists, and never mutates an existing account (so it cannot silently escalate a normal user that happens to share the email). A normal restart against an intact database is a no-op. Configuration lives in `ServerConfig` and is injected into the use case (which stays free of environment lookups): in `DEV` it is enabled by default with clearly-labelled fallback credentials (`admin@local.dev` / `admin1234`, overridable via `SEED_ADMIN_EMAIL` / `SEED_ADMIN_PASSWORD`); in `PRODUCTION` it is disabled unless `SEED_ADMIN_ENABLED=true` is set explicitly, and then `SEED_ADMIN_EMAIL` and `SEED_ADMIN_PASSWORD` are both required — there is never a password fallback in production. Covered by `SeedPlatformAdminUseCaseTest`.
- **Environment Configuration**: `config/ServerConfig.kt` is the single place server-side runtime config is resolved. It exposes an `AppEnvironment` enum (`DEV` / `PRODUCTION`, selected from the `APP_ENV` variable, defaulting to `DEV`) and reads secrets/tunables from real environment variables so nothing sensitive lives in source: the JWT signing secret, the PostgreSQL connection details (see §3), and the platform-admin seeding credentials/toggle (see *Platform-Admin Seeding* above). This mirrors, on the server, the `AppConfig` dev/prod split already used on the client (§10).
- **Hierarchical RBAC**: Permissions are managed through a centralized `CheckUserPermissionUseCase` using a level-based system:
    - **Role Levels**: `CLUB_ADMIN` (5), `COORDINATOR` (4), `COACH` (3), `STAFF` (2). (`MEMBER` is club-level, level 1.)
    - **Global vs Age-Group Scope**: `CLUB_ADMIN` and `COORDINATOR` have global access to all club resources. `COACH` and `STAFF` are scoped to specific **age groups** they are assigned to (verified via `age_group_staff`). Players and family members are not roles here — their read access flows from a linked player being in the relevant age group's pool (`age_group_players`). A `teamId` passed to `CheckUserPermissionUseCase` is resolved to its age group before these checks.
    - **Platform Admin**: A global `isPlatformAdmin` flag bypasses all local club checks ("God Mode").
- **Permission Check Priority (Check Once, Fail Fast)**: To optimize performance and prevent unnecessary database access, authorization validation MUST be the **absolute first** operation performed in a Use Case. 
    - **Rule**: Validation must occur as soon as all necessary context (like `clubId` or `teamId`) is available, and before any state-changing logic or extensive data fetching.
    - **Practice**: If a Use Case requires metadata from a resource to determine the team context, the resource is fetched first, followed immediately by a single granular permission check. This prevents redundant calls to the security layer and unnecessary business logic execution for unauthorized users.
- **Security Testing**: The permission logic is covered by a suite of unit tests (`CheckUserPermissionUseCaseTest`) to prevent regression in access control.
- **Resource Management**: Support for partial updates (PATCH) to manage resource states (e.g., active/inactive status for teams, seasons and players).
- **Match-Opponent Relationship**: Matches are linked to a dedicated `Opponents` table rather than using simple strings. This ensures data consistency across the club and allows for richer opponent data (e.g., logos).
- **Pagination**: To ensure scalability and performance as data grows (e.g., hundreds of players or matches), the list endpoints that grow without bound take `limit` and `offset` query parameters and answer with one page and whether more follow. Built for the club's matches, players and members; see §68.
- **Email System**: Sent via Resend for club and age-group association notifications (see §14). Parent/player invites (`PARENT_PLAYER`) still only write an `Invites` row with no email, since parents/players are out of scope for now.

## 6. Real-Time Communication: WebSockets
We use **WebSockets** for delivering instantaneous updates during live matches (Live Score).

- **Implementation**: Ktor's `WebSockets` plugin with `KotlinxWebsocketSerializationConverter` for typed JSON communication.
- **Session Management**: A `MatchSessionManager` handles active connections, grouping them by `matchId`.
- **Hybrid Flow**: Events are recorded via a standard **REST POST** request (for reliability and ACID persistence) and then **broadcasted** to all connected WebSocket clients for that specific match.
- **Auto-Cleanup**: Sessions are automatically removed from the manager upon disconnection or transmission failure.
- **Client**: The KMP client connects via `ktor-client-websockets` (`WebSockets` plugin + `KotlinxWebsocketSerializationConverter`, same JSON config as the REST `ContentNegotiation`), authenticating with the JWT as a `?token=` query param (browser WebSockets can't send custom headers). `MatchRepositoryImpl.observeLiveMatch` exposes one connection as a cold `Flow<SocketEvent<LiveMatchUpdate>>` (`Open`, then its messages), and `ObserveLiveMatchUseCase` keeps it connected (`keepConnected`, §75). It's a second channel, not the primary path: `LiveMatchViewModel` applies every mutating action's own REST response to local state immediately. Until 2026-11-02 a dropped socket wasn't retried; now it reopens itself and the screen catches up on what it missed (§75, PROCESS_FLOWS.md §8.4). Writes stay on REST, not the socket: a de-sync in a real game (2026-10-24, quick swaps and substitutions in a row) came from the client applying its own changes and echoes out of order, which moving writes onto the socket wouldn't fix. The ViewModel now sends lineup saves one at a time (latest wins), ignores older lineup echoes while its own is pending, runs actions one at a time applying each as a change onto the latest state, and reloads the server's pitch on a refused save (PROCESS_FLOWS §8.4).

## 7. Invite System
We use a generic asynchronous invitation system to handle associations for users who may not yet be registered on the platform.

### Flow 1: Creation of an Invite (e.g., Parent-Player Association)
```mermaid
sequenceDiagram
    actor A as Coach/Admin
    participant UC as CreatePlayerUseCase
    participant UR as UserRepository
    participant IR as InviteRepository
    participant DB as Database

    A->>UC: Create Player (with parent email)
    UC->>UR: Find user by email
    alt User exists
        UR-->>UC: Return User
        UC->>UR: Create UserPlayer link
    else User does not exist
        UR-->>UC: Return Null
        UC->>IR: Create Invite (type: PARENT_PLAYER)
        IR->>DB: Insert into Invites table
    end
    UC-->>A: Return Created Player
```

### Flow 2: Resolution of Invites during Registration
```mermaid
sequenceDiagram
    actor A as Parent/Staff
    participant UC as RegisterUseCase
    participant UR as UserRepository
    participant IR as InviteRepository
    participant CR as ClubRepository
    participant PR as PlayerRepository
    participant DB as Database

    A->>UC: Register User (email)
    UC->>UR: Create new User
    UR->>DB: Insert into Users table
    UC->>IR: Find pending invites by email
    IR-->>UC: Return List of Invites
    loop For each Invite
        alt InviteType is CLUB_MEMBER
            UC->>CR: Add Member to Club (Role)
        else InviteType is PARENT_PLAYER
            UC->>PR: Create UserPlayer link
        end
    end
    UC->>IR: Delete processed invites
    IR->>DB: Delete from Invites table
    UC-->>A: Return Created User
```

## 8. High-Level System Flows

### 8.1. Club Provisioning Flow
How a new club is onboarded onto the platform by the Super Admin.
```mermaid
graph TD
    A[Super Admin] --> B{Director Exists?}
    B -->|Yes| C[Create Club & Link Director]
    B -->|No| D[Create Club]
    D --> E[Create Invite for Director - CLUB_ADMIN]
    E --> F[Director Registers]
    F --> G[System Links Director to Club]
    C --> H[Club Ready]
    G --> H
```

### 8.2. Player Creation & Parent Association Flow
The process of adding athletes and linking their guardians.
```mermaid
graph TD
    A[Coach/Admin] --> B[Enter Player Data, Email & Parent Emails]
    B --> C[Create Player Record]
    C --> D{Player Email exists?}
    D -->|Yes| E[Link User to Club as PLAYER]
    D -->|No| F[Create Invite - CLUB_MEMBER]
    C --> G{Parent Registered?}
    G -->|Yes| H[Create UserPlayer Link]
    G -->|No| I[Create Invite - PARENT_PLAYER]
    F --> J[Self-Service Registration]
    I --> J
    J --> K[System Auto-Links everything]
```

### 8.3. Age-Group Staff Assignment Flow
Coaches and technical staff must be club members before joining an age group.
```mermaid
graph TD
    A[Admin/Coordinator] --> B[Provide userId & Role]
    B --> C{Is User a Club Member?}
    C -->|Yes| D[Assign to Team Staff]
    C -->|No| E[Forbidden - Must Invite to Club First]
```

### 8.4. Match Day Lifecycle
This flow describes the operational lifecycle of a match.
```mermaid
graph LR
    M1[Create Match] --> M2[Manage Call-ups]
    M2 --> M3[Start Match - LIVE]
    M3 --> M4[Log Events - Goals/Cards]
    M4 -->|Broadcasting| WS[WebSocket Clients]
    M4 --> M5[Finish Match]
    M5 --> M6[Stats Consolidated]
```

### 8.5. Real-Time Event Broadcasting
Detailed view of how a match event reaches the viewers.
```mermaid
sequenceDiagram
    actor C as Coach
    participant UC as AddMatchEventUseCase
    participant DB as Database
    participant MSM as MatchSessionManager
    actor P as Parent/Viewer

    C->>UC: POST /events (Goal)
    UC->>DB: Save Event
    UC->>DB: Calculate New Score
    UC->>MSM: broadcastUpdate(matchId, Update)
    MSM->>P: Send JSON via WebSocket
```

## 9. Project Structure (KMP)
- `:server:clubs` (`server/clubs`, was `:server` until 2026-10-29): the Squadcall for Clubs Ktor backend.
  Depends on `:common` and `:server:core` directly, not `:core`.
- `:server:data` (`server/data`): the Exposed tables (`Tables.kt`) and every Exposed repository, shared by
  both servers (§72), with `SchemaCheck` in its test fixtures for each server's schema test.
- `:server:core` (`server/core`): the game code the clubs and coach servers share (§72): game use cases,
  repository and service interfaces, stats, `AccessPolicy`, and `SquadcallException` with its subtypes
  (`server/core/.../exception/SquadcallException.kt`) -- these are never used client-side.
- `:server:web` (`server/web`): the Ktor setup both servers install (`installSquadcallApi`: JWT sign-in, JSON,
  WebSockets, the errors' status codes, server time; `configureCors`; `ApplicationCall.userId`) (§72).
- `:server:coach` (`server/coach`): the Squadcall for Coaches backend, on its own database (§72).
- `:common`: Plain-JVM module (no KMP targets) holding the model source files shared with the client
  apps (request/response DTOs, etc). Exists so building `:server` never needs to configure a Kotlin
  Multiplatform target (Android, iOS, JS, Wasm) -- Gradle fully configures a project's build script for
  any dependent to build it, so depending on the multiplatform `:core` directly would force every
  server build to configure Android tooling just to resolve dependencies, even though the server never
  touches it.
- `:core`: Shared logic and models, exposed to the client apps across all KMP targets. Its `commonMain`
  sources the same files from `:common` (via `srcDir`, not a project dependency -- `commonMain` can't
  depend on a plain-JVM module) so there is no duplication.
- `:app:shared`: Shared UI components and logic (Compose Multiplatform).
- `:app:androidApp`, `:app:iosApp`, `:app:webApp`: Platform-specific entry points.

## 10. Client Architecture (KMP)
The client follows a modern multiplatform architecture to share as much logic as possible while providing native performance and UI.

- **UI Framework**: **Compose Multiplatform** for sharing UI code across Android, iOS, Desktop, and Web.
- **Navigation**: **Navigation 3** (`navigation3-ui`, KMP), with the back stack owned by the app (`AppNavigator`) and every screen a `@Serializable` `Screen`. See §11.4.
- **Dependency Injection**: **Koin** for managing ViewModels and services.
- **Environment Configuration**: An `AppConfig` interface is used to manage environment-specific variables like `baseUrl`. This allows switching between `dev` and `prod` configurations without changing business logic.
- **Session Management (Persistence)**: We use the **russhwolf:multiplatform-settings** library to store session tokens (`accessToken`, `refreshToken`) persistently across app launches. 
    - **Session Refresh**: On every app launch (via the `SplashScreen`), the system attempts to refresh the access token using the stored `refreshToken`. If successful, the user proceeds to the Dashboard with updated credentials. Only a `401` from the refresh endpoint (refresh token unknown, expired or revoked) clears the session and redirects to Login. Any other failure (no network, server unreachable, a 5xx) keeps the stored session and lets the user in, so being offline at app start never logs anyone out. The next screen shows its own retryable error, and the authenticated client (§38) refreshes on the next 401 once the server is reachable. Covered by `CheckAndRefreshSessionUseCaseTest`.
- **State Management**: **MVVM (Model-View-ViewModel)** pattern using `androidx.lifecycle:lifecycle-viewmodel` (KMP).
    - **State Pattern**: UI state is modeled using `sealed classes` (e.g., `LoginUiState`) to ensure type safety and mutually exclusive states (Idle, Loading, etc.). Each screen has its own state file (e.g., `LoginUiState.kt`) in the same package as the screen.
    - **State Updates**: We prefer using `_state.update { ... }` over direct assignment (`_state.value = ...`) to ensure thread-safe updates to the `MutableStateFlow`.
    - **Navigation Events**: Navigation is treated as a "one-shot" event (Side Effect) using a dedicated `SharedFlow` (e.g., `navigationEvent`) and specific event classes. This prevents re-triggering navigation when returning to a screen.
    - **Feature Packaging**: Components belonging to the same feature (Screen, ViewModel, UiState) are kept in the same package (e.g., `presentation.ui.login`) to improve discoverability and cohesion.
    - **Shared Components**: `presentation.ui.components` holds Composables reused across more than one feature package -- `PrimaryLoadingButton` (the standard full-width submit button with a loading-spinner state), `SquadcallTopBar` (the dark toolbar with an optional subtitle and trailing actions slot), `DatePickerSheet` (a bottom-sheet `DatePicker` with optional `minDate`/`maxDate` bounds), `EmptyStateCallToAction` (the icon+title+subtitle+button "nothing here yet" layout used by `ClubDetailsScreen`'s no-seasons/no-age-groups states), and `MatchRow` (the one match-list-row look for every match state -- SCHEDULED, LIVE/HALF_TIME, FINISHED, CANCELLED -- used by the club Matches tab, Age Group Details' "Next games", and Team Details' upcoming/results lists; takes a `Match` plus an optional `teamName` and `MatchScore?`, since a match never carries its own score). `SquadcallDialog` (`SquadcallDialog.kt`) is every dialog's look, the match report's (24a): white and rounded, a bold title, the body in grey, then `DialogButtons`, an outlined Cancel on the left and the action filled on the right, the club's colour or red for a destructive action (delete, remove, end, discard, sign out; the developer, 2026-11-06). Its own colours, so the phone's dark mode doesn't turn it dark: Material's `AlertDialog` followed it and put dark text buttons on a dark dialog over the live match. `ConfirmDialog` is the title+body+two-buttons case, destructive by default. `PlayerPosition.labelRes()` (`PlayerPositionLabel.kt`) is the one position-to-string-resource mapping, used by Edit Player, the player profile, and every player-list row. A row shows the position as a small caption under the name only when it's set; a player with no position keeps the name-only row, vertically centered. New UI that repeats an existing screen's exact layout/styling a second time should be extracted here rather than copied.
    - **Keyboard actions in forms**: the keyboard key walks through a form instead of only closing the keyboard.
      - **Every field but the last** uses `ImeAction.Next`, which moves focus to the next field.
      - **The last text field** uses `ImeAction.Done` with `submitKeyboardActions { … }` (`components/KeyboardSubmit.kt`). That closes the keyboard and runs what the form's main button runs (Sign in, Create account, Save, Create …), with the same "can submit" guard.
      - **Row-based create forms** (teams, age groups, staff): only the last row submits; earlier rows go to the next row.
      - **When a picker comes next**, the key opens the picker instead. In Create players, the last name opens the date-of-birth picker.
      - **Multi-line fields** (notes, report texts) keep Enter as a new line, so the single-line field before them uses Next.
      - **Left alone:** search boxes keep the default action.
      - **Email before a role choice:** in the invite sheet the key only closes the keyboard, so it can't submit before a role is picked.
    - **Returning a Result to the Previous Screen**: When a screen needs to signal something back to the screen that pushed it (e.g. "a season was just created, reload"), the pushed screen sets a value on `navigator.previousBackStackEntry?.savedStateHandle` (an `AppBackStackEntry`'s `EntryResults`, which keeps the name and calls of Navigation 2's `SavedStateHandle`), and the previous screen's `screen<...> { backStackEntry -> ... }` block reads it via `backStackEntry.savedStateHandle.getStateFlow(key, default)`, clearing it once consumed. Results are saved with the back stack. Needed because Koin scopes a screen's `ViewModel` to its back-stack entry, so popping back to a screen reuses its existing (now stale) state rather than re-running the `ViewModel`'s `init`.
- **Typed HTTP Errors**: `HttpClientExtensions.handleResponse()` (used by every repository) throws `ApiException(statusCode, code, message)` for any non-2xx response, carrying the HTTP status and the server's `ErrorResponse.code` (see §4's exception table) instead of a bare `Exception(message)`. This lets a ViewModel branch on *what kind* of failure occurred (e.g. a 409 conflict getting special handling) without pattern-matching the message text -- which per `AI_GUIDELINES.md` "No Raw Exception Messages in UI" a screen shouldn't be displaying verbatim anyway.
- **Network failures are Exceptions everywhere**: on web, Ktor's fetch engine reports a request that never got a response (no connection, server down, blocked by the browser) as a `kotlin.Error` ("Fail to fetch"), which isn't an `Exception`, so it got past every view model's `catch (e: Exception)` and crashed the app (seen submitting a match report). The public client installs `mapNetworkErrors()` (`HttpClientExtensions.kt`), an `HttpResponseValidator` that rethrows any non-`Exception` from a request as `NetworkException`. The authenticated client is derived from the public one, so it inherits this. Screens then show their usual "couldn't save/load" copy. Tested in `NetworkErrorMappingTest`.
- **CORS (web only)**: `Application.configureCors` allows the one origin in `WEBAPP_BASE_URL` and the methods GET, POST, PUT, PATCH and DELETE with the Authorization and Content-Type headers. Every method a repository sends must be listed: the browser refuses anything else at the preflight, and the app only sees "Failed to fetch". PUT was missing, so saving a match report, a training plan, or session ratings and exercises failed on web, while Android and iOS (no CORS) worked. In dev it also accepts `http://localhost` (or `127.0.0.1`) on any port, because the webpack dev server moves to 8082 and up when 8081 is taken, and login then failed with "No 'Access-Control-Allow-Origin' header". Staging and production still accept only `WEBAPP_BASE_URL`. Checked by `CorsTest`.
- **Communication**: Ktor Client (`ktor-client-cio` + `ktor-client-content-negotiation`) handles REST communication; `ktor-client-websockets` handles the live match updates socket (§6).

## 11. Mobile & Client Guidelines: Aligning with Current Google Guidance

This section records the current (2026) Google/JetBrains-recommended approach for Compose Multiplatform / Android development, cross-checked against what this project's `gradle/libs.versions.toml` and `app/` modules actually do today. Each point below states the guidance, then this project's real current status against it — some are already satisfied, some are open work.

### 11.1 UI toolkit: Jetpack Compose

Compose is Google's default and recommended UI toolkit; the XML View system is legacy, maintenance-only. **Status: already the case.** This project is fully on Compose Multiplatform (`composeMultiplatform = "1.13.0"`; keep it at or above what the libraries pull in, since the web app ships the Skia runtime of the plugin's version: FileKit 0.16 pulled Compose 1.12.0 under a 1.11.1 plugin and web crashed with `..._1nGetUnresolvedCodepointsCount is not defined`) across all four client targets (`app/androidApp`, `app/shared` for iOS, `app/desktopApp`, `app/webApp`) — there is no View-based UI anywhere in the codebase.

### 11.2 Design system: Material 3

Use `androidx.compose.material3` (the Compose Multiplatform equivalent: `org.jetbrains.compose.material3`), not the legacy `material` (M2) artifact. **Status: already the case** — `material3 = "1.9.0"` is the only Material dependency declared, consumed from `app/shared`'s `commonMain`.

"Material 3 Expressive" is not a separate library or an opt-in mode to switch on — it's the current direction of the `material3` artifact itself (updated theming, motion, shape, and typography, aligned with Android 16's visual language). Staying current on `material3` releases *is* adopting it; there's no separate migration step.

The **Compose Styles API** is a newer (2026) mechanism for building a styleable design system: `Modifier.styleable()` layers three levels of styling — component defaults, theme-level overrides, and call-site overrides — with `MutableStyleState` handling state-based styling (pressed/disabled/hovered) automatically. It replaces passing individual hardcoded style parameters (`backgroundColor`, `shape`, etc.) into every composable. **Status: not yet adopted** — this project's shared `presentation/ui` components currently take individual parameters rather than a centralized `Style`/`ComponentStyles` object. Worth evaluating once the shared component library grows past a handful of screens; not a blocker today.

### 11.3 Architecture

The existing pattern (§10: Screen + `UiState` + `ViewModel`, MVVM/UDF, sealed-class states, one-shot navigation via `SharedFlow`) is correct and matches current guidance. Refinements to fold in:

- Collect state with `collectAsStateWithLifecycle()` rather than plain `collectAsState()`, so screens stop collecting `StateFlow` updates while not visible (lifecycle-aware collection). Verify this is consistently used wherever a `ViewModel`'s `state: StateFlow<UiState>` is collected in a `@Composable`. **Status (2026-10-23): done.** Every screen collects with `collectAsStateWithLifecycle()`, including the shared `collectSettledState()` (`NavTransition.kt`) that most screens go through.
- DI via Koin is the right call, confirmed: Hilt is Android-only (annotation-processor based, no iOS/Web/Desktop target), so it can't be used in a module shared across all four client targets the way Koin already is (`koin-core`, `koin-compose`, `koin-compose-viewmodel`).
- Coroutines + Flow everywhere is already the pattern in use (`kotlinx-coroutines`, `_state.update { }`, per §10).
- Google's [Now in Android](https://github.com/android/nowinandroid) sample remains the canonical reference for this architecture style (MVVM, UDF, modularization) — useful as a pattern reference, but it's Android-only, not KMP, so treat it as a reference for *shape*, not a literal template, given this project's shared module spans Android, iOS, Desktop, and Web.

### 11.4 Navigation: Navigation 3

`androidx.navigation3` inverts the ownership model from Navigation 2: instead of the library owning one internal back stack, the app owns it directly as a plain observable list (`rememberNavBackStack`, backed by `SnapshotStateList`). As of Compose Multiplatform 1.10+, it has first-class support across **all** Compose Multiplatform targets — Android, iOS, Desktop, and Web — which lines up with this project's four client targets. JetBrains' own docs describe adopting it as "less a migration, more a rewrite" of navigation, not a version bump, so it should be scoped as its own dedicated piece of work rather than folded into an unrelated feature.

**Status: done (2026-10-27).** `navigation3-ui` 1.2.0 and `lifecycle-viewmodel-navigation3` 2.11.0 replace `navigation-compose` 2.9.2. How it's built:

- **The back stack is the app's** (`presentation/navigation/AppNavigator.kt`): a `SnapshotStateList` of `AppBackStackEntry` (a `Screen` plus an id). `NavDisplay` (`AppNavigation`) shows its top. `AppNavigator` keeps the calls the screens were written against: `navigate(screen) { popUpTo(...) { inclusive = true } }`, `popUpToRoot()` (was `popUpTo(graph.id)`), `popBackStack()`, `popBackStack<T>(inclusive)`, `getBackStackEntry<T>()`, and `previousBackStackEntry?.savedStateHandle` for a result (`EntryResults`). So the migration changed how the stack is held, not how each screen navigates. Its rules (popUpTo, never popping the last screen, results) are in `NavigationTest`.
- **Saved without reflection:** the back stack, each entry's results included, is saved (`rememberSaveable`) as one JSON string through `Screen`'s own serializer. The sealed class's generated serializer is polymorphic on every platform, so there's no `SavedStateConfiguration` or `NavKey` registration to keep in sync. It survives rotation and process death (checked on an emulator: Register came back after the process was killed).
- **Per-screen state:** `rememberSaveableStateHolderNavEntryDecorator` and `rememberViewModelStoreNavEntryDecorator` give each entry its own remembered state and view models, kept while it's in the stack and cleared when it's popped, as each `NavBackStackEntry` had. The content key is the entry's id, so two entries of the same screen don't share them. Where a platform provides no `ViewModelStoreOwner`, `AppNavigation` provides the app's own.
- **Screens are registered by type:** `screens { screen<Screen.TeamDetails> { entry -> … } }` (`ScreenRegistry`, `NavTransition.kt`) builds each `NavEntry` and provides `LocalNavTransitionSettled` from `LocalNavAnimatedContentScope`.
- **Transitions** are the same push, pop and splash fade as before (`transitionSpec`, `popTransitionSpec`, `predictivePopTransitionSpec`). The splash entry is marked with metadata.
- **Web addresses** (`ScreenRoutes.kt`): `Screen.toRoute()` and `screenFromRoute()` write and read the exact routes Navigation 2 did (`club/<id>?isRootClub=false`: each argument without a default a path segment, those with one query parameters), so links already shared keep working. The browser history binding Navigation 2 had built in (`bindToBrowserNavigation`) isn't in Navigation 3 yet; `WebDeepLinking.web.kt` (a `webMain` source set shared by js and wasmJs) does the same: each history entry holds the whole back stack, one route per line, so Back and Forward restore it. See §40.
- **Checked:** every target builds (a clean production web build too), `NavigationTest`, an Android emulator (Splash, Login, Register, system and toolbar back, rotation, process death), and the wasm build in Chrome (the address follows each screen, Back and Forward, a shared link opened cold).

### 11.5 Adaptive UI (do this from day one)

Support phones, foldables, tablets, and desktop from the start, using window size classes, `material3-adaptive`, multi-pane layouts, and adaptive navigation (bottom bar on compact width ↔ navigation rail on expanded width). Retrofitting this after screens are built single-layout is significantly more expensive than designing for it upfront.

**Status: done (2026-10-27).** Every screen adapts to the space it gets. The shared pieces are in `presentation/ui/components/Adaptive.kt`:

- **Material's window size classes** (`material3-adaptive` 1.3.0, `currentWindowAdaptiveInfoV2()`, and window-core's `WindowSizeClass` breakpoints): compact below 600dp wide (`MediumWidth`), medium and up from there. Two kinds of decision, each through one helper instead of the roughly 25 inline checks there were (`maxWidth >= 600.dp`, `maxWidth > maxHeight && …`):
  - **Navigation follows the window:** `useNavigationRail()` is true from a medium-width window up (a phone on its side, a tablet in either orientation, an unfolded foldable, desktop, a browser), and the tabs then go in a rail on the left instead of the bottom bar. That covers the club screen, Team, Age Group, Club settings and a finished match. Material's navigation suite (`NavigationSuiteScaffoldDefaults`) would keep a bottom bar on a phone on its side, because of the compact height, but the app's design (32e, 33e) puts the rail there, since a bar costs too much of a short screen. So the decision is the width class alone, drawn with the app's own `DetailBottomBar` / `DetailRail` rather than `NavigationSuiteScaffold`, whose styling the dark chrome would have to redo.
  - **A screen's layout measures its own space** (a `BoxWithConstraints`), not the window, so a screen next to a rail or in a resized desktop window decides on what it really has. `isLandscapeLayout` (wider than tall, at least 600dp) is for the screens that save height: side-by-side panes (Match report, Member details, Player details, the live console, Age group and Club settings cards) and Team details' shorter header. `isWide` (at least 600dp, any orientation) gives two columns in the training screens, Home, and the opponent screens.
  - **The keyboard never decides a layout.** The Android apps take the keyboard off the whole app at the root (`imePadding()` in `MainActivity` and `CoachActivity`), so a screen's `BoxWithConstraints` gets shorter as it opens. A screen that picks its layout with `isLandscapeLayout` and has text fields uses `isLandscapeLayoutIgnoringKeyboard()` instead: its width against the window's height (`LocalWindowInfo`), which the keyboard never changes, on any platform. Measured with the keyboard, an unfolded foldable held upright turned "wider than tall", the focused field moved to the other layout and lost its focus, the keyboard closed and the layout went back, so Login couldn't be typed in on a Galaxy Z Fold5 (2026-12-03). Moving `imePadding()` inside the screen wasn't enough, since the root had already taken it. `isWide` only measures the width, which the keyboard doesn't change.
  - Full stats keeps its own short-height check, and the pitch's direction stays on `maxWidth > maxHeight`: both are about the screen's shape, not its width.
- **The club screen's tabs** (Home, Age groups, Teams, Games, More) use the shared `DetailBottomBar` / `DetailRail`, so they follow the same rule as Team and Age Group details.
- **Nothing stretches across a wide window.** Forms and lists of single rows are 720dp at most (`ReadableMaxWidth`), centred:
  - A scrolling form puts `Modifier.readableWidth()` after its `verticalScroll`, so the whole width still scrolls (mouse wheel over the margins on desktop and web).
  - A `LazyColumn` takes `readableListPadding()` as its `contentPadding` instead, inside a `BoxWithConstraints`. Its sides are `ScreenPadding.Horizontal` plus whatever is left beyond 720dp, so the rows line up with a `readableWidth()` filter row above them.
  - `PinnedBottomBar` caps its button the same way, so the main button lines up with the form. Forms with their own footer (Edit player, Create players, Create staff, Schedule match) do it themselves.
  - Cards go in a grid instead: My clubs and the club's Age groups and Teams tabs are a `LazyVerticalGrid` of `GridCells.Adaptive(320.dp)`, one column on a phone and as many as fit on a wide screen.
- **Not built:** list and details side by side (Matches, Players, Opponents), Material's list-detail pattern. It changes how navigation works (the details become a pane rather than a screen of their own on wide windows), so it's a separate piece of work, best done with the Navigation 3 migration (§11.4).
- **Checked** by rendering the previews offscreen on the JVM (`ImageComposeScene`) at 400×800, 900×480, 800×1280 and 1280×800. Not on a real tablet.

### 11.6 Edge-to-edge (mandatory)

Android 15 (API 35) enforces edge-to-edge by default but still allowed an app-level opt-out (`windowOptOutEdgeToEdgeEnforcement`). Android 16 (API 36) removes that opt-out entirely — an app targeting API 36+ cannot suppress edge-to-edge at all.

**Status: mostly already in place.** This project already compiles/targets API 37 (`android-compileSdk = "37"` with `android-compileSdkMinor = "1"`, i.e. 37.1, which Compose 1.13 requires, set in each module with `compileSdk { version = release(37) { minorApiLevel = 1 } }`; `android-targetSdk = "37"`) — past the point where opting out is even possible — and `MainActivity` already calls `enableEdgeToEdge()`. What hasn't been verified screen-by-screen is whether every screen's content properly consumes `WindowInsets` (e.g. via `Scaffold`'s built-in inset handling) instead of assuming safe margins around system bars. Worth a deliberate pass once Navigation 3 (§11.4) and adaptive layouts (§11.5) land, since both restructure how the top-level scaffold is built.

**The camera cutout and the rail (2026-11-05, the edge-to-edge audit):** on a phone lying down the camera hole is at the side, and Material's insets (`Scaffold`'s content, `TopAppBar`, `NavigationRail`) only cover the system bars, so the content went under it: on match details the "Detalhes" title was partly under the camera (cover screen of a Galaxy Z Fold5: the hole is x 0–85 lying down). The developer's choice: colours run to the edges and only text and buttons keep clear. So:
- every screen's `Scaffold` takes `contentWindowInsets = ScreenWindowInsets` (`components/Adaptive.kt`, `WindowInsets.safeDrawing`: the system bars plus the cutout); the live match keeps its own (`WindowInsets(0)`, handled by hand);
- `SquadcallTopBar` and `DetailRail` take the same insets on their sides (the bar's colour still reaches the edge);
- a screen without a `Scaffold`, or a bar pinned to the bottom outside one, uses `safeTopPadding()` / `safeBottomPadding()` (`Adaptive.kt`) instead of `statusBarsPadding()` / `navigationBarsPadding()`: Login, the live match, match details' and the report editor's bottom bars, `PinnedBottomBar`;
- the content beside a rail takes `Modifier.besideRail(rail)`, which tells it the rail already holds the start edge. Without it, lying down showed an empty strip, the cutout's width, between the rail and the content (Home, age group, team, match, club settings). It takes the same condition that draws the rail (`besideRail(rail && details != null)`), not the window's: with no rail drawn (loading, an error, a match not yet played) the content keeps clear of the cutout itself. Passing `rail` alone put a coming match's back arrow and call-up under the camera lying down (found in the coach sweep, 2026-11-06);
- a `Scaffold` whose content paints the grey only inside its padding also sets `containerColor = ScreenBackground`: lying down, the theme's colour (black) showed behind the navigation buttons (Home, Dashboard, Register, Forgot password, Change email).
- a screen whose top bar is a `Column(Modifier.background(ClubChrome))` holding the bar and more rows (a status band, a strip, tabs) gives that Column `safeSidesPadding()` after its colour: the colour reaches the edges and everything in it, the bar too, keeps clear of the cutout (Player and Match details, Edit player, Account, the report, Age group and Team details, Club member). The report's "Concluído" band started inside the cutout's strip before.
Bottom sheets are centred and narrower than the screen lying down, so the cutout doesn't reach them, but lying down a phone is short (the Fold5's cover screen is 904 px tall) and a sheet taller than that had its button off the bottom: Full stats' Columns and Custom range, the date picker (every date field) and the time picker. A sheet's long part now shrinks to the space left (`weight(1f, fill = false)`, the Columns list and the range picker, which scroll) or scrolls (the date picker above its button, the time picker's whole sheet), so its button stays on screen.
Checked on the Fold5's cover screen lying down, on the dev app (2026-11-05): Home, an age group (Stats and Games), a finished match (General and Stats), the report, Full stats and its Columns and Custom range sheets. The rail strip and the black behind the navigation buttons are gone, the rail's items and every screen's content start clear of the camera (x 0–85), the report's band too, and the sheets' buttons are on screen. The live match before kickoff and in play too: the pitch, the tabs and the bench start at x 127–128, the buttons stop before the navigation bar. In play, the right column (the scoreboard, then Half time and Full time stacked) was taller than the cover screen and Full time sat half off the bottom; the two team rows in `ScoreboardColumn` (lying down only) are now closer (the developer, 2026-11-05: 2dp apart, 6dp padding instead of 10 and 10), and it fits. The date and time pickers too (from Create match): upright as before; lying down the date picker's calendar scrolls above Confirmar and the time picker's sheet scrolls to it. **An action bar inside the content** (not in the `Scaffold`'s `bottomBar`) got the content's cutout padding with it, so its white stopped short of the edge on the camera's side: Create match now takes only the vertical insets on its `Scaffold` (`ScreenWindowInsets.only(Vertical)`) and keeps the form and the button clear with `safeSidesPadding()`, so the bar's white reaches the edge. The training plan editors (`PlanEditorFrame`), Session edit, the exercise library, Create sessions and the opponent form had the same and got the same fix; the training plans' dark `ContextStrip` keeps clear the same way after its colour. Checked lying down on the opponent form. **Club Home's More panel** lying down put the account block ("Admin", the club's name) inside the camera's strip and its groups under the navigation bar: its red column now keeps clear of the start edge after its colour, and the groups of the top, bottom and end edges (two long labels wrap now). Checked on the phone. Login too: upright as before; lying down the dark background reaches the edges, the white panel sits between the camera's strip and the navigation bar, and the form scrolls to Sign in and Create account. **Login side by side lying down** (the developer, 2026-11-06: not very optimized lying down): the brand (mark, name, tagline) centred on the dark left half and the white card on the right, its left corners rounded, with the whole height for the form; upright as before. It's `isLandscapeLayout`, so a tablet lying down and the web app in a desktop browser get it too.

**The coach app's sweep (2026-11-06, on a Pro account):** lying down: Home and its menu drawer (it didn't scroll, so Sign out was cut off; now it does. And the system back with the menu open left the app, Home being the stack's root: back now closes the menu first), Create age group, Join with a code, My club or team, Plans, Account, Delete account, an age group (all five tabs, its menu, Add players, Invite staff, Create team, Create match, Edit age group), a team (tabs, Edit team), Full stats and its sheets, a played match (tabs, report editor, record editor and its event sheet) and a coming one (fixed, above), a player and Edit player, and in a Pro space the training tab, Create sessions, Add a session and the season, month and week plans and editors. Clean otherwise. Upright: all of the same, clean. The live match, with a game started on dev (the developer's, 2026-11-06), both ways: the line-up before kickoff and its player picker, the three tabs in play and paused, the player sheet (it scrolls to Change position lying down), the substitution picker, Change position, Change formation and Correct the clock, plus the games list and Home with it in play. Clean; lying down the bench column's "Subs" header wraps in two ("SUPLEN TES"). Not opened: the Full time confirmation (it ends the game). A session's screens too, once the developer had created sessions (2026-11-06), both ways: the training tab with sessions, a coming and a finished session and their menu, Edit session, the exercise library and the new-exercise form, and Rate players. **Typing lying down hid the field being typed in**: the keyboard leaves about the top bar's height, and a form's pinned Save bar filled it (Rate players, Edit session; every form with a pinned bar, in both apps). Under 480dp of window height, the pinned bar now hides while the keyboard is open and is back as it closes (`keyboardOnShortWindow()`, `Adaptive.kt`): in `PinnedBottomBar` and in the screens with their own bar (Create match, Edit session, Create sessions, the exercise library, the opponent form, the plan editors, Edit player, Create players, Create staff). On Rate players the last box's Done still saves. Checked on Rate players and Edit session lying down (the field shows, Save is back with the keyboard closed) and upright (Save stays above the keyboard). Rate players lying down shows about a row and a half above its bar, tight like the screens in §11.8. Signed out, both ways: Login, Register and Forgot password, clean, but **Login lying down hid the field being typed in**: its header (the mark, the name, the tagline) and the keyboard left the white card no height. The header now hides while `keyboardOnShortWindow()`, as the pinned bars do, so the card takes that room and Email and then Password show above the keyboard; the header is back as it closes. Login is shared, so the clubs app has it too. Register and Forgot password have a top bar over a scrolling form and showed the field already. **The coach app's sweep is done.**

**The full clubs sweep, lying down and upright (2026-11-06):** an on-device check of every element's bounds against the status bar, the camera's strip and the navigation bar, plus the screenshots. Clean so far: Home and the club tabs, a finished match (all four tabs, the record editor and its event sheet), the report editor (all three tabs), the age group (all five tabs and its menu), the season plan and its editor, the month plan and its editor, the week plan, a session and its editor, the exercise library and its new-exercise form, Edit age group, Add staff, the sessions calendar, Create sessions, Rate players, the team (all three tabs, its menu and Edit team), Player details (all three tabs, its menu, Edit player), the opponents and an opponent, club settings (all three tabs), member details, Account, Change email, and the five Create forms. Found and fixed: the month and week plans' context strip stopped short of the edge (their `Scaffold`s now take the vertical insets only, like the editors), and **Add players and Add staff showed no list at all lying down**: the age group picker, the search and "Add new" filled the height. Under 480dp of height those are now the list's first rows and scroll away with it; taller screens keep them above the list. Checked on both. **The club's players had the same problem** (the filters and search left room for one row): under 480dp they're the list's first item too, and the empty states sit under them in the same list, so the search field keeps its place and focus when a search finds nobody. **Create players and Create staff** had their intro and "Add another" pinned above a sliver of the rows: under 480dp those are now the first thing in the scrolling form. A session's week strip went to the club's colour, like the plans' strip (the developer, 2026-11-06). Tight but scrolling, left as they are for now: Player details and member details keep their tall header fixed, so the content gets about 40% of the height. Also clean: the live match lying down (its three tabs, the player sheet, the substitution picker, Change formation and Correct the clock). **Upright (2026-11-06):** every screen above was swept again, the sheets included (Columns and Custom range in Full stats, the event sheet, the live match's), with no element under a bar or off screen. Register and Forgot password, signed out, both ways: clean. **The clubs app's sweep is done.** Not yet checked: the coach app.

**The keyboard (2026-10-27):** `MainActivity` declared no `windowSoftInputMode`, so Android fell back to panning the whole window when the keyboard opened. The top bar slid under the status bar, every new field re-panned (the keyboard seemed to close and reopen), and lists couldn't scroll their last rows above the keyboard. Now the activity is `adjustResize`, and `MainActivity` lays the whole app out above the keyboard: `imePadding()` around `App()`, the edge-to-edge equivalent of the old window resize. It's the full keyboard height, which covers the navigation bar, and it's consumed, so while the keyboard is open a screen's `navigationBarsPadding()` and its own `consumeWindowInsets(padding).imePadding()` (Login, Forgot password, Session edit, …) add nothing more. A first version left the navigation bar out (`ime.exclude(navigationBars)`), but consumed insets are counted per side, not per type: a pinned bar's `navigationBarsPadding()` then added nothing either, and Save sat a navigation bar's height under the keyboard. No per-screen change is needed: a screen's pinned bottom bar now sits above the keyboard, and a scrolling form brings the focused field up to it. Bottom sheets and dialogs are their own windows and handle the keyboard themselves. Android only: the other targets don't go through `MainActivity`. Checked on a Pixel 9 emulator: Register (no padding of its own) and Login (its own `imePadding`).

**Fixed Compose bug: the keyboard closed and reopened between text boxes** (found 2026-10-27, Compose 1.12.0 and 1.12.1; fixed by moving to Compose Multiplatform 1.13.0, 2026-12-03). Moving focus from one text box to another, by tapping or with the keyboard's Next, makes Compose ask Android to hide the keyboard and then show it again (`ImeTracker`: `onRequestHide … HIDE_SOFT_INPUT_BY_INSETS_API`, then `onRequestShow` about 85 ms later). The old box's session stops at once and its stop is applied at the next frame, while the new box's session waits for the old one to finish (`SessionMutex.withSessionCancellingPrevious` → `cancelAndJoin`) and starts a frame later, so `TextInputServiceAndroid` can't merge the two. It happens with every kind of text box (Material and `BasicTextField`, value-based and state-based, any keyboard type) and with or without the keyboard handling above. On the Pixel emulator the hide is cancelled before it's drawn; on a Samsung (One UI keyboard) the keyboard visibly closes and reopens. The developer chose to keep a box per player on Rate players and live with it until Compose fixed it, rather than a single rating box above the keyboard. Compose UI 1.13 fixes it: `TextInputServiceAndroid` runs a start or a show at once, out of the frame, and delays a stop or a hide to the next animation frame, so the next box's start replaces the stop and the keyboard stays (on by default, `AndroidComposeUiFlags.isOutOfFrameSchedulerForTextInputEventsEnabled`; the same flag in 1.12 made no difference, measured on a Galaxy Z Fold5).

### 11.7 Build & tooling

- **Kotlin 2.x with the K2 compiler**: already the case — `kotlin = "2.4.21"`, which is on a K2-only release line (K1 has been fully retired by this point in the 2.x series). No action needed. Compose Multiplatform 1.13.0 needs at least 2.4.21 for the web app: with 2.4.10 the Wasm production build crashed the compiler (`wasmMemoryInternal … is missing in the map`), since Compose's Wasm libraries are built with a newer compiler (2026-12-03).
- **Gradle Kotlin DSL + version catalog**: already the case — every module uses `.kts`, and all dependency versions are centralized in `gradle/libs.versions.toml`.
- **targetSdk 35/36, minSdk 24+**: already exceeded — this project compiles and targets API 37 with `minSdk = 24`.
- **R8 full mode for release**: **on for the coach app** (`app/coachAndroidApp`, 2026-11-05, for its launch): `isMinifyEnabled` and `isShrinkResources`, Android's `proguard-android-optimize.txt` plus the app's `proguard-rules.pro` (full mode is AGP's default). The libraries ship their own consumer rules (kotlinx.serialization for the API models and the Navigation 3 screens, Ktor, Koin, Firebase, Play Billing, Compose), and the app reads no class by name, so its rules only keep the source file and line numbers for Crashlytics. **A library's own rule can fall short in full mode** (2026-11-08): the ads library (`play-services-ads` 25.5.0) brings WorkManager 2.7.0 with Room 2.2.5, whose rule (`-keep class * extends androidx.room.RoomDatabase`) keeps WorkManager's database class but not its empty constructor, which Room calls by reflection. Full mode drops a constructor nothing names, so the staging release crashed on every start (`Failed to create an instance of androidx.work.impl.WorkDatabase`, from WorkManager's start-up provider, before the app's own code). `app/coach` now depends on WorkManager 2.11.2 itself, which brings Room 2.7.0, whose rule keeps `void <init>()`; `seeds.txt` (`build/outputs/mapping/<variant>`) lists `WorkDatabase_Impl: WorkDatabase_Impl()`. After a library update, run the release build on a phone before shipping it, since debug builds don't shrink. **Readable crashes:** the Crashlytics Gradle plugin uploads R8's mapping file on every minified release build (`uploadCrashlyticsMappingFile<Variant>`, part of `assemble`/`bundle`, CI's App Distribution builds included), and Crashlytics de-obfuscates each crash with the one matching its build (`injectCrashlyticsMappingFileId`). A Play Store bundle carries the mapping file too, for Play Console. Don't turn `mappingFileUploadEnabled` off. The staging APK went from 16.7 MB to 4.4 MB; the release build was installed on a phone and started cleanly. **On for the clubs app too** (`app/androidApp`, 2026-11-05), the same way and with the same rules: its staging APK went from 16.8 MB to 4.5 MB, and the release build, installed on a phone, signed in and loaded the club's Home from staging. **No logs in a release build** (the developer, 2026-11-05): the HTTP client's `Logging` plugin, which printed every request and response with its headers (the bearer token too) and bodies, is installed only when `AppConfig.isDebug` (`BuildConfig.DEBUG` on Android, the build's flag on iOS, desktop and web), in both apps. **Baseline Profile: on for the coach app** (2026-11-05). `app/coachBaselineProfile` (`com.android.test` + `androidx.baselineprofile` 1.5.0, which works with AGP 9) cold-starts the app on a connected phone (`useConnectedDevices`) and records what runs up to its first screen (`BaselineProfileGenerator`, also kept as the startup profile R8 lays the dex out by). It's recorded with the dev flavor only (`variants { create("dev") { from(...) } }`, the module's other flavors disabled), because recording installs its own build and would replace the staging and production apps on the phone; the code a cold start runs is the same in every flavor, so it's merged into `src/main/generated/baselineProfiles` (`mergeIntoMain`) and every flavor ships it (`assets/dexopt/baseline.prof`). `profileinstaller` installs it where the store doesn't. The plugin doesn't pass the app's id to the test here, so the dev flavor sets `targetAppId` itself. To record it again (after a big change to startup): `./gradlew :app:coachAndroidApp:generateBaselineProfile`, the phone unlocked; it signs the coach dev app out. It only covers startup to sign-in for now: going further (Home) needs a test account's credentials passed to the run. **The clubs app has its own, set up the same way** (2026-11-05): `app/clubsBaselineProfile`, recorded with its dev flavor (`com.sportssoftw.squadcall.club.dev`), run with `./gradlew :app:androidApp:generateBaselineProfile`; 67,817 rules, 2,477 of them for our code, startup to the sign-in screen.
- **AGP 9 for pure-Android modules**: **already done, and done correctly.** AGP 9 (`agp = "9.3.1"`) dropped support for combining the standard Kotlin Multiplatform Gradle plugin with `com.android.application`/`com.android.library` — the required fix is to split a pure Android app module (using `com.android.application`) from a KMP-aware shared module (using the newer `com.android.kotlin.multiplatform.library` plugin with a `kotlin.android { }` block, instead of `com.android.library` + `kotlin.androidTarget { }`). That is exactly the shape this project already has: `app/androidApp` uses `libs.plugins.androidApplication`, while `app/shared` uses `libs.plugins.androidMultiplatformLibrary`. No migration needed here — this project is ahead of where the guidance assumes most KMP projects currently are.

### 11.8 Open items against this guidance

- [x] Adaptive layouts: `material3-adaptive` window size classes, a rail from a medium-width window up, forms and lists no wider than 720dp, card grids (§11.5). Still open: list and details side by side, with Navigation 3.
- [x] Navigation 2 → Navigation 3 (§11.4). Next it allows list and details side by side through a scene strategy (`adaptive-navigation3`).
- [/] R8 full mode and a Baseline Profile for the release builds (§11.7), needed for the coach app's launch (REQUIREMENTS Phase 9, Launch readiness): both on for the coach app (2026-11-05), its profile covering startup to sign-in; both on for the clubs app too, the same way.
- [x] Audit screen-level composables for correct `WindowInsets` consumption now that edge-to-edge is unavoidable at the targeted API level (§11.6), needed for that launch: the camera cutout, the rail, the colour behind the navigation buttons and sheets taller than a phone lying down fixed (2026-11-05), and both apps swept screen by screen, upright and lying down (2026-11-06; above, §11.6). Left open below: the dates in English and the screens tight lying down.
- [x] **Dates in English in a Portuguese app** (found in the edge-to-edge sweep, 2026-11-06): 11 screens format dates with kotlinx-datetime's fixed `MonthNames.ENGLISH_ABBREVIATED` / `DayOfWeekNames.ENGLISH_ABBREVIATED`, so they show "31 Oct", "Mon 26 Oct", "Sep 2026" and "07 Nov 2026" whatever the device's language, while the training screens already use localised names ("19 out."). Seen on: Player details (the Jogos and Treinos tabs, the birth date), Account ("Membro desde"), Create match. In code: CreateSeasonScreen, AccountScreen, AgeGroupDetailsScreen, CreateMatchScreen, CreatePlayersScreen, EditPlayerScreen, MatchDetailsScreen, PlayerDetailsScreen, PlayerSeasonStatsCard, PlayerTabs, TeamDetailsScreen. They take the month and day names from the string resources now, like the training screens (2026-11-06): `components/DateLabels.kt` has `shortDateLabel` ("7 nov."), `longDateLabel` ("7 nov. 2026"), `weekdayDateLabel` ("Sáb 7 nov.") and `monthYearLabel` ("nov. 2026"), all composable; kotlinx-datetime's `MonthNames`/`DayOfWeekNames` are no longer used for anything shown. The day isn't padded any more ("7 nov. 2026", not "07 Nov 2026"). Checked on the phone in Portuguese: Account, a team's next match, a player's birth date.
- [x] **Tight on a phone lying down** (found in the same sweep): everything scrolled and kept clear of the bars, but little fit. Player details and Club member details kept their tall header (photo, name, tabs) fixed, leaving the content about 40% of the height. Edit player and the new-exercise form showed about one field at a time above their pinned save bar, and the exercise library and Rate players about one row. The live match's bench column, lying down, was narrow enough that its "Subs" header wrapped in two (coach sweep, 2026-11-06). **Fixed (2026-11-07)**, under 480dp of window height (`shortWindow()`, `Adaptive.kt`): Player details and Club member details put the name and the band's line in the top bar and drop the band (the content gets about 65% of the height); Edit player and the new-exercise form end with their Save, which scrolls with the form (Edit player's top bar tick saves too); the exercise library's search is the list's first row and scrolls away, under a slimmer bar that still hides while typing; Rate players has the count and Save on one row; and the live Squad tab's headings never break, the bench's sort link taking the width left, cut with "…" if it must. Checked lying down on the S21: Player details, Edit player, the library, the new-exercise form and Rate players.
- [ ] Evaluate the Compose Styles API for the shared design system once `presentation/ui` grows past its current size (§11.2) — not urgent today.

**Sources**: [Compose Multiplatform 1.10.0 release notes](https://blog.jetbrains.com/kotlin/2026/01/compose-multiplatform-1-10-0/) · [Navigation 3 in Compose Multiplatform](https://kotlinlang.org/docs/multiplatform/compose-navigation-3.html) · [Navigation 3 — Android Developers](https://developer.android.com/guide/navigation/navigation-3) · [Updating multiplatform projects to AGP 9](https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html) · [Material Design 3 in Compose — Android Developers](https://developer.android.com/develop/ui/compose/designsystems/material3) · [Jetpack Compose Styles API](https://developer.android.com/agents/skills/jetpack-compose/theming/styles/skill) · [Behavior changes: apps targeting Android 16](https://developer.android.com/about/versions/16/behavior-changes-16) · [Now in Android sample](https://github.com/android/nowinandroid)

## 12. Crash Reporting & Distribution: Firebase (Android-only for now)

`app/androidApp` is registered with Firebase project `the clubs Firebase project` (`google-services.json` checked in --
it's not a secret, it only carries public app identifiers). Two products are wired up so far, both
Android-only since neither Crashlytics nor App Distribution supports the desktop/web targets, and iOS
(`app/iosApp` -- a real Xcode project, see the "Environment-Based App Config" section) hasn't been
registered with Firebase yet either -- that's a real, separate gap, not something blocked on the app
existing:

- **Crashlytics**: `firebase-bom` + `firebase-crashlytics` dependency, plus the `google-services` and
  `firebase.crashlytics` Gradle plugins. Fully automatic once the app initializes -- no code changes needed
  for basic crash reporting.
- **App Distribution**: authenticates non-interactively via a service-account key (Firebase App Distribution
  Admin role), so `./gradlew app:androidApp:appDistributionUploadRelease` builds and uploads a release with
  no login step. The `release` build type's `firebaseAppDistribution { serviceCredentialsFile = ... }` block
  points at `app/androidApp/firebase-service-account.json` -- a local-only file, gitignored, never committed.
  Releases go to the `squadcall-club-testers` group (`groups = "squadcall-club-testers"` in the same block) -- manage
  membership in the Firebase console under App Distribution -> Testers & Groups.

## 13. Web Client Deployment: Docker + nginx

`app/webApp/Dockerfile` builds and serves the web client, deployed as its own Railway service alongside
`:server` (see `server/clubs/Dockerfile`). Build context is the repo root, same reasoning as `:server`'s
Dockerfile: `settings.gradle.kts`'s `include(...)` requires every listed project directory to physically
exist in the build context (verified -- omitting one fails with "Configuring project ':x' without an
existing directory is not allowed"), regardless of `--configure-on-demand`.

- **Build target**: `composeCompatibilityBrowserDistribution` -- a Wasm build with an automatic Kotlin/JS
  fallback bundled into one static output, so the app runs in any modern browser regardless of Wasm GC
  support. The build stage still needs the Android SDK (same as the pre-`:common`-split `:server`
  Dockerfile) purely to let Gradle configure `:app:shared` -> `:core`'s Android target, even though
  nothing Android-specific is compiled -- `:app:webApp` doesn't get the same clean-dependency split
  `:server` has, since it genuinely needs `:app:shared`'s KMP-compiled output.
- **`--configure-on-demand` is deliberately NOT used** for this build -- Gradle warns the js/wasmJs
  targets don't support it.
- **Runtime**: a plain `nginx:alpine` image serving the static bundle (`app/webApp/nginx.conf`), with a
  `try_files ... /index.html` SPA fallback and gzip enabled for the large `.js`/`.wasm` assets. No JDK,
  Gradle, Android SDK, or Node in the final image.
- **Real memory requirement discovered building this**: `kotlin.daemon.jvmargs` needed raising from
  3072M to 4096M in the root `gradle.properties` -- the Compose-for-Web compile (pulls in Skiko) hits
  "Not enough memory to run compilation" below that, independent of Docker/CI specifics. Also fixed a
  latent bug in both Dockerfiles: neither copied `gradle.properties` into the build context, so this
  setting (and any other project-level Gradle property) was silently never applied inside the container
  -- `:server`'s build happened to still succeed on Gradle/Kotlin's smaller defaults given its lighter
  compile, but this was luck, not correctness.
- **Built in GitHub Actions, not on Railway** (2026-10-27): Railway's build of this Dockerfile grew past
  its time limit ("DeadlineExceeded: context deadline exceeded") although the same command builds fine
  elsewhere (about 16 minutes on a laptop). `.github/workflows/deploy-web.yml` now runs
  `composeCompatibilityBrowserDistribution` on a GitHub runner and `railway up` uploads only the result:
  the built files (`dist/`), `nginx.conf` and `app/webApp/prebuilt/Dockerfile`, an `nginx:alpine` image
  that copies them in. Railway's build is then seconds. The upload carries that Dockerfile both at its
  root and at `app/webApp/Dockerfile`, so it works whichever Dockerfile path the Railway service is set
  to. `app/webApp/Dockerfile` (the full build) stays for a self-contained `docker build` from the repo
  root.
- **Fitting the runner's memory:** this repo is private, and GitHub's standard runner for a private repo
  has 7 GB of memory. The first runs failed there: Node's default heap ran out in webpack's minifier, and
  with that raised, the runner was shut down when the Kotlin compile's Gradle heap and webpack's Node
  (about 4 GB at peak) overlapped. The workflow therefore builds in two Gradle invocations: **Compile**
  (`compileProductionExecutableKotlinJs` / `...KotlinWasmJs`, a 5 GB heap, Kotlin in-process), then
  **Bundle** (`composeCompatibilityBrowserDistribution` with a 1 GB heap, only linking, wasm-opt and
  webpack, with Node at 4 GB), one task at a time, on 4 GB of added swap. `app/webApp/webpack.config.d/production.js`
  also drops the production source maps (16 MB that nothing on the deployed site reads) and runs terser
  on one thread. `terser-webpack-plugin` is a dev npm dependency of the web app (2026-12-03): since
  Kotlin 2.4.20, webpack runs from Kotlin's shared npm tooling (`~/.kotlin/kotlin-npm-tooling`), where the
  config can't reach the plugin through webpack.
- **Runtime API address** (2026-11-27): the server each build calls is no longer only compiled in. The
  container's start script (`app/webApp/prebuilt/40-squadcall-config.sh`, run by the nginx image from
  `/docker-entrypoint.d/`) writes `config.js` from the `API_BASE_URL` variable on the Railway web service
  (e.g. `https://stg-club-api.squadcallapp.com/v1`). `index.html` loads it first, and `main.kt` uses
  `window.SQUADCALL_CONFIG.apiBaseUrl` when set (`runtimeApiBaseUrl()`, an `expect` with a JS and a Wasm
  `actual`), falling back to the build's `SquadcallBuildConfig.BASE_URL`. So the server changes with a
  restart, not a rebuild. `config.js` is served with `no-store`. The script refuses a value that isn't an
  http(s) URL or that has quotes, spaces, backslashes or angle brackets, so a bad value stops the container
  instead of breaking the page. Desktop, Android and iOS still have the address compiled in.

## 14. Association Notification Email: EmailService + Resend

`domain/service/EmailService.kt` is a best-effort, must-never-throw interface (`ResendEmailService` is
the only implementation, `data/service/`) sending three notifications, all triggered from the same
places the underlying association already happens -- `ProvisionClubUseCase`, `AddClubMembersUseCase`,
`AddStaffToAgeGroupUseCase`:

- **Existing user directly added** to a club or age-group staff -> a "you've been added" email.
- **No account yet** (club/director invite path -- an `Invite` row is created, same as always) -> a
  "register to join" email linking to `ServerConfig.webAppBaseUrl` (a placeholder until the web client
  is deployed -- see `ISSUES TO FIX.md`). `RegisterUseCase` already resolves pending invites by email at
  registration time, so registering with the invited address is all that's needed to complete the join
  -- no new resolution logic was added for this.
- Push/in-app notifications are explicitly out of scope here (not built yet) -- email is the only
  channel implemented.

**Send timing**: every call site fetches whatever it needs (club/age-group name) *inside*
`transactionManager.runInTransaction { }` and only calls `emailService.send...()` after that block
returns. Two things forced this shape, both hit as real bugs while building this, not just design
foresight:
- A slow/failed Resend call must never roll back a club/age-group association that already succeeded --
  so the send has to happen after commit, never inside the transaction.
- Repository methods here (e.g. `ClubRepository.getClubById`) have no transaction of their own --
  they rely on an ambient one from `runInTransaction`. Calling one *after* the transaction closes throws
  (verified: this exact mistake produced a real 500 on `POST /clubs/{id}/members` during manual testing).
  The fix is fetching the name *inside* the transaction and carrying the plain value out, not the repo
  call itself.

**Resend + no domain yet**: `RESEND_API_KEY` (`ServerConfig.resendApiKey`) is optional, not
required-in-production like `jwtSecret`/`databasePassword` -- a missing key makes `ResendEmailService`
log a warning and skip the send rather than block the request or crash startup, since email here is a
notification, not a security-critical value. Without a verified sending domain, Resend only delivers
from `onboarding@resend.dev` to the Resend account's own email -- real delivery to arbitrary invitees
needs a verified domain (`RESEND_FROM_ADDRESS` env var overrides the default once one exists).

**The look and the language (2026-11-06, before the coach app's launch):** every email, on both
servers, goes in one layout, `EmailLayout` (`:server:web`, `email/`): the app's carbon header with its
mark (the 3-3-4 green dots of `SquadcallMark`, drawn as a small HTML table, so there's no image to host or
for a mail app to hide; old Outlook desktop shows them square) and the product's name, a white rounded
card, a code on a grey box, a green button for a link, and a grey line under the card. Inline styles and
tables only, which is what mail apps keep.

It's written in the language of the app that asked: both apps send `Accept-Language` (the app's
language, `Locale.current.language`) on every request, from the shared client's `defaultRequest`, and
`ApplicationCall.appLanguage()` (`:server:web`) reads it (a `?language=` parameter still counts first,
which the coach app sent for the plans before the header). Portuguese for "pt…", English otherwise and
when there's none (an old app). Each `EmailService` method takes that `language`; the use cases pass the
route's. So the account emails (the password reset code, the email change code, the notice to the old
address) are in the user's own language, and the club ones (invite, added to a club, added as staff) in
the admin's who added them (the developer, 2026-11-06), like the coach server's emailed invite in the
owner's. The account emails' texts are shared, `AccountEmails`, with the product's name: the Portuguese
is informal ("tu") for the coach app and formal ("você") for the clubs one, like each app's own text,
and the clubs notice also says to tell the club. The platform admins' plan request stays English.

## 15. API Versioning: `/v1` Prefix

Every route is now nested under `/v1` (`Application.kt`'s `routing { route("/v1") { authRoutes(); ... } }`)
-- a single wrapper around the existing route-function calls, no changes needed in any of the 9
`*Routes.kt` files, since each is an extension function on `Route` and Ktor composes the path prefix
from whatever context they're nested in. The root health check (`GET /`) stays unversioned deliberately
-- infra/uptime monitors hit it directly and shouldn't need to know the API version.

Client-side, every repository builds its URLs as `"${appConfig.baseUrl}/..."`, so the fix is entirely at
the `AppConfig` construction site -- every environment's `baseUrl` now ends in `/v1` (see §16, "
Environment-Based App Config", for how each platform constructs its `AppConfig` today -- the
`DevAppConfig`/`ProdAppConfig` classes referenced when this section was first written no longer exist).
Every call site (including the live-match WebSocket URL, derived from the same `baseUrl` via a scheme
swap) picks up `/v1` automatically -- no changes needed in any of the ~10 `*RepositoryImpl.kt` files.

Verified against a real running server, not just compilation: the old unversioned paths now 404
(`GET /clubs` -> 404), the new `/v1` paths work end-to-end including a real WebSocket upgrade
(`GET /v1/matches/{id}/live` -> `101 Switching Protocols`, then closes with "Unauthorized" as expected
with no token), and the unversioned root health check still responds normally.

## 16. Environment-Based App Config

Three environments across every client: **dev** (a local/LAN server, for active development), **staging**
(what Firebase App Distribution builds should point at -- deploy and verify there before production),
**production** (the store release / deployed web client). `AppConfig` (`domain/config/AppConfig.kt`,
`baseUrl` + `isDebug`) is unchanged, but there is no longer a per-environment class in `app:shared`
(`DevAppConfig`/`ProdAppConfig` are gone) and no hardcoded Koin binding. `initKoin(appConfig: AppConfig, ...)`
now takes the config as a parameter, constructed via the single `data class DefaultAppConfig` -- **each
platform's own entry point builds it and passes it in**, using whatever mechanism that platform's real
build-variant system offers:

- **Android** (`app/androidApp`): three product flavors (`dev`/`staging`/`prod`), each setting a
  `BASE_URL` via `buildConfigField`. `SquadcallApplication.onCreate()` reads `BuildConfig.BASE_URL`/
  `BuildConfig.DEBUG` and passes them to `initKoin`. `dev`/`staging` carry an `applicationIdSuffix`
  (`.dev`/`.stg`; `prod` stays bare, for the real Play Store listing) -- originally *not* suffixed at
  all, but that let a device that had ever run more than one flavor be handed the *same* FCM
  registration token across them (Firebase scopes a token by package name + project + signing cert, not
  by build variant), so a push triggered on one environment's server could land on a device someone only
  meant to test another environment on; see §24's push-notifications section. `google-services.json` is
  now registered for all three resulting package names under the one Firebase project (`the clubs Firebase project`).
  One consequence: Firebase App Distribution's task is no longer the flat `appDistributionUploadRelease`
  -- flavors split it into `appDistributionUploadDevRelease`/`...StagingRelease`/`...ProdRelease`
  (verified: ran `./gradlew :app:androidApp:tasks --all`, confirmed all three exist). Use
  `appDistributionUploadStagingRelease` for tester builds, per the "staging first" rule above.
  - **The `dev` host is resolved at build time, not hardcoded.** A physical device reaches the local
    server via the dev machine's LAN IP, and a hardcoded `192.168.1.84` silently broke when DHCP moved
    the machine to another address (`ConnectException` on Android while Web on `localhost` kept working).
    `build.gradle.kts` now takes `squadcall.devHost` from `local.properties` if set, otherwise the first
    site-local IPv4 of an up, non-loopback interface, otherwise `10.0.2.2` (emulator). Since that address
    isn't known up front, the dev flavor has its own `src/dev/res/xml/network_security_config.xml` allowing
    cleartext; `src/main`'s (staging/prod) only allows it to `10.0.2.2`. After the IP changes, rebuild the
    dev app to pick up the new address.
  - **Android 17's local network permission** (2026-11-05): an app targeting SDK 37 on Android 17 can't
    reach the local network without the runtime permission `ACCESS_LOCAL_NETWORK` ("Nearby devices"). Without
    it nothing fails loudly: every request to the LAN address hangs until the client's 15 s timeout, while the
    same request from `adb shell curl` gets through. So each app's dev flavor declares it in its own
    `src/dev/AndroidManifest.xml`; staging and production reach the server over the internet and don't ask
    for it. It isn't requested in the app: after installing a dev build, grant it once in the phone's
    settings (the app's Permissions → Nearby devices) or with
    `adb shell pm grant com.sportssoftw.squadcall.club.dev android.permission.ACCESS_LOCAL_NETWORK`
    (`...squadcall.coach.dev` for the coach app). An emulator reaching `10.0.2.2` is affected the same way.
- **Desktop & Web** (`app/desktopApp`, `app/webApp`): no OS/toolchain-level build-variant system, so both
  use the same pattern instead -- a `generateSquadcallConfig` Gradle task writes a small
  `internal object SquadcallBuildConfig { const val BASE_URL = ...; const val IS_DEBUG = ... }` file based
  on a `-PsquadcallEnv=dev|staging|production` Gradle property (default `dev`), wired into the module's
  main source set via `srcDir(generateSquadcallConfig)`. Each `main()` reads `SquadcallBuildConfig` and
  calls `initKoin` before starting the UI. `dev` defaults to `http://localhost:8080/v1` here (not the
  Android flavor's LAN IP) -- Desktop and a local Kotlin/JS dev server both run on the same machine as
  the backend, unlike a physical Android device on WiFi, so `localhost` is actually correct and doesn't
  go stale if the dev machine's LAN IP changes. `app/webApp/Dockerfile` passes `-PsquadcallEnv=production`
  by default (`ARG SQUADCALL_ENV`, overridable with `--build-arg SQUADCALL_ENV=staging` for a staging
  deploy).
- **iOS** (`app/iosApp`): a real, existing Xcode project (not a Gradle module, so it doesn't show up in
  `settings.gradle.kts` -- easy to miss for exactly that reason). `iOSApp.swift`'s `init()` picks
  `baseUrl`/`isDebug` via `#if DEBUG`/`#else` (Xcode's own default Debug/Release build configurations,
  present in every Xcode project) and calls `Shared`'s `KoinHelperKt.startKoinIOS(baseUrl:isDebug:)`
  (`app/shared/src/iosMain/.../KoinHelper.kt`), which constructs a `DefaultAppConfig` and calls
  `initKoin`. Only two tiers for now (dev/production, not a third "staging"), since adding a real
  Staging Xcode Build Configuration + scheme is safest done interactively in Xcode rather than by
  hand-editing `project.pbxproj` blind.
  - **A real Kotlin/Native naming gotcha hit while wiring this up**: the bridge function was originally
    named `initKoinIOS`, but Kotlin/Native's Objective-C interop generator silently prefixes any exported
    function starting with `init` with `do` (to avoid colliding with Objective-C's special initializer
    semantics) -- so the Swift-visible name became `doInitKoinIOS(...)`, not `initKoinIOS(...)`, and
    calling the expected name failed to compile with "has no member". Renamed to `startKoinIOS` to avoid
    the prefix collision entirely rather than calling the "do"-prefixed name from Swift.
  - **Verified with real Xcode builds, not just Kotlin compilation**: `xcodebuild -scheme iosApp -sdk
    iphonesimulator build` succeeded for both Debug and Release configurations (confirmed **BUILD
    SUCCEEDED** for both). Also hit and worked around a Gradle/Xcode integration staleness issue along
    the way: `linkDebugFrameworkIosSimulatorArm64` reported `UP-TO-DATE` and Xcode kept linking against a
    stale `Shared.framework` even after the Kotlin source changed, until the link task was force-rerun
    directly (`--rerun-tasks`).

`staging-api.squadcallapp.com`/`api.squadcallapp.com` are **placeholders** in every one of the above -- swapped in
once the corresponding Railway environments/custom domains actually exist (see `ISSUES TO FIX.md`).

**A real, pre-existing bug this surfaced**: Desktop and Web never called `initKoin()` at all before this
change -- any DI-injected ViewModel would have crashed at runtime on either platform. Fixed as a natural
side effect of wiring in per-platform `AppConfig` construction (every platform's `main()`/entry point now
has to call `initKoin` to get an `AppConfig` in). Also had to change `app:shared`'s `koin-core` dependency
from `implementation` to `api` -- `initKoin()`'s return type (`KoinApplication`) is part of this module's
public surface, so consumers need the class on their own compile classpath; this was only ever masked
before because nothing outside Android actually called `initKoin()`.

**A second, separate pre-existing bug found while verifying this (out of scope at the time, since fixed)**:
running the Desktop app for the first time (via `./gradlew :app:desktopApp:run`) crashed with
`IllegalArgumentException: Route ... CreateAgeGroups could not find any NavType for argument sport of
type SportType` -- Navigation-Compose's (2.x) type-safe routes have no built-in `NavType` for an enum
argument. Unrelated to Koin/AppConfig; it never surfaced before because Desktop never got far enough to
reach navigation at all. Fixed since: `Screen.CreateAgeGroups`/`Screen.CreateTeams` now carry `sport` as
`SportType.name` (a plain `String`), converted back with `SportType.valueOf()` at the destination in
`AppNavigation.kt`.

## 17. CI/CD: Staging Auto-Deploy, Manual Production Deploy

**Current state (2026-11-14, PR #222):** the workflows are back as they were at PR #210 (2026-11-08,
merge `56fcdcb8`). `develop` has no `pr-checks.yml`, no `android-release-check.yml` and no
`.github/scripts/`. Pushes to `develop` run the deploy workflows' own tests and the web deploy on its
`paths` filter; Actions minutes are not saved by commenting jobs out. The bullets below that describe the
changed-apps script, the release check, the PR checks and the minutes savings describe the period
2026-11-08 to 2026-11-14, and are kept as history until the developer re-adopts them. Where they
conflict with this note, this note is current. The coach workflows' `test` jobs (`deploy-staging-coach.yml`, `release-coach-android.yml`) also run `:app:shared:jvmTest` (2026-12-03): tests whose error paths read Compose resource strings (e.g. `EditAgeGroupCrestTest`) live in `jvmTest`, since the strings can't load on Android host (`Resources.getSystem` isn't mocked).

**Branch strategy** (per the developer, 2026-09-20): `develop` is the integration branch -- every PR
branches from and merges into `develop`, and that's what "staging" tracks. `main` is the release branch,
updated only when the developer deliberately merges `develop` into it; nothing deploys automatically from
`main` alone. This is what actually drives the two mechanisms below, not just a naming convention --
staging's auto-deploy triggers (both Railway's and the Android workflow's) point at `develop`, and
`deploy-production.yml` is dispatched by hand against whichever ref the developer chooses (in practice,
`main`, once a release's `develop` state has been merged there).

Split across two mechanisms, deliberately not funneled entirely through GitHub Actions:

- **Web client, staging and production** (since 2026-10-27, §13): `.github/workflows/deploy-web.yml`
  builds the bundle in Actions and deploys it with the Railway CLI (`railway up web-deploy --path-as-root
  --service "$RAILWAY_WEB_SERVICE" --ci`, the web service's ID, not its name, which failed with "Service
  not found"; the ID is in the service's dashboard URL, `/service/<id>`). The ID comes from a repository
  variable per environment: `RAILWAY_WEB_SERVICE_STAGING` (set; Railway project `empowering-creation`)
  and `RAILWAY_WEB_SERVICE_PRODUCTION` (not yet: Railway production isn't set up; when it is, set it, and
  check `deploy-production.yml`'s `--service server` too), replacing Railway's own build of it, which ran out of time. Staging: on push
  to `develop`, scoped with a `paths` filter to what the web client is built from (`app/webApp`,
  `app/shared`, `core`, `common`, the root build files); a newer push cancels a staging deploy still
  building. Production: `deploy-production.yml` calls it (`workflow_call`) after its test gate, or it's
  run by hand with environment = production. Tokens: `RAILWAY_STAGING_TOKEN` (a project token scoped to
  staging) and the existing `RAILWAY_TOKEN` (production). The Railway webApp services no longer deploy
  from GitHub themselves (Settings -> Source disconnected), or they'd still run the long build on every
  push.
- **Railway (server), staging**: Railway's own native GitHub integration (Railway dashboard
  -> each service -> Settings -> Source), not a GitHub Actions workflow. *Until 2026-10-27 the web
  client deployed this way too; see the item above.* Each staging-environment service
  is connected to this repo's `develop` branch with auto-deploy on, and Railway rebuilds/redeploys on
  every push using the same Dockerfiles already in the repo. Simpler and more reliable than reimplementing
  what Railway already does natively. Each service's **Watch Paths** setting (also Settings -> Source)
  should be scoped to what it actually depends on (server: `server/clubs/**`, `server/core/**`, `server/data/**`, `server/web/**`, `common/**`, root build files, with its Dockerfile path `server/clubs/Dockerfile` (until 2026-10-29 `server/**` and `server/Dockerfile`);
  web: `app/webApp/**`, `app/shared/**`, `core/**`, root build files) so a change to the *other* client
  doesn't trigger an unnecessary redeploy of a service nothing in it actually changed.
- **Android -> Firebase App Distribution, staging**: one workflow per app, on push to `develop`:
  `.github/workflows/deploy-staging.yml` (the clubs app, `app/androidApp`, which also runs the servers'
  tests as a gate) and `deploy-staging-coach.yml` (the coach app, `app/coachAndroidApp`, its own Firebase
  project, §72). Railway has nothing to do with Android builds, so this genuinely needs a real CI job:
  `android-actions/setup-android` (GitHub's own runners don't necessarily have the exact
  `compileSdk`/`build-tools` versions this project pins), then
  `./gradlew :app:<module>:assembleStagingRelease :app:<module>:appDistributionUploadStagingRelease`.
  The Firebase service accounts (`app/androidApp/firebase-service-account.json`,
  `firebase-coach-service-account.json`, gitignored locally -- see §12) and the release keystore
  (`keystore/keystore.properties` + `keystore/squadcall-keystore.jks`, gitignored -- see the Android
  release-signing section) are written from repo secrets at the exact paths the Gradle config expects.
  Each workflow keeps its file and name: its run number is the build's `versionCode` (§30).
  - **Only the apps a push changes are published** (the developer, 2026-11-08: a docs, server or
    one-app change shouldn't send testers, or later the stores, a new build of an app it didn't touch).
    Each workflow's first job runs `.github/scripts/android_apps_changed.py <before> <sha>`, and the rest
    run only when it says the app changed. Until then, a `paths` filter per workflow did a coarser job: any
    change to `app/shared` or the version catalog published both apps (the coach app's WorkManager line in
    #212 republished the clubs app), a change to a test or a Markdown file inside an app published it, and
    a change to `common` (the models, which `core` compiles into both apps) published neither. The script
    counts, per app: its own modules (clubs: `app/androidApp`, `app/clubs`; coach: `app/coachAndroidApp`,
    `app/coach`) and the shared ones (`app/shared`, `core`, `common/src/main`), not their tests, iOS, web
    or desktop source sets nor `.md` files; the root build files and the Gradle wrapper (both apps); in
    `gradle/libs.versions.toml`, only the libraries, plugins, bundles and versions that changed, and only
    for an app whose modules' `build.gradle.kts` use one (`libs.…` accessors; a version counts for every
    entry that refers to it); and the CI files that build it. A base that isn't in the history (a force
    push) counts as both. Against the last twelve merges to `develop`: the two docs-only ones publish
    nothing, #209 and #212 only the coach app, the rest both (they changed `app/shared`).
  - **The release build is opened before it's published** (2026-11-08, after the coach app's staging
    release crashed on every start, #212, which no check caught: debug builds aren't shrunk).
    `.github/workflows/android-release-check.yml` (`workflow_call`, `app: clubs | coach`) builds the app's
    staging release (R8, as testers get it; debug-signed and without the Crashlytics mapping upload,
    since it's never published), installs it on an emulator (`reactivecircus/android-emulator-runner`, API
    34, Google APIs image, KVM) and opens it from its launcher icon
    (`.github/scripts/start-release-apk.sh`): it fails if the app crashed or isn't running 20 seconds later (not
    whether it's in front: the notification permission's dialog, the system's, is), printing the crash. Both deploy workflows need it before they upload, and
    `.github/workflows/pr-checks.yml` runs it on every pull request to `develop` for the apps the
    pull request changes (the same script, from the base to the head), so a crashing build shows on the
    pull request before it's merged.
- **Saving Actions minutes** (the developer, 2026-11-09: the private repository's 2,000 minutes a month ran out, ~2,100 used by the 9th: the web deploy ~720, the Firebase builds ~520, the deploy workflows' own tests ~315, the PR release checks ~315, the PR tests ~115). Commented out, not deleted, so each comes back by uncommenting: `deploy-web.yml`'s push trigger (staging's web client now deploys by hand, Run workflow with environment = staging; production unchanged), and the `test` and `release-check` jobs of `deploy-staging.yml` and `deploy-staging-coach.yml` (the PR's checks already ran them on the same code; the distribute jobs now need only `changes`). Railway deploys the servers without Actions, so they keep deploying when the minutes run out; the web client, the Firebase builds and the PR checks don't run until the month resets or the account pays for more.
- **Pull requests to `develop`** (`.github/workflows/pr-checks.yml`, 2026-11-08): a **Tests** job on
  every pull request, whatever it changes: the five servers' tests (`:server:core`, `:server:data`,
  `:server:web`, `:server:clubs`, `:server:coach`, on a Postgres service as in the deploy workflows) and the
  apps' unit tests (`testAndroidHostTest` of `:core`, `:app:shared`, `:app:clubs`, `:app:coach`, which run
  their `commonTest` too), about 2 minutes locally; and the release check of the apps it changes (above).
  **Merging only when Tests passes** (the developer, 2026-11-08): GitHub enforces it with a branch
  protection rule or ruleset on `develop` requiring the `Tests` check, which a private repository on the
  free plan can't have (the API answers 403, "Upgrade to GitHub Pro or make this repository public"). Until
  then it's on whoever merges: a pull request with a red Tests check isn't merged. With GitHub Pro:
  Settings -> Rules -> Rulesets -> a ruleset on `develop`, "Require status checks to pass", check `Tests`
  (and the release checks, `clubs / clubs release build starts` and `coach / coach release build starts`,
  if wanted: skipped ones count as passed).
- **Railway (server + web client), production**: `.github/workflows/deploy-production.yml`,
  `workflow_dispatch` only (the "Run workflow" button in the Actions tab, dispatched against `main` for a
  real release) -- deliberately not on push, per the developer. Same test gate, then the Railway CLI
  (`ghcr.io/railwayapp/cli` container, `railway up --service <name> --ci`; the web client through `deploy-web.yml`, above) via a `RAILWAY_TOKEN` project
  token scoped to the production environment, following Railway's own documented CI pattern
  (https://docs.railway.com/cli/deploying). Android/iOS store publishing is deliberately out of scope
  here -- no signing/Play Console/App Store Connect pipeline exists yet (see `ISSUES TO FIX.md`).

**Required repo secrets** (Settings -> Secrets and variables -> Actions) -- all set and verified working
end-to-end against a real staging deploy: `FIREBASE_SERVICE_ACCOUNT_JSON`, `ANDROID_KEYSTORE_PROPERTIES`,
`ANDROID_KEYSTORE_BASE64` (same service account/keystore used locally), and `RAILWAY_TOKEN` (a project
token from Railway's dashboard, scoped to the production environment). Since 2026-10-27 also
`RAILWAY_STAGING_TOKEN` (a project token scoped to the staging environment), for `deploy-web.yml` and
`deploy-coach-web.yml`. The coach web deploy also needs the repository variable
`RAILWAY_COACH_WEB_SERVICE_STAGING` (the coach web service's Railway ID); the workflow fails with a clear error when it's missing.

## 18. Call-up Status Simplified to Binary

`CallUpStatus` used to be a 5-value enum (`CALLED_UP`/`CONFIRMED`/`DECLINED`/`NOT_AVAILABLE`/`STANDBY`)
with a dedicated `UpdateCallUpStatusUseCase` (Coach-level staff only -- there was never a path for a
Parent/Player to self-confirm). Per the developer, removed outright rather than kept: since parents/
players are out of scope for v1.0.0, nothing had ever actually set a call-up to anything other than
`CALLED_UP` by anyone. Being called up is now binary -- `CallUpStatus` is a single-value enum (kept as
an enum, not dropped from `MatchCallUp` entirely, so a real attendance-status model is additive later
rather than a schema change).

Removed: `UpdateCallUpStatusUseCase` (server + client) and its route
(`PATCH /v1/matches/call-ups/{callUpId}/status`); `UpdateCallUpRequest`; the tap-to-cycle status chip,
confirmed/out/pending counts, and the active/standby list split on `MatchDetailsScreen`; the
`callUpsConfirmed` half of the Club Home "Next up" pill (`ClubHomeNextUp`, now just `callUpsTotal`).
`StartMatchUseCase`'s and `LiveMatchScreen`'s eligibility filters (`status == CALLED_UP ||
status == CONFIRMED`) simplified to "in the call-up list at all", since there's no other status left to
filter on.

Verified against a real running server, not just compilation: built a fresh club/season/age-group/team/
match, added two players via `ManageCallUpsUseCase`, confirmed both come back `CALLED_UP` in the match
details response, and confirmed the removed status route now 404s.

## 19. Match-Day Permissions Opened to Staff (not just Coach)

Per the developer, 2026-09-18: age-group **staff** (`AgeGroupRole.STAFF`, level 2) can now do match-day
operations that were previously coach-only (`AgeGroupRole.COACH`, level 3) -- managing call-ups, starting a
match, and updating its status. Lowered `minAgeGroupRole` from `COACH` to `STAFF` in `ManageCallUpsUseCase`,
`StartMatchUseCase`, and `UpdateMatchStatusUseCase`. Deliberately **not** extended to everything
match-related: scheduling/editing a match (`CreateMatchUseCase`, `UpdateMatchUseCase`) and logging/
deleting match events (`AddMatchEventUseCase`, `DeleteMatchEventUseCase`) all stay coach-only -- the
developer explicitly scoped this to match-day operations, not the full match lifecycle.

**The `MatchDetails.canManage` flag had to split in two.** It previously gated three different things at
once in the client (`MatchDetailsScreen`/`MatchDetailsViewModel`): editing the match's own record, call-up
management, and entering the live match screen (the only path to starting a match). Since editing now
needs to stay coach-only while the other two open to staff, a single boolean could no longer represent
all three without either wrongly exposing "Edit" to staff or wrongly hiding call-ups/start-match from
them. `GetMatchDetailsUseCase` now returns two non-throwing permission probes:
- `canManage` (coach+ only, unchanged): gates the "Edit" action on the Details section only.
- `canManageMatchDay` (coach **or** staff, new): gates call-up management (the "Available" pool section,
  the squad-size hint; an inert "Remind" link was removed on 2026-10-23, since reminders belong with the deferred parent/player notifications) and the bottom action bar that opens the live match
  screen (`onEnterLiveMatch`).

Both are still further gated by `match.status != FINISHED` client-side, same as before the split -- a
finished match stays a read-only record for everyone regardless of role. See `PROCESS_FLOWS.md` §7.1b/
§7.2/§8.0/§8.2 for the updated flowcharts and `PERMISSION_TEST_MATRIX.md`'s write-permission audit table.

Covered by `ManageCallUpsUseCaseTest` (new file), and new staff-allowed cases added to
`StartMatchUseCaseTest`, `UpdateMatchStatusUseCaseTest`, and `GetMatchDetailsUseCaseTest` (asserting
`canManageMatchDay = true` / `canManage = false` for a staff-level caller).

## 20. Delete Match, and Removing a Player from a Call-up

Per the developer, 2026-09-19: two gaps on the match details screen.

**Delete match.** No use case, repository method, or route for permanently removing a match existed
before this -- `DeleteMatchUseCase` is new (coach-only, same `minAgeGroupRole` gate as editing a match; see
§19 for why deletion wasn't grouped with the match-day operations opened to staff). Neither
`MatchCallUps.matchId` nor `MatchEvents.matchId` has `ON DELETE CASCADE`, so the use case explicitly
clears both (`matchEventRepository.deleteEventsByMatch` -- new method -- then
`matchRepository.manageCallUps(matchId, emptyList())`, reusing the existing diff/replace write rather
than adding a bulk-clear method) before deleting the `Matches` row itself, all inside one transaction.
Exposed as `DELETE /matches/{matchId}`. Client-side: a "⋮" overflow menu in `MatchDetailsScreen`'s top
bar (visible only when `canManage`, mirroring `AgeGroupDetailsScreen`'s existing overflow-menu pattern)
with a single "Delete match" item, gated behind a confirmation dialog since it's irreversible. See
`PROCESS_FLOWS.md` §7.2b.

**Removing a call-up.** `ManageCallUpsUseCase` already supported removal at the backend (it's a batch
replace -- see §7.2's Exposed implementation, which diffs the given `playerIds` against what's stored
and deletes whatever's missing). The bug was client-only: `CallUpRow` had no remove affordance at all
(only `PoolRow`, for adding, had a button), and `MatchDetailsViewModel` had no `onRemoveFromCallUp`.
Fixed by mirroring `onAddToCallUp`'s exact optimistic-update/rollback shape in reverse, and adding a
"−" circle button to `CallUpRow` (same size/shape as `PoolRow`'s "+", red instead of green), shown only
when `canManageMatchDay`.

**Extracted a shared `ConfirmDialog`** (`presentation.ui.components`) for the delete-match confirmation,
since `LiveMatchScreen` already had an identical private `AlertDialog`-wrapping composable for its own
half-time/full-time/delete-event confirmations -- per `AI_GUIDELINES.md`'s shared-component rule, this
is now the one copy both screens use, and `LiveMatchScreen`'s private version was removed.

Covered by a new `DeleteMatchUseCaseTest` (coach succeeds and clears events/call-ups before the match
row in the correct order via `coVerifyOrder`; staff denied; not-found).

## 21. Push Notifications (Android): Server-Side Token Registration

First step, per the developer -- storage landed in an earlier commit on this branch (`fcm_tokens` table,
one user to N tokens). This adds the actual endpoints: `POST /v1/fcm-tokens` (register) and
`DELETE /v1/fcm-tokens` (remove, called by the client on logout). No client (Android) work yet -- that's
a later commit on the same branch.

**No `CheckUserPermissionUseCase` call.** Unlike every club/age-group-scoped use case, `RegisterFcmTokenUseCase`/
`RemoveFcmTokenUseCase` don't need one: `userId` always comes from the caller's own JWT (`call.userId` in
`FcmTokenRoutes.kt`), never a client-supplied parameter, so there's no cross-user resource to accidentally
expose -- the route's `authenticate("auth-jwt")` block already is the entire authorization boundary. A
user registering/removing "someone else's" token isn't a reachable code path in the first place.

**Registration is an upsert, not a plain insert** -- `ExposedFcmTokenRepository.upsertToken` uses Exposed's
`upsert(FcmTokens.token, onUpdate = { it[userId] = ... })`, conflicting on the token's own unique
constraint (see the earlier `fcm_tokens` commit's reasoning: a token identifies one app install, not one
user). The `onUpdate` lambda deliberately touches only `user_id` -- `created_at` is left alone on a
reassignment, so it keeps meaning "when this token row was first created," not silently becoming a
"last re-registered at" value under a name that says otherwise.

**Removal is idempotent by design** -- `deleteToken(userId, token)` deletes `WHERE user_id = ? AND token = ?`
in one statement (no separate existence/ownership check first) and the use case always reports success,
whether or not a row actually matched. A token that's already gone, was never registered, or now belongs
to a different user (e.g. reassigned by the upsert above) is not an error -- the client's logout flow
should never have to branch on this call's result. This is also why the token travels in the `DELETE`
request's body rather than a path segment: FCM tokens are opaque strings up to ~4096 chars, not the kind
of thing you'd want URL-encoded into a path.

**Why removal is its own endpoint, not part of a "logout" use case**: there isn't one server-side. The
client's `LogoutUseCase` (`app/shared/.../domain/usecase/LogoutUseCase.kt`) only ever clears the local
session (`SessionRepository.clearSession()`) -- no server call at all, and nothing revokes a refresh token
early today either (see §5's refresh-token rotation, which only invalidates *on use*, not on demand). Given
that, bolting FCM cleanup onto a use case that doesn't exist would mean inventing server-side logout
semantics as a side effect of a push-notification feature. Kept as its own explicit, idempotent endpoint
instead -- the client (a later commit) calls it itself as one step of its own logout sequence, before
clearing the local session.

Verified against a real running server, not just compilation (see `PROCESS_FLOWS.md` §2.5 for the full
scenario list): registered a token as one user, re-registered the identical value as a second user and
confirmed exactly one row reassigned (not duplicated), confirmed a non-owner's delete is a no-op, the real
owner's delete actually removes it, a repeat delete stays a no-op success, an unauthenticated request is
rejected, and a blank token is rejected. Covered by `RegisterFcmTokenUseCaseTest` and
`RemoveFcmTokenUseCaseTest`.

## 22. Push Notifications (Android): Client-Side Registration + Receiving

Third piece on the same branch -- §21 built the server endpoints; this wires the Android client to them
and adds the receiving side (Firebase Cloud Messaging SDK, `google-services.json` already registered --
see §12). Still Android-only: iOS/Desktop/Web get no real implementation yet.

**`PushTokenProvider`, not `expect`/`actual`.** `app/shared` needs a way to ask "what's this device's
current push token," but only Android has an answer -- the natural KMP tool for "one shared interface,
different behavior per platform" is `expect`/`actual`, but that requires an `actual` on *every* compiled
target (Android, iOS, JVM/Desktop, JS, wasmJs), meaning four throwaway `return null` files just to satisfy
the compiler. Used the pattern already established for `AppConfig` instead (§16: "each platform's own
entry point builds it and passes it in"): `PushTokenProvider` is a plain `commonMain` interface,
`initKoin` takes one as a parameter defaulting to `NoOpPushTokenProvider` (returns null), and only
`SquadcallApplication.onCreate` (Android) overrides it with a real, Firebase-backed one
(`FirebasePushTokenProvider`, wrapping `FirebaseMessaging.getInstance().token`'s Play Services `Task` in
a manual `suspendCancellableCoroutine` rather than pulling in the whole `kotlinx-coroutines-play-services`
artifact for one call). Every other platform's entry point needs zero changes.

**Where registration is triggered.** `RegisterCurrentFcmTokenUseCase` (fetch the current token via
`PushTokenProvider`, register it, swallow any failure -- same best-effort reasoning as `EmailService`,
§14) is called from two places doing the identical thing for different reasons: `LoginViewModel` right
after a fresh login, and `SplashViewModel` right after confirming an existing session is still valid on
app launch. Both already duplicate an analogous piece of logic (the single-club redirect check), so a
third small duplication here -- calling one shared use case from both -- matches the codebase's existing
tolerance for that specific kind of ViewModel-level duplication rather than introducing a new
cross-cutting mechanism (a "session established" event bus, say) to avoid it. `SquadcallMessagingService.
onNewToken` (fired by Firebase itself whenever a token is created or rotated, not just at login) also
registers directly -- same best-effort swallowing, since a background system callback has nowhere useful
to surface a failure to anyway.

**Where removal is triggered.** `RemoveFcmTokenUseCase` takes `PushTokenProvider` + `FcmTokenRepository`,
fetches the current token itself, and best-effort removes it server-side (same swallow-and-log shape as
`RegisterCurrentFcmTokenUseCase`). `LogoutUseCase` just calls it before clearing the local session --
removal has to happen first, since it's an authenticated call needing the soon-to-be-discarded access
token, but the local session is *always* cleared regardless of whether removal succeeded.
`LogoutUseCase.invoke()` is `suspend`; its one call site, `AccountViewModel.onLogoutClicked()`, was
already inside a `viewModelScope.launch { }`, so this needed no further change there.

**Notification channels (API 26+).** Four `NotificationChannelCompat`s are created up front (since
2026-10-31 by `PushNotifications.configure`, in `app/shared`'s Android code, from each app's
`Application.onCreate`; §72) (using `NotificationManagerCompat` --
these handle the pre-O no-op internally, so unlike the raw platform `NotificationChannel`/
`NotificationManager` APIs this needs no manual `Build.VERSION.SDK_INT` check): `live_matches`
(`IMPORTANCE_HIGH` -- kickoff/goals/cards/full-time are time-sensitive enough to warrant a heads-up),
`age_group` and `invites` (`IMPORTANCE_DEFAULT`), and a `default` fallback. Names/descriptions are
plain string resources (`strings.xml`), shown to the user in Android's own per-app notification
settings. Which channel a given notification lands in is decided entirely by the *sender*, not the
client: FCM's own `notification.android_channel_id` payload field round-trips to the client SDK as
`RemoteMessage.Notification.channelId`, so `SquadcallMessagingService.onMessageReceived` just reads that
(`notification.channelId ?: NOTIFICATION_CHANNEL_DEFAULT`) rather than needing any client-side
classification logic -- once the server actually sends pushes (§21 built registration only, not
sending), it sets this field per notification type. A message with no channel id set at all (e.g. a
manual test push from the Firebase console, which can't set this field) falls back to `default`.

**`SquadcallMessagingService`** is instantiated by the Android OS, not Koin, so it can't take constructor-
injected dependencies the normal way -- it implements `KoinComponent` and resolves
`RegisterFcmTokenUseCase` via `by inject()` instead (Koin is already started in `SquadcallApplication.
onCreate` by the time this could ever fire). `onMessageReceived` only handles FCM's standard "notification"
payload (title/body) for now -- there's no "data" payload contract yet, since nothing server-side actually
sends a push yet (that's a later commit); tapping a shown notification just opens `MainActivity`, no deep
linking, for the same reason.

**Notification icon**: `R.drawable.ic_notification`, a hand-authored `VectorDrawable` (`res/drawable/
ic_notification.xml`) rather than `R.mipmap.ic_launcher` -- Android renders a full-color launcher icon
degraded (a white silhouette/blob) in the status bar, since it needs a proper monochrome/alpha-only
asset there. Ten equal 3.0dp dots in a 4-3-3 formation (same layout the app's launcher mark uses),
2.6dp gaps, inside the 24x24dp box's 2dp safe margin -- `fillColor` is a formality since the system
re-tints the whole shape anyway.

**`POST_NOTIFICATIONS` runtime permission.** Declaring it in the manifest is necessary but not sufficient
on API 33+ -- `MainActivity` requests it via `rememberLauncherForActivityResult` in a `LaunchedEffect` on
first composition. Token registration and message delivery both work identically whether or not this is
granted; only the *system tray display* is gated by it. `NotificationManagerCompat.notify()`'s own lint
annotation (`@RequiresPermission(conditional = true)`) requires an explicit guard on API 33+ or `lintVital`
fails the release build -- used `areNotificationsEnabled()` (covers both "permission never granted" and
"user disabled notifications for this app" in one check) rather than a raw `checkSelfPermission` call,
matching Google's own recommended idiom for this exact case.

Verified: `:app:shared:compileAndroidMain` and `:app:androidApp:compileStagingDebugKotlin` both compile
clean. `:app:androidApp:assembleStagingRelease` (the real release build, including `lintVital`) succeeds
end to end, and `apksigner verify --print-certs` on the resulting APK confirms it's signed with the real
release keystore (`CN=Squadcall, O=Squadcall`), not the debug one. **Not verified**: no actual device/
emulator run was performed in this environment (no way to launch and interact with the app here) -- the
permission dialog, notification display, and token registration/removal HTTP calls are all unexercised
at runtime, only compiled and statically checked. Worth a real manual pass on a device before considering
this done.

## 23. Push Notifications: Server-Side Sending (Club Membership + Age-Group Staff Added)

§21/§22 built storage and the Android client's receiving side but nothing server-side ever sent a
push. This wires the first real sends: the two "existing user added directly" events that already
trigger an email -- `EmailService.sendClubMembershipAdded` (club membership) and
`sendAgeGroupStaffAdded` (age-group staff), both §14 -- now also trigger a push, to every device the
user has a registered token for, if any.

**Firebase Admin SDK, not a hand-rolled HTTP v1 client.** Sending a real FCM push needs an OAuth2
access token obtained from a service-account key (JWT-signed, refreshed on expiry) -- rebuilding that
by hand (as was deliberately avoided for `PushTokenProvider`'s single `getToken()` call on Android, §22)
isn't the right trade here, since the server needs the *full* send API (multicast, per-token failure
detail, retries), not one call. `com.google.firebase:firebase-admin` (a plain JVM library -- works on
any JVM backend, unrelated to the Android `firebase-bom` artifacts) handles credential refresh and
exposes `FirebaseMessaging.sendEachForMulticast(MulticastMessage)`, which was confirmed against the
actual resolved jar (`javap` on `FirebaseMessaging`, `MulticastMessage.Builder`, `AndroidConfig.Builder`,
`AndroidNotification.Builder`) before writing code against it, the same rigor used for Exposed's
`upsert` (§3).

**`ServerConfig.firebaseServiceAccountJson`** follows the exact same optional/best-effort pattern as
`resendApiKey`: the raw service-account JSON content (not a file path -- there's no reliable place to
mount a file on Railway), required from `FIREBASE_SERVICE_ACCOUNT_JSON` and reused from the same
Firebase project (`the clubs Firebase project`) already registered for Android Crashlytics/App Distribution/FCM
(§12) -- a service account with Firebase Cloud Messaging privileges, not necessarily the same key used
for CI's App Distribution uploads (`ISSUES TO FIX.md`'s CI secret is a separate concern: GitHub Actions
vs. this server's own runtime). Blank/missing credentials are not a startup failure -- push is a
notification, not a security-critical value -- `FirebaseAdminPushNotificationService` just logs and
skips every send, verified against a real running server: `FIREBASE_SERVICE_ACCOUNT_JSON not set --
skipping push to N device(s)`.

**`FcmTokenRepository.getTokensForUsers(userIds)`** returns a `Map<String, List<String>>`, mirroring
`UserRepository.getUserRolesInClub`'s existing batch-lookup shape (one query for N users, not N
queries -- see AI_GUIDELINES.md's database-efficiency rule) -- a user absent from the result has no
registered device, which is the normal case, not an error. Both use cases (`AddClubMembersUseCase`,
`AddStaffToAgeGroupUseCase`) fetch this map *inside* the transaction (same reasoning as `clubName`: the
repository has no ambient transaction of its own once the block closes) for every newly-added existing
member/staff, then -- after the transaction commits, alongside the email sends -- call the matching
`PushNotificationService` method once per person who actually has at least one token. Anyone with no
token is simply skipped; the use case never calls the push service for them at all. `AddStaffToAgeGroupUseCase`'s
transaction block needed a small reshuffle to add this: its last expression used to be the repository
call whose `Boolean` result the whole use case returns, so the token fetch (also needing to sit inside
the transaction) had to be captured into a local `val` first, with that `val` made the block's final
expression instead.

**Channel**: `AddClubMembersUseCase`'s push sets `notification.android_channel_id` to `"invites"`;
`AddStaffToAgeGroupUseCase`'s sets it to `"age_group"` -- both via
`AndroidConfig.Builder().setNotification(AndroidNotification.builder().setChannelId(...))`, matching
`SquadcallMessagingService.NOTIFICATION_CHANNEL_INVITES`/`NOTIFICATION_CHANNEL_AGE_GROUP` on the Android
client (§22). There's no shared code between server and Android for these ids (they're an Android UI
concept, not a KMP `common` model), so each string is duplicated with a comment pointing at the other
side rather than introduced as a new shared constant for a string used in exactly two places.

Verified end to end against a real running server and Postgres, for both events (no Firebase
credentials configured, so the send itself falls back to its "skipping" log path, but every step up to
the actual FCM call is real): registered a token, had an admin add that user to a club (then, in a
second pass, as staff to an age group), and confirmed the log shows the token was found (`fcm_tokens`
query) and the push was attempted (`skipping push to 1 device(s)`); repeated both with a user who has
no registered token and confirmed no push log line appears at all for them (only the email skip).
`:server:clubs:test` passes, including a `FirebaseAdminPushNotificationServiceTest` mirroring
`ResendEmailServiceTest`'s "must never throw with no credential configured" contract test, and an
updated `AddStaffToAgeGroupUseCaseTest` covering the new constructor shape.

**Not done yet**: both association events that already send email (club membership, age-group staff)
now push too, so there's no remaining `EmailService`-has-it-but-`PushNotificationService`-doesn't gap.
In-app (non-push) notifications and iOS/Desktop/Web support are still unstarted -- see
`REQUIREMENTS.md`'s Push/In-App Notifications roadmap line.

## 24. Push Notifications: Match Events (Club-Wide, Not Association-Scoped)

A different shape of push from §23's: not tied to a specific user gaining access to something, but a
club-wide broadcast of a match's notification-worthy moments, sent to **every club member**, not just
the match's own age group's staff/players/parents. Per explicit direction from the developer: match
events are club-wide news (anyone at the club might want to know a fixture was scheduled, moved, or
just went 1-0), unlike the call-up/edit/view permissions elsewhere in the match domain, which stay
scoped to the age group. Whether match *viewing* itself should also be club-wide rather than
age-group-scoped is a separate, open question the developer raised but explicitly deferred -- not
touched by this change; see `GetMatchesUseCase`/`GetMatchDetailsUseCase` and "issues to fix.md"'s
access-control section for the current (age-group-scoped) state.

Two batches of events, added in separate passes but sharing all the same infrastructure below:
- **Live-match moments** (first): kickoff, a goal (including an own goal), half-time, the second half
  restarting, full-time.
- **Schedule changes** (second, once the developer explicitly scoped it in -- parent/player-facing
  notification ideas raised in the same conversation, like call-up alerts, were deliberately deferred
  to the roadmap instead, since the developer wants to keep focus on club features for now; see
  `REQUIREMENTS.md`): a fixture created, rescheduled (its opponent, date/time, or location actually
  changed -- a notes-only edit does *not* count as a schedule change and sends nothing), or cancelled.

**`NotifyMatchEventUseCase`** (originally `NotifyLiveMatchEventUseCase`, renamed once the schedule
events made "live match" no longer an accurate description of everything it sends -- a plain rename,
done while this was all still on the same unmerged branch, so no compatibility shim was needed), a new
kind of use case for this codebase: not exposed via any route, and not a per-user association side
effect like §23's pushes, but a shared orchestrator injected into the five use cases that can trigger
one of these moments (`CreateMatchUseCase` -> scheduled, `UpdateMatchUseCase` -> rescheduled,
`UpdateMatchStatusUseCase` -> half-time/second-half/full-time/cancelled -- distinguishing second-half
from a first-ever kickoff by the match's *previous* status, same condition already used there to decide
whether to call `markSecondHalfStarted` -- `StartMatchUseCase` -> kickoff, `AddMatchEventUseCase` ->
goal/own-goal). Precedented by `CheckUserPermissionUseCase`, which is exactly this shape (a reusable
domain-level helper constructor-injected into ~20 other use cases) -- introduced here to avoid
duplicating "fetch team/opponent names, every club member's tokens, build the message, send" five
times over, once per trigger.

**Fetch-inside-a-transaction-of-its-own, not the caller's.** Every other best-effort push/email so far
fetches its data *inside* the triggering use case's transaction, then sends *after* that transaction
closes -- because the send must never roll back a real change, but the repository calls needed to
build the message still need an ambient transaction while they run. `NotifyMatchEventUseCase` is
always called *after* its trigger's transaction has already committed, so it can't reuse that
transaction -- it opens its own (via the same injected `TransactionManager`) purely to read match/team/
opponent/token data, then sends outside that. The five trigger use cases themselves needed the same
"transaction, then a value, then a conditional post-commit call" restructuring §23 already used for
`AddClubMembersUseCase`/`AddStaffToAgeGroupUseCase` -- `StartMatchUseCase`, `AddMatchEventUseCase`, and
`CreateMatchUseCase` were previously expression-bodied (`= transactionManager.runInTransaction { ... }`
as the whole function), which had to become block-bodied to add a step after the transaction returns.
`UpdateMatchUseCase` additionally needed to compare the merged match against the original to decide
*whether* to notify at all -- `request.dateTime != null` isn't the right test (a caller could resend
the existing value), so it compares the actually-merged `opponentId`/`dateTime`/`location` against the
pre-edit match instead.

**Recipients**: `ClubRepository.getClubMembers(match.clubId)` (already existed, used by
`GetClubMembersUseCase` for the staff picker) for every active member's user id, then
`FcmTokenRepository.getTokensForUsers` (§23) flattened into one token list -- deliberately every
member's *every* device, not deduped by user, since each device is a separate real notification target.
No push is sent (the whole use case short-circuits) if nobody has a registered token at all.

**Channel**: the three live-match-adjacent moments use `"live_matches"` (matching
`SquadcallMessagingService.NOTIFICATION_CHANNEL_LIVE_MATCHES` on the Android client, §22 -- the one
channel created at `IMPORTANCE_HIGH`); the three schedule-change events use `"age_group"`
(`NOTIFICATION_CHANNEL_AGE_GROUP`) instead -- its stated purpose on the client ("Roster, staff, and
age-group updates") already covers a fixture being created, moved, or cancelled, and reusing it meant
this needed zero Android-side changes (no new channel, no `strings.xml`/`SquadcallApplication` edits).

**500-token chunking**: a single FCM `MulticastMessage` caps out at 500 recipients -- a real API limit,
not a style choice -- which the two §23 association pushes could never plausibly hit (one push per
person added) but a club-wide broadcast plausibly could for a large club. `FirebaseAdminPushNotificationService.send`
now chunks into groups of 500 and sends one `MulticastMessage` per chunk, aggregating failure-count
logging per chunk rather than assuming the token list always fits in one call.

Verified end to end against a real running server and Postgres (no Firebase credentials configured, so
each send falls back to its logged skip path, but every step up to the actual FCM call is real), across
two separate passes:
- **Live-match moments**: built a full fixture (club, season, age group, 7-a-side team, opponent, 7
  players called up), registered FCM tokens for two different club members -- the club admin, and a
  second, deliberately plain member with no age-group/team assignment at all -- then drove a match
  through kickoff, a goal, half-time, the second half, and full-time. Every one of the five actions
  logged exactly one push attempt (`skipping push to 3 device(s)`), and critically the device count
  included the plain member's token -- confirming recipients really are every club member, not just the
  ones with access to the match itself.
- **Schedule changes**: created a match (logged one push attempt), edited only its `notes` (logged
  *zero* -- confirming a non-schedule edit correctly sends nothing), edited its opponent (logged one
  push attempt), then cancelled it (logged one push attempt) -- exactly 3 attempts across 4 API calls,
  matching the expected SCHEDULED/RESCHEDULED/CANCELLED firings precisely.

`:server:clubs:test` passes, including `NotifyMatchEventUseCaseTest` (happy path per event -- all eight now,
including the three schedule ones -- no tokens found sends nothing, nonexistent match / a repository
throwing both still never propagate), `FirebaseAdminPushNotificationServiceTest` cases for every method
(plus one exercising the >500-token chunking path), a new `CreateMatchUseCaseTest` (this use case had
no test file before), and coverage added to `UpdateMatchUseCaseTest`/`UpdateMatchStatusUseCaseTest`/
`StartMatchUseCaseTest`/`AddMatchEventUseCaseTest` asserting the right event fires (or doesn't) per
scenario -- including that a notes-only `UpdateMatchUseCase` call sends nothing.

## 25. Push Notifications: Environment Isolation + Local Credential Fallback

Found by manual testing, not designed up front: with dev/staging/prod all sharing one `applicationId`
(`com.sportssoftw.squadcall.club`, no suffix) and one Firebase project, a device that had ever run more than
one flavor could be handed the *same* FCM registration token across them -- Firebase scopes a token by
package name + project + signing cert, not by build variant/flavor. Since each server environment
already only ever sends to tokens found in its *own* database (dev/staging/prod each have separate
Postgres instances), that alone wasn't the leak: the leak was that the *same physical token* could exist
in two different environments' databases if the same device registered it against both, and Firebase
itself has no concept of "environment" to stop a send addressed to that token regardless of which
environment's server sent it -- it just delivers to whatever device that token is bound to.

**Fix, client side**: `app/androidApp/build.gradle.kts`'s `dev`/`staging` flavors now carry
`applicationIdSuffix` (`.dev`/`.stg`; `prod` stays bare) -- see §16's "Environment-Based App Config"
section for the updated description. This makes each flavor a genuinely distinct app to Firebase, so
even the same physical device produces different, non-interchangeable tokens per flavor, closing the
loophole. `google-services.json` now registers three `client` entries (one per resulting package name)
under the same Firebase project (`the clubs Firebase project`) -- Firebase supports multiple package names under one
project natively for exactly this multi-flavor scenario, so this didn't require creating additional
Firebase projects.

**Server side needed no code change**: Firebase Admin SDK credentials are scoped to the *project*, not
to individual apps/package names, so the one existing `FIREBASE_SERVICE_ACCOUNT_JSON` (§24) still covers
all three apps -- FCM sends are addressed by device token, not by package name, so
`FirebaseAdminPushNotificationService` never needed to know which flavor registered a given token.
Verified empirically: the same default Admin SDK service-account key already used for CI's Firebase App
Distribution uploads (`firebase-service-account.json`, `client_email` matching Firebase's
`firebase-adminsdk-<random>@<project>.iam.gserviceaccount.com` auto-provisioned pattern -- not a
narrowly-scoped "App Distribution only" credential, despite the name association) was confirmed to
already carry Cloud Messaging permission too, via a real dry-run send (`FirebaseMessaging.send(message,
dryRun = true)`) that reached Firebase's servers and got rejected only for an intentionally-fake token
(`"The registration token is not a valid FCM registration token"` -- a token-format rejection, not a
`PERMISSION_DENIED`, which is what would have happened if this credential actually lacked FCM
authorization). Confirmed again by sending a real (non-dry-run) message to an actual previously-
registered device token through the real `FirebaseAdminPushNotificationService` class and getting a
genuine `200` from `fcm.googleapis.com` -- both checks used a throwaway test class, deleted immediately
after, never committed.

**`ServerConfig.firebaseServiceAccountJson` gained a local-dev file fallback.** Requiring
`FIREBASE_SERVICE_ACCOUNT_JSON` exported in every shell before `./gradlew :server:clubs:run` works was
explicitly rejected by the developer as a permanent requirement -- the fix needed to be in code, not a
runtime habit. Mirrors the exact pattern `app/androidApp/build.gradle.kts` already uses for the release
keystore (`keystorePropertiesFile.exists()` -> use it, else fall back): when the env var isn't set,
`ServerConfig` now reads the same gitignored `firebase-service-account.json` file directly. The first
implementation of this used a single repo-root-relative path and silently never worked under the one
launch method it was actually for -- Gradle's `application`/`test` tasks default their JVM's working
directory to the `server/` *module* folder, not the repo root, even though `./gradlew` itself is
conventionally invoked from the root (confirmed empirically: `File(".").absolutePath` printed
`.../server` under both `:server:clubs:run` and `:server:clubs:test`). Fixed by trying `../firebase-service-account.json`
first (what actually resolves under Gradle's real working directory) with the bare repo-root-relative
form kept as a second candidate for any other invocation method. The env var still takes priority over
both when set, since Railway (staging/production) has no reliable place to mount a file at all -- this
fallback is local-dev-only convenience, not a replacement for the env var in deployed environments.

**The fallback broke with the move to `server/clubs` (Phase 9, 2026-10-29) and now searches upward.**
Gradle's working directory became `server/clubs`, so `../firebase-service-account.json` pointed at
`server/` and local pushes were silently skipped (the developer noticed no notifications at all on the
local server, 2026-10-30). The file is now looked for in the working directory and every folder above it
(`findUpwards`, pinned by `FindUpwardsTest`), so moving the module again can't break it. Deployed
servers are unaffected: they read the env var.

## 26. Push Notifications: Team Created

A gap noticed only after the match/schedule pushes existed and got compared against: `CreateTeamUseCase`
and `CreateTeamsUseCase` (batch) had no push at all, unlike every other roster/structural change in the
club (a member added, age-group staff added, a match scheduled). Same club-wide model as §24's schedule
pushes -- **every active club member**, not just the new team's own age group -- on the `"age_group"`
channel (its stated purpose, "Roster, staff, and age-group updates," already covers this).

Not routed through `NotifyMatchEventUseCase` -- there's no `matchId` here, and only two call sites (not
five), so the "fetch inside a transaction of its own after the caller's has already closed" complexity
that use case exists for wasn't needed. Both `CreateTeamUseCase` and `CreateTeamsUseCase` instead fetch
`ClubRepository.getClubMembers`/`FcmTokenRepository.getTokensForUsers` themselves, *inside* their own
existing transaction (same "fetch inside, send after" shape as `AddClubMembersUseCase`/
`AddStaffToAgeGroupUseCase`, §23), then call `PushNotificationService.sendTeamCreated` once the
transaction commits. `CreateTeamUseCase` previously only fetched the club when `teamSize` was provided
(to validate it against the club's sport); it's now fetched unconditionally, since the push needs the
club's name regardless.

**One push per invocation, not per team.** `sendTeamCreated` takes `teamNames: List<String>` so a
`CreateTeamsUseCase` batch of several teams sends a single notification listing every name, rather than
spamming one push per team created in the same request -- the same reasoning `AddClubMembersUseCase`
already applies per person added, extended here to "per API call" since a batch team-creation screen is
a single user action even though it creates N rows.

Verified end to end against a real running server and Postgres, with the real Firebase credential now
active (via §25's fallback): registered a token for a plain club member, created one team (single-team
endpoint) and then a batch of two more (batch endpoint) under the same age group, and confirmed exactly
two push attempts were logged -- one per API call, not three (one per team) -- each correctly gathering
every club member's tokens (including the admin's own accumulated tokens from earlier test sessions;
Firebase rejected those specific ones as invalid strings, logged as a failure count, not an exception,
matching the existing "log and continue" contract). `:server:clubs:test` passes, including new
`CreateTeamUseCaseTest`/`CreateTeamsUseCaseTest` cases asserting the notification fires with the right
team name(s)/age-group/club name, and that no club member having a token sends nothing.

## 27. Push Notifications: Localization (Device Locale, Not Server-Chosen)

Found via real-device testing: every push so far sent literal, hardcoded English text -- a device set
to Portuguese (the app already supports EN/PT for its own UI, `app/shared/.../composeResources/
values-pt/`) still received English notifications, since the server had no way to know or honor that.

**Rejected approach: a server-side "user locale" field.** Storing a preferred language per user (a new
`users` column, some way to set/sync it, e.g. from device locale at registration or an in-app setting)
and building each message's text server-side in the right language was the naive fix, but it invents a
whole new, redundant concept: the device *already* has a locale, already drives every other string in
the app, and could drift out of sync with a stored value the moment someone changes their phone's
language without reopening Squadcall. It would also break the current one-multicast-per-event shape --
recipients with different locales would need grouping into separate sends per language, multiplying the
complexity of every trigger use case for a problem the platform already solves.

**Adopted: FCM's own localized-notification mechanism.** Confirmed both SDKs actually support this by
inspecting the real dependency jars via `javap` (the same rigor as §26's Admin SDK check) before writing
code against it: the Admin SDK's `AndroidNotification.Builder` (server side) exposes
`setBodyLocalizationKey`/`addAllBodyLocalizationArgs` (and title equivalents, unused here -- see below),
and the client SDK's `RemoteMessage.Notification` (`firebase-messaging-25.0.2.aar`, extracted and
inspected the same way) exposes the matching `getBodyLocalizationKey`/`getBodyLocalizationArgs`. The
server sends a *key* (matching an Android string resource name) plus ordered string arguments instead
of rendered text; the client resolves the key against whichever locale's resources the device is
actually running -- the exact mechanism Android already uses for every other string in the app, just
applied to notification bodies too. No new data model, no per-locale send grouping, no drift risk.

**Title is omitted entirely, not localized via a key.** `SquadcallMessagingService.onMessageReceived`
already had `notification.title ?: getString(R.string.app_name)` as a fallback (§22) -- since the app's
own name doesn't need the server's help to say correctly, `FirebaseAdminPushNotificationService` simply
never sets a title anymore, letting that existing fallback do the work locally, using whichever flavor's
`resValue`-generated `app_name` (§25) the receiving device actually has.

**Server side** (`FirebaseAdminPushNotificationService`): every `sendXxx` method builds a
`(bodyLocKey, bodyLocArgs)` pair instead of an interpolated string, still going through the same chunked
`send()` helper (unchanged signature-wise from the caller's perspective -- `PushNotificationService`'s
own method signatures didn't need to change at all, since they already carried plain data, never
pre-rendered text). FCM localization args are always strings on the wire (`addBodyLocalizationArg` only
takes `String`), so match scores are `.toString()`'d before being passed -- every corresponding Android
string resource placeholder must be `%N$s`, never `%N$d`, or `getString(id, *args)` throws a format
mismatch client-side (`%d` expects a boxed `Number`, not a `String`).

**Client side** (`SquadcallMessagingService`): a hand-maintained `Map<String, Int>`
(`BODY_LOCALIZATION_KEYS`) bridges the server's string key to a compile-time `R.string.*` id --
deliberately not `Resources.getIdentifier()` (a runtime name-based lookup Android's own lint flags as
slow and fragile). An unrecognized key, or an arg-count/format mismatch against what got sent, falls
back to the message's own literal `body` rather than dropping the notification -- keeps a manual
Firebase-console test push (which can't set `body_loc_key` at all) working exactly as before.

**Twelve message templates**, added to both `app/androidApp/src/main/res/values/strings.xml` (English,
already existed) and a brand-new `res/values-pt/strings.xml` (Portuguese -- this Android module had no
Portuguese resources at all before this) with matching `%N$s` placeholder counts: the nine match-event
bodies (§24), the two association-push bodies (§23), and both team-created variants, singular/plural
(§26). Adding `values-pt/` for the first time surfaced a real, pre-existing gap as a lint `error`, not
just this feature's own strings: the four notification-channel names/descriptions (§22) had never been
translated either, since there was nothing to compare them against until now -- translated those too in
the same change, since they're squarely inside "notifications should be localized" even though they're
shown in Android's system settings screen rather than in a push body.

**Verified**: `:app:androidApp:lintStagingRelease` (the full lint pass, not just the `lintVital` subset
that gates release builds) runs Android's own `MissingTranslation`/`StringFormatCount`/
`StringFormatMatches` checks across every locale automatically -- ran clean against all twelve new keys
plus the four now-translated channel strings, confirming every EN/PT pair has matching placeholder
counts and nothing was missed. End to end against a real running server: triggered a club-membership
push and confirmed the log now reads `Push send of push_club_membership_added had N failure(s)` --
the structured key, not literal English text -- reaching Firebase successfully (failures only because
the test token itself was a fake string, the same "reached Firebase, rejected only the token" signal
already established in §25/§26). **Not verified**: actual rendering on a real device in each language --
no way to launch and interact with the app in this environment; worth a real on-device pass (toggle the
device to Portuguese, trigger a push, confirm the Portuguese text actually renders) before considering
this fully done.

## 28. Club-Wide Matches Socket (Live-Updating the Matches Tab)

**Problem**: reported during manual testing -- a user on the club's Matches tab didn't see a new match
appear (or an existing one change status) when someone else acted on it from a different session; the
list only ever refreshed by accident, because Navigation-Compose destroys and recreates
`ClubDetailsViewModel` on every full navigation away-and-back, and that recreation was mistaken for a
refresh mechanism. The Matches list itself had zero polling and zero subscription -- it was fetched
exactly once per `ClubDetailsViewModel` instance (see the `loadClubDetails` staleness guard), unlike a
single match's own live console, which already had a dedicated per-match socket (`/matches/{matchId}/live`
-- §match-day live console sections above).

**Adopted: a second, club-scoped WebSocket** (`/clubs/{clubId}/matches/live`), deliberately mirroring the
existing per-match one rather than extending it or building a generic pub/sub layer:
- **Server**: `ClubMatchesBus` (interface) / `KotlinFlowClubMatchesBus` (in-memory impl, one
  `MutableSharedFlow` per `clubId`) mirror `LiveMatchBus`/`KotlinFlowMatchBus` exactly.
  `GetClubMatchesUpdatesUseCase` mirrors `GetLiveMatchUpdatesUseCase` (`ClubRole.MEMBER` gate, same as
  reading anything else club-scoped) and the route in `ClubRoutes.kt` mirrors `matchRoutes()`'s
  token-query-param-authenticated WS route (browser WebSockets can't set an `Authorization` header).
- **What publishes**: `CreateMatchUseCase`, `UpdateMatchUseCase`, `DeleteMatchUseCase`, `StartMatchUseCase`,
  and `UpdateMatchStatusUseCase` each call `clubMatchesBus.publish(clubId, ClubMatchesUpdate(...))` after
  their own transaction commits (same "never roll back on a slow/failed broadcast" discipline as the push
  notifications sent from the same use cases). `ClubMatchesUpdate` carries either the updated `match` (for
  a create/edit/status change) or a `deletedMatchId` (for a permanent delete) -- never both.

  **Bug found in manual testing** (kickoff/half-time/second-half/full-time all silently failed the whole
  request, not just the broadcast): `StartMatchUseCase` and `UpdateMatchStatusUseCase` originally called
  `matchRepository.getMatchById(matchId)` *after* `transactionManager.runInTransaction { ... }` returned,
  to build the updated `Match` for the broadcast. Every repository call in this codebase assumes an
  ambient Exposed transaction (`DatabaseFactory.dbQuery`/`suspendTransaction`, opened only by
  `runInTransaction`) -- calling one outside that block throws, and since this ran unconditionally inside
  the `if (success)` block, it took the entire kickoff/status-change request down with it (the DB write
  itself had already committed by then, which is exactly why the client had to leave and reopen the match
  to see the change: the REST response failed, but the mutation underneath it hadn't). Fixed two different
  ways: `UpdateMatchStatusUseCase` now builds the updated row from the `match` already loaded earlier in
  the same transaction (`match.copy(status = status)`) rather than re-fetching at all.
  `StartMatchUseCase` still needs a genuine re-fetch (`kickoffAt`/`halfLengthMinutes` are set server-side
  by `startMatch` and aren't derivable from the pre-kickoff `match`), so that re-fetch moved to run
  *inside* the transaction, with the result captured in an outer `var` and published only after commit --
  same shape as `UpdateMatchUseCase`'s `updated` capture just above.
- **Client**: `MatchRepository.observeClubMatches(clubId)` mirrors `observeLiveMatch(matchId)` (a cold
  `channelFlow` opening the socket on collection, closing on cancellation), wrapped by
  `ObserveClubMatchesUseCase`.
- **Goal-by-goal score updates**: initially scoped out, then added once manual testing showed a goal
  logged from a match's live console didn't update that match's score badge back on the Matches list.
  `AddMatchEventUseCase`/`DeleteMatchEventUseCase` now also call `clubMatchesBus.publish(match.clubId,
  ClubMatchesUpdate(score = ...))` (alongside their existing `liveMatchBus.publish` for the match's own
  console), carrying only the recomputed `MatchScore` -- not a full `Match` -- since nothing else about
  the row changed. `ClubMatchesUpdate` has three mutually-exclusive fields (`match`, `deletedMatchId`,
  `score`); exactly one is set per update, and `ClubDetailsViewModel.connectToClubMatchesUpdates`
  branches on which.

**Connect/disconnect lifecycle -- explicit requirement, not just "subscribe somewhere reasonable"**: the
socket must be open only while the Matches tab is actually on screen, closing on tab-switch-away *and* on
navigating to a specific match's own detail screen, and reconnecting (with a REST refresh alongside it,
not just a bare reconnect) when returning from that match screen. `MatchesTab` is composed only inside the
`ClubDetailsScreen`'s tab `when` (the Matches branch), so Navigation-Compose's normal
dispose-on-navigate-away / recompose-on-return behavior for that composable is exactly the connect/
disconnect signal needed -- no manual screen-level bookkeeping required. Implemented as a single
`DisposableEffect(details.club.id)` at the top of `MatchesTab`: on entry it calls both
`ClubDetailsViewModel.refreshMatches(clubId)` (REST) and `.connectToClubMatchesUpdates(clubId)` (opens the
socket), and `onDispose` calls `.disconnectFromClubMatchesUpdates()`. The REST refresh runs alongside the
reconnect, not instead of it, because the socket only pushes future events -- it carries no backlog for
whatever changed on the match while its own screen was open and the club socket was disconnected.
`ClubDetailsViewModel` holds the subscription as an explicit `clubMatchesJob: Job?` field (unlike
`LiveMatchViewModel`'s simpler `subscribed: Boolean` flag) because this ViewModel outlives a single visit
to the Matches tab -- `viewModelScope` being cleared isn't the right cancellation trigger here, tab-leave
is, so the job needs to be cancellable on its own.

**Verified**: `:server:compileKotlin`, `:server:clubs:test` (full suite, including new/updated coverage for
`GetClubMatchesUpdatesUseCase` and the publish call in each of the seven modified use cases: the original
five plus `AddMatchEventUseCase`/`DeleteMatchEventUseCase` for the goal-score follow-up),
`:app:shared:compileKotlinJvm`, `:app:androidApp:compileDevDebugKotlin` all clean. Route existence and
auth were separately confirmed against the actual running local dev server with a raw WebSocket handshake
(`curl -i -N` with `Upgrade: websocket` headers) against `/v1/clubs/{clubId}/matches/live` -- `101
Switching Protocols` followed by an `Unauthorized` close frame with no `token` query param, matching the
route's own code path exactly. (A first diagnostic attempt at this same curl check omitted the `/v1`
API-version prefix that `BASE_URL` always carries and got a plain `404` on both the new club route and the
long-established per-match one -- a mistake in the diagnostic command itself, not evidence of either being
broken; re-run with `/v1` both returned the expected handshake.) **Not verified**: an actual real-device
pass confirming the Matches tab live-updates (including the goal-score case) when a second session changes
a match (same category of gap as §27's "not verified" -- no way to drive two concurrent app sessions
against a real running server in this environment).

**Addendum -- a real crash found on a real device**: `ClubDetailsViewModel.connectToClubMatchesUpdates`
launched `observeClubMatchesUseCase(clubId).collect { ... }` inside a plain `viewModelScope.launch { }`
with no `try`/`catch` around it. When the socket's underlying TCP connection is torn down (reported: the
app backgrounded on a foldable, closing the device -- `java.net.SocketException: Software caused
connection abort` surfacing from OkHttp's `WebSocketReader` read loop), that exception propagates out of
`collect`, and since nothing catches it, it's an uncaught exception in that coroutine -- which crashes the
whole app, not just this screen (`FATAL EXCEPTION`, not a caught/logged error). `LiveMatchViewModel
.subscribeToLiveUpdates` already wrapped its own equivalent `collect` in try/catch/finally for exactly
this reason (its own doc comment: "A dropped socket is not retried... REST calls keep working
regardless") -- this was simply missed when `connectToClubMatchesUpdates` was written, not a deliberate
gap. Fixed by wrapping it the same way. No retry logic added, matching the existing pattern: `MatchesTab`
already re-connects (and REST-refreshes) whenever the tab re-enters composition, so a dropped socket
self-heals the next time the screen is genuinely revisited, same as the per-match socket always has.
**Superseded (2026-11-02, §75):** both sockets now reopen themselves while their screen is open, and reload what they missed.

## 29. Live Match Clock: Shared Formula, and Pausing It

**Two bugs found in manual testing**, both in how the club Matches list's live minute badge (`MatchRow`)
computed the running clock, independently of the live match console's own (correct) formula:

1. **`MatchRow.liveMinute(kickoff)` used only `Match.kickoffAt`**, completely ignoring
   `secondHalfStartedAt`/`halfLengthMinutes` -- so once a match reached its second half, the list kept
   counting straight through from kickoff instead of picking up the console's
   `halfLengthMinutes + (now - secondHalfStartedAt)` adjustment. Reported as: the console correctly showed
   ~30' into the second half, the list showed "3'" (the raw wall-clock minutes since kickoff for a
   short-half-length test match).
2. **`MatchRow` had no ticking mechanism at all** -- `liveMinute()` was a plain function called directly in
   composition, so the badge only advanced when something *else* forced a recomposition (a club-socket
   event, reopening the tab). Reported as "the timer doesn't update unless I leave and come back."

**Fix**: extracted the one formula both screens need into `common/model/Models.kt` as a top-level pure
function, `elapsedMatchSeconds(match: Match, now: Instant): Int` -- LiveMatchScreen's own private copy
was deleted in favor of it, and `MatchRow` was rewritten to call the same function instead of its narrower
one. The two screens now structurally cannot disagree again, unlike before when each had its own private
implementation. `MatchRow` also gained a `LaunchedEffect` tick loop (every 15s while `status == LIVE` --
coarser than the console's 1s, since this only ever displays whole minutes and a whole list of these
ticking every second would be needless recomposition churn across every row in view).

**New requirement surfaced during the same testing pass: pausing the clock.** The coach needs to freeze
the running time for a stoppage (injury, weather) shorter than a proper HALF_TIME, and that frozen state
must render identically on both the live console and the club Matches list -- the same "one formula, two
screens" principle that motivated the extraction above, extended to a third state, not just two.

**Adopted: a single nullable `Match.pausedAt: Instant?` field**, not a new `MatchStatus` value and not a
separate "total paused duration" counter:
- **Freezing**: `elapsedMatchSeconds` substitutes `pausedAt` for `now` whenever it's set, so the computed
  value simply stops advancing -- no branch needed elsewhere for "is this paused," the formula's normal
  path already produces the right (frozen) number.
- **Un-freezing**: on resume, the server computes `pauseDuration = now - pausedAt` and shifts *forward* by
  that amount whichever of `kickoffAt`/`secondHalfStartedAt` is the one currently driving the formula
  (`secondHalfStartedAt` if the second half has started, `kickoffAt` otherwise -- the other one is left
  untouched, since it's no longer part of the active calculation either way), then clears `pausedAt` back
  to null. Shifting the reference timestamp bakes the pause duration in permanently with zero extra state
  -- no running "total paused seconds" tally to maintain and keep in sync.
- **Why not a new `MatchStatus.PAUSED`**: pause/resume never changes what the match's *state* is (still
  LIVE, still mid-half) -- only whether its clock is advancing. Folding it into `MatchStatus` would have
  meant extending `VALID_MATCH_STATUS_TRANSITIONS` (§UpdateMatchStatusUseCase) with `LIVE ⇄ PAUSED` edges
  and auditing every other place that already branches on `MatchStatus` (permission checks, push
  notifications, the Matches tab's status filter) for whether PAUSED needed handling there too. A
  timestamp field sidesteps all of that: everything that already worked for a LIVE match keeps working
  unmodified, since `status` itself never changes.

**Server**: `PauseMatchUseCase`/`ResumeMatchUseCase` (new, mirroring `StartMatchUseCase`'s/
`UpdateMatchStatusUseCase`'s shape exactly -- same `AgeGroupRole.STAFF` match-day gate, same "must be LIVE"
guard) call `MatchRepository.pauseMatch`/`resumeMatch`, then publish the updated `Match` to both
`LiveMatchBus` (the console) and `ClubMatchesBus` (§28's list broadcast) -- pause/resume needed no changes
to either bus or to `ClubMatchesUpdate`'s shape, since both already carry a whole `Match`. New routes
`POST /matches/{matchId}/pause` and `POST /matches/{matchId}/resume`, mirroring `/start`'s shape (no
request body). New `paused_at` column on `matches`, auto-created by Exposed's
`SchemaUtils.createMissingTablesAndColumns` on next server start -- no manual migration.

**A real, unrelated bug found and fixed while re-reading this code for the pause feature**:
`LiveMatchUpdate`'s old `status: MatchStatus? = null` field couldn't represent "this field is deliberately
being cleared" versus "this event didn't touch it" -- both look identical (`null`). Pause/resume would
have hit this immediately (`pausedAt` needing to go from a real Instant back to `null` on resume, over the
same kind of field). Fixed by replacing `status` with `match: Match? = null` -- the whole updated row,
swapped in wholesale -- the same reasoning `ClubMatchesUpdate` already used for exactly this reason (see
§28). `StartMatchUseCase` and `UpdateMatchStatusUseCase` (the two pre-existing publishers of a non-null
value on that field) were updated to match; `AddMatchEventUseCase`/`DeleteMatchEventUseCase` were
unaffected (they never set it).

**Client**: `LiveMatchScreen` gained a "Pause"/"Resume" text control (styled like the existing "Set
minute" tap target, no confirmation dialog -- unlike ending a half or finishing the match, this is a
low-stakes, fully reversible action) next to it, visible only while `status == LIVE`. While paused, the
clock and half-label tint amber (`CardYellow`) instead of green, and the score boxes stop accepting taps
(no goal can be logged mid-stoppage). `LiveMatchViewModel.onPauseClock`/`onResumeClock` deliberately
refetch `MatchDetails` from the server afterward rather than computing the new state locally (unlike most
of this ViewModel's other actions) -- "the game time should be server side" was an explicit requirement,
and the resume-time shift math depends on the server's own `now()` for both the pause instant and the
duration calculation, so trusting this device's clock for either would reintroduce exactly the kind of
disagreement-between-screens bug this whole section started with.

**Verified**: `:server:clubs:test` (full suite, including new coverage for `PauseMatchUseCase`/
`ResumeMatchUseCase` -- permission gate, LIVE-only guard, already-paused/not-paused guards, and the
first-half-vs-second-half branch of which timestamp shifts on resume), `:app:shared:compileKotlinJvm`,
`:app:androidApp:compileDevDebugKotlin` all clean. **Not verified**: no real-device pass confirming pause/
resume actually freezes and un-freezes the clock correctly in practice, or that the Matches list and live
console render the exact same number at the exact same moment (same category of gap as §28's "not
verified").

**Addendum -- two more bugs found in the very next round of manual testing:**

1. **The Matches list's minute badge started at "1'" instead of "0'"**: `MatchRow`'s `coerceIn(1, 130)`
   floor (inherited from the pre-extraction `liveMinute()` it replaced) forced a minimum displayed
   minute of 1 even in the first 59 seconds after kickoff. Changed to `coerceIn(0, 130)`.

2. **"Set minute" never reached the server at all.** It was a client-only `manualOffsetSeconds` value
   (`remember(details.match.id) { mutableStateOf(0) }`) added *on top of* the server-derived
   `elapsedMatchSeconds` result, deliberately documented at the time as "the intended behaviour: the
   clock is server-derived truth, not a locally remembered correction" -- which turned out to be the
   wrong call once tested: the coach expects a minute correction to be a real correction, visible to
   the club Matches list and to any other device watching the same match, not a private overlay only
   the device that set it ever sees. Confirmed by the report: a second device opening the match's own
   detail screen fresh still saw the *uncorrected* time, since nothing about the correction had ever
   left the device that made it.

   **Fixed by making it a fourth server-persisted clock mutation**, alongside kickoff/pause/resume:
   `SetMatchMinuteUseCase` (new) takes a target `minute`, computes the shift needed so that
   `elapsedMatchSeconds` evaluates to exactly that value -- at `Match.pausedAt` if currently paused (so
   a frozen display can still be corrected without side-effecting a resume), at real `now()` otherwise --
   and applies it to whichever of `kickoffAt`/`secondHalfStartedAt` is the active reference, mirroring
   `ResumeMatchUseCase`'s shift math but solving for an absolute target instead of a relative pause
   duration. New repository method `adjustMatchClock` (distinct from `resumeMatch`: it must NOT clear
   `pausedAt` as a side effect, since setting the minute while paused is a legitimate, separate action).
   New route `PATCH /matches/{matchId}/minute`. Same LIVE-only gate as pause (setting HALF_TIME's
   nonexistent clock isn't meaningful), so the client now also hides the "Set minute" control outside
   `status == LIVE`, alongside Pause/Resume, rather than showing it unconditionally as before.
   `LiveMatchViewModel.onSetMinute` refetches `MatchDetails` afterward, same as `onPauseClock`/
   `onResumeClock` and for the same reason -- the server is the sole time authority.

**Verified (addendum)**: `:server:clubs:test` (including new `SetMatchMinuteUseCaseTest` coverage: the
first-half/second-half shift-target branches, the paused-uses-frozen-instant case, the LIVE-only guard,
and rejecting a negative minute), `:app:shared:compileKotlinJvm`, `:app:androidApp:compileDevDebugKotlin`
all clean. **Not verified**: same real-device gap as above, now also covering whether a manually-set
minute actually renders correctly and consistently across both screens and a second device in practice.

## 30. Automatic Version Naming on Deploy

**Problem**: every merge to `develop` triggers a new staging deploy (`deploy-staging.yml`), but
`app/androidApp/build.gradle.kts`'s `versionCode`/`versionName` and `server/clubs/build.gradle.kts`'s `version`
were plain hardcoded literals (`2`/`"1.1.0"`/`"1.1.0"` respectively), each edited by hand independently
and never bumped by CI. Every staging build looked identical to a tester (same `versionName`, same
`versionCode`), with no way to tell two different deploys apart from the installed app alone. iOS
(`MARKETING_VERSION`/`CURRENT_PROJECT_VERSION` in the `.pbxproj`) has the same shape of hardcoded literals,
but no CI workflow builds or deploys iOS at all today, so there's nothing to automate there yet -- noted
as a gap, not addressed.

**Adopted: split the human-facing version from the build number, matching how Android/iOS's own version
schemes are already designed to work (`versionName`/`MARKETING_VERSION` for humans, `versionCode`/
`CURRENT_PROJECT_VERSION` for the platform's own strictly-increasing install-ordering requirement)** --
rather than reaching for a new tool (semantic-release, Fastlane version management, etc.) for what's
fundamentally two Gradle properties and one CI flag:

- **Single source of truth for the semantic version**: `VERSION_NAME` in root `gradle.properties`
  (`1.1.0` today) -- a deliberate, manual bump for when something actually warrants calling itself a new
  version, not tied to every merge. Root `gradle.properties` entries are automatically visible as project
  properties to every subproject, so `app/androidApp/build.gradle.kts` (`versionName`) and
  `server/clubs/build.gradle.kts` (`version`) both read the same value via `project.findProperty("VERSION_NAME")`
  instead of each carrying its own independent literal that can silently drift from the other.
- **Auto-incrementing build number**: `deploy-staging.yml`'s Gradle invocation now passes
  `-PversionCode=${{ github.run_number }}` -- the workflow's own run number, which GitHub Actions
  increments on every run for free, no new infrastructure needed. `app/androidApp/build.gradle.kts` reads
  it as `ciBuildNumber` and uses it for `versionCode`, falling back to a fixed placeholder (`1`) for local
  builds where uniqueness doesn't matter.
- **Making the change visible, not just the invisible versionCode**: the original complaint was that
  different staging deploys looked identical *to a tester*, and `versionCode` alone doesn't solve that --
  Android doesn't surface it in Settings > App info the way it surfaces `versionName`. So the `staging`
  product flavor also gets `versionNameSuffix = "-stg.${ciBuildNumber ?: "local"}"`, making every CI-built
  staging APK read e.g. `1.1.0-stg.147` -- the same number as the GitHub Actions run that produced it, so
  the two can be directly correlated. `dev` and `prod` are untouched (`prod` stays a clean `1.1.0`;
  `dev` isn't built by CI at all).
- **Why not bump `VERSION_NAME` itself per deploy instead**: that's what semantic-release-style tooling
  would do, but it conflates "a new deploy happened" with "this is meaningfully a new version" -- every
  develop merge would produce a `versionName` bump (`1.1.1`, `1.1.2`, ...) with no relationship to actual
  feature/release boundaries, which is more churn than the problem warranted. The build-number suffix
  achieves the actual goal (distinguishing deploys) without touching the deliberate semantic version at all.

**Server**: `version` in `server/clubs/build.gradle.kts` now reads from the same `VERSION_NAME`, so it can't
independently drift from Android's, but this is currently still just the Gradle module/artifact version
(e.g. the fat-jar's filename) -- not exposed anywhere at runtime (no `/version` endpoint). Unlike Android,
Railway's staging/production deploys aren't GitHub-Actions-driven at all (each Railway service auto-deploys
directly from the repo/branch per its own dashboard config -- see `deploy-staging.yml`'s and
`deploy-production.yml`'s own comments), so there's no workflow run number naturally available to inject a
build identifier the same way; making the backend's *own* deploys distinguishable the way staging Android
now is would need either a runtime `/version` endpoint reading Railway's own build-time env vars (e.g.
`RAILWAY_GIT_COMMIT_SHA`) or moving the server's deploy under GitHub Actions' control -- out of scope here,
left as a follow-up rather than half-solved.

**Verified**: built the `staging` flavor both with `-PversionCode=147` (matching the real CI invocation)
and without, and inspected the resulting APKs directly with `aapt2 dump badging` rather than trusting the
Gradle config alone -- `-PversionCode=147` produced `versionCode='147'`, `versionName='1.1.0-stg.147'`;
no property produced `versionCode='1'`, `versionName='1.1.0-stg.local'`; a `prod` build in the same session
produced the untouched `versionCode='1'`, `versionName='1.1.0'`. `:server:compileKotlin` clean with the
version property change. **Not verified**: an actual `deploy-staging.yml` run in GitHub Actions (no way to
trigger that from this environment) -- the `-PversionCode=${{ github.run_number }}` substitution itself is
standard GitHub Actions expression syntax, not something that needs its own separate verification, but the
end-to-end workflow (secrets present, Firebase upload succeeding with the new flag added) hasn't been
exercised for real.

## 31. Age-Group-Scoped Coach Access to Create Players/Opponents

**Problem**: a user manually promoted from `STAFF` to `COACH` in `age_group_staff` for one age group
(their only role anywhere -- no `club_members` row at all) got denied both creating a new player and
creating a match. Root cause traced to `CreatePlayersUseCase`/`CreateOpponentUseCase` requiring
`ClubRole.COORDINATOR` with **no** age-group-staff fallback at all, and `GetOpponentsUseCase` requiring
at least `ClubRole.MEMBER` -- so this coach couldn't even see the club's existing opponent list, pushing
them toward the "+ Add new opponent"/"+ Add new player" shortcuts (embedded in the same submit action as
creating a match/adding players -- see PERMISSION_TEST_MATRIX.md's "Opponents" and "Age groups & seasons"
sections) every time.

**First attempt (implemented, then reverted after developer review) added a club-wide fallback**: a new
`allowAnyAgeGroupTeamRole` flag on `CheckUserPermissionUseCase` that granted access if the caller coached
*any* age group in the club (`AgeGroupRepository.getBestTeamRoleInClub`), not the specific one the action
concerned. **Rejected**: too broad -- a coach of age group X could create players/opponents "for" an
unrelated age group Y just by holding a `COACH` row anywhere in the club, which the developer flagged
directly: *"if the minimum permission level is COACH, it should be provided the age group id in where we
are associating players or creating opponents to validate that that user is really a coach to the age
group he is adding changes."*

**Adopted: thread a real `ageGroupId` through instead**, reusing `CheckUserPermissionUseCase`'s existing
per-age-group `ageGroupId` parameter (the same mechanism `AddPlayersToAgeGroupUseCase` already used) --
no new permission-check machinery needed, just getting a real age-group id to the three use cases that
were missing one:
- **`CreatePlayersRequest`** gained an optional `ageGroupId: String?` field. The "+ Add new player"
  shortcut on `AddPlayersToAgeGroupScreen` now threads its *live-selected* age group (not just the
  screen's `initialAgeGroupId` -- the user may have changed the picker) through
  `onNavigateToCreatePlayers(ageGroupId)` → `Screen.CreatePlayers(clubId, clubName, ageGroupId)` →
  `CreatePlayersViewModel.onCreateClicked(clubId, players, ageGroupId)`. The standalone club-roster entry
  points (Club Details' "Add players to club" overflow item, the empty-players-state button) have no
  age-group context and keep passing `null` -- coordinator-only there, unchanged.
- **`CreateOpponentRequest`** gained the identical optional `ageGroupId: String?` field as
  `CreatePlayersRequest` (a POST body naturally carries it, same as the players request -- an earlier
  version made this a separate `ageGroupId` call parameter/query parameter instead, mirroring how
  `clubId` already isn't part of this request body; corrected after review, since that put the sibling
  players/opponents requests in two different shapes for no real reason -- see the developer's own
  framing of the fix as "inside the model as optional"). **`GetOpponentsUseCase`** is the one case that
  keeps `ageGroupId` as a separate parameter/query parameter: it's a `GET`, which has no body at all in
  this codebase's routes (`clubId` itself is already query-param-only there), so a query parameter is
  the only option. `CreateMatchViewModel`'s `Context` gained a concrete `ageGroupId` field (resolved
  directly when the screen was opened from an age group, or via `teamDetails.ageGroup.id` when opened
  from a team) and passes it into both the opponent-list fetch (as a parameter) and the inline "+ Add
  new opponent" creation (as a field on the request it builds).
- **Both `CreatePlayersUseCase` and `CreateOpponentUseCase`/`GetOpponentsUseCase` validate the supplied
  `ageGroupId` actually belongs to the request's `clubId`** (fetch the age group, `ForbiddenException` on
  a mismatch) before trusting it in the permission check -- otherwise a coach of Club A's age group could
  pair a mismatched `clubId`/`ageGroupId` to spoof authorization into Club B. `AddPlayersToAgeGroupUseCase`
  sidesteps this class of bug entirely by deriving `clubId` *from* the fetched age group rather than
  accepting both independently; these three use cases needed the explicit check since their `clubId`
  comes from elsewhere (the request body / route) for reasons unrelated to the age group.

**Verified**: `:server:clubs:test` (full suite, including new `CreatePlayersUseCaseTest`/
`CreateOpponentUseCaseTest`/`GetOpponentsUseCaseTest` -- age-group-scoped coach passes, wrong-age-group
coach denied, no-age-group-context denied for a non-coordinator, cross-club age group rejected, not-found
age group rejected, coordinator's club-wide path unaffected), `:app:shared:compileKotlinJvm`,
`:app:androidApp:compileDevDebugKotlin` all clean. **Not verified**: no real-device pass confirming the
"+ Add new player"/"+ Add new opponent" shortcuts actually succeed end-to-end for an age-group coach in
practice (same category of gap as this session's other client-facing fixes).

## 32. Edit Club Details Screen + Stadium Location

**Problem**: there was no client screen at all for editing a club's own details, even though the server
route (`PATCH /v1/clubs/{clubId}`, `UpdateClubUseCase`) already existed — the client had no
`ClubRepository.updateClub`, no use case, nothing. Built from a Claude Design mockup (two reference
screenshots) covering a tabbed "Club details" / "Permissions" screen.

**New client vertical slice, reusing the existing server endpoint as-is** (plus two small server
additions below): `ClubRepository.updateClub`/`GetClubUseCase`/`UpdateClubUseCase` (client), and a new
`EditClubScreen`/`EditClubViewModel`/`EditClubUiState`, following the same dirty-tracked,
checkmark-save-in-the-header pattern as `EditPlayerScreen`/`AccountScreen`. Reached from Club Details'
bottom "More" menu (`Screen.EditClub(clubId)` — the screen fetches the club itself via `GetClubUseCase`,
so the caller only needs to pass an id). Saving stamps the same `KEY_CLUB_STRUCTURE_CHANGED` signal the
Create* screens use, so Club Details reloads and picks up a changed name/short name on the way back.

**Two tabs, one built**: "Club details" (the editable form) and "Permissions" (an empty placeholder --
"management is coming soon" -- per the developer's explicit instruction to leave it for a later change,
once role/permission management has a real design). `EditClubUiState.Idle.selectedTab` already carries
which tab is active so wiring the second tab up later is additive, not a rework.

**New field: `Club.stadiumLocation`** — where home matches are actually played, for the (fairly common)
case where that differs from `address` (the official, administrative address; e.g. a club office vs. a
municipal stadium shared by several clubs). Modeled as a plain string, the same shape as `Match.location`
(not a structured/geocoded address), specifically so a future "default a new home match's location to the
club's stadium location" feature (mentioned by the developer as the next step, on the Create Match
screen — not implemented in this change) is a straight copy, no conversion needed. New nullable
`stadium_location varchar(500)` column on `clubs`, migrated automatically by
`SchemaUtils.createMissingTablesAndColumns` (see `PROCESS_FLOWS.md` §12) — no manual migration needed.
Threaded through `Club`/`UpdateClubRequest`/`ExposedClubRepository` the same way `address` already is,
following the same "null = keep current" patch convention (and the same pre-existing limitation: there's
no way to *clear* it back to null once set, same as every other optional field on this request).

**Small server-side tightening while touching `UpdateClubUseCase`**: a blank (non-null but
empty/whitespace) `name` in the patch is now rejected with `ValidationException` before touching the
repository — previously nothing stopped a coordinator from clearing a club's name entirely through this
endpoint. Also corrected a stale line in `PROCESS_FLOWS.md` §3.4 that said this route required
`minClubRole=CLUB_ADMIN`; the code (and `UpdateClubUseCaseTest`) has required only `COORDINATOR` since
admin/coordinator were made fully equivalent short of billing — the doc just hadn't been updated to match.

**Left non-functional, matching an established pattern**: the mockup's "Add logo" affordance and camera
icon — there's no image-upload capability anywhere in this app yet (a `logoUrl` is just a string field),
so it's rendered as a static, inert label, the same reasoning applied to the self-service Account screen's
"Change email" affordance in a parallel change. The mockup's "Reset demo" was left out entirely
(prototype-only convenience, no real counterpart).

**Verified**: `:server:clubs:test` (full suite, including new `UpdateClubUseCaseTest` cases — blank name
rejected before any repository call, coordinator can set `stadiumLocation`), `:app:shared:compileKotlinJvm`,
`:app:androidApp:compileDevDebugKotlin` all clean. **Not verified**: no real-device pass; the Permissions
tab and the Create Match auto-fill are explicitly out of scope for this change.

## 33. Self-Service Account: Profile Update + Change Password

**Problem**: the Account screen was logout-only -- there was no way for a user to fix a typo in their
own name, add a phone number, or change their password, and no backend endpoint existed to even fetch
the caller's own user record. Built from a Claude Design mockup (two reference screenshots) covering both
flows on one screen.

**New self-scoped routes**, mirroring `FcmTokenRoutes.kt`'s shape (no path parameter -- the caller is
always resolved from the JWT via the existing `call.userId` extension, never a path/query id, so there is
no way to target another user's account through this surface):
- `GET /v1/users/me` -- returns the caller's own `User`.
- `PATCH /v1/users/me` -- body `UpdateProfileRequest(firstName, lastName, phone?)`. Deliberately narrow:
  `email`, `status`, and `isPlatformAdmin` are not part of the request at all, so there's no field to
  forget to strip server-side -- they simply can't be self-service-edited through this endpoint.
- `POST /v1/users/me/password` -- body `ChangePasswordRequest(currentPassword, newPassword)`.
  `ChangePasswordUseCase` requires `currentPassword` to verify against the stored hash (`BCrypt.checkpw`,
  the same gate `LoginUseCase` uses) before accepting `newPassword` (min 8 chars, same rule the client
  enforces) -- so a stolen access token alone isn't enough to lock the real owner out of their own account.

**Client UI** (`AccountScreen`/`AccountViewModel`/`AccountUiState`) follows the same dirty-tracking
pattern as `EditPlayerScreen`: a `ProfileFormFields` `original`/`form` pair drives `isDirty`/`canSaveProfile`,
with Save as a checkmark in the top bar (green when enabled, dimmed when not). The password change is a
**second, independent** flow on the same screen -- its own `PasswordFormFields`, its own
submitting/error/success state -- so one action's in-flight state never blocks or gets clobbered by the
other. Password visibility uses the app's existing `PasswordVisibilityToggle` eye icon (already used on
Login/Register) instead of the mockup's literal "Show"/"Hide" text links, to stay consistent with the
app's established visual language. The mockup's "Reset demo" affordance was left out entirely -- it's a
design-prototype-only convenience with no real counterpart. "Change email" was first rendered as a static,
non-interactive label; it works now (§49); email itself is
shown read-only with a "Verified" badge, since `LoginUseCase` denies non-`ACTIVE` accounts outright, so
every session that can reach this screen is, by construction, already on an active, verified account.

**Verified**: `:server:clubs:test` (full suite, including new `UpdateProfileUseCaseTest`/
`ChangePasswordUseCaseTest` -- happy path, blank-field validation, wrong current password rejected, short
new password rejected without even querying the user), `:app:shared:compileKotlinJvm`,
`:app:androidApp:compileDevDebugKotlin` all clean. **Not verified**: no real-device pass, and "Change
email" has no backend behind it yet (tracked as a gap, not implemented as part of this change).

## 34. Real Database Migrations (Flyway), Replacing `SchemaUtils.createMissingTablesAndColumns`

**Problem**: `DatabaseFactory.init()` called Exposed's `SchemaUtils.createMissingTablesAndColumns(...)`
against `Tables.kt` on every boot -- convenient (a schema change was just a Kotlin edit, nothing else),
but it's a deprecated function precisely because of the risk it carries: no record of what ran or when,
no rollback, and "might lead to unpredictable state in the database if a failure occurs at any point"
(the function's own deprecation message, which points at `MigrationUtils.statementsRequiredForDatabaseMigration()`
+ a real migration tool as the replacement -- see `exposed-jdbc:1.4.0`'s `SchemaUtils.kt`). It also simply
can't do a drop or rename -- `Application.kt`'s `age_groups.birth_year → start_year/end_year` cleanup
needed a hand-written, guarded `exec()` block instead (see below).

**Adopted Flyway**, already present in the version catalog and `server/clubs/build.gradle.kts`
(`flyway-core` + `flyway-database-postgresql`, both unused until now) -- no new dependency needed, just
wiring it up:

- **`server/clubs/src/main/resources/db/migration/V1__baseline.sql`** -- the schema as it stood right before
  this change, for every one of the 17 tables. Not hand-transcribed from `Tables.kt` (too easy to get a
  type/default/nullability subtly wrong): generated by pointing the *existing* boot path
  (`SchemaUtils.createMissingTablesAndColumns`, briefly, one last time) at a genuinely empty local
  Postgres database, then `pg_dump --schema-only` on the result -- so it's byte-for-byte what the old
  mechanism actually produced, not a manual approximation. Verified by re-applying the file to a second
  empty database and diffing its `pg_dump` output against the original, statement-for-statement
  identical.
- **`DatabaseFactory.init()`** now runs `Flyway.configure().dataSource(dataSource).baselineOnMigrate(true).baselineVersion("1").load().migrate()`
  instead of the `SchemaUtils` call, still on every boot (same place, same "runs automatically, no
  separate deploy step" property as before -- confirmed no CI workflow or README referenced the old
  mechanism, so nothing else needed to change).
- **`baselineOnMigrate(true)` + `baselineVersion("1")` is the crux of adopting this on a live system**:
  every database this project already has (local dev, staging, production) already has the V1 schema,
  just not a `flyway_schema_history` table recording it. On first boot after this change, Flyway sees a
  non-empty, untracked schema and *baselines* it at version 1 -- marks V1 as already applied *without
  executing its SQL* (which would fail outright: `CREATE TABLE clubs` against a database that already has
  a `clubs` table). Only a genuinely empty database (a fresh local Postgres, a fresh CI/test run) actually
  executes `V1__baseline.sql` end-to-end. Every migration numbered above V1 always actually runs,
  everywhere, once written.
- **Verified both paths directly**, not just by reasoning about Flyway's docs: ran the server (`./gradlew
  :server:clubs:run` with `DATABASE_NAME` overridden) against (a) a brand-new empty database -- Flyway created
  `flyway_schema_history`, ran V1 for real, all 17 tables + FKs appeared, history row `version=1,
  description=baseline`; (b) a database pre-loaded with `V1__baseline.sql` directly (simulating an
  existing dev/staging/production database untouched by this change) -- Flyway baselined at version 1
  with no attempt to re-run the CREATE TABLEs, logged `Successfully baselined schema with version: 1`;
  (c) a second boot against that same now-baselined database -- silent, no-op, confirming idempotency
  across restarts, which matters since `init()` runs unconditionally every time the process starts.
- **The `age_groups.birth_year` backfill stays exactly where it was**, as a raw `exec()` right after
  `Flyway...migrate()`, deliberately *not* folded into the migration chain -- it's already guarded and
  idempotent (a no-op once `birth_year` is gone), and there's no way to confirm from this repo alone that
  every real environment has already run it, so leaving it in place is strictly safer than assuming it's
  done and removing it.
- **Going forward, a `Tables.kt` change is not enough by itself** -- unlike the old mechanism, Flyway
  does not diff `Tables.kt` against the live schema; it only runs the SQL files it's given. Every future
  schema change needs a new `V<n>__description.sql` file alongside the `Tables.kt` edit (see
  `PROCESS_FLOWS.md` §12's updated source-of-truth note). `stadium_location` (added to `Tables.kt` in §32,
  *before* this change) is already folded into `V1__baseline.sql` rather than getting its own `V2`, since
  no real environment had gone through the old auto-migrate path with it yet at the time this was written.

**Discovered, not fixed, while investigating this**: on this machine, `localhost:5432` is actually served
by a native Homebrew Postgres (`postgres:1067`, bound to `127.0.0.1`/`::1`), not the `docker-compose.yml`
Postgres container -- a more specific loopback bind wins over Docker's wildcard bind for the same port.
Both have their own separate `squadcall_dev` database. `./gradlew :server:clubs:run` has therefore been talking
to the native instance all along; the Docker container (and its `squadcall_postgres_data` volume) may be
sitting entirely unused. Not touched as part of this change -- worth the developer's own look before
assuming either one is "the" local dev database.

**Verified**: `:server:clubs:test` (unaffected -- no test touches a real database), plus the three live-boot
scenarios above against real local Postgres databases (not just unit tests). **Not verified**: an actual
staging/production boot after this change ships (can't be verified from this repo/session).

## 35. Configurable Club Permissions

**Problem**: every write action's minimum role was a hardcoded constant in its use case (`minAgeGroupRole =
AgeGroupRole.COACH`, etc.) -- fine for a single club, but the developer wants each club's admin/coordinator to
tune *some* of these thresholds themselves (e.g. "let any staff member log match events" vs. "coaches
only" vs. "coordinators only"), while others stay fixed. Design worked out with the developer over several
rounds before implementation: a full audit of every `checkUserPermissionUseCase(...)` call site first (see
`PERMISSION_TEST_MATRIX.md` §1.1/§2 for the underlying model), then the developer sorted the audited list
into three buckets.

**The three buckets, as the developer specified them:**
1. **Configurable** (a club admin/coordinator can change the minimum age-group-staff role, or disable the
   staff path entirely): creating/editing players, assigning players to an age group, creating/editing
   opponents, scheduling/editing/deleting a match, live match operations (kickoff/pause/resume/minute
   correction/call-ups/status), logging match events. Two of these (editing a player, editing an opponent)
   had **no** staff-level path at all before this change -- only `minClubRole = ClubRole.COORDINATOR` --
   inconsistent with their sibling create actions; fixed as part of adding the setting, mirroring
   `CreatePlayersUseCase`'s existing age-group-scoped, cross-club-validated `ageGroupId` pattern exactly
   (`UpdatePlayerRequest`/`UpdateOpponentRequest` both gained the same optional `ageGroupId` field). Three
   of these (scheduling/editing/deleting a match, live match operations, logging events) had **no**
   `minClubRole` floor at all -- a club admin who wasn't personally that team's coach genuinely could not
   schedule a match. Fixed alongside making them configurable: all eight configurable actions now always
   carry a fixed `minClubRole = ClubRole.COORDINATOR` floor underneath whatever the club's staff-level
   setting says, so a coordinator/admin can always act regardless of configuration.
2. **Fixed at COORDINATOR+, not configurable**: editing club details, adding members, changing member
   roles, creating/editing seasons/age groups/teams, adding staff to an age group. These change the club's
   own shape rather than its day-to-day content, and were left alone.
3. **Fixed at COORDINATOR+, explicitly non-configurable by design**: changing the permission settings
   themselves. The developer's own words: *"only coordinator and club admin can change permissions...this
   one is not configurable."* Being allowed to *do* a configurable action never implies being allowed to
   *change* its threshold -- `UpdateClubPermissionsUseCase` always checks `minClubRole = ClubRole.COORDINATOR`
   with no `configurablePermission` involved at all.

Platform admins are untouched by any of this -- `CheckUserPermissionUseCase`'s very first check
(`user.isPlatformAdmin` → "God Mode") already runs before any club-specific policy is even consulted, per
the developer's explicit confirmation that admins "do not suffer permission changes."

**Data model**: `ConfigurablePermission` (8-value enum, one per configurable action above) and
`ClubPermissionSetting(action, minAgeGroupRole: AgeGroupRole?)` in `common` Models.kt -- `minAgeGroupRole = null` is a
real, distinct value meaning "coordinator-only" (the age-group-staff path disabled entirely for that
action), not "no opinion". A new `club_permission_overrides` table (`V2__club_permission_overrides.sql`,
see §34) stores only the **explicit overrides** a club has actually made: **no row for a
(club_id, permission) pair means "use `ConfigurablePermission.defaultMinAgeGroupRole`"** (`STAFF` for live
match operations, `COACH` for the other seven, matching every action's pre-existing hardcoded behavior
exactly, so shipping this changes nothing for a club that never touches the new setting) -- a row only
gets written once a coordinator/admin actually changes something away from default.

**`CheckUserPermissionUseCase` gained one new optional parameter, `configurablePermission`, rather than
each of the 16 affected use cases resolving its own threshold and passing a literal `minAgeGroupRole`**: the
two are mutually exclusive at a call site (pass one or the other). When `configurablePermission` is given,
it fetches the club's override (`ClubPermissionRepository.getOverride`) and uses its `minAgeGroupRole` value
*as-is* --including `null`-- only falling back to the action's default when the override row is
genuinely absent; a bug caught during testing (see below) is a direct consequence of this "row exists but
is null" vs. "row absent" distinction being easy to collapse incorrectly with a careless `?:` chain. This
keeps the blast radius small: 14 of the 16 affected use cases needed only a one-line change to their
existing `checkUserPermissionUseCase(...)` call (swap a literal `minAgeGroupRole =` for
`configurablePermission =`, add `minClubRole = ClubRole.COORDINATOR` to the three that lacked it); only
`CheckUserPermissionUseCase` itself gained a new constructor dependency
(`ClubPermissionRepository`) plus the two genuinely new use cases,
`GetClubPermissionsUseCase`/`UpdateClubPermissionsUseCase` (`GET`/`PATCH /v1/clubs/{clubId}/permissions`,
the latter always replacing the club's full override set rather than a per-action patch, since the client
always submits the whole 8-action form).

**A real bug found via a real test failure, not caught by review**: the first pass at bulk-updating the ~40
affected test files' `CheckUserPermissionUseCase(...)` constructor calls gave the new
`ClubPermissionRepository` dependency a relaxed mock (`mockk<ClubPermissionRepository>(relaxed = true)`)
with no explicit stub, reasoning that an unstubbed call would just be irrelevant noise for tests not
exercising the new parameter. It wasn't: MockK's relaxer, needing to return *something* for the nullable
`ClubPermissionSetting?` return type, synthesized a **non-null** object instead of returning `null` --
which this use case's logic treats as a real override, not "no override" -- and one test
(`DeleteMatchUseCaseTest.ageGroupStaffIsDenied`) started passing a caller it should have denied because
the fabricated object's `minAgeGroupRole` field happened to resolve to a value at or below the caller's actual
role. Fixed by giving every one of those test files an explicit
`init { coEvery { clubPermissionRepository.getOverride(any(), any()) } returns null }` right after the
mock's declaration -- deterministic "no override" behavior instead of relying on relaxed-mock defaults,
which this incident shows are not safe to trust for a nullable-object return type feeding into real
authorization logic.

**Client**: the "Permissions" tab on Edit Club Details (§32's placeholder) now lists all 8 actions, each
with a label/description and a 3-way picker (Any staff / Coach only / Coordinator only), loaded alongside
the club itself and saved as its own independent action -- a separate `PrimaryLoadingButton` at the bottom
of the tab, not the header checkmark (which stays scoped to the Club Details tab only), same "two
unrelated saves on one screen" shape as `AccountScreen`'s profile vs. password split.

**A second real bug, this time only caught by a real device against a real database, not by any test**:
`GetClubPermissionsUseCase` was the one use case in this whole change that didn't wrap its body in
`transactionManager.runInTransaction { ... }` -- every other use case in this codebase does (compare
`GetOpponentsUseCase`/`GetClubMembersUseCase`), including this one's own sibling
`UpdateClubPermissionsUseCase`. The permission check still passed (`CheckUserPermissionUseCase` wraps
itself internally), but the subsequent `clubPermissionRepository.getOverrides(clubId)` call ran with no
active Exposed transaction context and threw, surfacing to the Android app as `GET
/v1/clubs/{clubId}/permissions` → 500 "An internal server error occurred" the first time the Permissions
tab was actually opened on a device against a real Postgres-backed server. `GetClubPermissionsUseCaseTest`
never had a chance to catch this: its `TransactionManager` is a trivial `object : TransactionManager {
override suspend fun <T> runInTransaction(block: suspend () -> T): T = block() }`, and its
`ClubPermissionRepository` is a plain mockk stub -- neither can fail the way a real Exposed query does
outside a real transaction, so a mocked unit test structurally cannot exercise this class of bug. Fixed by
adding the missing `transactionManager` dependency and wrapping the body, exactly like every sibling use
case already does; the discipline this reinforces is that transaction-boundary correctness is something
only a real device/DB pass (or an integration test against a real database, which this project doesn't
have) can actually verify -- not something to assume from a passing mocked test suite.

**Verified**: `:server:clubs:test` (full suite, including new `CheckUserPermissionUseCaseTest` cases for the
configurable-permission resolution -- default fallback, explicit override, coordinator-only override
correctly denying a coach who'd otherwise pass, coordinator bypass never even querying the repository --
plus new `UpdatePlayerUseCaseTest`/`UpdateOpponentUseCaseTest`/`GetClubPermissionsUseCaseTest`/
`UpdateClubPermissionsUseCaseTest`, previously untested use cases), `:app:shared:compileKotlinJvm`,
`:app:androidApp:compileDevDebugKotlin` all clean, plus three live-boot smoke tests against real local
Postgres databases (fresh DB migrates cleanly; Koin resolves all 84 definitions with no missing
dependency). **Not verified**: the Permissions tab UI itself end-to-end on a real device (the 500 above
was caught reaching it from a real device, but not re-confirmed working after the fix within this
session).

**Reshuffled taxonomy: `LOG_MATCH_EVENT` retired, `MANAGE_CALL_UPS` split out.** After the feature shipped,
the developer flagged that "Manage live matches" and "Register match events" looked like the same
permission in practice, and asked why call-ups weren't configurable at all. Working through it together
surfaced the real distinction the original 8-bucket list had missed: it isn't "live match ops" vs. "event
logging" -- it's **pre-match** vs. **live**. Pre-match covers scheduling the fixture (`MANAGE_MATCH`,
unchanged) and building the squad list for it (`MANAGE_CALL_UPS`, newly split out of what used to be
lumped under live-match ops); everything from kickoff onward -- starting XI, pause/resume, clock
correction, status changes, and logging goals/cards/substitutions -- is one continuous moment with
typically one person operating all of it, so it stays a single setting, `MANAGE_LIVE_MATCH`, which now
also absorbs what `LOG_MATCH_EVENT` used to gate (a substitution was already, mechanically, just another
`MatchEvent` row via `AddMatchEventUseCase`/`DeleteMatchEventUseCase` -- there was never a separate
substitution endpoint, so merging its permission with live-match ops changes no code path, only the
authorization threshold). The developer's own words on the default tiers: *"the default of manage live
match is staff, but the manage call-ups defaults to coach"* -- call-ups, being a pre-match, less
time-pressured action, gets the stricter coach-only-by-default treatment that six of the eight buckets
already had, while live match ops keeps the staff-permissive default from §19 (match-day operations opened
to staff so a parent-coach isn't blocked mid-game waiting on the one person with coach rank).

`ConfigurablePermission` is still an 8-value enum (`CREATE_PLAYERS`, `EDIT_PLAYER`,
`ASSIGN_PLAYERS_TO_AGE_GROUP`, `CREATE_OPPONENT`, `EDIT_OPPONENT`, `MANAGE_MATCH`, `MANAGE_CALL_UPS`,
`MANAGE_LIVE_MATCH`) -- one value removed (`LOG_MATCH_EVENT`), one added (`MANAGE_CALL_UPS`), net count
unchanged. `defaultMinAgeGroupRole`'s logic didn't need to change at all (`STAFF` for `MANAGE_LIVE_MATCH`,
`COACH` for everything else) since `MANAGE_CALL_UPS` falls into the same "everything else" bucket that
already defaulted to `COACH`. Three use cases moved to the new enum values: `ManageCallUpsUseCase` now
passes `configurablePermission = MANAGE_CALL_UPS` (was `MANAGE_LIVE_MATCH`), `AddMatchEventUseCase` and
`DeleteMatchEventUseCase` now pass `MANAGE_LIVE_MATCH` (was `LOG_MATCH_EVENT`). Since no club had ever
overridden the old `LOG_MATCH_EVENT`/live-match settings away from their defaults yet (feature still
pre-release at this point), there was no override-migration concern -- a club's stored
`club_permission_overrides` rows key on the enum's serialized name, so this is only safe because the
renamed/removed value had zero rows in production; a later rename of a *live* configurable permission
would need an actual data migration, not just an enum edit.

Test impact: `ManageCallUpsUseCaseTest`'s STAFF-caller case flipped from a happy-path assertion to a
`ForbiddenException` assertion (`ageGroupStaffIsDeniedByDefault`), since STAFF no longer clears the new
COACH-level default bar for call-ups; the COACH-caller case needed no change. `AddMatchEventUseCaseTest`/
`DeleteMatchEventUseCaseTest` needed no changes at all -- both only ever exercised a COACH-level caller
succeeding, and moving to the more permissive `MANAGE_LIVE_MATCH` default (STAFF) doesn't break a COACH
still succeeding.


**Leaving a space** (2026-11-14, the coach app): `POST /v1/spaces/{id}/leave` with the staff member's password (`LeaveSpaceUseCase`, `ExposedSpaceMembershipRepository`), coach server only. The owner is refused. The space's age group staff rows and its membership go in one transaction. Since Home v2 (2026-12-03) the app no longer calls it (`LeaveSpaceUseCase` and `SpaceRepository.leaveSpace` are gone from `app/coach`): a staff member leaves one age group at a time, below. The endpoint stays for older apps. `PROCESS_FLOWS.md` §13.10.

**Leaving one age group** (2026-12-03, the coach app, Home v2): `POST /v1/age-groups/{ageGroupId}/leave` with `LeaveAgeGroupRequest(currentPassword)` (`LeaveAgeGroupUseCase`, `SpaceMembershipRepository.leaveAgeGroup`), coach server only: 204; 400 for a wrong password (`CurrentPasswordGuard`); 403 for the space's owner and for someone not staff on it; 404 for an unknown age group. A locked age group can be left. Their staff row on it goes, and if it was their last age group in that space their membership of the space (`ClubMembers`) goes in the same transaction. `AgeGroupDetails.canLeaveAgeGroup` (`common`, default false) is set true by the coach server for a staff member who isn't the owner (`canLeaveAgeGroup` in the repository); the shared age group screen shows "Sair deste escalão" behind it, asks for the password in the shared `PasswordConfirmDialog`, then `AppNavigator.popToRoot()` returns to Home, which reloads. **In the clubs app nobody leaves an age group** (the developer, 2026-12-03): the club's admins and coordinators decide who is on each; a clubs user can only leave the club. The clubs server never sets the flag and has no such endpoint. `PROCESS_FLOWS.md` §13.11.

**No space logo** (2026-11-14, the coach app): a space is not a club with a picture, so the coach server refuses logo uploads (`AccessPolicy.requireUploadClubLogo`: the clubs server keeps its owner-or-admin rule, the coach server always refuses) and the space's `logo_url` stays null. Age group crests are the club images the coach app shows.

**Deleting a space** (2026-11-14, the coach app): `POST /v1/spaces/{id}/delete` with the owner's password, the same deletion as the account's (`AccountDeletionRepository.deleteSpace`), owner only (`requireEditClub`). A paid plan doesn't end with it: the store's subscription is cancelled in Google Play. `PROCESS_FLOWS.md` §13.9.

**Deleting an age group or an opponent** (2026-11-09, both apps, `PROCESS_FLOWS.md` §4.4a, §6.4b): a club's coordinators and admins only, fixed for now (`ClubAccessPolicy.requireDeleteAgeGroup` / `requireDeleteOpponent`). **TODO:** configurable permissions for them (a `DELETE_AGE_GROUP` and a `DELETE_OPPONENT`, like `CREATE_TEAM`), when a club asks. On the coach server it's the space's owner (`CoachAccessPolicy`), and deleting an age group also deletes its players in no other age group (`AccessPolicy.deletesLonePlayers`; a club keeps them on its roster). The apps show Delete on Edit age group (pinned, as Edit team's) and Edit opponent (at the end of the form) when the server says so, confirm with what goes with it (teams and games; the coach app's lone players; an opponent's games, played ones too), then go back to the list the details came from. Delete buttons are the shared `DestructiveButton` (Edit team's too).

## 36. Permission-Aware UI: Fixing Stale "canManage" Flags and Adding Real Gating

**Problem, reported after §35 shipped**: the developer noticed two things live-testing the configurable
permissions feature. First, a denied action just showed a generic "something went wrong" error with no
hint that it was a permissions problem. Second -- the concrete example given was the live match
console's "Start game" button -- a user without permission to do something could still *see* the button
for it; only pressing it revealed the denial, via that same unhelpful generic error. The developer then
clarified the scope explicitly: *"what I gave you, was just an example of ui issue regarding
permissions, but the issue also happens on other screens"* -- so this was a full audit, not a
single-button fix.

**Root cause #1, a real correctness bug, not just a missing feature**: `GetMatchDetailsUseCase` computed
its client-facing visibility flags (`canManage`/`canManageMatchDay`) using **hardcoded literal
`minAgeGroupRole` checks** (`minAgeGroupRole = AgeGroupRole.COACH` / `AgeGroupRole.STAFF`) -- left over from before §35
made these actions club-configurable. The real use cases (`ManageCallUpsUseCase`, `AddMatchEventUseCase`,
etc.) all resolve their threshold via `configurablePermission`, which can be overridden per club. So the
two computations could simply disagree: a club that opened call-ups to staff, or restricted live-match
ops to coordinator-only, would show a UI whose buttons no longer matched what the server would actually
allow -- visible-but-denied in one direction, hidden-but-allowed in the other. The same bug, in the same
shape, was found in three more use cases once this pattern was known to look for: `GetAgeGroupDetailsUseCase`
(`AgeGroupDetails.canManage`, one literal check bundling four different actions with three different real
gates), `GetTeamDetailsUseCase` (`TeamDetails.canManage`, gating "Schedule match" with a literal check
instead of `MANAGE_MATCH`), and `GetPlayerUseCase` (`PlayerProfile.canManage`, a plain coordinator-only
check standing in for `EDIT_PLAYER`, which defaults to Coach).

**Fix, applied identically everywhere this pattern was found**: replace every literal `minAgeGroupRole`
probe with a `configurablePermission` probe resolved against the *specific* action it actually gates, and
split one bundled boolean into as many independent flags as there are genuinely distinct gates -- never
let one flag's "yes" imply another's, since a club can now configure them to disagree on purpose.
Concretely:
- `MatchDetails`: `canManage`/`canManageMatchDay` (two flags) → `canManageMatch` / `canManageCallUps` /
  `canManageLiveMatch` (three flags, one per action's real `ConfigurablePermission`).
- `AgeGroupDetails`: one `canManage` → `canManageAgeGroup` (add staff / create team -- both permanently
  coordinator/admin-only, not configurable, so this one stays a plain literal `minClubRole=COORDINATOR`
  check, correctly) / `canManageMatch` (schedule match, `MANAGE_MATCH`) / `canAssignPlayersToAgeGroup`
  (add players, `ASSIGN_PLAYERS_TO_AGE_GROUP`).
- `TeamDetails`: `canManage` → `canManageMatch` (its only gated action, schedule match).
- `PlayerProfile`: `canManage` → `canEditPlayer`, now resolved with `configurablePermission = EDIT_PLAYER`
  against the player's own primary age group (needed for the age-group-staff-role lookup
  `CheckUserPermissionUseCase` requires when a `configurablePermission` is given), matching
  `UpdatePlayerUseCase`'s real gate exactly.

Every client screen consuming one of these flags was updated to the new, more specific name(s) -- this
was mostly a rename at each call site since the screens already *had* per-action visibility gates (the
UI-hiding pattern already existed for these four screens); the bug was that the flag being checked didn't
match the action being gated, not that gating was absent.

**Root cause #2: no gating at all on the live match console.** Unlike the four detail screens above,
`LiveMatchScreen`'s every action (kickoff, log goal/card/assist, substitution, pause/resume clock, set
minute, half-time/full-time, delete event) was rendered unconditionally to any viewer who could open the
screen -- even though `LiveMatchViewModel` already fetches `MatchDetails` (and therefore
`canManageLiveMatch`) for its own purposes, that field was simply never read for UI decisions. This is the
literal "Start game" complaint, but the same gap existed on every other button in that console, since
opening a *live* match (unlike a *scheduled* one) doesn't route through `MatchDetailsScreen`'s own gate at
all -- `MatchDetailsViewModel.load()` redirects straight to the live console for any club member the
moment a match's status is `LIVE`/`HALF_TIME`, permission or not, so a plain viewer legitimately lands
there and needs the screen itself to hide what they can't do. Fixed by threading `details.canManageLiveMatch`
through every action in `LiveConsoleContent`/`PreKickoffContent`: score taps, the pause/resume-clock and
set-minute row, the half-time/full-time button row, and squad-row taps (which open the log-event/
substitution sheet) are hidden outright rather than merely disabled; the events tab's delete ("✕")
affordance is passed as `null` rather than a real callback. (Tapping a substitution's row there changes its minute,
§97, under the same condition; the ✕ still deletes.) A non-manager who lands on the console (e.g.
a plain club member the moment a match goes live) instead sees a static explanatory notice
(`msg_live_match_read_only`) where the action controls would be.

**Root cause #3: even a correctly-denied action gave no signal of *why*.** Every mutating ViewModel's
catch block (in `LiveMatchViewModel`, `MatchDetailsViewModel`, and the create/add/edit ViewModels for
players, staff, teams, matches, and age-group assignments) collapsed `ApiException` and every other
`Exception` into the same one fixed, generic string, discarding the `ApiException.statusCode` entirely --
so a 403 looked identical to a network timeout or a validation failure. Fixed with one small shared
helper, `errorMessage(e, fallback)` in `presentation/ErrorMessages.kt`: if the caught exception is an
`ApiException` with `statusCode == 403`, it always resolves to one fixed, localized
`msg_permission_denied` string ("You don't have permission to do this...") regardless of which action
failed; any other exception falls back to the caller's own existing copy, unchanged. This still follows
`AI_GUIDELINES.md` "No Raw Exception Messages in UI" -- the server's actual `ForbiddenException` message is
never shown, only this one static string -- while finally telling the user *what kind* of failure this
was. Wired into every catch block found doing this across the app (both load-failure and submit-failure
paths), not just the ones the developer happened to hit live-testing.

**Verified**: `:server:clubs:test` (full suite, including three new `GetAgeGroupDetailsUseCaseTest` cases that
directly demonstrate the old bug -- a coach clearing `canManageMatch`/`canAssignPlayersToAgeGroup` but
correctly still failing `canManageAgeGroup`, which the old single-flag design couldn't express), plus
`GetMatchDetailsUseCaseTest`/`GetTeamDetailsUseCaseTest`/`GetPlayerUseCaseTest` updated for the renamed/
split fields), `:app:shared:compileKotlinJvm`, `:app:androidApp:compileDevDebugKotlin` all clean.
**Not verified**: the live match console's read-only notice and hidden controls on a real device (this
round of fixes was verified by compilation + the server's unit suite only, unlike some earlier work in
this file that included live-device passes).

**Follow-up #1**: the same audit found the Club Details screen's bottom-nav "More" menu -- Add season,
Create age group, Create team, Create staff, Add players to club, Edit club details -- rendered every
item unconditionally, with no permission check at all. All six are permanently coordinator/admin-only
(the "Add players to club" entry point never supplies an `ageGroupId`, so `ConfigurablePermission.CREATE_PLAYERS`
resolves to the same coordinator-only outcome here in practice). Fixed by gating all but the plain
"Players" tab-switch behind `ClubDetailsUiState.Idle.canEditClub`, the same flag the screen's own
empty-state cards (`NoSeasonsState`/`NoAgeGroupsState`/`NoTeamsState`/`NoPlayersState`) already used
correctly -- the bug was one missed call site, not a missing flag.

**Follow-up #2**: the developer then asked whether the *Edit Club Details* screen itself (reached via
that menu item) should be restricted to coordinators/admins, not just the menu entry pointing to it.
It wasn't: `EditClubViewModel.load()` called the client's `GetClubUseCase`, which hit the same
`GET /clubs/{clubId}` endpoint `GetClubDetailsUseCase` backs (readable by any `MEMBER`) and then
discarded everything except `.club` -- throwing away the very `canEditClub` boolean that endpoint
already computes. `GetClubPermissionsUseCase` is deliberately open to any member too (its own doc
comment: "changing a setting is the separate, coordinator+-only `UpdateClubPermissionsUseCase`"). So a
non-coordinator who reached this screen any other way than the now-hidden menu item (a direct web deep
link, for instance) would see the fully editable club-details form and the Permissions tab, with only
the eventual Save calls failing. Fixed by having the client's `GetClubUseCase` return the full
`ClubDetailsResponse` (club + `canEditClub`) instead of narrowing it to `.club`, and having
`EditClubViewModel.load()` check `canEditClub` before rendering the form at all -- a non-editor gets the
shared `msg_permission_denied` copy in the screen's existing Error state, never the editable content.
This is the same "the flag the read endpoint already computes was being discarded" root cause as §35's
original bug, just one layer further down the client's own call chain rather than the server's.

## 37. `CREATE_TEAM` Joins the Configurable Permissions

**Problem**: after §35/§36 shipped, the developer asked to see the permissions table again and noticed
"Create Team" wasn't on it -- then reported the concrete symptom: *"I just entered the details of an age
group, and the coach cannot create additional teams to the age group."* Creating a team had been placed
in §35's bucket 2 ("fixed at COORDINATOR+, not configurable") alongside seasons/age groups/members/staff
assignment, on the reasoning that these all change the club's own shape rather than its day-to-day
content. In practice, adding a second team to an age group a coach already runs is exactly the kind of
day-to-day content-management action the other seven configurable permissions cover (creating players,
assigning them to an age group, scheduling a match, and so on) -- the original bucket placement was a
misjudgment, not a deliberate restriction the developer still wanted.

**Fix**: added `ConfigurablePermission.CREATE_TEAM` as a ninth value, defaulting to Coach like every
other "create" action (`defaultMinAgeGroupRole`'s existing `if (MANAGE_LIVE_MATCH) STAFF else COACH` logic
needed no change). `CreateTeamUseCase`/`CreateTeamsUseCase` now pass
`configurablePermission = ConfigurablePermission.CREATE_TEAM, ageGroupId = request.ageGroupId` instead of
a literal `minClubRole = ClubRole.COORDINATOR` with no team-role path at all. This required reordering
each use case's body: the age-group-belongs-to-this-club-and-season validation now runs **before** the
permission check rather than after, since that check trusts the supplied `ageGroupId` to resolve the
caller's age-group-staff role -- doing it in the old order would let a coach of Club A's age group spoof
permission to create a team in Club B, the exact cross-club-spoofing risk `CreatePlayersUseCase` already
guards against the same way.

**Client-side fallout, the same "one bundled flag, several different real gates" shape as §36**:
`AgeGroupDetails.canManageAgeGroup` used to gate both "Add staff" (still permanently coordinator-only)
and "Create team" (now configurable) behind one literal probe. Split into `canAddStaff` (unchanged
literal check) and a new `canCreateTeam` (probes `configurablePermission = CREATE_TEAM` against this
specific age group). `AgeGroupDetailsScreen`'s "Add staff"/"Create team" section headers, empty-state
actions, and overflow-menu items were updated to each read their own correct flag instead of sharing one.
The club-level "Create team" shortcut in `ClubDetailsScreen`'s "More" menu was deliberately left gated on
`canEditClub` (coordinator-only) rather than reworked -- that entry point lets the user pick *which* age
group afterward, inside the Create Teams form, so there's no single age group to probe
`CREATE_TEAM` against in advance; a coach still reaches the now-open path through their own age group's
detail screen, which is the concrete workflow that was reported broken.

**Verified**: `:server:clubs:test` (full suite, including new `CreateTeamUseCaseTest`/`CreateTeamsUseCaseTest`
cases showing an age-group coach now succeeding and an age-group staff member still correctly denied by
default, plus updated `GetAgeGroupDetailsUseCaseTest` cases distinguishing `canAddStaff` from
`canCreateTeam` for a coach), `:app:shared:compileKotlinJvm`, `:app:androidApp:compileDevDebugKotlin` all
clean. **Not verified**: a live device pass showing the "Create team" action actually appear for a real
coach account (verified via the server's unit suite and the client's compiled type-correctness only).

## 38. Session Length and Automatic Refresh-on-401

**Problem**: the developer reported losing their session mid-match -- a live match can easily run past
an hour once warm-up, stoppages, and the post-match wrap-up are counted, and `JwtConfig`'s access token
(`ACCESS_TOKEN_VALIDITY_MS`) was only valid for 1 hour. The client's only refresh path,
`CheckAndRefreshSessionUseCase`, runs once at Splash (app cold start) -- it unconditionally mints a fresh
access token there, but nothing re-runs it later in the session, and there is no interceptor that catches
a 401 mid-request and silently retries with a refreshed token. So a session opened before a match and
still open when the access token expires mid-match has no path back to a valid token short of the user
leaving and relaunching the app.

**Fix (step 1 of 2, this change)**: bumped `ACCESS_TOKEN_VALIDITY_MS` from `1.hours` to `48.hours` --
`JwtConfigTest`'s `accessTokenExpiresOneHourOut` updated (and renamed) to assert the new 48-hour value.
The refresh token (30 days) and its own expiry/rotation logic in `RefreshTokenUseCase` are unchanged.

**Deliberately not done in this change**: automatically refreshing the session when a request comes back
401/`Token is invalid or expired` (`AUTH_001`), instead of only at app start. That's the developer's
explicitly named follow-up -- a Ktor client `Auth`/interceptor-level retry-with-refresh, not a config
constant -- and is out of scope here on purpose; 48 hours is a stopgap that covers the reported case
(a single match) without yet solving the general one (any session left open longer than the access
token's lifetime).

**Branching note**: this shipped through the normal `develop`-first flow, not directly to `main` --
confirmed with the developer after they said "on main branch": `main` was well behind `develop` (last
merge #78 vs. develop's #90+) at the time, and landing a change on `main` first would have put it ahead
of `develop` on this one commit, backwards from how every other change in this project ships (see the
branch-strategy note this repo's memory already carries).

**Verified**: `:server:clubs:test` full suite green, including the updated `JwtConfigTest`. **Not verified**:
a live device pass confirming a session actually survives 48 hours without being force-refreshed by some
other path first (e.g. app reinstall, manual logout).

**Step 2 (this change): automatic refresh-and-retry on a 401, via Ktor's own `Auth`/bearer plugin.** The
48-hour bump only raises how long a session survives *unattended* -- it doesn't fix the underlying gap the
developer named explicitly: *"we need to refresh the session automatically when we receive an
unauthorized."* Before this, the only refresh path was `CheckAndRefreshSessionUseCase`, called exactly
once from `SplashViewModel` at app cold start; nothing re-ran it later, and no code anywhere caught a 401
mid-session and retried.

**Two clients, not one.** Every repository previously shared one Koin-singleton `HttpClient`, including
`AuthRepositoryImpl` (login/register/refresh), and each repository manually read
`sessionRepository.getToken()` and attached `Authorization: Bearer $it` per call site (~60 call sites
across 10 files). Installing Ktor's `Auth` plugin directly on that single client would have made a failed
*login attempt* (bad password) indistinguishable from a *dead session*: both are a 401 with the exact
same server error code, `AUTH_001` (`UnauthorizedException`, thrown both by `LoginUseCase` for bad
credentials and by the JWT `Authentication` plugin's challenge handler for an expired/invalid token --
see `Application.kt`/`SquadcallException.kt`). Reacting to *any* 401 by force-logging-out would have wiped
the Login screen's in-progress error message every time someone mistyped their password. Fixed by
splitting into a `publicHttpClientQualifier`-tagged client (no Auth, used only by `AuthRepositoryImpl`)
and the default, unqualified `HttpClient` (used by every other repository) derived from it via
`.config { }` with `Auth` and a `HttpResponseValidator` layered on top. All ~60 manual
`token?.let { header(...) }` call sites were deleted along with the `SessionRepository` constructor
parameter they existed for (`MatchRepositoryImpl` keeps it -- its two WebSocket methods pass the token as
a URL query param, since browser WebSockets can't set an `Authorization` header, a path the `Auth` plugin
doesn't touch either way).

**The mechanism** (`createAuthenticatedHttpClient` in `AuthenticatedHttpClientFactory.kt`, pulled out of
`Koin.kt` as a standalone function specifically so it's unit-testable without a running Koin container):
`bearer { loadTokens { ... }; refreshTokens { ... }; sendWithoutRequest { true } }` -- `loadTokens`/
`refreshTokens` both read/write `SessionRepository` directly rather than trusting the plugin's own
`oldTokens` cache, since `CheckAndRefreshSessionUseCase` (Splash) refreshes independently through the
*public* client and writes straight to `SessionRepository`, which would otherwise leave the bearer
provider's in-memory cache stale until the next 401 forced it to catch up anyway. `refreshTokens` calls
`POST /auth/refresh` marked via `markAsRefreshTokenRequest()` (exempts just that one request from the
plugin's own auth-header-attaching and infinite-loop-prevention bookkeeping -- it's a member extension
function on the `RefreshTokensParams` receiver, resolved automatically from inside the nested request
builder lambda by Kotlin's two-receiver scoping, no explicit qualification or import needed) and, on any
failure (dead/revoked refresh token, or a network error reaching the endpoint at all), returns `null`
rather than duplicating any logout logic itself. Ktor's plugin then does exactly what was asked --
transparently retries the original failed request once with the new token -- with no code needed from
this app to implement the retry itself.

**"If it returns 401 again, logout"**: a single `HttpResponseValidator { validateResponse { ... } }`,
installed alongside `Auth` on the same client, is the one place that decides a session is truly dead --
`sessionRepository.clearSession()` plus a new `SessionEventBus.emitForceLogout()`. This works precisely
*because* `HttpResponseValidator` only ever observes the fully-resolved response an `execute()` call
returns to its caller -- by the time it runs, Ktor's `Auth` plugin has already exhausted its one
refresh-and-retry attempt internally (confirmed by reading Ktor 3.5.2's actual `Auth.kt`/
`BearerAuthProvider.kt` source, not just its docs -- see below), so any 401 that still reaches the
validator is final, not an intermediate one about to be retried. This also means the validator's
side effect never fires for `AuthRepositoryImpl`'s own calls (login/register/the refresh POST itself,
inasmuch as it goes through the *public* client) -- confirmed by test, see below.

**No prior "force logout from anywhere" existed.** `SplashViewModel`/`AccountViewModel` each fire their
own one-shot `NavigateToLogin` event, but nothing let arbitrary background code (like a 401 discovered
mid-request on some unrelated screen) get the user back to the Login screen. Added
`SessionEventBus` (a bare `MutableSharedFlow<Unit>`, `domain/service/SessionEventBus.kt`), collected for
the app's whole lifetime by a `LaunchedEffect` in `AppNavigation()`'s root composable (injected via
`koinInject()`, this codebase's first use of plain-singleton Compose injection -- everywhere else only
ever injects a ViewModel via `koinViewModel()`), which clears the *entire* back stack
(`popUpTo(navController.graph.id) { inclusive = true }`, not just up to Dashboard/Splash like the two
existing manual paths) and navigates to `Screen.Login`, since a forced logout can happen from literally
any screen in the app.

**Verified with real tests against a real Ktor pipeline, not by inspection alone** -- this codebase had
*zero* networking test infrastructure before this change (no `MockEngine` usage anywhere). Added
`ktor-client-mock` + `kotlinx-coroutines-test` and a new `AuthenticatedHttpClientFactoryTest` exercising
`createAuthenticatedHttpClient` directly against a `MockEngine`, with an in-memory fake
`SessionRepository`: a plain successful request is unaffected; a 401-then-successful-refresh silently
retries and succeeds, with the new tokens persisted; a 401 whose refresh call *also* fails 401s clears
the session and fires `forceLogout`; a 401 that survives even a freshly-refreshed token (Auth doesn't
retry a second time) also fires `forceLogout`; a session with no stored tokens at all sends no
`Authorization` header and any resulting 401 still fires `forceLogout`. Writing these caught two real
mistakes before they shipped, not just confirmed the design on paper:
1. The test's own mock client initially omitted `ContentNegotiation`, so `handleResponse<TokenResponse>()`
   inside `refreshTokens` silently failed to deserialize the mocked refresh response and swallowed the
   exception -- every 401 test failed with "no retry ever attempted" until the test's client was given
   the same plugins the real "public" client has.
2. One test asserted the refreshed access token was still present in `SessionRepository` *after* a retry
   that itself still came back 401 -- wrong: `clearSession()` (fired by the validator, since the final
   response the caller sees is still 401) correctly wipes it again immediately after, so the test's own
   expectation was the bug, not the production code.

Also confirmed empirically (a standalone throwaway Gradle project, not just documentation): Ktor 3.5.2's
`Auth` plugin does **not** require a `WWW-Authenticate` challenge header to trigger a refresh when there
is exactly one configured provider (this app's case) -- `Auth.kt`'s `findProvider` special-cases
`candidateProviders.size == 1` to proceed regardless. This app's server never sends that header on a 401
(`Application.kt`), so this distinction mattered and is exercised by the test with no such header present.

**Not done in this change, on purpose**: reconciling the *two* independent refresh paths (Splash's
`CheckAndRefreshSessionUseCase` via the public client, and this interceptor's own `refreshTokens` via the
authenticated client) into one. Both ultimately read/write the same `SessionRepository`, so they stay
consistent with each other, but each keeps its own reason to exist -- Splash proactively refreshes once
at cold start so the very first authenticated request of a session doesn't need to detour through a 401
first, while this interceptor is the safety net for a session that outlives that single refresh.

**Verified**: `:server:clubs:test`, `:app:shared:jvmTest` (5 new tests, including the two bugs above caught and
fixed), `:app:shared:compileKotlinJvm`/`compileKotlinJs`/`compileKotlinWasmJs`/`compileKotlinIosArm64`,
`:app:androidApp:compileDevDebugKotlin` all clean. **Not verified**: a live device pass watching an actual
session survive a real access-token expiry mid-match without the user noticing.

## 39. Clearing the Bearer Provider's Token Cache on Login/Logout

**Problem**: on staging, the developer logged out and logged back in as a different user, then noticed
the Account screen still showed the *first* user -- every request kept authenticating as whoever had
logged in first, until app data was cleared (a full reinstall-equivalent). This is a regression introduced
by §38's own work, and made much worse by it: §38's `bearer { loadTokens { ... } }` reads from
`SessionRepository` on the *first* request only and then caches whatever it returned, in memory, for the
entire lifetime of the `HttpClient` instance (Ktor's `AuthTokenHolder`, `BearerAuthConfig.cacheTokens =
true` by default) -- confirmed by reading Ktor 3.5.2's own source, not assumed. Neither `LoginUseCase` nor
`LogoutUseCase` told the plugin to forget that cache when they changed `SessionRepository`'s stored
tokens directly, so the plugin kept serving the stale cached `BearerTokens` on every subsequent request
regardless of what `SessionRepository` now held. Before §38, this couldn't happen -- every repository read
`sessionRepository.getToken()` fresh, per call, with no caching layer in between. §38's 48-hour token
bump (from 1 hour) made the bug far more persistent in practice: a stale cached token used to naturally
get evicted by a 401-driven refresh within an hour; now it stays "valid," and wrongly cached, for up to
two days.

**Fix**: call `HttpClient.clearAuthTokens()` (a Ktor top-level extension, `authProviders.forEach {
it.clearToken() }`) at every point outside the plugin's own `refreshTokens { }` callback where
`SessionRepository`'s tokens are deliberately changed:
- `LoginUseCase`, right after `sessionRepository.saveToken/saveRefreshToken` -- otherwise logging in again
  on the same still-running app process (e.g. right after a logout) would keep sending whichever tokens
  were cached from *before* this login.
- `LogoutUseCase`, right after `sessionRepository.clearSession()` -- otherwise the next login's
  `loadTokens()` never even runs, since the plugin thinks it already has a valid cached token.
- `AuthenticatedHttpClientFactory`'s `HttpResponseValidator`, right after the existing
  `sessionRepository.clearSession()` on a final 401 -- defensive, so a forced logout can't leave the same
  stale-cache trap for whichever login happens next.

Both use cases now take `httpClient: HttpClient` as a constructor parameter (the same default,
unqualified/authenticated client every other repository uses); `Koin.kt`'s `LoginUseCase`/`LogoutUseCase`
factory registrations updated to 3-arg `get(), get(), get()`.

**Verified with a real regression test**, not just by inspection: `clearAuthTokensPicksUpADifferentUsersSessionOnTheNextRequest`
in `AuthenticatedHttpClientFactoryTest` drives a request as "user A" (caching user A's token in the real
`Auth` plugin against a `MockEngine`), changes the fake `SessionRepository` to "user B" without going
through `loadTokens()` again, calls `clearAuthTokens()`, then asserts the *next* request attaches user
B's token rather than the stale cached one. Confirmed the test actually exercises the fix and isn't
vacuous by temporarily commenting out the `clearAuthTokens()` call under test (via a throwaway `sed`
edit) -- the test failed as expected (`BUILD FAILED`, wrong `Authorization` header) -- then restoring it
and confirming green again.

**Verified**: `:app:shared:jvmTest` (6 tests, including the new regression test), `:server:clubs:test`,
`:app:shared:compileKotlinJvm`/`compileKotlinJs`/`compileKotlinWasmJs`/`compileKotlinIosArm64`,
`:app:androidApp:compileDevDebugKotlin` all clean. **Not verified**: a live device pass on staging
re-running the exact reported repro (log out, log in as a different user, open Account without clearing
app data).

## 40. Web: Real URLs, Working Back/Forward, and Auth-Gated Deep Links

**Update (2026-10-27, Navigation 3, §11.4):** `bindToBrowserNavigation()` was Navigation 2's; Navigation 3 has no browser binding yet. `AppNavigator.bindToBrowserHistoryIfWeb()` (`webMain/.../WebDeepLinking.web.kt`) is a port of it for the app's back stack: the same addresses (`ScreenRoutes.kt`), the whole stack as each history entry's state, `pushState` for a move inside the app and `replaceState` for the first screen or a restored one. It also opens an address typed while the app is running. `initialDeepLinkRouteOrNull()` and the auth-gated deep link through Splash work as below; the route now reaches `screenFromRoute()` still URI-encoded, and a route that isn't a screen opens My clubs. The shared `webMain` file builds cleanly this time (a clean production js and wasm build), and only the window accessor (`js("window")`) stays per target. The rest of this section describes the Navigation 2 version.

**Problem**: the web target (js/wasmJs) never changed the browser's URL as the user navigated between
screens -- `AppNavigation.kt` uses standard `androidx.navigation.compose` (`NavHost`/`rememberNavController`),
which keeps its back stack purely in memory and never touches `window.location`/History unless explicitly
told to. The whole SPA session was therefore a single browser history entry: the address bar never
changed, the browser's Back button just left the site entirely (nothing for it to pop to), and a copied
link was always just the bare root URL -- useless for sharing a specific screen with someone.

**Fix has two independent halves, both needed** (the developer's own framing of the two follow-up
questions this section answers): making the URL reflect the current screen at all, and making a URL that
*is* shared actually resolve to something once opened cold.

**Half 1 -- URL sync**: `androidx.navigation`'s multiplatform fork ships exactly this capability already,
just opt-in and marked experimental: `NavController.bindToBrowserHistoryIfWeb()` calls
`NavController.bindToBrowserNavigation()` (`@ExperimentalBrowserHistoryApi`, in `navigation-runtime`),
which binds the back stack to `window.history.pushState`/`popstate` in both directions -- app navigation
writes a new URL, and the browser's Back/Forward buttons drive `navController` the other way. Wired up
once, from a `LaunchedEffect(navController)` right where `NavHost` is set up in `AppNavigation()`. A no-op
on every other platform (Android/iOS/Desktop have no address bar to sync) via a small `expect`/`actual`
(`WebDeepLinking.kt`) -- following this module's existing per-target-file convention for anything
browser-specific (`Platform.js.kt`/`Platform.wasmJs.kt` already split the same way, since kotlin-wrappers'
typed DOM bindings aren't published for wasmJs; a shared `webMain` file was tried first but broke Compose
Multiplatform's resource-codegen for the `js` target in a way `--rerun-tasks` fixed once but that isn't
worth depending on -- reverted to per-target `jsMain`/`wasmJsMain` files with a hand-rolled minimal
`external interface` instead of a typed DOM library, mirroring exactly what `navigation-runtime`'s own
(internal, so unusable directly) `BrowserWindow`/`refBrowserWindow` does, `js("window")` included).

**Update**: URLs originally rendered with the fully-qualified `Screen` class name as the path segment (e.g.
`#...Screen.ClubDetails/<clubId>?isRootClub=false`) -- functionally correct (unique per screen+args,
round-trips through `NavController.navigate(route: String)` untouched) but not a clean path, and the
developer didn't want package names showing up in a link they'd share with someone. Fixed without needing
the "reconstruct the library's private argument-filling step" workaround originally assumed necessary:
reading `navigation-common`'s actual source (`RouteBuilder.kt`/`RouteSerializer.kt`) shows the path segment
is just `serializer.descriptor.serialName` -- exactly what a kotlinx.serialization `@SerialName` override
replaces, with no library-side change needed; everything downstream (each non-optional property becomes a
`/{name}` path segment, each optional/default one a `?name={name}` query param) is untouched by this. Every
`Screen` entry (`Screen.kt`) now carries an explicit `@SerialName("club")`/`@SerialName("live-match")`/etc.,
so the same URL now reads `#club/<clubId>?isRootClub=false` instead of
`#...Screen.ClubDetails/<clubId>?isRootClub=false`. These names are load-bearing for already-shared links
going forward, not just cosmetic -- renaming one later is a breaking change to any link a user has already
shared or bookmarked, the same way changing a server API path would be. **Not re-verified live in a
browser** for this follow-up (confirmed by reading the library's route-building source directly instead,
and by the full multi-target build below) -- worth a quick `wasmJsBrowserDevelopmentRun` pass before
relying on the exact rendered shape.

**Half 2 -- deep links are safe by construction, not just functional**: `bindToBrowserNavigation()`'s own
default behavior, if used as-is, would try to navigate straight to whatever the opening URL's fragment
says the *instant* it binds -- before `SplashViewModel`'s session check (a real network call, not just a
local read) has resolved. Tested and confirmed this really does race: a cold-loaded protected route
would render (and fail to load its data, 401) before Login ever got a chance to intercept it. Fixed by
taking control of the *first* URL read away from the library entirely:
`initialDeepLinkRouteOrNull()` reads the URL's `#...` fragment and clears it from the visible URL
**synchronously**, during `AppNavigation`'s first composition (`remember { ... }`, guaranteed to run
before the `LaunchedEffect` that binds the library a moment later) -- so by the time
`bindToBrowserHistoryIfWeb()` runs, there is nothing left in the URL for its own auto-navigate step to
act on. The captured route is instead threaded into `SplashScreen` → `SplashViewModel.setDeepLinkRoute()`,
and only honored (`SplashNavigationEvent.NavigateToDeepLink`) on the **success** branch of the session
check -- an expired or logged-out visitor opening a stale shared link still lands on Login exactly like
normal, the deep link is simply dropped, never bypassing auth. Fixing the underlying URL-sync direction
means the two halves compose correctly: after Login/Dashboard/ClubDetails redirect, this same URL keeps
syncing normally going forward.

**Verified live in a real browser** (`wasmJsBrowserDevelopmentRun`), not just by reasoning about the
library's source: Login → Register → Back correctly returns to Login *within the app* (URL updates each
way, confirmed the browser's Back button no longer exits the site); a fresh tab opened directly to
`#...Screen.Dashboard` with no session correctly and safely resolves to `#...Screen.Login`, never
rendering the protected screen. One test artifact worth recording: repeatedly hash-navigating the *same*
already-open tab produced a confusing stacked `[Login, Dashboard]` result once, which a **fresh tab**
with the identical URL did not reproduce -- session-history/`popstate` replay specific to reusing one tab
across many same-origin hash-only navigations in the test tooling, not a defect in the app's own logic
(confirmed via temporary diagnostic logging showing the hash was correctly read-and-cleared and the
session check correctly returned `false` on the run that nonetheless left the stale tab in that state).

**Not attempted**: a full authenticated deep-link round trip against a live backend (no server was running
for this verification pass -- the unauthenticated safety path was the one that actually needed proving);
resuming a deep link *after* a fresh login rather than dropping it.

## 41. Post-Match Stats and Match Report

Closes Phase 5's last open item, "Historical match statistics (post-match analysis)". Designed with the developer: how the stats are presented is deliberately left for later. This section covers what gets stored and the rules that keep it correct.

**A played match is a permanent record.** Two rules make it safe to store per-player stats instead of recomputing them on every read:
- **No deleting a played match:** a `FINISHED` match can't be deleted (`DeleteMatchUseCase` returns 409). A match that never ended stays deletable, whether it's scheduled (even past its date), cancelled, or live. The developer's rule: *"if the game was ended, it was done. if it was not ended, it can be deleted."*
- **No editing events after full time:** events can only be added or removed one at a time while the match is `LIVE`/`HALF_TIME`. Before this, both use cases accepted events at any status. *Since §70, a finished game's goals and cards can be corrected afterwards through its match record, which rebuilds the snapshot below in the same transaction.*

**Stats are a snapshot, taken once at full time.** `match_player_stats` has one row per called-up player: started, minutes played, goals, assists, own goals, yellow and red cards, plus a nullable 0-10 `rating` (see the match report below).
- **When it's written:** `UpdateMatchStatusUseCase` computes the rows on `→ FINISHED`, in the same transaction as the status change.
- **How it's computed:** by `MatchPlayerStatsCalculator`, which is pure and unit-tested on its own.
- **Why a snapshot:** the inputs only change through the match record (§70), which rebuilds the snapshot as it saves, so it can't go stale. Queries across many matches (season totals and so on) become plain sums, with no replay of event logs per request.

**Minutes played needed two new facts.** Nothing recorded when a half actually ended, so stoppage time was invisible.
- **The new columns:** `matches.first_half_end_minute` (set on `LIVE → HALF_TIME`) and `full_time_minute` (set on `→ FINISHED`).
- **Unit:** both hold the match-clock minute, the same floor(`elapsedMatchSeconds` / 60) unit the live console writes into `MatchEvent.minute`. So pauses and "Set minute" corrections are already accounted for.
- **Finishing from the break:** a match finished straight from the break (no second half) takes its full-time minute from `first_half_end_minute`. Otherwise the break would count as playing time.

**Each event records which half it happened in.** The match clock restarts at the nominal half length for the second half (see §29), so a 46' event can be first-half stoppage time or the second half's first minute.
- **How it works:** `AddMatchEventUseCase` stamps `MatchEvent.period` (`V6`) from the match state when the event is logged: 1 while the first half is live or during the break, 2 once the second half has started. A substitution logged during the break is period 1, so the incoming player is credited with the whole second half.
- **The first version got this wrong, and an end-to-end run caught it:** it compared `createdAt` with `secondHalfStartedAt` instead. That field is the clock's reference point, not the real restart time: resume and "Set minute" shift it. One clock correction after the restart moved it to before the half-time substitution, which was then credited to the second half.
- **Older events:** events logged before `period` existed still fall back to that comparison. It's approximate, but the best available.
- **Why a separate migration:** `period` is in `V6` rather than folded into `V4`. The server test suite's `ApplicationTest` boots against the local `squadcall_dev` database, so `V4` had already been applied there, and editing it would break Flyway's checksum validation.

**An assist is attached to its goal** (added after the first version, at the developer's request). In the live console, logging a goal goes straight to an optional "Who assisted {scorer}?" step: the scorer's teammates on the pitch, then a "No assist" button at the bottom of the sheet. The separate "Assist" action was removed, so assists are only logged through their goal.
- **One request:** `CreateMatchEventRequest.assistPlayerId` carries the assist, and `AddMatchEventUseCase` saves the goal and the ASSIST event in the same transaction. The assist gets the same minute and half as the goal, and points at it through `MatchEvent.relatedEventId` (`V8`).
- **Why one request:** two requests could leave a goal saved without the assist the coach picked.
- **Validation:** the assist must be on one of our goals, by a different player, who was called up.
- **Deleting:** deleting the goal deletes its assist first. The new foreign key uses the default NO ACTION, not RESTRICT, so deleting all of a match's events in one statement still works.
- **Timeline:** shows "Goal · Tomás Bragança (assist Gil Bettencourt)" on one line.
- **Effect on stats:** none. Assists still count per player by event type, linked or not. Assists logged on their own before this stay unlinked and show as their own row.
- **Still separate events:** substitution IN/OUT pairs are still logged as two events and paired by minute for display. Minutes played only needs each player's own events, not the pairing.

**Matches finished before this shipped** have no `full_time_minute` and no stats rows. Nothing is backfilled.

**The match report.** After full time the coach fills in:
- **Our team (free text):** tactic (e.g. "4-4-2"), positive aspects, less positive aspects, aspects to improve, team notes.
- **The opponent (free text):** tactic, strengths, weaknesses, best players, additional information. The opponent's tactic was added after the first version (`V7`, a new migration rather than an edit of `V5`). Like ours, it's shown at display size in the opponent card's header in the read view.
- **Ratings:** 0-10 per called-up player.

Per the developer: no "player of the match", and no attendance.
- **Storage:** the text lives in `match_reports` (one row per match, `V5`). Ratings live on `match_player_stats.rating`, so each player's evaluation sits next to their stats line, and a season query can average ratings without a join. A DB `CHECK` enforces 0-10 as well as the use case.
- **Permissions:** writing uses `MANAGE_MATCH`, the same configurable permission as scheduling and editing the match (Coach by default), rather than a new one. Reading is limited to coordinators and the age group's staff. Unlike the rest of the match, players and parents can't read it, because of the ratings and notes.
- **Drafts:** a report can be saved as a draft (`complete = false`). It shows in the Home tab's "Needs you" section until it's completed. Once completed it stays completed, and stays editable.
- **The Home tab to-do:** the "Needs you" section gets a `MATCH_REPORT_PENDING` row per finished match whose report isn't completed. Tapping it opens the match.
  - **Admins, coordinators and platform admins see everything pending in the club:** every team's pending reports and unsent call-ups. The developer's rule: they "should be alert to everything that is happening and should know what is pending on the club". The first version showed both alerts to coaches only, which hid them from the people meant to oversee everything.
  - **Age-group staff:** see their own age groups' alerts when their role clears the club's permission setting for the work, `MANAGE_MATCH` for reports and `MANAGE_CALL_UPS` for call-ups (both Coach by default). So the to-do follows who can actually act on it, including a club that opens it to staff or restricts it to coordinators. Each setting is read once per request, not per age group.
  - Matches finished before this shipped are excluded (no `full_time_minute`).
  - Completed report ids come from one batched query (`getCompletedMatchIds`), not one lookup per match.
- **Screens:** built from the design canvas (sections 23–27), described below.

**Client screens (design 23–27).**
- **Match report card:** the first card on a finished match's Match Details, whose body switches to WhiteSmoke so the card reads as one. It's driven by `MatchDetails.report` (a `MatchReportSummary`), so there's no second request, and is shown to staff only. It has three states:
  - pending and editable: "Fill in report", or "3 of 12 players rated" once a draft has ratings
  - completed: "View report" and a "Last updated … by …" line
  - read-only: "View report", disabled while pending since there's nothing to read yet
- **Report editor:** `MatchReportScreen` in edit mode. Tabs (Players · Team · Opponent, Players moved first at the developer's request) sit in the dark header, and the Players tab shows an amber count of unrated players.
  - **Why tabs:** the design chose tabs over one long scroll so the pitch-side part, rating players, isn't buried under nine text fields. The Players tab is removed (not greyed) for a match without stats.
  - **Rating:** a compact value button opens a 6×2 grid of 44dp targets (0–10 plus Clear). Picking a value auto-advances to the next unrated player, wrapping around (`nextUnrated`). "Rate next" jumps to the first gap. The design compared this against a chip row, a slider and a stepper.
  - **Order (2026-10-28, at the developer's request):** the Players tab is sorted by **Name** (the default) or **Position** with the call-up's sort chips and order (`ratingOrder`, `playerComparator`, §69), as Rate players and the match record's minutes; the auto-advance and "Rate next" follow it. It used to be the team sheet (shirt number); the read view now only uses that (`teamSheetOrder`) to break ties between equal ratings. The new-report hint card above the list ("Start with the player ratings…", "Rate the first player") was removed; the unrated count with its progress bar and "Rate next" stays.
  - **Saving:** "Save draft" and "Complete report" ("Update report" once completed). Completing asks for confirmation and mentions unrated players only if there are any. Both buttons are disabled until there's something to save.
  - **Leaving with unsaved changes:** back asks "Save your changes?" with Save draft / Discard / Keep editing. This uses `NavigationBackHandler` from `navigationevent-compose` (new dependency), because Compose's `BackHandler` is deprecated.
  - **Failed saves:** a failed save keeps everything on screen, turns the header chip to "Not saved", and shows a Retry snackbar until it succeeds.
- **Read view:** the editor's tabs, Players · Team · Opponent, under the status band (in the header row lying down, before Edit), opening on Players (the developer, 2026-11-05; it was one scroll). There's no unrated count on the tab while reading. Empty fields are left out, and an empty section collapses to one "nothing written" line. The tactic is shown at display size.
  - **Players:** a "Team average" card first: every rated player's rating averaged, two decimals, in the ranking's colour band ("—" with nobody rated). Then the editor's "Sort" chips, Ranking (the default, unrated last) · Position (goalkeeper to striker, as the call-up) · Name, then the players. Each rating is a badge in one of four colour bands (0–4 red, 5–6 amber, 7–8 green, 9–10 deep green, unrated an outlined "—"). The "{rated} of {total} rated" line was dropped (the developer, 2026-11-05).
  - **Editing:** the author gets an Edit action.
- **Landscape:** the editor puts its fields in two columns, shows the full 0–10 row inline (one tap per rating, no grid), and moves the actions into a right rail. The read view keeps its tabs, each at a readable width, centred.
- **States:** a loading skeleton; an error with Retry; and a no-permission screen that drops the match subtitle, so nothing about the match is revealed.
- **Home "Needs you":** pending reports show "Played 27 Sep · 3 days ago". A report older than 7 days gets an amber dot. Three or more collapse into one expandable "{n} match reports to fill" row. Order is call-ups, then reports oldest first, then configuration gaps (grey dot).
- **Localized dates:** `shortDateLabel`/`daysAgoLabel` (`components/DateLabels.kt`) give "27 Sep" / "27 set." and "3 days ago" / "há 3 dias" from string resources. Existing screens still use English month names.
- **Pure logic:** rating bands, the next-unrated jump, read ordering and the rating summary live in `MatchReportLogic.kt`, covered by `MatchReportLogicTest`.

**Landscape layouts:**
- **Match Details (23c):** the report card gets its own fixed left column while the rest scrolls beside it.
- **Home (27d):** Next up and Needs you sit side by side. The design's side navigation rail isn't built: that's the app-wide adaptive-navigation item in §11.5, not part of this feature.
- **Home "Next up" rows** use the shared `MatchRow` (date block, home side over away side with crests), the same row as the Matches tab, instead of their own one-line card. The call-up count pill went with the old card; `ClubHomeNextUp.callUpsTotal` is still sent but no longer shown.

**Aligned against the design's own screenshots.** A first pass built from the canvas markup alone drifted in a few places, fixed after comparing against screenshots of every artboard:
- **Match report card:** document icon with the badge on the right, and a pencil on "Fill in report".
- **Editor:** 56dp square rating buttons, "Optional" placeholders, a narrow tactic field, full-width tab underlines, and header tabs in landscape.
- **Dialogs and toast:** dialogs with equal-width buttons, and a toast with a check.
- **Read view:** the tactic chip in the "Our team" header, dividers between fields, the chip and status line in their own band, and a pencil "Edit".
- **States:** a pulsing skeleton, and real cloud-off and lock icons.
- **Home:** "Needs you" as one card with hairlines and chevrons.

**Checked by rendering, not just compiling.** Every screen and state was rendered headlessly on the JVM with Compose's `ImageComposeScene`, in a throwaway test that isn't committed, and compared image by image with the design. The Home group was expanded by simulating a tap.
- **What it caught:** green buttons were picking up the theme's content colour, which is dark under the dark palette. The label disappeared into the green. They now set white explicitly.

**Not built from the design:** remembering the read-view sort per user (it resets to Ranking on each visit), and autosave (the design lists it as later).

**Verified:**
- **Unit tests:** `:server:clubs:test`, including the new calculator, report and home tests.
- **End to end:** a throwaway test (not committed) ran the real app module on a fresh Postgres database, with `V1`–`V6` applied, through the real HTTP routes. It covered:
  - kickoff, goals, "Set minute" corrections
  - a half-time substitution, second half, full time
  - an event rejected before kickoff and after full time
  - deleting the finished match rejected (409)
  - the Home to-do appearing, staying for a draft, and clearing on completion
  - an out-of-range rating rejected
  - the stored minutes checked per player

**Not verified:** a real match played on a device.

## 42. Match Type

Every match is typified as **Friendly**, **Championship** or **Tournament** (`MatchType`, stored in `matches.match_type`, `V9`).

**Model:**
- `CreateMatchRequest.type` is required, so every new match has one.
- `Match.type` is nullable only because matches scheduled before `V9` have none. There's no backfill: we can't guess the type of a past match.
- Changing only the type through `UpdateMatchRequest.type` isn't a schedule change, so it sends no push.

**UI (designs 28 and 29):**
- **Picking it:** a vertical radio group (`MatchTypeSelector`). Each option is a full-width row with an icon, its name and a one-line description. The design chose this over a segmented row because a new coach can't tell "Championship" from "Tournament" by the name alone, and because long labels in any language only add height.
- **Schedule match:** no default; "Schedule match" stays disabled until a type is picked. Tapping it anyway paints the rows red with "Pick a match type."
- **Match Details:** a chip leads the header status line (muted when the match is cancelled). The Details card has a "Type" row with the icon and name.
  - Older matches with no type show no chip. A manager sees "Not set" with a "Set type" link that opens the edit sheet; everyone else sees "—".
- **Editing:** the type is the first thing in the edit sheet.
  - A finished or cancelled match is a closed record and can't be edited at all, type included. The design proposed still letting a finished match correct its type; the product owner chose to close it entirely.
  - The client hides Edit and "Set type" on those matches. `UpdateMatchUseCase` enforces the rule too, rejecting the update with 409 (`ConflictException`), so it doesn't depend on the client.
- **Match lists (`MatchRow`):** only the exceptions get a small grey tag after the opponent, Friendly and Tournament. Championship is the bulk of a season and stays untagged, as do matches with no type.

**Checked by rendering:** the selector's three states, the header chips and the list tags were rendered headlessly (`ImageComposeScene`, throwaway test, not committed) and compared with the design.

## 43. Season Stats and Season Record

Player Details shows a **Season stats** card with a per-match list (design 30), and Team Details a **Season record** and **Team leaders** cards (design 31). Both are fed by the per-player `match_player_stats` lines from §41.

**Team leaders, revised (2026-10-23, the developer's call):** it was a 2x2 grid of top threes, and with photos it read as confusing. It's now one list under the other, in the order Ranking (the average rating, staff only), Goals, Assists, Time. Each shows the top five (`LEADERS_SHOWN`), and every row has the player's photo or the head-and-shoulders placeholder, so the names line up. The whole table is the Full stats screen (§65), opened from "See full stats" under the list.

**Rows from the server, totals on the client.**
- **Two read endpoints:**
  - `GET /players/{id}/season-stats` returns every season the player was registered in, each with his per-match lines.
  - `GET /teams/{id}/season-record` returns the team's finished matches with scores, plus every player's lines.
- **Shared aggregation:** every number on screen is derived from those rows by pure functions in `common/.../model/SeasonStats.kt`. These cover totals, average rating, W/D/L, form and leaders. Because the server and every client share the same code, they can't disagree.
- **No round trips:** switching the filter (or a player's season) needs no request.
- **Payload size:** the payloads are season-sized (tens of matches), so shipping rows instead of pre-aggregated numbers is cheap.
- **Tests:** `SeasonStatsTest` covers the rules.

**The match-type filter** is All · Official · Tournament · Friendly (`StatsFilter`).
- **Official and Tournament are separate** (per the developer, 2026-10-20). They used to be merged as "Competitive", but clubs read league games and tournaments differently. Official is the Championship type.
- **Labels:** four full labels don't fit across a phone, so unselected segments show their first 5 letters and a "." to say they're cut ("Offic.", "Tourn.", "Frien."; in Portuguese "Ofici.", "Torne.", "Amigá.") and the selected one its full name. Labels of 5 letters or fewer stay whole ("All", "Todos"). The full name is always the segment's content description.
- **Animation:** switching animates the segments' widths (weights from the label lengths), the label (a fade) and the dark background together, over 250 ms.
- **Untyped matches** (older matches, §42) count only under All, signalled by one quiet line under the totals.

**Ratings are staff-only, enforced on the server.**
- **Who sees them:** a rating goes out only if the caller passes the match report's own read gate (coordinators/admins and the match's age-group staff, §41).
- **Which ones:** only ratings of a *completed* report are sent, because a draft's ratings aren't final.
- **What players and parents see:** a payload with every rating null and `canSeeRatings = false`. Their screen puts Minutes where the average rating would be, so nothing hints that ratings exist.

**Leaders:**
- **Top three:** each category shows its top three, and players on zero are left out.
- **Ties:** tied players share a rank (1, 1, 1) and are listed by name.
- **Average rating:** a player needs at least two rated matches to qualify, so a single 9 can't top the table.

**Rating colours** reuse the report's bands (§41, `ratingBand`), banding an average by its rounded value. The canvas mock-up shaded one row differently, but its own notes say "coloured like the report badges".

**Loading and errors:** the stats load separately from the screen's main data, so an error or empty state stays inside the card while the rest of the page still loads.

**Where it deviates from the design:**
- **Season pill on Player Details** (the developer, 2026-10-29): it sits under the "Season stats" heading, not beside it (`StatsHeaderRow(stacked = true)`). Its label (season and age group, "2026/27 · Sub-15 A") is long enough to squash the heading on a phone. Team Details and Opponent details keep it on the right.
- **Season pill on Team Details:** it's a label, not a switcher. A team belongs to one season in our model, so there's no other season of *this* team to switch to.
- **Team Details landscape:** two columns (record + leaders beside the existing lists), not the design's three.
- **Recent events:** the list on Player Details is dropped, as the design proposed. Every match row now carries its goals, assists and cards.

**Team Details tabs (design 32).** Team Details is now Stats · Matches · Members under a fixed header, in the club screen's dark bottom bar. In landscape the bar becomes a left `NavigationRail` and the Next fixture folds into the subtitle.
- **Header:** the Next fixture plus a three-number strip, Upcoming · Played · Players used. Each number switches to its tab.
- **Pool and Staff** left the strip: they belong to the age group, not the team, and "Pool" would contradict the Members tab. They're now a context card at the bottom of the Players tab.
- **Members tab:** (named "Players" in design 32; renamed because it also holds the age-group staff) only the players who played for *this* team. A Sub-15 B-only player never appears on Sub-15 A. It's derived from the season-record rows (`squad()`), so there's no new endpoint. Players called up without coming on sit in a collapsed group.
- **Filter:** shared by Stats and Players. Matches has none, because its rows already carry type tags.
- **Starting tab:** the screen always opens on Matches, the most common reason to open a team. Design 32f remembered the last-used tab, but the developer chose a fixed starting tab. Only the Members sort is remembered on the device, in a small `UiPreferencesRepository` over multiplatform-settings.
- **Scrolling:** each tab keeps its own scroll position, and tapping the active tab scrolls it to the top.
- **Not built from 32:**
  - the Matches tab keeps the existing separate `MatchRow` cards rather than one grouped card
  - the landscape layout has no separate right column for the age-group card
  - a Matches-only error state isn't possible, because the header and Matches share the Team Details call

**Age Group Details tabs (design 33).** Age Group Details is now Stats · Teams · Matches · Members, using the same header, tab bar and landscape rail as Team Details. Both screens share `components/DetailTabs.kt`.
- **Starting tab:** it always opens on Stats. The developer chose this over 33f's "Teams, then last used".
- **Header strip:** Teams · Players · Staff · Upcoming. Each number switches to its tab, with Players and Staff both opening Members.
- **Stats:** two cards.
  - *Results by team*, with a combined age-group line. Each team's last-five squares open that match, as on Team Details.
  - *Minutes across the pool*, in four neutral bands (Lots of time / Some time / A little time / Still to play). Only the two lower bands list names, and tapping a band shows everyone in it.
  - Age-group leaders are left out on purpose: they're a team story, already told on Team Details.
- **Teams:** cards with the season record, players used, the next fixture, and the average rating for staff.
- **Matches:** upcoming and recent results across all teams, with an All teams · A · B filter when there are 2+ teams.
- **Members:** staff, then the pool with search. Each player shows apps · minutes and a chip per team he played for.
- **Data:** one new endpoint (§4.4c) plus `AgeGroupDetails.recentResults`. Team-record building is shared with the team endpoint.
- **Not built from 33**, because the data or flow doesn't exist yet:
  - per-team coaches ("Coach · Sub-15 A", coach names on team cards): staff belong to the age group, not a team
  - pending invites with Resend (the separate invite-visibility roadmap item)
  - the "call up for the next match" shortcut on a minutes band
  - "Remove from age group"
  - a Matches-only error state, because Matches uses the same call as the header

**Appearances.** Every called-up player gets a stats line at full time (§41), including unused substitutes with 0 minutes. An appearance is a start or at least one minute. Before this, a match on the bench counted as an app in the player totals.

**Checked by rendering:** every state was rendered headlessly (`ImageComposeScene`, throwaway test, not committed) and compared with the canvas, in EN/PT at 360dp and in landscape. That pass caught:
- clipped segment labels: the segments now share the width in proportion to their labels, as the design's flex layout does
- leader names that needed to wrap
- dates that wrapped

## 44. Club Settings: Bottom Tabs and the Members List

Club settings (design 34) moves from a top tab row to the same dark bottom bar as Team and Age Group Details (a rail in landscape): **Details · Members · Permissions**, always opening on Details.

**Unsaved edits per tab.**
- **Kept across tabs:** the Details form and the Permissions draft live in the view model, so switching tabs never loses them. A dirty tab shows an amber dot (`DetailTab.dot`).
- **Save stays local:** the ✓ in the header only appears on Details, since it saves nothing else. Permissions keeps its own Save button.
- **Leaving asks once:** back (button or system) with any dirty tab opens one dialog that names what would be lost: club details, permissions, or both.

**One read for the Members tab.**
- **`GET /clubs/{id}/members/overview`** returns members with their club role, contact details, age-group roles and linked players, plus the pending club invites. The tab's search, filter and grouping all run on the client from that one payload.
- **Loads on its own:** a failure stays inside the Members tab while Details and Permissions keep working.
- **Viewer role in the payload:** the client knows whether the viewer is an admin without a second request.

**Role rules, enforced on the server** (`UpdateClubMemberRoleUseCase`).
- **Coordinators** can change roles between Member and Coordinator. The old rule was admin-only for any change.
- **Only admins** can grant or remove Admin, so a coordinator can't promote themselves.
- **At least one admin:** demoting the last admin is a conflict (409). The client also locks the option and explains why.
- **Invites carry a role** (Member or Coordinator), applied when the person registers. Admin can't be invited; it's granted once they've joined.

**Pending invites** can be resent (the same email again) or cancelled (the invite row is deleted). Both are coordinator-gated and scoped to the club's own `CLUB_MEMBER` invites.

**Member details** (design 35) is its own screen, `Screen.ClubMemberDetails(clubId, userId | inviteId)`, opened from a Members row.
- **Same payload as the list:** it reads the members overview and picks out one member or one invite, so the list and the details can't disagree. There's no per-member endpoint.
- **Role locks are a pure function** (`roleLock`, tested in `RoleLockTest`) that mirrors the server rules. A locked option is greyed out, and the amber reason is shown once under the options. When nothing else can be picked, the reason replaces the button.
- **Granting Admin asks first**; other role changes save straight away and show a toast.
- **Demoting yourself** shows "You're now {role}", then returns to Club details, past Club settings, since you may have lost access to it. There's no reload, because a Member can't read the list.
- **Coming back to Club settings** refreshes only the Members list (a `savedStateHandle` flag, plus a message when an invite was cancelled). Club settings now loads once per club, so returning no longer wipes unsaved Details or Permissions edits.
- **Contact:** tapping the email opens mail and tapping the phone opens the dialler, through `LocalUriHandler`. The copy icon uses the text clipboard manager, since `ClipEntry` has no common constructor yet.
- **Remove from club** is a red row at the bottom of Member details, not a ⋮ item, so the screen's one destructive action is easy to find and the confirmation does the protecting.
  - **What goes:** the club membership, and the person's staff roles in all of the club's age groups, across all seasons.
  - **What stays:** their account and their links to players as a parent or guardian. Those don't depend on a club role, so removing someone from the club doesn't remove them as a parent. The confirmation says so.
  - **Rules** (`canRemove` on the client, `RemoveClubMemberUseCase` on the server): never yourself, an admin only by an admin, and never the last admin.
  - **Hard delete:** the membership row is deleted rather than flagged inactive, so the person can simply be invited again.

**Staff link to Member details** wherever they're listed: the age group's Members tab (staff rows) and Team Details' age-group card (staff chips). A link shows only where the page would open: coordinators and above, using `AgeGroupDetails.canAddStaff` and a new `TeamDetails.canViewMembers`. For anyone else the rows and chips stay inert. Player Details only shows a guardian count, not names, so there's nothing to link there yet.

## 45. Live Minutes Played

In 7- and 9-a-side youth football substitutions are unlimited and players come off and back on many times, so the coach's main live job is sharing playing time fairly. The live console (design 36) shows it while the match runs.

**One function for live and stored minutes.**
- **Shared code:** the minutes rules moved from the server's `MatchPlayerStatsCalculator` to `playerMinutes` in `common/.../model/MatchMinutes.kt`. The calculator now calls it at full time, and the live console calls it with the running clock's minute as the end of the current half.
- **No new data:** minutes are derived from the Starting XI and the substitution log, with the clock (pause, corrections and stoppage time included). Nothing is stored live, so a clock correction recalculates every number at once.
- **Same answer everywhere:** what the coach sees at 18' is exactly what the full-time stats store. Tests: `MatchMinutesTest` (live: spells, rolling subs, across half time, red cards, fair share) plus the existing `MatchPlayerStatsCalculatorTest`.

**What "fair" means.**
- **Fair share** = elapsed match minutes × players on the pitch ÷ players called up.
- **Below share** = under 60% of the share, flagged in amber.
- **Not from the start:** nothing is flagged before 5', when shares are meaningless.
- **The bar is the share of the match played so far:** minutes played ÷ match minutes. At 20', a player with 20' is full, one with 10' is half, and one who hasn't played is all grey. (The first version scaled the bar to 1.6× the fair share, so with no bench every bar sat at ~60% all match and looked wrong.)
- **No bench, no share:** with nobody on the bench everyone is always exactly at the share, so the share line, the "below share" flags and the half-time plan are hidden. The minutes and the bars stay. (Since 2026-12-16 the Squad tab shows none of the share, flags or plan, §98; the share still drives the pitch tokens' minutes bar.)
- **Information, not enforcement:** there are no limits or rules, just numbers to help the coach decide.

**Substituting with the numbers in view.**
- Taking a player off lists the bench fewest-minutes-first; bringing one on lists the pitch longest-on-first, so the next fair choice is on top.
- A bench player can only come on, so tapping one goes straight to "who goes off?".
- The current spell ("on for 18'") turns amber past 15' so a tired player stands out (in these pickers; the Squad tab no longer shows spells, §98).

**Clock controls.**
- **Pause:** the small "Pause" link became a 48dp button (56dp in landscape) beside the clock, amber ▶ while paused.
- **Correction:** the "Set minute" link and the hint row under the clock are gone. Tapping the clock opens the correction sheet.
- **No confirmation** on either: both are reversible.

**On the server's clock.** Every match timestamp (kickoff, second half, pause, corrections) is stamped by the server, but the device counted with its own clock, so a phone a few seconds behind the server showed the second half starting at 29:4x. `MatchDetails.serverNow` carries the server's time, the console estimates the offset from the midpoint of each request (`estimateServerClockOffset`), and counts with `now + offset`. The second half therefore always restarts at exactly the half length (30:00 for 30-minute halves), however long the first half ran (`SecondHalfClockTest`). The match lists' live badge (`MatchRow`) counts on the server's clock too: every response carries `X-Server-Time` (`SERVER_TIME_HEADER`, epoch milliseconds, stamped by a server plugin and exposed through CORS for the web app), the app's HTTP client (`trackServerClock`) feeds each into `ServerClock` with the same midpoint estimate, and the badge counts with `ServerClock.now()`. A header rather than a field on each list's response, so every screen with a badge (club Matches, Team and Age Group Games, Home, Opponent details) gets it without a change to its endpoint.

**A pause ends with its half.** A clock left paused at the half-time whistle used to carry into the second half: the new half's clock counted from the old pause instant (before the restart), so it showed under 30:00 and stood still until Resume. Ending the first half, starting the second and full time now all clear `pausedAt`, so the second half runs at once from the half length.

**Action bar.** There's no second interval, so once the second half has started only FULL TIME is shown (HALF TIME was still offered before). At half time only START 2ND HALF.

**Half and full time.**
- **Reloading:** the console reloads the match after HALF TIME and FULL TIME, rather than patching the status locally. Half-time totals need the server's recorded end of the first half, and full time needs the report card.
- **Full time:** the summary shows a minutes table and links to the match report, replacing the old dead "Minutes played" row.

## 46. One- or Two-Half Matches

Some youth fixtures are a single 20/25/30-minute period with no interval. `Match.halves` (1 or 2) records which.

- **Set when scheduling:** Schedule match has a "2 halves · 1 half" control, defaulting to 2 halves.
- **Fixed once play starts:** the edit sheet only offers it before kickoff, and the server returns a 409 for a change after kickoff. Switching the format mid-match would leave the clock, the half-time state and the minutes inconsistent.
- **Stored as a plain integer, not an enum:** that keeps the minutes code simple, since a one-half match is just a match whose second half never starts.
  - Everything built on the halves (the clock, `matchHalves`, the minutes, the stats calculator) already handles a match with no second half, because a match ended from the break works the same way. Nothing else needed changing.
- **No half time:** the live console shows only Full time and labels the clock "MATCH", and the server refuses HALF_TIME for a one-half match.
- **Migration (`V10`):** adds the column, sets every existing match to 2 halves explicitly, then makes 2 the default and the column NOT NULL.

## 47. The Club "More" Panel

The club screen's "More" tab opened a plain dropdown, and Account sat behind a small icon in the header. Both are now one full-screen panel (design 37) that slides in from the right.

**A custom panel, not the Material drawer.** `ModalNavigationDrawer` opens from the start (left) edge and caps its sheet at `DrawerDefaults.MaximumDrawerWidth` (~360dp), so it can't be full screen or come from the right without layout-direction tricks. The panel is a plain overlay:
- **Motion:** `AnimatedVisibility` with `slideInHorizontally` (250ms, decelerating) / `slideOutHorizontally` (200ms, accelerating), and a 35% scrim behind.
- **Closing:** a horizontal `draggable` for swipe-to-close (past 30% of the width or a flick). On release, one offset carries on from the finger at the release velocity (a non-bouncy spring) to fully out, or back to 0, and the scrim fades with it. A swipe-close then skips the `AnimatedVisibility` exit, which would otherwise restart the slide from 0 and look like a jump back. Also `NavigationBackHandler` for system back, and Esc on web/desktop.
- **Platforms:** it behaves the same on Android, iOS, web and desktop.

**Rows by permission, computed on the server.**
- **What's added:** `ClubDetailsResponse` now carries the viewer's club role, their coach/staff age groups this season, and the age groups where a non-coordinator may create teams or add players.
- **How:** these come from the same configurable-permission probes `CreateTeamsUseCase` / `CreatePlayersUseCase` enforce, so the panel only offers what will succeed. A club that makes an action coordinator-only simply removes that row.
- **Coaches:** a coach's action goes through an age-group picker limited to those age groups (skipped with just one), and opens Create Teams (new `initialAgeGroupId`) or Create Players with it.

**Players is its own screen.** It used to be a hidden fifth tab of Club details, so opening it from the panel kept the club's bottom bar underneath. It's now `ClubPlayersScreen` (`Screen.ClubPlayers`), pushed on top with a back arrow and no bottom bar, and with its own view model.
- **Same filters:** season, age group and search, with the same rules (`filterClubPlayers`, tested in `ClubPlayersFilterTest`).
- **Reload on return:** the list reloads when you come back from adding players.

**Account.** The header's account icon is removed; the panel's top block (name, email, role chip, club) opens Account, and the panel has Log out with a confirmation (it clears the whole back stack to Sign in) and Switch club for users in 2+ clubs. Switch club pops back to the existing "My clubs" list rather than pushing a new one, which had left two lists stacked so back from the list landed on the other list. Only a user who started straight in their only club, where the list was popped, gets the list in place of the club screen. `AppConfig.appVersion` (Android fills it from the build) feeds the version line; platforms that don't provide it just omit it.

**"Create" for create actions, "Add" for assigning.** Actions that make something new say "Create" in the panel, the age-group and team ⋮ menus, and their in-tab "+" shortcuts: Create team, and Create match (was "Schedule match"). The Schedule match screen keeps its own title and button. An age group's "Add players" / "Add staff" keep "Add", because they assign existing club players and members rather than creating anyone.

**Screen transitions, app-wide.** Navigation used the NavHost's default cross-fade, so tapping a panel row slid the panel out to the right while the new screen faded in: two motions in opposite directions.
- **The push:** the `NavHost` (now `NavDisplay`, §11.4) does a single horizontal push for every screen. Going forward, the new screen slides in from the right (300ms, `FastOutSlowInEasing`) while the one below drifts a quarter-width left and dims slightly. Back is the exact reverse.
- **The splash is the exception:** leaving the splash screen is a plain fade, deliberately different from the rest of the app.
- **The panel under a push:** a row that opens a screen doesn't animate the panel closed. The new screen slides in over the still-open panel. `moreOpen` is plain `remember` (not saved with the back-stack entry), so coming back shows the club screen with the panel already closed.
- **Rows that don't navigate:** the age-group picker is a dialog over the club screen, so the panel closes (animated) before it shows. Log out keeps its confirmation.
- **No content swap mid-slide:** a screen usually starts in Loading and gets its data while it is still sliding in. Swapping the spinner for the full content composed and laid out the whole loaded tree in one frame, mid-animation, which showed as a hitch.
  - **Fix:** destinations are registered with `screen<T>` (`navigation/NavTransition.kt`), a `composable<T>` wrapper that exposes whether the destination's transition has settled. Screens collect their main UI state with `collectSettledState()`, which holds the value from when the transition started and switches to the latest one when it settles.
  - **Outside a transition:** it is a plain synchronous pass-through, so text fields bound to the state never lag.
  - **Not applied:** Login and Register (form-only, nothing loads on entry).

## 48. Forgot Password

"Forgot password?" on Login was inert, so a user who forgot their password was locked out, and only a database edit could fix it.

**A 6-digit code by email, not a link.** The app runs on Android, iOS, web and desktop, and a reset link would need deep links (app links, universal links, a web route) on each of them. A code typed into the app works the same everywhere, and the mail clients' "copy code" and Android/iOS one-time-code autofill (`ContentType.SmsOtpCode`) make it quick.

**Server** (`RequestPasswordResetUseCase`, `ResetPasswordUseCase`; flows in `PROCESS_FLOWS.md` §2.9 / §2.10):
- **Endpoints:** `POST /auth/password-reset/request` {email} answers 202, or 404 when the email has no active account; and `POST /auth/password-reset/confirm` {email, code, newPassword} answers 204. Both are public, under `/auth`.
- **Storage:** `password_reset_codes` (`V11`), one row per user keyed by `user_id`, so a new request replaces the pending code. Only a BCrypt hash of the code is stored, never the code itself.
- **Limits:**
  - **Expiry:** a code expires after 15 minutes.
  - **Attempts:** it dies after 5 wrong attempts, which gives a 1 in 200,000 chance of guessing a 6-digit code.
  - **Cooldown:** a new code can't be requested within 60 seconds of the last one.
  - **Single use:** a code works only once.
  - **Counting wrong guesses:** the attempt count is committed before the error is thrown, since a throw inside the transaction would roll it back.
- **Unknown emails are reported:** an email with no active account gets a 404, "There's no account with this email", so a typo can be fixed straight away.
  - **Why not hide it:** this was first built to always answer 202, so the endpoint couldn't be used to find out which emails have accounts. It was changed because Register already reveals that ("User with this email already exists"), so hiding it protected nothing and left users waiting for an email that never came.
  - **Cooldown:** a request inside the cooldown still answers 202 and sends nothing; the code already sent is still valid.
  - **On confirm:** every failure (no code, wrong, expired or used-up code) is the same 400 with the same message.
- **On success:** the password hash is replaced, the code is deleted, and every refresh token of the user is deleted (`deleteRefreshTokensForUser`). Any other signed-in device has to sign in again. Access tokens already issued stay valid until they expire, as with logout.
- **Email:** `EmailService.sendPasswordResetCode` is sent after the transaction commits and is best effort, like the other emails (§14).
- **Tests:** `PasswordResetUseCasesTest`.

**Client** (`ForgotPasswordScreen` / `ForgotPasswordViewModel`, route `Screen.ForgotPassword(email)`):
- **Step 1, email:** prefilled with whatever was typed on Login. An unknown email stays on this step with "There's no account with this email". Otherwise the screen moves on with "We've sent a code to ...".
- **Step 2, code and new password:** the code field (digits only), the new password twice, and "Set new password".
  - **Validation:** `resetFormError` checks the form before calling the server; it's tested in `ResetFormTest`.
  - **Under the button:** "Send a new code", counting down the server's 60-second cooldown, and "Use a different email".
  - **Errors:** a 400 shows "This code is wrong or has expired"; anything else shows a generic retry message.
- **On success:** it pops back to Login through the `passwordResetEmail` saved-state key. Login fills in the email, clears the password, and shows "Password changed. Sign in with your new password." It doesn't sign in automatically, so the password manager can offer to save the new password on the normal sign-in.

## 49. Change Email

"Change email" on Account was a static label. It now opens a two-step screen that reuses the Forgot-password approach (§48): a 6-digit code typed into the app, so no deep links are needed on any platform.

**Server** (`RequestEmailChangeUseCase`, `ConfirmEmailChangeUseCase`; flows in `PROCESS_FLOWS.md` §2.11 / §2.12):
- **Request:** `POST /users/me/email/request` {newEmail, currentPassword} answers 202.
  - **Password:** the current password is required, as in Change password (§33), so a stolen access token alone can't move the account to another address. It's checked by `CurrentPasswordGuard` (§50).
  - **Errors:** an invalid address or the current one is a 400, another account's address is a 409, and a wrong password is a 400 (`AUTH_003`).
  - **The code** goes to the new address, which proves it belongs to the user.
- **Confirm:** `POST /users/me/email/confirm` {code, refreshToken} answers 200 with the updated `User`.
  - **Taken meanwhile:** the address is checked again, in case someone registered with it in between (409).
  - **On success:** `users.email` changes, and every refresh token except the caller's own is deleted (`deleteRefreshTokensForUserExcept`), so other devices have to sign in again with the new address. The old address gets a heads-up email (`sendEmailChanged`) in case the change wasn't theirs.
- **Storage:** `email_change_codes` (`V12`), one pending request per user holding the new address and a BCrypt hash of the code. It follows the same rules as Forgot password: 15 minutes, 5 tries (wrong attempts committed before the error), single use, and a one-minute cooldown.
  - **Cooldown:** it applies only to a repeat for the same address; a different address replaces the request immediately.
- **Out of scope:** club invites pending for the new address aren't applied by the change. Those are matched to an account at registration.
- **Tests:** `EmailChangeUseCasesTest`.

**Client** (`ChangeEmailScreen` / `ChangeEmailViewModel`, route `Screen.ChangeEmail(currentEmail)`):
- **Step 1:** the new email plus the current password, then "Send code". It's checked locally first (`changeEmailFormError`, tested in `ChangeEmailFormTest`): a valid address that isn't the current one.
- **Step 2:** the code, then "Confirm new email", plus "Send a new code" (60-second countdown) and "Use a different email".
- **Session:** the confirm request sends this device's refresh token, so this session survives.
- **Back on Account:** it gets the new address through the `emailChanged` saved-state key and shows "Email changed. Sign in with it from now on."
- **Shared fields:** the form pieces shared with Forgot password moved to `components/CodeFormFields.kt` (`FormIntro`, `FormErrorLine`, `FormTextField`).

## 50. Wrong Current Password: An Error, Then Sign-Out on the Third

Change password and Change email ask for the current password. A wrong one used to be a 401. The authenticated client reads any 401 as an expired session: it refreshes, retries, gets 401 again and clears the session. So a single typo signed the user out.

**`CurrentPasswordGuard`** (`domain/service`) now checks the current password for both use cases.
- **Wrong password:** `WrongPasswordException` (`AUTH_003`, **400**). The app shows "Couldn't change your email/password: the current password is incorrect" and the user stays signed in.
- **Counting:** wrong attempts in a row are counted in `users.password_check_failures` (`V13`), and a correct password resets the count. The check runs in its own transaction before the use case's, so the count is committed even though an exception follows.
- **Third wrong attempt:** the count resets, every refresh token of the user is deleted (signed out on every device), and the answer is `TooManyPasswordAttemptsException` (`AUTH_004`, **403**). The app shows a "Signed out" alert (`SignedOutAlert`, which can't be dismissed). OK clears the local session and goes to Sign in.
- **Shared count:** one counter covers Change password and Change email together.
- **Tests:** `CurrentPasswordGuardTest`; `ChangePasswordUseCaseTest` and `EmailChangeUseCasesTest` now expect `WrongPasswordException`.

## 51. Opponents Screens

Picking an opponent on Schedule match was a dropdown of every opponent plus an inline "+ New opponent" name field. With dozens of opponents that list has no search. Design 38 replaces it with an Opponents screen, a Create/Edit opponent form and Opponent details.

**List** (`OpponentsScreen` / `OpponentsViewModel`, route `Screen.Opponents(clubId, select, ageGroupId, selectedOpponentId)`):
- **Two modes, one screen:**
  - **SELECT:** from the Opponent field on Schedule match. Title "Choose opponent" and a check on the current pick. Tapping a row hands its id back through the `opponentPicked` saved-state key and closes the list.
  - **BROWSE:** from More → Opponents (shown to everyone in the club).
- **Search:** pinned under the bar. It filters as you type on name and short name, ignoring case and accents, on the server (§68): the list comes a page at a time.
- **Sections:** sticky letter headers, accents folded, with anything that doesn't start with a letter under "#".
- **Logo:** initials in a neutral grey circle (`OpponentLogo`), never green, which is kept for our own club. Logos can't be uploaded yet.
- **No match counts on rows:** the design has "6 matches" on each row. It's left out because it would mean counting matches for every opponent just to draw the list.
- **Data:** one call, `GET /opponents/list` (`GetOpponentListUseCase`, `PROCESS_FLOWS.md` §6.3), returns the club name, the opponents and `canCreate`. There's no Recent section, unlike the design: it was dropped as a product decision.
- **States:** skeleton rows while loading, "No opponents yet", "No opponents match …", and an error with Retry.
- **Schedule match:** the Opponent field shows the pick with its logo, or "Choose opponent". The inline name field is gone; creating an opponent happens from the list. An opponent picked there that the form doesn't know yet (just created) makes it fetch the opponents again.

**Create** (`OpponentFormScreen` / `OpponentFormViewModel`, route `Screen.CreateOpponent(clubId, ageGroupId, name, select)`):
- **New fields:** stadium name, stadium address, contact email, contact phone and notes, all optional (`V14__opponent_details.sql`). The address will be the location of away matches.
- **Form:** logo, IDENTITY, STADIUM, CONTACT · OPTIONAL and NOTES · OPTIONAL, with the button pinned at the bottom. On a wide screen the sections flow into two columns.
  - **Logo:** "Add logo" is shown disabled with "Logo upload is coming soon." Upload needs the same image storage as the club logo.
  - **Name:** the only required field.
  - **Short name:** uppercased and capped at 5 as it's typed.
  - **Open in Maps:** appears under the address once it's filled.
  - **Keyboard:** Next moves from Name to Phone, and Done on Phone submits. Notes is multi-line.
- **Duplicate names:** a name the club already has, ignoring case, is refused. The form checks it when Name loses focus, against the list it loads for the subtitle. The server checks it again (`ConflictException`, 409), and the form shows the same inline error under Name.
- **Server rules:** `OpponentRules.kt`: a blank name, or a short name over 5 characters, is a 400. Optional fields are trimmed, and blank ones are stored as null. Tested in `CreateOpponentUseCaseTest` and, on the client, `OpponentFormTest`.
- **Where it's opened:**
  - **From picking:** the + in the bar, or "Create “typed text”" when a search finds nothing (the text prefills Name). There's no "+ Create opponent" row in the list, since it would only repeat the +.
  - **After creating while picking:** the app goes straight back to Schedule match, skipping the list, with the new opponent selected and "… created and selected" shown.
  - **From browsing:** it goes back to the list, which reloads.
- **Row line:** list rows and the Schedule match field show the short name and the stadium under the name.

**Details** (`OpponentDetailsScreen` / `OpponentDetailsViewModel`, route `Screen.OpponentDetails(opponentId)`), opened by tapping a row when browsing:
- **Header:** logo, name, the short name as a badge, and "6 matches all-time" (every match against them but the cancelled ones). The design also shows a city, which opponents don't have.
- **Stadium:** the name, the address (or "No address yet") and Directions, which opens a maps search for the address. Left out when neither is set.
- **Head-to-head:** Played · Won · Drawn · Lost, goals for–against and the last five (oldest on the left), for one season across all our teams.
  - **Season:** it opens on the season today falls in, or the latest one. The pill picks among the seasons that have a match against them.
  - **Squares:** the same as Team Details' form. Tapping one opens the match.
  - **Empty:** with no finished match at all, it says so.
- **Matches:** every match against them, newest first, with the standard `MatchRow` (team, kick-off, LIVE, coloured score). Tap to open.
- **Contact and Notes:** only when filled. The email and phone open mail and the dialer.
- **Wide screens:** two columns, with identity, stadium, contact and notes on the left, and head-to-head and matches on the right.
- **Data:** one call, `GET /opponents/{opponentId}` (`GetOpponentDetailsUseCase`, `PROCESS_FLOWS.md` §6.4). It returns the opponent, the matches, the scores of the ones that started, their teams and the club's seasons, so changing season is worked out on the device (`OpponentHeadToHead.kt`, tested in `OpponentHeadToHeadTest`).
  - **Scores:** the new `MatchEventRepository.getScoresByMatches` reads them in one query.
  - **Readable by:** any club member. `canEdit` follows `EDIT_OPPONENT`.

**Edit** (`OpponentEditScreen`, the same `OpponentFormViewModel`; route `Screen.EditOpponent(opponentId)`), opened from the pencil on Opponent details:
- **Who sees the pencil:** only users with `EDIT_OPPONENT`. Everyone else gets no disabled pencil.
- **Form:** the same as Create, prefilled. "Save changes" stays disabled until something changes.
- **Duplicate names:** checked the same way, leaving out the opponent being edited. Changing only the case of its own name is allowed.
- **Server:** `PATCH /opponents/{id}` now takes the new fields too. A null field is left as it is, and a blank optional one is cleared.
  - **What the app sends:** every field as typed, so emptying a field clears it.
  - **Rules:** the same as Create (`OpponentRules.kt`). Tested in `UpdateOpponentUseCaseTest` and `OpponentFormTest`.
- **After saving:** the details reload, and so does the list underneath.

## 52. Training Planning

Phase 8 starts with the plans (design 40): a coach sets the objectives of the season, the month and the week before preparing a session.

**Permission:** `ConfigurablePermission.MANAGE_TRAINING` ("Create and edit training") covers the season, month and week plans and the training sessions. Its default level is coach, like the other "create" actions, and the coordinator can set it to coordinators only or extend it to staff in Club settings → Permissions. Rating players after a session isn't part of it: any coach or staff member of the age group can do that.

**Plans, all levels** (`common/model/TrainingPlans.kt`, `PROCESS_FLOWS.md` §9b):
- **Levels:** one season plan (macrocycle) per age group, one month plan (mesocycle) per calendar month the season touches, and one week plan (microcycle) per Monday–Sunday week overlapping it.
- **Weeks across months:** a week that crosses two months belongs to the month of its Monday.
- **Shape:** every level has a focus, objectives and notes. The season adds phases, and the week adds intensity (Low / Medium / High).
- **Storage:** one `training_plans` table (`V15`), unique per age group, level and period start. Objectives and phases are JSON text: small ordered lists that are only read and written with their plan. Key dates were in the design and dropped (`V20` removes their column).
- **API:** `GET /age-groups/{id}/training-plans` returns every plan of the age group with the season and `canEdit`, and `PUT` saves (upserts) one. The period rules are in `common` (`monthStarts`, `weekStarts`, `isPeriodStart`), so the app and the server agree on which periods exist. Tested in `TrainingPeriodsTest` and `TrainingPlanUseCasesTest`.
- **Visibility:** admins, coordinators and the age group's coaches and staff can read plans. Other club members, players and parents can't.

**Season plan** (`SeasonPlanScreen`, `SeasonPlanEditScreen`, design 40c):
- **Timeline:** the season with its phases as bands sized by length and today as a red line, plus a legend.
- **Below it:** the months with their status (tapping one opens the month plan), then the objectives and phases. Landscape uses three columns.
- **Editor:** objectives and phases (name, start, end, focus). Every date is checked against the season, with the error inline under the field ("Must end by 30 Jun 2027, the end of the season.").
  - **Leaving:** unsaved changes ask before leaving (`PlanEditorFrame`).
  - **Order:** objectives and phases don't reorder; they keep the order they were added. An objective is a multi-line field (it grows as you type); each row has a compact × to remove it.
- **Shared editor:** every level uses `PlanEditViewModel` with a `PlanForm` (`PlanForm.kt`, tested in `PlanFormTest`).

**Month plan** (`MonthPlanScreen`, design 40d):
- **Context strip:** the phase the month falls in and its focus, with the season objectives collapsed under it. In the club's colour, joined to the top bar like an age group's strip (the developer, 2026-11-06; it was dark).
- **Body:** the month's focus, objectives and notes. Empty, it says "{month} has no plan", with "Plan {month}" for those who can edit.
- **Weeks:** "WEEKS · 3 OF 5 PLANNED", each with its range, its focus or "No focus yet", and its status. Tapping one opens the week.
- **Wide screens:** the plan on the left, the weeks on the right.

**Month and week editor** (`PeriodPlanEditScreen`, one editor for both levels):
- **Fields:** Focus (required), notes and objectives. The week adds intensity, which is optional: tapping the selected chip clears it.
- **Prev / Next:** moves to the previous or next period without leaving. Unsaved changes ask first.
- **Copy from:** copies the previous period's focus, objectives, notes and intensity. If something is already typed, it asks before replacing it (design 40i says "fills empty fields only and asks before overwriting"; this asks, then copies everything).
- **Context strip:** the phase for a month, and the month and its focus for a week.

**Week plan** (`WeekPlanScreen`, design 40e):
- **Context strip:** the month the week belongs to and that month's focus, with the week's dates.
- **Body:** the week's focus with its intensity chip ("Medium intensity", amber when high), objectives and notes. Empty, it says "This week has no plan" with "Plan this week".
- **Editor:** the shared month/week editor, with Low / Medium / High.
- **Sessions:** the week's sessions are listed under the plan (tap opens one). "Add one session" starts on today when it's in that week, else on its Monday.

**Training tab** (Age Group Details → Training, between Matches and Members, design 40a/b):
- **Order:** Season plan → This month → This week, each a summary card that opens its own screen.
- **Month and week cards:** they open on today's period, and ‹ › move within the season.
- **Empty cards:** each has its own Plan button, or says who can add it.
- **Data:** the plans load with the age group (`AgeGroupDetailsViewModel.loadPlans`). A 403 hides the cards, because players and parents don't see plans.
- **Below the cards:** the sessions list. The week card also shows that week's sessions as compact lines (day, time, TODAY).

**Home alerts for missing plans** (design 40g):
- **What they say:** `GetClubHomeUseCase` adds `SEASON_PLAN_MISSING`, `MONTH_PLAN_MISSING` and `WEEK_PLAN_MISSING`: "Season 26/27 has no plan · Sub-17", "October has no plan · Sub-17", "Week of 12 Oct has no plan · Sub-15".
- **When:** only for the period we're in. The season counts from its first day, the month from the 1st and the week from Monday. An alert clears once the plan is saved.
- **Who sees them:** admins and coordinators see every age group of the season. Age-group staff see their own age groups, as far as `MANAGE_TRAINING` allows (coach by default).
- **Data:** all the age groups' plans come in one query (`TrainingPlanRepository.getByAgeGroups`).
- **In the app:** each row says since when, turns amber after 7 days, and opens that plan's editor. Tested in `GetClubHomeUseCaseTest`.

**Club country and public holidays** (design 39k, `common/model/PublicHolidays.kt`):
- **Country:** clubs have a country (`clubs.country`, an ISO code, `V16`; Portugal for every existing club). It's set under Where in Club settings.
- **Holidays:** the national ones are computed in code, including those that move with Easter (Good Friday, Easter, Corpus Christi; Easter by the Gregorian algorithm). No library and no external service are involved. Municipal holidays are deliberately ignored.
- **Supported countries:** only Portugal for now. Adding a country means adding its holiday list.
- **Names:** a holiday travels as a key (`Holiday`), and the app shows its localized name.
- **Tests:** `PublicHolidaysTest`.

**Training sessions** (`common/model/TrainingSessions.kt`, `PROCESS_FLOWS.md` §9b.3–9b.5):
- **Storage:** one `training_sessions` row per session (`V17`), unique per age group, date and start time. A cancelled session keeps its row (`cancelled_at`, `cancelled_by`) and its content.
- **Creating in bulk** (`CreateSessionsScreen`, design 39c/d):
  - **Form:** weekly slots (weekdays sharing a start and an end), a period (not bound by the season's dates, which are the association's calendar, since clubs often train into July; the calendar's ‹ › widen to reach any session outside the season), the location (the club's stadium by default) and "Also on public holidays". Nothing is saved for next time.
  - **Preview count:** the button's "Preview N sessions" is worked out on the device with the same `plannedSessions` and holidays the server uses.
  - **Preview step:** the server lists every date by month. It names skipped holidays and flags each existing session at the same date and start time, in red when its exercises or ratings would be deleted.
  - **Creating:** if any replaced session has content, a dialog counts them before anything is created, and the server refuses (409) without that confirmation.
  - **Limits:** at most 400 sessions at once.
- **Training tab:** the sessions follow the plan cards. Upcoming come soonest first and past newest first, using the match row's day block.
  - **Chips:** TODAY, NEXT (only when nothing is today), CANCELLED (struck through), and "Needs ratings" for an ended session not fully rated (staff only).
  - **Who sees them:** players and parents of the age group see sessions; only the ratings are staff-only.
  - **After creating:** Age Group Details shows "{n} sessions created".
- **Tests:** `TrainingSessionUseCasesTest` (server) and `TrainingSessionsTest` (app).

**Session details, add/edit and the calendar** (design 39a/e/f, 40f):
- **Session details** (`SessionDetailsScreen`):
  - **Top:** when and where (Open in Maps) and the status: Upcoming · in n days, Today, Ended or Cancelled.
  - **Staff strip:** the week's focus and intensity with the month's focus. In the club's colour, like the plans' context strip (the developer, 2026-11-06; it was dark). It turns amber with "Plan the week" when the week has no plan.
  - **Then:** the notes.
  - **With `MANAGE_TRAINING`:** the pencil, and ⋮ with Cancel session and Delete, each asking first. A cancelled session shows who cancelled it and when, with Restore, and has no pencil.
  - **After a change:** the Training tab reloads.
- **Add / edit one session** (`SessionEditScreen`):
  - **Fields:** date, start and end, location (the stadium by default) and notes.
  - **Clash:** a session already at that date and start time is flagged inline, since saving replaces it.
  - **Edit:** saves only after a change. From the calendar, "Add one session" starts on the selected day.
- **Calendar:** List / Calendar on the Training tab. The grid is Monday-first, with a dot per session (amber when it needs ratings, grey when cancelled) and holidays' day numbers in amber. Tapping a day lists its sessions.
  - **Choice kept:** the List / Calendar choice is remembered on the device (`UiPreferencesRepository`, `age_group_sessions_view`), as in the design, for every age group alike. The calendar's month and selected day still start from today on each visit.

**Exercises** (design 39f/h, `V18`):
- **Library:** each age group has its own (`training_exercises`). Sessions link to exercises in order (`training_session_exercises`), so editing an exercise changes it in every session that uses it, and the edit screen says so ("Used in 14 sessions").
- **On the session:** each exercise shows its number, name, description and minutes, with the total. With `MANAGE_TRAINING`, while not cancelled, exercises can be added, reordered by dragging each by its handle, as designed (`DragReorderColumn`, `training/DragReorder.kt`: the row follows the finger, the rows it passes make room, and the new order is saved on release; a row takes a neighbour's place once past its middle, `dragTarget`, tested in `DragReorderTest`; screen readers get Move up / Move down actions on the handle) and removed with ×. Removing never touches the library.
- **Add exercises** (`ExerciseLibraryScreen`): the library sorted by most used, with "Used n×", searchable by name, description and format, filtered by tags (§104), and leaving out what the session already has.
  - **Picking:** multi-select, added in the order picked.
  - **New:** opens the exercise designer (§104), which creates the exercise and adds it to the session straight away.
  - **Editing:** the pencil on a row opens the exercise in the designer.
- **Replacing content:** bulk creation's replace warnings now count real exercises.
- **Tests:** `TrainingSessionUseCasesTest` and `ExerciseLibraryTest`.

**Player ratings** (design 39g/i, `V19`):
- **Storage:** `training_ratings` holds one row per session and player, as hundredths (0–1000), so two decimals are exact. Until 2026-10-27 it was tenths with one decimal; `V28` renamed `rating_tenths` to `rating_hundredths` and multiplied the existing ratings by 10, when the developer asked for "7.55" as well as "7.5".
  - **0 means Absent** ("did not take part"), which makes ratings the attendance record. A player who trained gets 0.01–10.00.
  - **Saves are partial:** saving only some players is fine, and sending null clears a rating.
- **Who:** every coach and staff member of the age group, and coordinators, can rate. Players and parents never see ratings, rated counts or averages.
- **When:** ratings open when the session's end time passes (server time). A cancelled session isn't rated.
- **Rate players** (`RatePlayersScreen`, reworked 2026-10-27 at the developer's request): the pool, sorted by **Name** (the default) or **Position** with the call-up's sort chips and order (`playerComparator`, §69). No intro text above the list, and no bottom padding under it: it runs into the pinned bar (`PinnedBottomBar`), which has "12 of 18 rated · 2 absent" above a full-width Save (and, before the session ends, "Ratings open when the session ends"). Under a player's name there's only "Absent" (for 0) or the invalid-input message; a rated or not-yet-rated player shows just the name, centred in the row. The gap from the count to Save is 12dp, the bar's padding under the button. Each box is 76dp wide with its text centred (four characters at most, "7,55"; `FormTextField`'s `textAlign`). The list stays a `LazyColumn` (the developer's call). Moving between boxes makes the keyboard close and reopen on some devices: that's Compose's own behaviour, §11.6. The last box's keyboard action (Done) saves, when Save is enabled. With the keyboard open, the whole screen ends at it (§11.6), so Save stays visible above it and the last players scroll above it too; on a phone lying down Save hides while typing instead, as every pinned bar does (§11.6).
  - **Input:** a text box per player (decimal keyboard; Next moves to the following player). It takes 0 to 10 with up to two decimals, with a dot or a comma ("7.55", "7,55"); 0 means absent and an empty box means not rated. The design's quick 5–9 buttons, − / + and Absent button were dropped for this.
  - **Invalid input:** the box turns red with "Enter 0 to 10, e.g. 7.5" under the name, and Save waits until it's fixed. "7." while typing reads as 7, so the box doesn't flash red mid-number.
  - **Saving:** Save is enabled after any change while every box is valid. Leaving with changes asks first.
- **On the session:** the ratings card (staff) says when ratings open. Once the session has ended it moves to the top with "12 of 18 rated" and Rate players.
- **On the lists:** ended sessions show "Needs ratings" until everyone is rated, then the average (without Absent).
- **Home to-do:** "Training of Thu 8 Oct needs player ratings · Sub-15", with "12 of 18 rated", opens Rate players. It's one row per session, grouped from 3 up like match reports, amber after 7 days.
- **Tests:** `TrainingSessionUseCasesTest`, `GetClubHomeUseCaseTest`, `TrainingPeriodsTest` (hundredths and attendance) and `RatePlayersTest`.

**Training stats** (design 39j), staff only:
- **Definitions:** attendance is the sessions a player was rated above 0 out of the ended, non-cancelled sessions in the period. The average leaves Absent out. Below 75% attendance shows amber.
- **Age Group → Stats:** ~~a TRAINING card under the existing ones, with All season or one month, and sorting by Attendance, Rating or Name~~. Replaced (the developer, 2026-10-24) by "Age group leaders" (§65), which ranks on games and trainings together, with no month filter or sort. `TrainingStatsUseCase.ageGroup` and the `trainingTable` helpers stay, unused by this tab.
- **Player Details:** two tiles under the season stats (attendance with "14 of 16", and the average). They show the season selected above, else the latest.
- **Data:** the age-group endpoint returns raw sessions and ratings, so switching month needs no request. Tested in `TrainingSessionUseCasesTest` and `TrainingStatsTest`.

## 53. Deleting a Team, and Cascading Deletes

Per the developer, 2026-10-20: a team can be deleted from its age group, and all its games go with it.

- **Cascade in the database, not by hand.** `V21__cascade_team_and_match_deletes.sql` switches `matches.team_id` → `teams` and the `match_id` foreign keys of `match_call_ups`, `match_events`, `match_player_stats` and `match_reports` → `matches` to `ON DELETE CASCADE` (mirrored in `Tables.kt` with `ReferenceOption.CASCADE`). Deleting the team row removes the matches and everything under them in one statement, and nothing can be forgotten when a new table hangs off a match later, as long as its foreign key cascades too. `DeleteMatchUseCase` used to clear events and call-ups by hand first (§ "Delete match" above); it now just deletes the match.
- **Checked again** (2026-10-26) on the dev database, every foreign key under `teams`: `matches` and, under each match, `match_call_ups`, `match_events`, `match_lineup_changes` (`V26`, created with `ON DELETE CASCADE`), `match_player_stats` and `match_reports` all cascade. Deleting a real team inside a rolled-back transaction (15 matches, 199 events with 41 linked assists, 131 call-ups, 131 stats lines, 9 reports, 20 line-up changes) left none of them.
- **What references a team.** Only `matches` has a `team_id`. Players and staff belong to the age group, so they stay. `match_events.related_event_id` (assist → goal) keeps `NO ACTION`; all of a match's events go in one cascaded statement, so the check passes (checked against the dev database).
- **Played matches go too.** `DeleteMatchUseCase` refuses a FINISHED match, but deleting the whole team is the deliberate, bigger action, and its matches can't outlive it. The confirmation says how many matches will go (`TeamDetails.matchCount`) and that played ones are included.
- **Who:** the same gate as creating a team (`ConfigurablePermission.CREATE_TEAM` in the age group's context, coach-tier by default), not Edit team's (coordinator or this team's coach). Whoever can add teams to the age group can remove them. `TeamDetails.canDeleteTeam` is the probe that shows the button.
- **Client:** a red outlined "Delete team" pinned at the bottom of Edit team (`PinnedBottomBar`, no hint under it), with a confirmation naming the team that says first that it can't be undone, then that the team's games (by count) go with all their stats, played ones included, and that the players stay. After deleting, Edit team and Team Details close (`popBackStack<Screen.TeamDetails>(inclusive = true)`) and the age group below reloads and passes the refresh down. Open Matches tabs drop the deleted matches through the club bus (`ClubMatchesUpdate.deletedMatchId`, one per match, sent after the commit).
- **Tests:** `DeleteTeamUseCaseTest` (permission, one delete, broadcasts), `GetTeamDetailsUseCaseTest` (`canDeleteTeam`, `matchCount`), `DeleteMatchUseCaseTest` (now a single delete), `EditTeamStateTest`.

## 54. Removing a Player from an Age Group, and Disabling a Player

Per the developer, 2026-10-20: players belong to the club and move between age groups, so they can be taken out of one, or out of the club.

- **Out of an age group** (`RemovePlayerFromAgeGroupUseCase`, `DELETE /age-groups/{id}/players/{playerId}`): only the `age_group_players` link goes; the player stays in the club. Behind `ASSIGN_PLAYERS_TO_AGE_GROUP`, the same permission as adding them, so whoever can add a player can take them out. Client: a compact ✕ on each pool row of Age Group Details → Members, behind a confirmation that says they stay in the club.
- **Out of the club** (`DisablePlayerUseCase`, `POST /players/{id}/disable`): the player is disabled (`players.active = false`, a column that already existed) and dropped from the call-ups of matches that haven't started; nothing is deleted and they **stay in their age groups**. (A first version also took them out of every pool; the developer reverted that, 2026-10-21: a disabled player just shows as disabled.) Behind the club-level `MANAGE_PLAYER_STATUS` permission (§55): admins and coordinators by default, never an age group's coach. The club's Players screen keeps the row, faded with a "Disabled" tag and sorted last, and offers no ✕ on it; Age Group Details → Members moves them to their own "Disabled · N" section under the active pool (a red block icon, a line explaining they can't be called up and where to reactivate them, rows faded with a red "Disabled" chip); the pool heading counts only the active players. A grey tag alone was too easy to miss (developer, 2026-10-21). While disabled they can't be called up: the match's call-up editor leaves them out and `ManageCallUpsUseCase` refuses to add them (one already in a call-up can stay). They also aren't eligible for, and can't be added to, another pool.
- **Reactivating** (`ReactivatePlayerUseCase`, `POST /players/{id}/reactivate`): a disabled row on the Players screen offers "Reactivate" (same gate, `MANAGE_PLAYER_STATUS`), which sets `active = true` again. They never left their pools, so they're straight back in their age groups; the upcoming call-ups they were dropped from aren't restored. No confirmation.
- **History stays.** Matches keep their call-ups, events and stats lines, so a match a removed player played still shows them. What changes is the **season stats**, which are built from the age group's current pool: `buildTeamSeasonRecord` now keeps only pool players' lines, so the player leaves the team's leaders and squad (team results and goals, read from the matches, don't change), and the pool-minutes card and training stats already read the pool. The player's own Player Details still shows their stats.
- **Upcoming call-ups.** Out of the pool (or disabled), they can't play the next matches, so they're dropped from the call-ups of its SCHEDULED matches (`dropFromUpcomingCallUps`); started and finished matches keep theirs.
- **Tests:** `RemoveAndDisablePlayerUseCasesTest` (including reactivating), `GetTeamSeasonRecordUseCaseTest` (a player out of the pool), `ManageCallUpsUseCaseTest` (a disabled player can't be newly called up), `ClubPlayersFilterTest` (disabled listed last, still in their pool; reactivated back among the active).

## 55. Club-Level Configurable Permissions: Who Disables and Reactivates Players

Per the developer, 2026-10-20: disabling and reactivating a player should be a permission of its own, so an admin can stop coordinators doing it.

- **New action:** `ConfigurablePermission.MANAGE_PLAYER_STATUS` gates both `DisablePlayerUseCase` and `ReactivatePlayerUseCase`. It shows in Club settings → Permissions as "Disable and reactivate players".
- **Club-level, not age-group:** every other configurable action sets a minimum *age-group* role (Staff, Coach, or coordinators only), with coordinators and admins always allowed. That can't express "not coordinators". This action acts on the whole club, so its threshold is a minimum *club* role: **Admins and coordinators** (`COORDINATOR`, the default, which keeps the old behaviour) or **Admins only** (`CLUB_ADMIN`). `ConfigurablePermission.isClubLevel` marks it, and `ClubPermissionSetting` gained `minClubRole` (null on age-group actions; `min_club_role` column, `V22__club_level_permissions.sql`). No age-group role ever passes it.
- **Check:** `CheckUserPermissionUseCase` handles a club-level action first: the override's `minClubRole`, else `COORDINATOR`, replaces the caller's `minClubRole`; a platform admin still passes. `GetClubDetailsUseCase` probes it as `canManagePlayerStatus`, which the Players screen uses for the ✕ and "Reactivate" (instead of `canEditClub`).
- **Only an admin changes it.** Changing the settings stays coordinator-or-above (§35), but if a coordinator could change this one they could hand themselves back what the admin took away. So `UpdateClubPermissionsUseCase` requires `CLUB_ADMIN` when a club-level action's value changes. A coordinator can still save the rest of the form; a request that leaves the action out keeps its current value (an app that predates it can't reset it to the default). The Permissions tab shows it read-only to a coordinator, with "Only a club admin can change this".
- **Validation:** a club-level setting must carry `COORDINATOR` or `CLUB_ADMIN` and no `minAgeGroupRole`; an age-group setting must carry no `minClubRole`.
- **Tests:** `CheckUserPermissionUseCaseTest` (default, admins only, a coach never), `UpdateClubPermissionsUseCaseTest` (only an admin changes it, a coordinator can't undo it, kept when left out, validation), `GetClubPermissionsUseCaseTest` (default), `GetClubDetailsUseCaseTest` (`canManagePlayerStatus`), `RemoveAndDisablePlayerUseCasesTest` (admins only blocks a coordinator from both).

## 56. Push Notifications: What Tapping One Opens

Per the developer, 2026-10-22: a match notification opens the match, an age group one opens the age group, and so on. Before this, a tapped push only opened the app wherever it was.

- **Contract.** `PushLink(clubId, ageGroupId?, teamId?, matchId?)` lives in `:common`, so the server and the app share `toData()` / `fromData()`. It travels as the FCM message's `data`, with keys prefixed `squadcall…`. `clubId` is always set, and the most specific other id decides the target. `PushNotificationService` takes a `link` on every send.
- **What each push opens.**

  | Push | Opens |
  |---|---|
  | Match scheduled, rescheduled, cancelled; kickoff, goal, half-time, second half, full-time | Match details (`PushLink.match`). The live console is one tap from there, and a cancelled match still exists, with its status. |
  | Added as age-group staff | the age group |
  | One team created | that team |
  | Several teams created at once | their age group |
  | Added to a club | the club |
- **Back stack.** `pushLinkBackStack` rebuilds the stack so Back works and the target is shown inside its club: My clubs → club → target, or club (as root) → target for a single-club user, the same root Splash would pick. A push for a club other than a single-club user's club gets My clubs underneath (for example, they've just been added to a second club).
- **Delivery to the app (Android).**
  - The server sends **data only** (`PushMessage`, below), so `SquadcallMessagingService` always builds the notification, open or not, and copies the data into its intent. (Until 2026-10-25 it was a notification message that Android drew itself in the background, which can't group a match's pushes.) Each notification uses its own `PendingIntent` request code, so two don't share extras.
  - `MainActivity` (now `singleTop`) reads the link in `onCreate` (not after a rotation) and `onNewIntent`, removes the extras, and posts it to `PushLinkInbox`.
- **When it's opened.**
  - On a cold start, Splash takes the link once the session is confirmed and emits `NavigateToBackStack`.
  - With the app running, `AppNavigation` watches the inbox together with the current destination and opens the link once the destination isn't Splash or a sign-in screen.
  - A signed-out user's link waits in the inbox and opens right after Login.
  - A push without a club id (one sent from the Firebase console, or from an older server) opens the app as before.
- **Not covered.** Nothing is on the stores and there's no production yet, so the minimums matter for the Firebase staging builds only. A staging build made before this change sends no headers, so it can't be forced; only builds from this change on are checked. The iOS App Store page and the iOS minimum wait for the iOS release.
- **Tests:** `PushLinkTest` (round trip, keys, missing club) and the use case tests check each push's link (`NotifyMatchEventUseCaseTest`, `CreateTeamUseCaseTest`, `CreateTeamsUseCaseTest`, `AddStaffToAgeGroupUseCaseTest`). On the app side, `PushLinksTest` covers the back stack per kind, the single-club root, a push for another club, and the inbox handing a link out once.

## 57. Logos, Photos and Image Storage

Per the developer, 2026-10-21: club logos first (opponents later), stored on Railway so everything stays in one place. Opponent logos, players' photos and users' own photos followed on 2026-10-23.

- **Storage:** an `ImageStorage` interface with three implementations. `S3ImageStorage` talks to a **Railway Storage Bucket** (S3-compatible, private, free egress) through the AWS SDK v2 with the JDK's HTTP client (the Apache and Netty clients are excluded). `LocalImageStorage` keeps files under `server/clubs/uploads/` (gitignored) in dev. `UnavailableImageStorage` is used in production without a bucket, and uploads are refused: a Railway container's disk is wiped on every deploy, so silently writing there would lose logos.
- **Configuration:** `STORAGE_BUCKET`, `STORAGE_ENDPOINT` (default `https://storage.railway.app`), `STORAGE_REGION` (default `auto`), `STORAGE_ACCESS_KEY_ID`, `STORAGE_SECRET_ACCESS_KEY`. On Railway they're mapped from the bucket's reference variables (`${{Bucket.BUCKET}}` and so on). One bucket per environment, like the databases.
- **Paths:** storage key `clubs/{clubId}/logo/{imageId}.png`; the same path under the API is what `clubs.logo_url` holds (no migration: the column already existed). Grouped by club so later images (player photos, opponent logos) get their own folders.
- **Replacing:** each upload gets a **new image id**, so a path never changes content and apps can cache an image for good (`Cache-Control: immutable`), with no stale logo after a change. The **old file is deleted before the new one is stored** (developer's call), so storage doesn't grow. The image is validated and resized first, so a bad file never costs the current logo. If storing the new one fails, `logo_url` is cleared rather than left pointing at a deleted file.
- **Processing** (`LogoImage`): PNG or JPEG only, at most 5 MB, at most 6000×6000 (read from the header before decoding). Fitted into 512×512 without enlarging, centred on a transparent square, saved as PNG so transparent crests stay transparent. Step-by-step halving keeps large photos smooth.
- **Serving:** private bucket, so the server serves images itself (`GET /clubs/{clubId}/logo/{imageId}.png`) to whoever can see the club, and only the current id. `UpdateClubRequest.logoUrl` is now ignored, so a client can't point a club at an arbitrary URL.
- **Who:** coordinators and admins, the same gate as editing the club's details.
- **Client:** FileKit opens the platform picker (Android photo picker, iOS PHPicker, a file dialog on web/desktop); Coil 3 loads images through the app's authenticated Ktor client, set as Coil's singleton loader in `App()`. `ClubLogo` shows the logo or the initials (also on a load error). Club settings → Details: "Add logo" / "Change logo" and "Remove", saved straight away (not with the ✓), with a 5 MB check before sending. My clubs shows the logo too.
- **Opponent logos.** The same storage, processing, replacing and serving rules: `LogoPaths` builds both kinds of path (`ClubLogos`, `OpponentLogos`), and the key is `opponents/{opponentId}/logo/{imageId}.png`.
- **Age group crests** (2026-11-09, the coach app: an age group is named after the club it plays for, "Povoense - Sub 11", and shows its crest). `age_groups.logo_url`, nullable (clubs migration V35, coach V11; unused by the clubs app), the same rules as an opponent's logo under `age-groups/{ageGroupId}/logo/{imageId}.png` (`AgeGroupLogos`, `AgeGroupLogoUseCases`): `PUT`/`DELETE /v1/age-groups/{id}/logo` by whoever may edit the age group, `GET …/logo/{file}` by whoever can see its club or space. Deleting a coach's account deletes its space's crests too.
- **The crest is our side in the coach app** (the developer, 2026-12-03: the coach app had no picture for our team). A coach's space is no team, so wherever a game shows our side (the match lists of Age group and Team details, Match details and its result card, the live scoreboard, its team sheet and full-time summary, Opponent details' games) the coach app draws the age group's crest; the clubs app keeps the club's logo. The client picks it (`ourSideLogoUrl`, by `AppFeatures.spaces`, §72): `MatchDetails`, `AgeGroupDetails` and `TeamDetails` already carry the age group, and Opponent details, whose games come from several age groups, gets `OpponentDetails.ageGroupLogoUrls` (age group id → crest, only those with one; both servers fill it). Without a crest our side shows initials, never the space's logo. A crest's image is public for notifications like an opponent's logo (`GET /v1/public/age-groups/{id}/logo/{imageId}.png`, current id only, `GetPublicAgeGroupLogoUseCase`, `PublicImageLinks.ageGroupLogo`), and the push service looks up our side's picture from the whole `PushLink` (`teamLogoUrl`): the clubs server answers with the club's logo, the coach server with the crest of the link's age group, found through its team or match when the link doesn't name it, else the space's logo (`CoachPushTeamLogo`).
- **Changing the crest after the wizard** (2026-12-03): Edit age group shows it at the top in the coach app (`showsCrest`: `spaces` and `photos`), with Change and Remove (`LogoPickerHeader` and `LogoDraft`, shared with the opponent form; `ClubCrest` moved to the shared components), saved with the form through the same `PUT`/`DELETE /v1/age-groups/{id}/logo`. A crest-only change sends no `PATCH`. If the fields save but the crest doesn't, the screen stays open saying so, and Save tries only the crest again. Each age group's crest is its own: changing one leaves the other age groups of the same club as they are (the wizard gives each its own copy).
  - **Who:** the same gate as editing the opponent (`EDIT_OPPONENT`, plus `?ageGroupId=` for that age group's coaches, as when creating one from Schedule match). Served to anyone who can see the club.
  - **Ignored URLs:** `CreateOpponentRequest.logoUrl` and `UpdateOpponentRequest.logoUrl` are ignored, and saving the other fields never touches `logo_url`, so a form save can't undo an upload.
  - **Saved with the form:** on Create / Edit opponent, unlike Club settings where it's saved straight away. A new opponent doesn't exist until the form is saved, and one rule for both screens is simpler. The fields are saved first, then the logo is uploaded or removed. If the logo fails, the opponent stays saved and the form becomes an edit of it, so trying again only redoes the logo and never creates the opponent twice.
  - **Shown:** `OpponentLogo` shows the logo, or the grey initials, on the Opponents list, Opponent details, Schedule match's opponent row and the form, where a picked image is previewed before it's uploaded.
- **Photos of people** (players, and users' own). The same storage, replacing and serving rules, under `players/{playerId}/photo/` and `users/{userId}/avatar/` (`ImagePaths` builds every kind of path: `ClubLogos`, `OpponentLogos`, `PlayerPhotos`, `UserAvatars`).
  - **Cropped:** `LogoImage.toPhotoPng` cuts the picture to its centred square (at most 512×512, never enlarged), since a face is always shown in a circle and transparent bars would show around it. Logos are still fitted whole.
  - **Who changes a player's photo:** Edit player's gate (`EDIT_PLAYER`, with the player's own age group worked out on the server, as for `PlayerProfile.canEdit`).
  - **Who sees a player's photo:** the club's members, like the profile. Players are usually minors, so not every family in the club, unlike the club logo.
  - **A user's own photo:** only that user changes it (`/users/me/avatar`). Any signed-in user can fetch it, but only the current random id, which is only handed out with the user's details. It's an adult's photo shown next to their name, so it isn't gated club by club: the developer decided (2026-10-26) it's always shown, rather than only to people who share a club with them.
  - **Ignored URLs:** the photo URLs in the player requests are ignored, and saving the player never touches `photo_url`.
  - **Client:** saved straight away, like the club logo, on Account and Edit player (`PhotoChanger`, `PhotoActions`). `PersonPhoto` (cropped to fill the circle, or the initials) is shown on Account, Edit player, Player details and the More panel's account header. The More panel now reloads the account each time it opens, so a new photo shows up.
- **Where they show** (2026-10-23). The rule: an image appears wherever one is set, and a screen without one looks as before, apart from player rows (below).
  - **Logos on matches:** the opponent's logo goes before "vs" on `MatchRow` and Home's next-up card (`ClubHomeNextUp.opponentLogoUrl`). The club's and the opponent's go side by side at the top of Match details, and before each side's name on the live console (`MatchDetails.clubLogoUrl`, on a white disc so any crest reads on the dark console).
  - **Player rows** (developer's call, 2026-10-23): every player row starts with the same `PlayerBadge`, a fixed width so names line up. It shows the photo with the shirt number under it; or only the photo, or only the number, centred; or, with neither, a head-and-shoulders placeholder. This is the one place an image *is* drawn when none is set. The choice is `PlayerBadgeContent.of`, tested in `PlayerBadgeTest`.
  - **Other people** (members, staff, Member details): the photo inside the existing initials circle when there is one, else the circle as before.
  - **Data:** it was mostly there already. `ClubMemberEntry.avatarUrl`, `ClubMemberSummary.avatarUrl` (Add staff's picker), `TeamSeasonPlayer.photoUrl` and `LeaderEntry.photoUrl` (the team leaders card) were added. The training stats table uses `PlayerBadge`.
- **Club logo on push notifications** (Android). The push's picture is the club's logo, which the app shows as the large icon (and, on a match's notification, beside our team's lines).
  - **Public address:** the phone downloads that image without signing in, so it comes from the one image route that needs no sign-in, `GET /v1/public/clubs/{clubId}/logo/{imageId}.png` (`GetPublicClubLogoUseCase`). It serves only the club's current random id, which is only handed out with the club's details and in its pushes. A crest isn't sensitive, unlike players' photos, which are never public.
  - **Base address:** the server needs its own public URL for this. `PUBLIC_BASE_URL`, else Railway's `RAILWAY_PUBLIC_DOMAIN` over https. Locally (DEV) without either, this machine's LAN address over http on the server's port, the same address the dev app reaches the server on (its `devHost`), so pictures can be tested on a phone (2026-10-25: without it, local pushes had no picture at all). Without any, pushes go without a picture.
- **A match's pushes are one chat-style notification** (the developer, 2026-10-25), like a chat app's: "Sub-13 A vs Fontelas", one line per event, each from someone with their picture on its left. Android's plain messaging style (`NotificationCompat.MessagingStyle`, a group conversation), not a full "conversation" with a shortcut: that would move match notifications into Android's Conversations section with chat options, and the header's left icon stays the app's either way.
  - **Format.** `PushMessage` in `:common` (beside `PushLink`): the channel, the text as a string resource key and arguments (§27), a picture, and on a match push its `MatchThread` (team, opponent, and who the line is from: `TEAM`, `SCORER` or `OPPONENT`, with a name). Sent as FCM data only, high priority, so the app always draws it; the server and the app share `toData()` / `fromData()`.
  - **Who each line is from.** Kickoff, half-time, second half, full-time and the schedule changes: our team, with the club's logo. Our goal credited to a player: the scorer, with their photo. A goal with no scorer (Goal in our side's sheet, or the opponent's own goal): our team. Their goal (or our own goal): the opponent, with their logo. Every goal line reads "Goal! Sub-13 A 2 - 1 Fontelas". A scorer's photo is cut to a circle on the phone (some launchers draw a sender's picture square, as it comes), and a scorer without one gets the pitch's head-and-shoulders placeholder (`PersonPlaceholder`'s shapes and grey, drawn on an Android canvas), not Android's initial. An opponent without a logo shows their initial; only our team's lines and non-match pushes fall back to the club's logo.
  - **One per match.** Its notification id is the match id's hash. A new event reads the lines back from the notification on screen (`extractMessagingStyleFromNotification`) and adds one, so nothing is stored; swiped away, the next event starts a new one. Tapping opens the match. Other pushes (club, age group, teams) stay one notification each, with the club's logo on the right. Every notification turns off Android's system-generated actions (`setAllowSystemGeneratedContextualActions(false)`): it read an opponent's name as a place and offered "Open Maps".
  - **The notification's own picture** (the developer, 2026-11-06): our club's logo in front, the opponent's behind it, with the app's badge on them. Android 11+ draws a group conversation from its senders when it has no picture: the latest line's sender (our club) in front of a blank circle (the notification's own "me", which has none). Now every match push carries both logos (`MatchThread.teamImageUrl` / `opponentImageUrl`, filled by the push service: `teamLogoUrl` (from the push's link; the club's logo, or in the coach app the age group's crest) and `opponentLogoUrl`, wired on both servers), and the app draws them as one picture (`matchPicture`), each on a white disc, a gap cut round the front one; a side without a logo shows its initial. It's the notification's large icon, which Android uses as a group conversation's picture. The lines keep their senders' pictures. **Not a group while every line is our team's** (the developer: expanded, our club's logo showed again, big, beside the lines): a group shows each line's sender beside it, so the notification is a group only once a scorer or the opponent has a line, when it matters who each is from.
  - **Opponent logos** get a public route like the club's (`GET /v1/public/opponents/{id}/logo/{imageId}.png`, current id only).
  - **A scorer's photo is a minor's** and stays members-only, so it is never simply public: the push carries a signed link that runs out after 24 hours (`PublicImageLinks`: HMAC-SHA256 with a key derived from `JWT_SECRET`, over the photo's path and expiry). `GET /v1/public/players/{id}/photo/{imageId}.png?exp=…&sig=…` serves it only with a valid, unexpired signature and only for the current photo; anything else is a 404. Pushes only go to club members, the same people who can see the photo in the app.
- **Both servers** (2026-11-02, §72 "Photos and logos, as built"): this code is now shared (`:server:core`, `:server:web`), the use cases asking the server's `AccessPolicy`; the coach server keeps its files in its own bucket, under `coach/`.
- **Tests:** `LogoImageTest` (fit, no enlarging, formats, limits), `ClubLogoUseCasesTest` (delete-then-store order with a new id, a bad image leaves the logo, a failed store clears it, permissions, no storage, delete, only the current id is served, foreign URLs never become storage keys), `OpponentLogoUseCasesTest` (the same, plus the age group coach's path and ignored form URLs), and `OpponentFormTest` in the app (the logo draft and when Save is enabled), `PersonPhotoUseCasesTest` (players' and users' photos: order, gates, a failed store, the current id only, ignored URLs), `LogoImageTest`'s photo crop, and `PhotoChangerTest` in the app (saving, one change at a time, the 5 MB check). `ClubLogoUseCasesTest` also covers the public logo (current id only) and its address, `GetClubHomeUseCaseTest` the next-up logo, and `GetMatchDetailsUseCaseTest` the club logo. `NotifyMatchEventUseCaseTest` covers the goal push (scorer and signed photo link, no scorer, no photo, the opponent's logo, own goals), `PushMessageTest` the data-only format, `FirebaseAdminPushNotificationServiceTest` who each match line is from, and `PublicImageLinksTest` the signed links (expiry, tampering, another player or photo, the public route).
- **Photos of people are JPEG** (2026-12-15, the developer: cost phase 2, the images leftover). A new player photo or profile photo is cropped to a centred square of at most 512×512 and stored as a JPEG at quality 85, on white (JPEG has no transparency), under `{imageId}.jpg` (`image/jpeg`). Logos and crests stay PNG (transparency). The extension is part of the address: `ImagePaths` builds and parses both, `ImageFormat` maps `png`/`jpg` to content types, and a route serves only the extension its image was stored with (any other is a 404). Photos already uploaded stay PNG under `.png`; nothing is converted. Deleting a photo or copying an age group (export labels the real type, import keeps a JPEG as JPEG) handles both endings. Each upload is a new id, so the new address is a cache miss and no app needs a release.

## 58. Club Colours (Dynamic Club Theming)

Per the developer, 2026-10-21: a club can set its own colours. It's both colours or neither, a strong main colour and a lighter second one, chosen in Club settings.

- **Model.** `Club.theme: ClubTheme?`, with `ClubTheme(primaryColor, secondaryColor)` as `#RRGGBB`. One nullable object, so a single colour can't be expressed. Stored as two columns with `chk_clubs_theme_pair` (both or neither) and `chk_clubs_theme_format` (`V23__club_theme.sql`).
- **Rules** (`ClubThemeRules` in `:common`, so the app and the server run the same code):
  - the main colour must take white text at 3:1 (WCAG's minimum for bold text and UI parts);
  - the second colour must be lighter than the main one, at 3:1 against it.

  Red/white, blue/white, black/yellow and navy/sky blue pass. A yellow main colour, or red with green, is refused, and the message suggests a darker shade or swapping the two.
- **Update request.** `UpdateClubRequest.theme` follows the request's "null keeps the current value" rule. Removing the colours is an explicit `clearTheme = true`, so an app that predates colours can never wipe them. Sending both is refused. Colours are saved in capitals.
- **Where the colours go.** The app hard-codes its colours (`PitchGreen` in about 390 places), not `MaterialTheme`. `PitchGreen` became a composable getter reading `LocalClubPalette`, so every accent follows the club with no change at the call sites. A `ClubPalette` has:
  - `accent`: the main colour, for buttons, selected states and links on the white screens;
  - `chrome`: also the main colour, for the top bar, the tab bars and rails, the detail headers under the top bar and the More panel's dark column (`ClubChrome`, which replaced `CarbonGray` at those backgrounds);
  - `accentOnChrome`: the second colour, for what's selected on those bars (`ChromeAccent`), with `onAccentOnChrome` (the main colour) for text on a filled chip;
  - the selected option of a filter, segment or sort chip on a white screen (stats game type, team games, squad sort, halves, members, report sort) is filled with `ClubChrome` too; the highlighted numbers in the age group and team header strips use `ChromeHighlight` (light green, or the second colour);
  - `accentOnDark`: the main colour lifted towards white just enough to read on DeepCarbon (luminance 0.13), still under the 0.30 that white text needs. The live match console stays dark whatever the club, and `OnDarkSurface` points `PitchGreen` at this inside it. Navy becomes a mid blue and black a mid grey; red and Squadcall's green are unchanged.

  Without a theme, the palette is Squadcall's own (carbon bars, green), identical to before.
- **Green that means something stays green.** Wins, rating bands, the minutes bands, attendance, completed reports, goals pills and session status now use the fixed `SuccessGreen`, so a red club's wins aren't red. On a themed header, the match's result pill goes solid with white text and the score turns white (`IsClubThemed`), since a tinted green or red can vanish on a club's colour.
- **Two themes** (`Theme.kt`), as the developer asked on 2026-10-22:
  - `SquadcallTheme`: Squadcall's colours. It wraps the whole app, so a screen that doesn't ask for a club's colours stays in it. Splash, Login, Register, Forgot password and My clubs are such screens.
  - `SquadcallClubTheme { }`: a club's colours. Every club screen wraps its content in it (Account and Change email too, since they open from the club's More panel). It finds its club itself: the topmost `Screen.ClubDetails` in the back stack when the screen was first shown, kept with the screen (`rememberSaveable`), so it doesn't change when coming back to it. With no club under it, or a club without colours, it's Squadcall's. It also sets `MaterialTheme.colorScheme.primary` to the club's bar colour, for Material parts that read it. `SquadcallClubTheme(theme)` draws a given club's colours.

  This replaced theming every destination from the navigation graph, which coloured whatever had a club under it. Logging out from Account as a single-club user left the club under Sign in, because the logout only popped up to My clubs, which that user doesn't have, so Sign in showed the club's colours. That logout now clears the whole back stack, like the others.
- **The app logo is never a club's.** `SquadcallMark` draws its dots in `SquadcallGreen` and `PitchGreenLight`, not `PitchGreen`, so it stays Squadcall's on any screen. During a transition, each screen keeps its own colours. The colours come from `ClubThemeStore` (a Koin single), filled by My clubs, the club screen and a successful save in Club settings. Saving applies the new colours at once.
- **Picker.** Club settings → Details → CLUB COLOURS shows:
  - a preview of the bars, a button and a chip, plus a card per colour;
  - Swap and Remove;
  - "Choose club colours", which starts from a valid pair (Squadcall green and white).

  The sheet has suggested swatches (strong ones for the main colour, light ones for the second), with those that don't fit the other colour faded but still pickable. It also has hue, saturation and lightness sliders over gradients, and a hex field. The ✓ save stays off while the pair breaks a rule, with the reason shown. On My clubs, the badge is drawn in each club's colours.
- **Tests:** `ClubThemeRulesTest` and `UpdateClubUseCaseTest` (keep, clear, refuse, capitals, permission) on the server; `ClubThemeTest` (palette, dark lifting, request, HSL round trip) in the app.

## 59. Running the Server Locally: Auto-Reload

Per the developer, 2026-10-23: the local server kept running old code until it was stopped and started again, and a forgotten `-t` run kept holding port 8080.

- **Why `-t :server:clubs:run` never reloaded.** Gradle's continuous mode only looks for changes once the build has finished, and `run` doesn't finish while the server is up. It also leaves the server running after Ctrl+C: the server is a child of the Gradle daemon, not of the terminal.
- **Now:** two terminals, `./gradlew :server:clubs:run` (the server) and `./gradlew -t :server:clubs:classes` (compiles on every save). The server reloads its own code on the next request after a compile, in a fraction of a second. Stop it with Ctrl+C, like any process.
- **How:**
  - The `run` task sets `io.ktor.development=true`, so only local runs reload. The deployed server doesn't use that task, so it doesn't watch anything.
  - The server watches the compiled `classes` and `resources`.
  - The module is named in the configuration (`ktor.application.modules`), not passed as a function reference. Ktor only reloads a module it can find by name, and with today's Kotlin a function reference doesn't give it one: it would quietly keep running the old code.
- **Owning what it opens.** A reload starts the new module before stopping the old one, and the old one's `ApplicationStopped` reaches the new one's subscribers too. So each module:
  - creates its own Koin container (`koinApplication` + `setKoinApplication`, not the Koin plugin, which closes its container on any stop);
  - gets its own connection pool back from `DatabaseFactory.init()`;
  - closes both only when *it* is the application that stopped.

  Otherwise a reload closed the new module's pool and Koin under it ("Scope '_root_' is closed"), or left the old pool open until the database ran out of connections.
- **Not reloaded:** `Application.kt`'s own code (the class with `main`, loaded once). Routes, use cases, repositories and everything else are.
- **Also:** the port can be set with `SERVER_PORT` (default 8080), for example to run a second server next to yours. Not `PORT`: Railway sets that one itself, and the deployed server must keep listening on 8080, where its domain points.

## 60. Saved Passwords: Credential Manager

Per the developer, 2026-10-23 (from `ISSUES TO FIX.md`): Login only tagged its fields for autofill. Saving and filling passwords now goes through Jetpack **Credential Manager** on Android (`androidx.credentials` with `credentials-play-services-auth`).

- **`CredentialStore`** (`presentation/credentials/`): `save(email, password)` and `pick()`, plus `isAvailable`, behind an `expect fun rememberCredentialStore()`.
  - **Android:** the real implementation, `CredentialStore.android.kt`. It uses the screen's Activity context, which Credential Manager needs to show its sheets.
  - **iOS, desktop and web:** `NoCredentialStore`, which does nothing.
  - Neither call ever throws: being dismissed, or having no provider, simply does nothing.
- **Saving:** Android shows its "save password?" sheet:
  - **Login:** after a successful sign-in. The sheet comes first, then the app moves on, so leaving the screen can't cut it off. Where no store is available, Login falls back to committing the autofill session as before. Not when signing in with the account just picked from the password manager, unchanged: it's saved already, and the sheet asked to save it again on every sign-in (the developer, 2026-11-06).
  - **Register:** after a successful registration, with the email and password that were sent.
  - **Account:** after changing the password, with the new one. It's taken from the form as it's sent, since the form is cleared on success.
- **Filling:** when Login opens empty (not after a password reset, and not with anything typed), it asks for a saved account, fills in the email and password and signs in with it at once: picking an account is the choice to sign in (the developer, 2026-11-06). If that fails (a password changed elsewhere), the usual error shows with the fields filled, and signing in with a corrected password offers to save it. It uses `preferImmediatelyAvailableCredentials`, so a user with nothing saved sees no sheet at all. The sheet shows once per visit to Login (`rememberSaveable`): dismissed, it doesn't come back when the phone turns or the app returns from the background. **The list above the keyboard** (the developer, 2026-11-06) is the password manager filling the fields through Android's autofill, not Credential Manager, so the app isn't told an account was picked: it waited for Sign in and then offered to save that account again. Login now recognises it: both fields getting a whole value in one change (not a letter typed), within a second of each other, is an account filled in, so it signs in at once and isn't offered for saving, like one picked from the sheet. A pasted password alone, or typing, still waits for Sign in and offers to save.
- **Not testable on the JVM:** this is all platform UI; check it on a device.

## 61. One Content Padding for Every Screen

Per the developer, 2026-10-23: screens padded their content differently (16, 20, 24 or 32dp), and Age Group Details' smaller padding was the one to keep.

- **`ScreenPadding`** (`presentation/ui/theme/Dimens.kt`): 16dp start and end, 14dp top, 20dp bottom, with `Modifier.screenContentPadding()` and `ScreenPadding.Values` (for a `LazyColumn`).
- **Where it's used:** every screen's content, its loading and error states, and the sides of pinned bottom bars (`ScreenPadding.Horizontal`), so buttons line up with the content.
- **Pinned buttons** (the developer, 2026-10-26): a form's main button sits in `PinnedBottomBar` (`components/PinnedBottomBar.kt`), the `Scaffold`'s `bottomBar`: 12dp above and below the button, then the navigation bar's inset, as Match details' bar. Any error goes above the button, and there's no hint under it. Add players, Add staff and Create teams use it; Create teams also lost its intro and team-size hints and its footer, and has "Add another team" right under the age group.
- **Where it isn't:** the inner padding of cards, bottom sheets and dialogs stays as it was.
- **Bigger changes:** Login's sign-in card went from 32dp to 16dp at the sides, most forms from 24dp, and the live console and the plan editors from 20dp.
- **New screens follow it** (`AI_GUIDELINES.md`, "Screen Content Padding").
- **Filter rows** (`FilterRowPadding`): the club screen's Age groups, Teams and Games tabs start their filters at the same place (the screen's sides and top, then 8dp before what follows). Games used to start 2dp lower, so its season filter jumped when switching tabs. The gaps under the filters are tighter, too.

## 62. Match Details: the Call-up Is a Draft Until Saved

**Who sees what, and "Save call-up" / "Start match", are replaced by §90** (2026-12-04): the call-up now has its own screen, and a closed call-up is shown to everyone who can open the game. The draft on screen, the discard dialog and the minimum still hold.

Per the developer, 2026-10-23: adding or removing a player used to save straight away, one request each, and a failed request left the list in a confusing state (an optimistic change rolled back).

- **Draft:** the call-up on screen (`MatchDetailsUiState.Idle.selectedIds`) starts as the saved one. Adding or removing only changes it on screen. "Save call-up" sends the whole list (`ManageCallUpsUseCase`, batch replace) and reloads, which makes it the saved call-up. A failed save keeps the draft and shows the error.
- **Editing the match keeps the draft:** saving the Details sheet reloads the screen, which keeps the call-up on screen (`Idle.keepingDraftOf`), minus anyone no longer in the pool. The two saves have their own in-flight flags (`isSavingCallUp`, `isUpdatingMatch`), so a match edit doesn't show "Save call-up" as saving.
- **One list, tap to select** (the developer, 2026-10-28): the editor lists every candidate (`Idle.candidates`: the saved call-up and the pool, once each) in one list, in the sort chips' order. A tap selects or unselects a player (`toggleable`, a checkbox role), who stays where they are: a selected row has a green border and tint and a green check on the right, an unselected one an empty ring. It replaced a "Called up" list on top with a "−" per row and an "Available" list under it with a "+" per row, where a tap moved the player between the two. Someone who can only start the game still sees just the saved call-up, read-only. Tested in `CallUpCandidatesTest`.
- **Leaving with unsaved changes:** going back (the top bar's arrow or the system back) while the draft differs from the saved call-up asks "Discard unsaved changes?" first (`hasUnsavedCallUp`, `NavigationBackHandler`), like Club settings.
- **Minimum:** the team's size (how many start, so the same number kickoff needs), or 11 for a team without one (`MatchDetails.minimumCallUp()`).
- **The rules** (`callUpView` in `CallUpRules.kt`, tested in `CallUpRulesTest`, with a preview per case):
  - **Manages call-ups (`MANAGE_CALL_UPS`):** the editor. "Save call-up" is disabled below the minimum, with a hint saying how many are needed. It's enabled while the draft differs from the saved call-up. Once they match again, including after undoing changes, the button is "Start match" if the viewer may start the game, otherwise there's no button.
  - **Starts the game only (`MANAGE_LIVE_MATCH`):** the saved call-up, read-only, with "Start match" when it's ready (at least the minimum). Otherwise only "The call-up isn't ready yet".
  - **Neither:** the match details only, with no players.
  - **Finished or cancelled:** read-only for those with either right, nothing for others, and no button. Live: "Enter live match".
- **Header** (2026-10-23, the developer's call): the top bar says when and what kind of game, "Sat 24 Oct · 10:30", over "Championship · in 3 days" (or "Cancelled", "Live", "1 half").
  - **Scoreboard band:** below the bar, one line as football shows it, `[logo] Team 2 – 1 Opponent [logo]`. Each logo only when it's set, the score only once there is one, and "vs" before that, in small type so both names fit. A long name wraps to a second line, then is cut with "…", and takes only the room left after its crest, which keeps its 28dp (2026-10-28: a long opponent name used to squeeze the crest). A wrapped name is only as wide as its longest line (`BandName`, measured with a `TextMeasurer`), since wrapped text otherwise takes all the room it's given and left a gap before the crest.
  - **Dropped from the band:** no "Victory/Defeat" pill (the score says it), the "X/Y called up" line and its divider (the count sits next to the Call-up title), and the location (the Details card has it, with directions).
  - **Finished games:** no call-up count at all.
- **Spacing:** the detail rows are tighter (8dp vertical instead of 12), the list ends with the shared `ScreenPadding` bottom instead of 32dp, and the bottom bar is slimmer (12dp vertical) with `ScreenPadding`'s sides.

## 63. Home, Away or Neutral

Per the developer, 2026-10-23: a match didn't say whether it was at home or away.

- **Model:** `MatchVenue { HOME, AWAY, NEUTRAL }` on `Match.venue`, in a new not-null column, `matches.venue`, defaulting to HOME (V24). Every existing match became HOME (the developer's call).
  - `CreateMatchRequest.venue` and `UpdateMatchRequest.venue` are optional on the wire, so app builds from before still work. On create, a missing venue means HOME; on edit, it keeps the match's.
- **Create match:** a required Home / Away / Neutral picker (`VenueSelector`), with none selected. Schedule stays disabled until one is picked, and a tap on the disabled button marks the picker red, like the type.
- **Prefilled location** (`venueLocation`):
  - **Home:** the club's ground (its stadium location, else its address).
  - **Away:** the opponent's stadium address (else its stadium name). Picking another opponent while away moves it.
  - **Neutral:** nothing.

  The location always stays editable.
- **Edit match:** the same picker, showing the match's venue. Changing it updates the location the same way. A blank location now clears it on the server (null still keeps it), so neutral really leaves it empty. `MatchDetails.clubLocation` carries the club's ground for this.
- **Home side first**, as football writes a score (`MatchVenue.ourSideFirst()`, `MatchScore.homeFirst`). Our club goes first at home and on neutral ground (the developer's call), the opponent first away. It applies to:
  - Match details' scoreboard (left of the score);
  - the live console's scoreboard (on top, and the left score box) and its full-time summary;
  - `MatchRow` in every list (the home side's line over the away side's, each with its score);
  - Home's next-up card (`ClubHomeNextUp.venue`).

  Results keep their win/draw/loss colour from our side.
- **The match row** (`MatchRow`, every list; the developer's design, 2026-10-23):
  - **Left:** the weekday, "24 Oct" in the day's big type (it used to be just the day, with the date repeated under the names), and the type in three letters (Fri / Cha / Tou, Ami / Cam / Tor), with no type icon.
  - **Middle:** the home side's line over the away side's, each with its logo when set. No "vs" and no subtitle line. Once a game is finished, the winner's name is bold; on a draw, or before the end, neither is.
  - **Right:** the kickoff time ("10:30") before the game. After it, one score per side, level with its name: black when finished, red while live with the minute ("30'") beside it, and yellow at half time with "HT" / "Int.". "Cancelled" for a cancelled game. The old "Live" badge and the win/draw/loss colours and labels are gone.
  - **Spacing:** the gap between the date column and the names went from 14dp to 10dp. Callers now always pass our team's name and the club's logo (`OpponentDetails.clubLogoUrl` was added for that).
- **Season stats:** the player's per-game rows read home first ("AD Fontelas vs Sub-15 A" away), from `PlayerSeasonMatch.venue`. The team's form strip has no names or scores on screen, only W/D/L. Its spoken description stays from our side ("Won 3–1 vs …"), which is how a result is said.
- **Tests:** `CreateMatchUseCaseTest` and `UpdateMatchUseCaseTest` (saved, defaulted, changed, kept) on the server; `MatchVenueTest` (location prefill, home-first score, Schedule needs a venue) in the app.

## 64. The Live Pitch View

Per the developer, 2026-10-23, from the "Squadcall Pitch View" design canvas (https://claude.ai/artifact/NX1WsEiQv83AectiEUhHZ6): the live console shows our team on a pitch, and the separate pre-kickoff set-up screen is gone.

- **Formation** (`common/model/Formation.kt`): "D-M-A", three whole numbers adding up to the team size with the goalkeeper (`parseFormation`). The defaults are 1-2-1, 2-3-1, 2-4-2 and 4-4-2 for 5, 7, 9 and 11-a-side; any other size gets a generic split (`defaultFormation`). Saving a team's own formations is for later.
- **Positions** ("slots") are numbered 0 (the goalkeeper), then defence, midfield and attack, each zone left to right. The pitch is the goalkeeper's box plus three equal zones; each zone splits evenly by its count and each player stands in the middle of their share (`pitchSpot`, `slotPoint`). Changing formation keeps every player's number: the developer's rule, so 2-3-1 → 1-3-2 moves the second defender into midfield and the last midfielder up front, and putting players right is the coach's job.
- **What's stored** (V25): `matches.formation` (now) and `starting_formation` (at kickoff, for the report's tactic), and `match_call_ups.pitch_slot`: the arrangement as the coach last saved it. `SetMatchLineupUseCase` (`PUT /matches/{id}/lineup`) replaces the whole arrangement and broadcasts it as `LiveMatchUpdate.lineup`, so every device shows the same pitch.
- **What isn't stored: substitutions and red cards.** Those are already events (a substitution is an OUT and an IN at the same minute). Each device works out who stands where from the arrangement plus the events (`currentPitchSlots`): the player coming on takes the position of the one going off, a red card empties a position, and anyone left over takes a free one. Writing slots from `AddMatchEventUseCase` would have to undo them on every event deletion; deriving keeps one source of truth, like the minutes (§8.2f). A rearrangement during the game saves the derived positions, so the stored arrangement catches up then, and from then on only the events logged after it apply (`lineupSavedAt`, the latest `MatchLineupChange`'s time, on the match details and on the socket update that carries it). Applying them all again had put a third player in the wrong place after rolling substitutions (a player going off and back on) and a swap (2026-11-07). The phone that made the swap uses the latest event it has as the time until the server's comes back; a server without the field leaves it null, which applies them all as before.
- **Kickoff** takes the formation, and once anyone is placed the starters must be exactly the placed players. An app from before the pitch view places nobody and sends no formation, and still kicks off as before; its matches are drawn from the starters' positions (`autoArrangeSlots`).
- **Saving before kickoff is optimistic** (`LiveMatchViewModel.onSetLineup`): placing players is many quick taps, so the pitch changes at once and a refused save puts it back with the error. The other console actions keep waiting on their response.
- **Save, beside Kick off** (the developer, 2026-10-25): every change is already saved as it's made, so Save adds no new write: `onSaveLineup` runs after any pending lineup save and leaves only if it wasn't refused (a flag, `lineupRefused`, not the error text, which may fail to load). It's there so a coach can set the starting team ahead of the game and leave knowing it's kept. It's off until the pitch differs from how the screen opened (`LiveMatchUiState.Idle.openedLineup`): reopening with no change, or undoing every change, leaves nothing to save. Picking a player up to drag gives a short vibration: `rememberPickUpHaptic` (expect/actual) vibrates directly, 30ms through Android's `Vibrator` (the `VIBRATE` permission), a medium `UIImpactFeedbackGenerator` on iOS, the Vibration API in the browser (Android browsers only), nothing on desktop. Compose's own `HapticFeedbackType.LongPress` was tried first and didn't vibrate on the developer's phone: on Android it goes through the system's touch-feedback setting. The formation sheet (the developer, 2026-10-25) drops the "Defenders-midfielders-attackers" and "Adds up to N + goalkeeper" lines (the error still explains a wrong sum), lists its formations under "Formations" in order, with chips their own height (no 48dp touch area each), and types the dash for you (`withAutoDash`). Before kickoff, a sheet about one player is headed with their photo (`PitchPickSheet(player = …)`), and a bench player tapped with no position free opens "Comes in for" instead of doing nothing. The live console's sheets do the same (`SheetPlayerHeader`): substitution, the goal's assist and Change position are headed with the player's photo, and the players to pick from show theirs. A player removed from the call-up loses their position with their `match_call_ups` row, leaving it empty. The pre-kickoff pitch also gets a matchup header (`MatchupCard`) and loses the "Fill N more positions… N-minute halves" line under the button (the half-length chip on the pitch already shows the halves).
- **Light outside the live console** (the developer, 2026-10-25: only the live match is dark): the full-time summary leaves `OnDarkSurface` for the grey screen: a "Final result" top bar, a `ClubChrome` band with the crests and score, the goals in a `SectionCard` split by side, and the match's own `MatchReportCard` (the WIN badge, the "Full time" label and the minutes table are gone, the report carries the minutes), and a finished match's Timeline tab is on `ScreenBackground` too, with `LocalPitchOnLight` turning the bench's names (black, bold) and the sent-off line dark around the same green pitch; the step ("1 of 6") and the slider's minutes are black too.
- **Drag and drop** is an extra: tapping does everything. Touching a player and moving the finger drags them straight away, no hold first (the developer, 2026-11-07; it was a long press before): past the touch slop it's a drag and a tap stays a tap. On the bench, whose row scrolls sideways, a sideways swipe still scrolls it and any other direction picks the player up (`pitchDrag`'s `sideways`); drop places are registered by their window bounds and a copy of the photo follows the finger (`PitchDragState`). During the game, a bench player onto a pitch player (or the reverse) is a substitution, and two pitch players swap.
- **Direction:** the scoreboard keeps the app's rule (§63). Upright the pitch has our goal at the bottom; lying down, our goal is on our scoreboard side, left at home or neutral, right away. The flip button (landscape only) turns the pitch round on that device; it's local, never saved, and never touches the scoreboard. Turning it round, not mirroring it, keeps a left-back on our left.
- **The report's tactic** shows the starting formation until the report is first saved.
- **Tabs:** Pitch first, then Squad (the minutes list) and Events. The Pitch tab shows no substitution confirmation line (the developer's call); the Squad tab's was removed too (§98).
- **The console's frame follows the same canvas** (the developer, 2026-10-23: the first build kept the old frame and didn't look like the design). Upright: a scoreboard card (a clock band over crests, names and two green score boxes) and the tabs as a segmented control (a dark pill, the selected tab filled green with bold white text, the others white 70%; the Claude Design canvas, 2026-12-16). Lying down: one scoreboard bar with the clock in a pill, then the tabs beside the match buttons, then the tab. The player sheet is coloured tiles under a photo header (`LiveConsoleChrome.kt`). Then, for room (the developer, 2026-10-23), the app bar went too, before kickoff and during the game: the system back leaves the screen. So did the line explaining tap / hold-and-drag on the pitch, and (the developer, later) the substitution confirmation that briefly took its place: the pitch itself shows the change. Two things the canvas doesn't draw are kept, because the console needs them: the half label in the clock band, and the match buttons (Half time / Full time, at the bottom upright and beside the tabs lying down). Pitch stays the first tab, as the developer chose; the canvas draws it last.
- **The formation lives on the pitch** (the developer, 2026-10-23): no "Formation" label or row; the chip ("2-4-2") sits beside the goalkeeper on our right and opens the formation sheet, and before kickoff the half-length chip sits on his left (`PitchOverlay`, placed in pitch coordinates like a slot, so it follows the pitch when it lies down or turns round). Lying down, the column beside the pitch keeps only the flip button above the bench.
- **Upright, the chips go in the corners** (the developer: beside the goalkeeper was too far in): the formation chip in the bottom-right corner, the half-length chip in the bottom-left. Lying down they stay beside the goalkeeper.
- **Tighter still** (the developer): the tabs sit 2dp under the scoreboard, and the bench has no "Bench" label: the row (or, lying down, the column) under the pitch reads as the bench on its own. It's ordered by position (the developer, 2026-11-05: `sortedByPosition`), before and during the game: goalkeeper, defenders, midfielders, wingers, strikers, then anyone without a position, by shirt number within each. The Squad tab's sort is now five buttons for every group (§98).
- **The chips are pinned to the screen, not the team** (the developer: lying down, the formation chip landed above or below the goalkeeper depending on which way the pitch faced). The formation chip is always in a bottom corner at our goal's end, 6dp in from the pitch's edge; the half-length chip takes the other corner at our end (bottom-left upright, top lying down). Landscape lost its back button too, like portrait's app bar.
- **Landscape, rearranged** (the developer, 2026-10-23): left, the tabs then the tab (the pitch across, the bench row under it, as upright); right, the scoreboard turned into a column (`ScoreboardColumn`: the clock on top, home over away) with Half time / Full time stacked under it. The flip button moved onto the pitch's top corner at the far end; the bar-shaped scoreboard and the bench-as-rows column are gone.

- **Futsal's court** (the developer, 2026-11-06): a futsal match is drawn on a futsal court, in the live console and in a finished match's Timeline (both `PitchField`): a dark wood floor (`CourtColor`, its planks running the length), 40 by 20 metres, with the 3 m centre circle, each penalty area (6 m quarter circles from the posts joined by a straight line, filled a little darker), the 6 m and 10 m penalty marks, the corner arcs and the substitution zones on one touch line (`drawFutsalCourt`). It's placed in metres through the same `pitchPoint`, so it turns and flips like the football pitch, and our end reads brighter. The positions and tokens are the football pitch's. **Which sport:** `Match.sport` (`matches.sport`, V33 on the clubs server, V9 on the coach server; the developer asked for it on the match): a new match takes its club's sport (`CreateMatchUseCase`; a coach space is a club row too), and the migration filled every existing match with its club's, then made it required. Defaulted to football in the model for an older server.
## 65. Full Stats

Every player's stats in one table (REQUIREMENTS: "Full stats screen"), built from the developer's "Squadcall Full Stats" design canvas. The same screen serves a team and an age group (`Screen.FullStats(teamId | ageGroupId)`).

- **Who's listed** (the developer, 2026-10-24): entering from a team or from its age group opens the same screen with the same filters. Both endpoints return the age group's data (its pool, every team's matches; `FullStatsData.title` is the age group's name), and the team chips are the age group (by its name) then each team. From the age group, the age group chip starts selected (the whole pool); from a team, that team's chip (only the players who played for it this season, a start or a minute, and its games), and the user can switch. A first version locked a team's screen to that team (`teamScoped`); dropped the same day. The title reads "<age group> stats" / "Estatísticas de <age group>".
- **Raw rows, client-side table**, as with the season record (PROCESS_FLOWS §4.6c): `GetFullStatsUseCase` sends the season's finished matches, every pool player's lines (now with cards) and, for staff, the ended training sessions with their ratings. `FullStatsData.table(query)` in `common/model/FullStats.kt` does the rest, so changing the period, type, team, position or sort needs no round trip, and server and client can't disagree.
- **Final ranking** = every game and training rating in the period, each counted once, over how many there are. It is not the average of the two averages: one game and three trainings weigh 1 : 3. An absent training (0) counts as a 0, as in the training ranking: missing training lowers the ranking (the developer, 2026-10-29). The column's info sheet says so, with an example that has an Absent.
- **Team leaders' ranking** (the developer, 2026-10-29) is the team's final ranking too, so absences count on a team's Stats tab as on the age group's: Team Details loads the team's Full stats data after the season record and ranks with `FullStatsTable.leaders()` for that team (`TeamRecordUiState.Loaded.leaders()`). Goals, assists and time still come from the season record. Until the data loads, or if it fails, the ranking is left out rather than shown games-only.
- **Ratings gate:** the three ranking columns, and the trainings themselves, are only sent to coordinators/admins and the age group's staff (`requireRateTraining`, the same people as the report's ratings). Others get the table without them.
- **Period:** presets This week (from Monday), Last 7 days (with today), This month, Whole season (the default, matching Team leaders), and a custom range (Material `DateRangePicker`, limited to the season up to today). A team and an age group belong to one season, so the season isn't picked; its "2026/27" chip, which did nothing, was dropped (the developer, 2026-11-05).
- **Filter chips** (the developer, 2026-11-05): period, match type, team (when the age group has teams) and position, each a chip in one row that scrolls sideways edge to edge (one under the other in landscape's side panel), and each opening a bottom sheet of its options with the selected one dotted (`OptionsSheet`), as the period always did. They replaced the match-type `StatsFilterSegments` and the team `SegmentedFilter`, which with a fourth filter took too much height above the table.
- **Match type** filters games only. Trainings count whatever the type.
- **Position** (`FullStatsQuery.position`, the developer, 2026-11-05): All positions, or one `PlayerPosition`; it narrows the rows only, after the team. A player without a position is only listed under All positions. The games and trainings in the period don't change.
- **Columns:** in the order final ranking, training, games, position, won, drawn, lost, goals, assists, minutes, shots, on goal, fouls, yellow, red (the developer, 2026-10-24: the rankings first; 2026-11-04: the position on the pitch, shots and fouls from the live game, §77; 2026-11-05: the position after the rankings, where it had been before them), the same in the Columns sheet. There's no "18 players · 4 games" summary line above the table any more (removed, same day). A long press on any header, Player included, names it in a short toast (the match report's dark toast, text only), since "V" or "W" alone isn't obvious. Hidden columns are remembered on the device (`UiPreferencesRepository`, key `full_stats_hidden_columns`), shared by every Full stats table.
- **Sort:** tap a header; tap again to reverse. Staff open on the final ranking, everyone else on goals. The position sorts by `PlayerPosition`'s order, not alphabetically (the developer, 2026-11-04): goalkeeper to striker on the first tap, striker to goalkeeper on the second, players with no position last either way. Unrated players always go last. The Player header sorts by name (A to Z first, `sort = null`), with no top-three tint.
- **Table layout:** the player column is pinned, the header row is sticky, and the header and body share one horizontal `ScrollState`, so the stats scroll sideways together. The top three on the sorted column are tinted. The player column shows the first name over the surname, with no shirt number, as in a match's Stats (the developer, 2026-11-05). The name is split at its first space, since the server sends "first name surname" (`splitName`). The column is as wide as the longest of those lines, between 96 and 136dp, its old fixed width, so the stats get the room the second line frees. The table's section is as tall as its rows, up to the space left, and only then scrolls; a few players don't leave an empty white block under them (the developer, 2026-11-05). On a phone lying down (wider than tall, under 480dp high), the filters move into a 260dp side panel; an unfolded foldable or a tablet keeps them on top, as upright, since it has the height.
- **Ways in:** "See full stats" at the foot of Team leaders, and at the foot of "Age group leaders" on the age group's Stats tab (once it has a team). A row opens the player on this season.
- **Age group leaders** (the developer, 2026-10-24): the age group's Stats tab ends with the same card as a team's Team leaders (`LeadersCard`, shared): Ranking (staff only), Goals, Assists, Time, the top five each, for the whole age group. Its ranking is the final ranking, games and trainings together, with at least two ratings (`MIN_RATED_MATCHES_FOR_LEADERS`), from the age group's Full stats data (`FullStatsTable.leaders()`); the tab's match-type filter applies to it. It replaced the TRAINING card and its month filter and sort.

## 66. A Finished Match's Record

Once a match is FINISHED, Match details stops showing the call-up and shows the game's record instead (the developer, 2026-10-25). Its tabs are in the bottom bar, a rail in landscape, as on Team and Age Group details (`DetailBottomBar` / `DetailRail`): General (the result, then the details card, then the report card), Stats, Events and Timeline. Anyone but the staff gets General with the details only and Events with the goals only (`finishedTabs`). A first version had the tabs at the top under the score band; moved to the bottom the same day, for coherence with the rest of the app. The score band under the bar (with the logos) is dropped once the match is played, to leave the tabs more room (the developer, 2026-10-25). The result was the top bar's title at first; since 2026-11-04 (the developer) the bar says when it was played and its type, as before the game, and the result is the General tab's first card (`ResultCard`: each side's crest over its name, home on the left, the score between), with the report card moved under the details.

- **Who sees what:** the same people who can read the match report: coordinators/admins and the age group's staff (`MatchDetails.canSeeMatchRecord`). They get every event, each player's line (`playerStats`) and the pitch's arrangements (`lineupChanges`). Everyone else (members, players, parents) gets only the goals (`GOAL`, `OWN_GOAL`) and the `ASSIST`s linked to them, filtered on the server, and the app shows them in the Events tab, without the filter chips ("No goals in this match." when there are none). Nothing is sent before full time, so the live console and pre-match screen don't load any of it.
- **One request:** all of it comes with `GET /matches/{id}` (`GetMatchDetailsUseCase`), like the report card, rather than a second endpoint. A finished match's events can't change any more, so there's nothing to keep live.
- **Stats tab:** the stored `match_player_stats` lines (§41). A match finished before those existed has its lines worked out on the fly with `MatchPlayerStatsCalculator`. The ranking is the report's rating, and only once the report is completed, as in Full stats (§65). Only players who started or came on have a row; the rest are listed as unused under the table. Columns: ranking, minutes, goals, assists, shots, on goal, fouls, yellow, red (§77). It opens sorted by ranking (by minutes when nobody is rated); tapping a header sorts by it, highest first, with ties by name, and the Player header sorts by name, A to Z. Tapping the same header again reverses it, as in Full stats (the developer, 2026-11-04), with ↓ or ↑ by it; a missing rating stays last either way. A long press names the column in a toast, as in Full stats. The player column is pinned and shows the full name (the developer, 2026-10-25): the first name on one line and the surname under it (one line with no surname), with no shirt number, to give the name the room. It's as wide as the longest of those, up to 210dp, past which a name is cut with "…". On General, the Details title has no top gap when it's first (no report card), so it starts at the screen's padding. The stat columns scroll sideways, header and rows together on one `ScrollState`. The report card and the details card are on the General tab.
- **Events tab:** the live console's rows (`buildDisplayEvents`: a substitution's two halves as one row, a goal with its assist), read in the order they happened under "1st half" / "2nd half", with `FilterChip`s: All, Goals (with own goals and theirs), Substitutions, Cards. The chips sit above the list and scroll edge to edge: the screen's side padding is the row's `contentPadding`, so a chip isn't cut at the padding. Its top padding is 8dp less than `ScreenPadding.Top`, the margin a chip's 48dp touch area adds above it, so the chips themselves start where every screen's content does. Whoever may manage the game (`canManageLiveMatch`, not for a game entered after it) can tap a substitution to change its minute (§97).
- **Timeline tab, and why the server now keeps every arrangement:** `matches.formation` and `match_call_ups.pitch_slot` only hold the latest arrangement, so a past one couldn't be rebuilt. `match_lineup_changes` (V26) keeps each: `StartMatchUseCase` adds the side that kicks off (minute 0; the starters' slots, or `autoArrangeSlots` by position from an app before the pitch view), and `SetMatchLineupUseCase` adds every save made while the match is LIVE or at HALF_TIME. Its minute is the server's match clock (`elapsedMatchSeconds / 60`, the minute the console shows; at half time, the first half's end minute) and its period is worked out like an event's. Placing the starters before kickoff isn't kept. Substitutions and red cards are not stored again: they're the events.
- **Replaying it:** `matchTimeline` (`common/model/MatchTimeline.kt`) starts from the kickoff arrangement and applies the arrangements, substitutions and red cards in the order they happened: (half, minute, then `createdAt`), so a substitution moved to an earlier minute (§97) replays in its new place (a record without a half is placed by `secondHalfStartedAt`, as `minutesFor` does). The player coming on takes the place of the one going off; a red card leaves the place empty. A saved arrangement that, replayed, places a player who is no longer on the pitch gives that slot to the player who replaced him (following the chain of replacements, if he too went off) when that player is on the pitch and not already placed; otherwise the slot is left empty. The stored arrangement itself is never changed. Each one that changes the pitch is an entry: kickoff, substitution, sent off, new formation, or positions swapped. Goals, assists and yellow cards move nobody, so they aren't entries. Several saves at the same minute with nothing in between are one entry (a few quick swaps), and saves that undo each other leave none. A match kicked off before arrangements were kept starts from its starters placed by position in the starting formation, then the substitutions and red cards. Shared code, so it's tested with the server's tests (`MatchTimelineTest`).
- **The pitch** is the live console's `PitchPanel`, read-only (no drag, no taps), on its dark background, with the bench under it and anyone sent off. A slider underneath has one stop per entry, from kickoff to the last change, with the entry's minute and what changed above the pitch ("30' Rafael on for Nuno", "3 of 5"). The caption always takes two lines' height (an empty text with `minLines = 2` behind it sets the height, measured like the caption, font scale included), so the pitch doesn't jump between a short and a long caption: one line sits centred in it, and a third line is cut with "…". Lying down, the pitch goes across and the caption and slider move to a 260dp column on the right.

## 67. Grey Screens, White Sections; One Filter Chip Row

The developer liked a finished match's General tab (2026-10-25): a light grey background with the content in white sections outlined in grey. Every screen now looks like that, and every single-choice filter uses the match Events tab's chips.

- **Two tokens and a component:**
  - `ScreenBackground` (`theme/Color.kt`, `WhiteSmoke`) is every screen's background, as `Scaffold(containerColor)` and on the body.
  - `SectionBorderColor` is the outline's colour.
  - `SectionCard` (`components/SectionCard.kt`: white, 16dp corners, a 1dp grey outline, with `contentPadding`, `spacing` and an optional `onClick`) is the section. `SectionShape` and `SectionBorder` are there for a `Surface` or `Card` that needs its own layout.
  - The screens that were already grey (Team, Age Group and Player details, Club member, the match report, the training screens' `F6F6F7`) use the same token now.
- **What changed on the screens:**
  - **Forms** put their fields in sections: Edit team, Edit age group, Edit player, Account (profile; the password card already was one), Change email, Forgot password, Edit club (identity, colours, contact, location: four cards instead of dividers), the opponent form (one card per section) and the training editors (`EditorColumns` draws each column as a section).
  - **Lists** whose rows sat on white became cards: the opponents list is one card per letter, and each exercise in the library is its own card.
  - **Already cards:** screens built from white bordered rows (the Create and Add screens, the call-up, Home, Rate players) only changed background.
  - **Flattened:** the club lists' elevated `Card`s (age groups, teams, players, the dashboard's clubs) are flat with the grey outline. `StatsCard` uses the same outline.
  - **Full stats:** the table sits in a section inset from the edges.
  - **Season / age group dropdown:** the `FilterSelector` pill is white with the outline, since its translucent grey disappeared on the grey.
- **Text fields always have a white fill** (`focused/unfocused/disabledContainerColor = Color.White`), even inside a section where it changes nothing. A search field on the grey (players, opponents, exercises, members) is otherwise see-through grey, and a field that moves out of a card later can't turn grey by accident.
- **Unchanged:** sheets, dialogs, dropdown menus and pinned bottom bars (white, with their shadow); Login (its own branded layout); the live match console (dark, §64).
- **`FilterChipRow`** (`components/FilterChipRow.kt`): `SquadcallFilterChip` (a Material `FilterChip`: white, the bar's colour with white text when selected) in a `LazyRow` whose `contentPadding` is the screen's side padding, so the chips scroll to the screen's edge instead of being cut at the padding. Inside content that's already padded (a `LazyColumn` item), `insidePaddedContent = true` widens the row over that padding with a layout modifier. `leadingLabel` puts a word before the chips ("Sort"). A chip takes exactly its 32dp height (`LocalMinimumInteractiveComponentSize` unset around it): Material otherwise pads its touch area to 48dp with 8dp of invisible space above and below, which showed up as wrong top padding wherever a row of chips came first. It replaces the Matches tab's status chips, the call-up's Position / Name sort, Full stats' team chips (they wrapped, `FlowRow`; now one row), Club members' role filter, the finished match's Events filter, the age group's Games team filter, the team's player sort and the age group's List / Calendar toggle, each of which had its own chip. Dropdown pickers (`FilterSelector`) and a form's choices (training weekdays, intensity) aren't filters and keep their own controls.
- **Match details' bottom bar** (Save call-up / Start / Enter live match) is the screen's grey, with no hint under the button (the minimum call-up and the kickoff countdown are gone from there; the disabled button and the header already say it), and the saving label is just "Saving…" so it fits on one line in Portuguese.

## 68. Paging the Club's Long Lists

The developer asked for pagination now, the players and matches lists first (2026-10-26). Before it, the club Matches tab downloaded every match the club ever had and then asked for each finished or live match's score on its own, and the Players screen downloaded every player and every pool link and filtered them on the device.

- **What pages:** the lists that grow without bound, season after season:
  - the club's matches (`GET /matches`, PROCESS_FLOWS §7.1d);
  - the club's players (`GET /players`, §5.1d);
  - the club's members (`GET /clubs/{id}/members/overview`, §3.7), which grows with parents;
  - the club players eligible for an age group (`GET /age-groups/{id}/players/eligible`), on Add players: every active player old enough who isn't in the pool, so most of the club. The search moved to the server with it; picks are kept across searches;
  - the club's opponents (`GET /opponents/list`, §6.3), on the Opponents screen. Its rows sort by the folded name with `COLLATE "C"` (character by character, as Kotlin compares), so the screen's letter groups fill in order as pages arrive. The opponent form still reads the whole list for its duplicate-name check, and the club screens still read every opponent to name the match rows.
- **What doesn't, on purpose:** lists held to a season, an age group, a team or a match: teams, seasons, age groups, an age group's or a team's players, the call-up pool, training sessions and plans, the exercise library, staff, a match's events, full stats and season records. Paging them would only complicate screens that need all of it (stats, pickers).
- **The contract** (`model/Paging.kt`):
  - `limit` (1–100; the app asks for `Paging.PAGE_SIZE`, 30) and `offset`. The answer is a page object with `hasMore`: the server reads `limit + 1` rows, and an extra row means another page.
  - **No `limit`, no paging:** the same endpoint returns the whole list as before, so app builds from before paging keep working.
  - Each page also says whether the viewer can see anything at all (`anyMatches`, `anyPlayers`, `anyOpponents`), so the app tells "nothing yet" from "nothing for these filters". Members get role counts for the whole club and for the search (`roleCounts`, `matchingRoleCounts`).
  - Orders end on the id, so rows with the same date or name keep one order from page to page.
- **Filters on the server:** each list's filters moved from the device to the query, since a device holding one page can't filter the rest: season, age group, team and Upcoming / Finished for matches; season, age group and search for players; role and search for members.
  - **Search** is case- and accent-insensitive on both sides: `SearchText.key` folds the query, and SQL folds the column with `translate(lower(...))` over the same letters, so "joao" finds "João" (`data/repository/SqlSearch.kt`). No Postgres extension is needed. `%` and `_` are matched literally.
  - **Players:** a season lists its age groups' pools plus players in no pool yet, as before; active players first, then by name.
  - **Matches:** Upcoming is every match neither finished nor cancelled, soonest first; Finished is newest first. The tab's All is Upcoming to its end, then Finished (`MatchesCursor`). Each page brings the scores of its started matches in one query, which replaces the request per match.
  - **Members:** admins, then coordinators, then members, each by name; one join with the accounts replaces a user lookup per member.
- **The club screen** gets each age group's pool size (`ageGroupPlayerCounts`) instead of every player and pool link, which it only used to count.
- **In the app:**
  - `LoadMoreEffect` (`components/LoadMore.kt`) asks for the next page once the list is within a few rows of its end, and `loadingMoreItem` shows a spinner under the last row.
  - A filter change loads the first page again, with a spinner in place of the list. A search waits for typing to pause (300 ms).
  - A refresh (returning to the tab, back from adding players) reloads as many rows as were on screen, so the list doesn't shrink under the user.
  - The Matches tab's live socket still updates, adds and removes matches among those loaded.
  - **One match list everywhere** (the developer, 2026-10-26): the club Matches tab keeps its filters, but its list is the team's and the age group's Games tab list, one shared component (`components/MatchList.kt`, `matchListSections`): "Upcoming · n" (with "Schedule" where allowed), then "Recent results · n", an empty card for an empty section. No "See all" (the developer, 2026-10-26): with paging each list shows what the server sends, the club's loading more as it scrolls, a team's and an age group's their recent results as sent. The date groups (Earlier, Today, This weekend…) are gone. Upcoming shows only the first section, Finished only the second, All both. Each page carries its list's `total` for the headings.
  - Disabling a player keeps their row in place; the server puts them last on the next load.

## 69. Filters Are Segmented, Sorts Are Chips

The developer, 2026-10-26: every filter looks like the match type's (All · Official · Tournament · Friendly), and every sort like the call-up's (Sort: Position · Name). Before, both were a row of chips (§67).

- **`SegmentedFilter`** (`components/SegmentedFilter.kt`): one outlined bar of segments, the selected one filled with the bar's colour (`ClubChrome`). `StatsFilterSegments` is now one use of it.
  - **One behaviour everywhere** (the developer, 2026-11-13; before, three: cut labels with a weighted animation, names that scrolled inside the outline, and a bar that ran past the screen's padding): every label is shown whole on one line, never cut to five letters, and a segment is as wide as its text needs. Narrower than the room, the bar stretches to fill it: a segment already wider than an equal share keeps its width and the rest share what is left equally (`fillWidths`, so "Todas as equipas" stays as it is while "Infantis B1" and "B2" grow alike). Wider, the bar is as wide as its segments and scrolls sideways, off the screen if need be. The outline scrolls with it, and `edgePadding` (the screen's side padding, `ScreenPadding.Horizontal`, passed by a bar at the screen's edges) is inside the scrolled content on both sides, so the first and last segments scroll clear of the edge. Left 0 for a bar in a card or in a row beside something. `shorten`, `insidePaddedContent`, `shortLabel` and `shortFilterLabel` are gone; Members' Pending reads "Pending · n" in full.
- **Where:** the club Matches status, a finished match's Events filter, Club settings → Members (portrait; landscape keeps its vertical list with counts, 34d, too narrow for five segments), the age group Games team filter, and the age group's List · Calendar switch. Full stats had its match type and team here until 2026-11-05, when its filters became chips that open sheets (§65).
- **Sorts** keep `FilterChipRow` with "Sort" as its leading label: the call-up's Position · Name and the team's squad sort.
- **The club Matches status** is now All · Upcoming · Finished, All by default: since the list shows Upcoming and Recent results together (§68), All is the natural first view.
- Dropdown pickers (season, age group, team on the club Matches tab) stay `FilterSelector`.

## 70. The Match Record After the Game

The developer, 2026-10-26: a game's record must be editable after it was played. A goal logged without seeing who scored, a card forgotten, or a game not followed live at all (no battery, no signal) left wrong or empty stats.

**Two kinds of game** (the developer's rule):
- **Followed live** (started and finished on the live console): what happened on the pitch is fixed. Who started, the substitutions and each player's minutes stay as they were, and the record itself never edits a substitution. A substitution's minute can be changed on its own, with its own rule (§97), and the minutes played follow it. Its **goals, own goals, assists and cards** can be corrected: added, changed (the scorer, the assist, the minute, the half) or deleted.
- **Not followed live:** once its kickoff time has passed, a scheduled match with a saved call-up gets **Enter result** next to Start match. The coach enters the half length, the goals and cards, and **each called-up player's minutes**, typed in. Saving finishes the match (`matches.entered_after_game`, `V27`). It has **no substitutions and no timeline**: its Timeline tab is hidden, and nobody is marked as having started.

**Always editable**, both kinds, by **any of the age group's staff** (`MANAGE_LIVE_MATCH`, the live console's permission, Staff by default). A game entered afterwards keeps its minutes editable.

**One request, the whole record:** `PUT /matches/{matchId}/record` (`SaveMatchRecordUseCase`, `SaveMatchRecordRequest`) carries every goal, own goal and card, plus, for a game entered afterwards, the half length and the minutes.
- **By id:** an event sent back with its `id` is updated in place, a missing one deleted, one without an id added. Goal-linked assists are rewritten with their goal (`assistPlayerId`, as on the live console); an assist logged on its own before §41's linking is kept by id or deleted, never created.
- **Why one request, not the live console's add/delete calls:** the editor is a draft (like the call-up, §62). Saving all at once rebuilds the stats once, in one transaction, so they never reflect half an edit.
- **Rules, the same as live:** our events are by a called-up player, except that one of our goals can have no scorer (not known, as the live console allows; 2026-10-28), and then no assist; a goal, own goal or assist only by someone who played (minutes > 0, started, or came on); an assist on our goal, by another player. The opponent's events are goals and own goals only, with no player. A card can go to someone on the bench. Minutes run from 0 to the match length (half length × halves).
- **Stats:** every save rebuilds `match_player_stats` with `MatchPlayerStatsCalculator` for the counts. A game followed live keeps each line's `started` and `minutesPlayed`; one entered afterwards takes the minutes sent (0 for a player left out). The match report's ratings are kept either way. A match finished before stats existed (§41: no `full_time_minute`) still gets none.
- **A game entered afterwards** gets each half its nominal length (`first_half_end_minute`, `full_time_minute`), so it reads like any finished match everywhere else: the report to-do, season stats, Full stats.

**Notifications:** a correction sends nothing (no "Goal!" for a goal entered after the game). The first entry of a game not followed live sends one push with the final result (the full-time push), and both update the club's Matches list live (§28).

**Client:**
- **Where:** an Edit (✎) action in a finished match's top bar, for its staff; Enter result in a past scheduled match's bottom bar, under Start match, once the call-up is saved.
- **The editor** (`matchrecord/MatchRecordScreen.kt`, logic in `MatchRecordLogic.kt`): the score the events make, then the events (tap one to edit it, "+ Add event" for a new one), the same cards as the finished match's Events tab. A game entered afterwards also has the half length and a minutes field per called-up player, with "Full match" to fill in the whole game. The minutes list is sorted by **Name** (the default) or **Position** with the call-up's sort chips and order (`minutesOrder`, `playerComparator`, §69); changing the order isn't a change to the record. As on Rate players, each box's keyboard action is Next, moving to the following player, and the last one's (Done) saves when Save is enabled (§11.6 has the Compose keyboard bug between boxes). A game followed live says its minutes and substitutions stay as they were.
- **The event sheet:** Goal · Own goal · Yellow · Red; for a goal or own goal, whose (our team or the opponent's); the player ("No scorer" first for our goal, the default), and for our goal with a scorer the assist ("No assist" first); the minute and, in a two-half game, the half. Goals and assists list only who played; cards list the whole call-up. The half follows the minute as it's typed, counted from kickoff (`periodForMinute`: up to the half length is the first half, past it the second) until it's picked by hand, for first-half stoppage time. The sheet pads for the keyboard (`imePadding`), so the minute and Done stay above it.
- **Half length** (a game entered afterwards): 30 minutes by default (`DEFAULT_HALF_LENGTH`, was 25), picked from the segmented bar. When the options don't fit, the whole bar, outline included, runs past the screen's padding to its edges and scrolls sideways (`SegmentedFilter(edgePadding = ScreenPadding.Horizontal)`, now every filter's behaviour, 2026-11-13) (2026-10-28, the developer's call; chips were tried first and weren't what was meant).
- **Save** is pinned at the bottom (Save result for a first entry, Save changes after), disabled with the reason above it while the minutes are out of range or a scorer has no minutes. Leaving with changes asks first.
- No new design canvas: the editor reuses the finished match's event cards, the segmented filter and the pinned bottom bar.

## 71. Games Not Played

The developer, 2026-10-26: a game whose date has passed without it being started gets its own section in the games lists, and a Home alert saying it's missing.

**When a game is "not played":** still `SCHEDULED` **2 hours after its kickoff** (`Match.isNotPlayed`, `NOT_PLAYED_AFTER`, in `common`, so the server and the app agree). Before that, a late start is still a start, and the game stays in Upcoming. Enter result (§70) is already offered from kickoff, so a coach doesn't have to wait for the 2 hours.
- **Before this:** a team's and an age group's Games tab only listed scheduled games from now on, so a game past its kickoff and never started vanished from both lists. The club Matches tab kept it at the top of Upcoming.

**The lists:** "Not played · n" sits between "Upcoming · n" and "Recent results · n" in the shared match list (`matchListSections`, §68), newest first, and only when there are some (no empty card). The developer's call: that's the order things happen in, the games to come, then the past games without a result, then the results.
- **Team and age group:** `TeamDetails` / `AgeGroupDetails.notPlayedMatches`; Upcoming leaves them out.
- **The club Matches tab:** a third server list, `MatchListStatus.NOT_PLAYED` (`GET /matches?status=NOT_PLAYED`). `UPCOMING` no longer includes them. The tab's Upcoming status loads Upcoming then Not played, and All loads Upcoming, Not played, then Finished (`MatchesCursor`).
- **Older app builds** asking for `UPCOMING` no longer get these games there. That's accepted: they're the rows needing action, and the app update shows them.

**The Home alert:** `MATCH_NOT_PLAYED`, one per game, oldest first, "Result missing: Sub-15 A vs Fontelas" with the day it was due and how long ago, in amber. Three or more group into one expandable row, like the reports (§41). Tapping it opens the match, where Start match and Enter result are.
- **Who sees it:** whoever can enter the result, `MANAGE_LIVE_MATCH` (§70): admins, coordinators and platform admins for the whole club, and the age group's staff by default.
- **It clears** when the game is started, its result is entered, or it's cancelled.


## 72. Squadcall for Coaches: a Second Product on Shared Code

The developer, 2026-10-27: a lighter, separate product for a coach on their own (REQUIREMENTS §5c, Phase 9). *Planned; nothing is built yet.*

**Two apps, two servers, two databases, one codebase.**
- **Separate apps:** "Squadcall for Clubs" (today's app, every platform) and "Squadcall for Coaches" (Android, iOS and the web), each with its own store listing, app id, name and icon.
- **Separate servers and databases:** the coach product has its own Ktor server, Postgres database and Railway service. Coach data can never reach a club's, each product scales and is priced on its own, and the coach database has none of the clubs' configurable permissions, parents or training; its only member roles are owner and staff (see "One schema, the coach's a subset" below).
- **Shared code:** what the two have in common, above all the live game sync, but also the models, the game use cases and the stats, is written once.

**The server split:**
- **`:server:core`**, a shared module: the game use cases (live sync, events, lineup, minutes, the record after the game §70, stats), `MatchPlayerStatsCalculator`, `LiveMatchBus`, `ClubMatchesBus`, `TransactionManager`, the repository interfaces, and the login code (password hashing, tokens, refresh). The models stay in `common`.
- **`:server:clubs`** (`server/clubs`, renamed from `:server` in step 2) and **`:server:coach`**: each with its own routes, Koin setup, migrations and deploy.
- **Permissions behind an interface:** today 84 use cases call `CheckUserPermissionUseCase` with club roles and configurable permissions (e.g. `MANAGE_LIVE_MATCH` in `AddMatchEventUseCase`). That call becomes an `AccessPolicy`, provided by each server:
    - **clubs:** today's rules, unchanged;
    - **coach:** the owner has full access to the whole space, and staff to the age groups they're on (step 3c-2, below), limited only by the space's plan: stats from Basic, following live and training on Pro, and the limits on age groups and on members per age group (REQUIREMENTS §5c; built 2026-11-02, "Plans, as built" below). Over a limit after going down a plan, the earliest added members and the earliest created age groups keep working; the rest is kept but refused until the plan allows it.
- **Plan limits are enforced on the server**, not only hidden in the app, so a modified app can't get round them.
- **Shared tables:** the shared Exposed repositories need the game tables (matches, call-ups, events, stats) to be identical in both databases. Each server owns its migrations, and a test on each runs its migrations and checks with Exposed that they match the shared table definitions, so the two schemas can't drift apart unnoticed.
- **Order:** the shared module and `AccessPolicy` come first, with the clubs server moved onto them and its tests unchanged, before any coach code exists.
- **`AccessPolicy`, as built** (2026-10-29, step 1): `domain/access/AccessPolicy.kt` asks by intent, not by role: `requireMember`, `requireViewGames`, `requireManageMatch`, `requireManageCallUps`, `requireManageLiveMatch`, `requireSeeRatings`, each with a `GameScope` (club, and team or age group), plus `allowed { }` for a screen's yes/no flags.
    - **Clubs:** `ClubAccessPolicy` makes each check through `CheckUserPermissionUseCase` with the same arguments the use cases passed before, so behaviour is unchanged (`ClubAccessPolicyTest` pins each one). Players and parents can only ever pass `requireViewGames`, the policy's single read path.
    - **On it now:** the 22 game use cases: creating, editing and deleting matches, call-ups, the live game (start, pause, resume, minute, status, events, pitch), the record and report, match details, the live feeds (score, events, the match's and the club's updates), and the stats (team and age group season records, full stats, a player's season stats). Full stats' ratings gate is `requireSeeRatings` (it was the training rating check, the same roles).
    - **Not on it:** every club-only use case. They keep `CheckUserPermissionUseCase`. (The structure use cases joined it in step 3c-1, and listing a club's matches, `GetMatchesUseCase`, in step 3c-3, below.)
    - **Where:** the interface is in `:server:core` (step 2, below); `ClubAccessPolicy` stays in the clubs server.
- **`:server:core`, as built** (2026-10-29, step 2): `server/core`, a plain JVM module (`api` on `:common`, coroutines and datetime; bcrypt and logback inside), with no Ktor, no Exposed and no club roles. The clubs server (`:server:clubs`) depends on it with `api`. Files kept their packages, so no import changed.
    - **In it:** the 24 game use cases (the 22 on the `AccessPolicy` plus `NotifyMatchEventUseCase`, the live game's pushes, and `MatchTeamSize.kt`); every repository interface and every service interface (`TransactionManager`, `LiveMatchBus`, `ClubMatchesBus`, `PushNotificationService`, `ImageStorage`, `EmailService`, `CurrentPasswordGuard`); `MatchPlayerStatsCalculator`; the exceptions; `AccessPolicy`; and the helpers they need: `ImagePaths`, `PublicImageLinks` (a goal push's images) and `ratingsOpen` (full stats counts ended trainings).
    - **Training in core** (2026-11-03): the ten training use cases moved from the clubs server to `:server:core` (`GetTrainingSessionsUseCase`, `GetTrainingSessionUseCase`, `CreateTrainingSessionsUseCase`, `SaveTrainingSessionUseCase`, `ChangeTrainingSessionUseCase`, `TrainingExercisesUseCase`, `TrainingRatingsUseCase`, `TrainingStatsUseCase`, `GetTrainingPlansUseCase`, `SaveTrainingPlanUseCase`), behind four new `AccessPolicy` checks and the plan's:
        - `requireViewTraining` (sessions; on the clubs server the same as `requireViewGames`, players and parents included), `requireViewTrainingPlans` (club members and the age group's staff, never players or parents), `requireManageTraining` (`MANAGE_TRAINING`, configurable) and `requireRateTraining` (coordinators and the age group's staff). The clubs server's rules are unchanged; its old `TrainingAccess.kt` checks became `ClubAccessPolicy`'s.
        - `requireTrainingInPlan(clubId)`, asked after each access check: does nothing on the clubs server; on the coach server `PlanLimits.training` (Pro), else `PlanLimitException` (403 `PLAN_001`). Full stats leaves the trainings out without it.
        - The routes (`trainingRoutes()`, the training-plans routes moved there from the clubs server's age group routes) are in `:server:web`, registered by both servers. The training tables are in `sharedTables`; the coach database creates them in `V6__training.sql`, as the clubs database has them after its V15–V28.
        - The coach's access: everything in training goes with the age group (`inAgeGroup`), for the owner and the age group's staff, like the games.
        - Deleting a coach account: their own space's training goes with it (ratings and session exercises, then sessions, exercises and plans); in other spaces, their plans and ratings stay under that space's owner, and a session they cancelled keeps no name. Tested in `CoachTrainingTest`.
    - **Still in the clubs server:** the Exposed repositories and `Tables.kt`, the routes and Koin setup, `CheckUserPermissionUseCase` and `ClubAccessPolicy`, the login and account use cases, and every club-only use case. The use case tests stay there too, since they run the real club permission check through `ClubAccessPolicy`.
    - **The rename:** today's server moved to `server/clubs` as `:server:clubs` in the same step (the developer, 2026-10-29), so the coach server can sit beside it as `server/coach`. `:server` is now only the folder that holds them. Its Dockerfile is `server/clubs/Dockerfile`, building `:server:clubs:buildFatJar` into `clubs-all.jar`; CI runs `:server:core:test :server:clubs:test`; locally it's `./gradlew :server:clubs:run`, with dev images in `server/clubs/uploads`. Railway's server service needs its Dockerfile path and Watch Paths updated to match (§17).
- **One schema, the coach's a subset** (the developer, 2026-10-29): the coach database reuses the clubs' tables for accounts, structure and games instead of having its own. A coach's **space is a `clubs` row**, and its **members are `club_members` rows**: the owner as `CLUB_ADMIN`, invited staff with one staff role. Per-age-group staff (the plan's members per age group) are `age_group_staff` rows. So every Exposed repository is shared as is. The coach database leaves out parents' links, invites, configurable permissions and training (`clubsOnlyTables`). The other option, its own `spaces`/`space_members` tables, would have meant splitting the club, user, player and age group repositories and their interfaces into shared and clubs-only parts.
- **Keeping clubs, members and seasons out of the coach's way** (the developer, 2026-10-29: they must not add entropy). In the coach product they're plumbing, never features:
    - **Access is per age group, through `age_group_staff`** (a user linked to an age group): a coach sees and manages the age groups they're staff on. The owner is staff on every age group of the space. This is the table that links users to age groups, so no new one is needed.
    - **The space (`clubs`) is created at sign-up**, with the coach as its owner (`club_members`, `CLUB_ADMIN`), and is never named a club, listed, switched or edited as one in the coach app. Only what a coach needs from it is shown: the sport, a name and a logo.
    - **`club_members` only says who belongs to the space and who owns it** (owner or staff). It drives the plan's member limits and who may invite, nothing else.
    - **Seasons are automatic:** the current one is created or picked from the date when a coach creates an age group, and the app only shows a season where stats need one (a season picker on stats). No season screens.
    - **Coach code doesn't build on them beyond this.** A coach feature that seems to need more of the club, its members or seasons is a decision for the developer first.
- **`:server:data`, as built** (2026-10-29, step 3a): `server/data`, a plain JVM module (`api` on `:server:core` and Exposed): `Tables.kt` with `sharedTables` and `clubsOnlyTables`, every Exposed repository and `toUuid`. Each server keeps its own connection, Flyway migrations and Koin bindings.
    - **The schema test:** `SchemaCheck` (`:server:data`'s test fixtures) creates a scratch database on the tests' Postgres, runs a server's migrations, and returns what Exposed (`statementsRequiredToActualizeScheme`) would still change for the given tables. `ClubsSchemaTest` expects nothing for all the tables. Its first run found two drifts, fixed in `Tables.kt` to match the live database (PROCESS_FLOWS §12).
    - **Railway:** the clubs server's Watch Paths gain `/server/data/**`.
- **The coach server, as built** (2026-10-29, step 3b): `server/coach` (`:server:coach`, package `com.sportssoftw.squadcall.coach`), on `:server:core`, `:server:data` and a new `:server:web`.
    - **Shared sign-in:** `JwtTokens` (core) signs and verifies the tokens, one instance per server with its own secret and audience (clubs `JwtConfig`, coach `CoachTokens`, `squadcall-coach-users`), so a token from one product is refused by the other. `LoginUseCase`, `RefreshTokenUseCase` and `RegisterUseCase` moved to core. Sign-up runs each server's `NewAccountListener`s; the clubs server's `AcceptInvitesOnRegister` accepts the invites waiting for that email, as before.
    - **`:server:web`:** `installSquadcallApi(tokens, realm)` installs what both APIs share (JWT `auth-jwt`, JSON, WebSockets, `StatusPages` with every exception's status and `ErrorResponse`, the server-time header); `configureCors` and `ApplicationCall.userId` moved there too. The clubs server calls it with `JwtConfig` and adds CORS; the coach server has no web client, so no CORS.
    - **Config (`CoachConfig`):** the clubs server's variable names on its own Railway service: `APP_ENV`, `SERVER_PORT` (8090 locally, 8080 in its image), `JWT_SECRET` (its own), `DATABASE_HOST`/`PORT`/`USER`/`PASSWORD`/`NAME` (`squadcall_coach_dev` locally, `squadcall_coach_production` by default in production). In production the host, password and secret are required.
    - **Database (`CoachDatabase`):** Flyway with the coach's own `db/migration`. `V1__shared_tables.sql` is `sharedTables` exactly as the clubs migrations V1..V30 leave them (pg_dump of those tables from a database migrated with the clubs migrations), so every constraint name and default matches. Locally (not in production) the database is created when missing, so it runs on the same Postgres as the clubs server, and in CI, with nothing to set up.
    - **API so far:** `GET /` and `/v1/auth/register`, `/login`, `/refresh` (the clubs server's requests and responses).
    - **Tests:** `CoachSchemaTest` (the migrations against `sharedTables`) and `CoachApplicationTest` (boots the server; sign up, a taken email, sign in, refresh, a wrong password). CI runs `:server:web:test` and `:server:coach:test` too.
    - **The tests' own database** (the developer, 2026-10-30): the tests boot the whole server, which signs up accounts and sets up spaces, so `:server:coach:test` runs on `squadcall_coach_test` (`DATABASE_NAME`), created when missing, never on the dev database. It's dropped once they've run, failed or not (`dropTestDatabase`, which `test` is finalized by; `DropTestDatabase.kt` drops only a `_test` database on a local server). Before this, 55 test accounts and their spaces had piled up in `squadcall_coach_dev`.
    - **Two kinds of server tests, on both servers** (the developer, 2026-10-30): the business rules are tested with mocks (the use cases, `CoachAccessPolicyTest`, `StaffInvitesTest`, as the clubs server's use case tests), and **integration tests** start the whole server on a real Postgres and call its endpoints (`CoachApplicationTest`, `CoachSpaceTest`, `CoachStaffTest`, `CoachGameTest`, `CoachLiveTest`). They catch what a mock can't: a missing Koin binding, a route at the wrong path, migrations that don't match the shared tables, and the SQL itself (a code used once, in one `UPDATE … WHERE used_at IS NULL`). Each server's integration tests run on that server's own test database, created when missing and dropped once they've run, never on its dev database. The schema tests stay as they are (a scratch database each).
        - **The clubs server gets the same, planned:** today its tests are mock-based, apart from `ClubsSchemaTest` and two that only start the server (`ApplicationTest`, `CorsTest`, on `squadcall_dev`, writing nothing). It will move them to its own test database, `squadcall_test`, dropped after the run as on the coach server (`dropTestDatabase`), and add integration tests for its main flows (sign-up and invites, a club's structure, a game from scheduling to stats, the live feeds).
    - **Deploy:** `server/coach/Dockerfile`, building `:server:coach:buildFatJar` into `coach-all.jar`. Railway: a new service and Postgres database (see the PR), Watch Paths `server/coach/**`, `server/core/**`, `server/data/**`, `server/web/**`, `common/**` and the root build files. The clubs server's Watch Paths gain `server/web/**`. The production workflow doesn't deploy the coach server yet.
- **The structure on the `AccessPolicy`, as built** (2026-10-30, step 3c-1): the age group, team, player and opponent use cases moved to `:server:core` and ask the policy, like the game ones. The clubs server's checks are unchanged: each new method is the exact `CheckUserPermissionUseCase` call the use case made (PROCESS_FLOWS §1.1b, pinned by `ClubAccessPolicyTest`), and the use case tests still run the real club check through `ClubAccessPolicy`.
    - **Moved (24 use cases):** `CreateAgeGroups`, `UpdateAgeGroup`, `GetAgeGroups`, `GetAgeGroupDetails`; `CreateTeam`, `CreateTeams`, `UpdateTeam`, `DeleteTeam`, `GetTeams`, `GetTeamDetails`, `GetTeamPlayers`; `CreatePlayers`, `UpdatePlayer`, `GetPlayers`, `GetPlayer`, `AddPlayersToAgeGroup`, `RemovePlayerFromAgeGroup`, `GetEligiblePlayersForAgeGroup`, `GetAgeGroupPlayersByClub`; `CreateOpponent`, `UpdateOpponent`, `GetOpponents`, `GetOpponentList`, `GetOpponentDetails`; with `OpponentRules` and `dropFromUpcomingCallUps` (also used by disabling a player).
    - **New checks, by intent:** viewing the club's lists (`requireViewClub`) and which age groups they show (`visibleAgeGroupIds`, null for all), staff-only reads (`requireStaff`, `requireViewOpponents`, `requireViewMembers`), and one per action: create age groups, edit an age group, manage its staff, manage teams (create and delete), edit a team, create and edit players, manage the pool, create and edit opponents. The screens' `can*` flags are `allowed { }` over the same checks, so a button shows only where the action would pass.
    - **A player's emails** (the player's own and the parents') are clubs-only: they become club members, parent links or invites. That code moved out of the two player use cases into the clubs server's `ClubPlayerContacts`, behind a `PlayerContacts` interface in core. `PlayerContacts.None` refuses any email (400), so the coach server never drops one silently.
    - **Still in the clubs server:** seasons, staff (`AddStaffToAgeGroup`, `GetAgeGroupStaff`), disabling and reactivating players, photos and logos, the club's own use cases, and `visibleAgeGroups` (now behind `CheckUserPermissionUseCase.visibleAgeGroupIds`).
- **The coach's space and access, as built** (2026-10-30, step 3c-2):
    - **`CoachAccessPolicy`** (the developer, 2026-10-30): the **owner** (the space's `CLUB_ADMIN`) may do everything in every age group of the space, by that rule, not by `age_group_staff` rows: a new age group needs nothing more, the owner can't be removed from one, and they keep access whatever the plan. **Staff** (any other member) may do everything in the age groups they're on (`age_group_staff`), and what belongs to the whole space (its opponents, adding players). **Only the owner** creates age groups and manages staff. A staff row only counts for an age group of the same space, and an inactive account is refused, as on the clubs server. `visibleAgeGroupIds` is null for the owner, the staff's own age groups otherwise.
    - **The plan's member limit counts the owner:** "up to 3 per age group" on Basic is the owner and two staff (REQUIREMENTS §5c). Enforced since the plans (below).
    - **First setup:** `POST /v1/space` (`SetUpSpaceRequest`: name, sport, the first age group, the first team's name and size) creates, in one transaction, the space (a `clubs` row), the owner's membership, the current season, the age group and the team, and returns them (`SpaceSetup`). Refused (409) once the account owns a space; being staff in others doesn't count (below). `GET /v1/spaces` lists the spaces the coach is in (below); the earlier `GET /v1/space` (one space, 404 before the first setup) is gone.
    - **Seasons are automatic** (`CoachSeasons`): the European season running today, July 1st to June 30th, named like the clubs' ("26/27"), found by its dates or created the first time it's needed. `CreateAgeGroupsRequest.seasonId` is now optional: the clubs server still requires it (400); the coach server fills in the current season when it's left out, after checking the caller may create age groups, so no one else's space gets a season.
    - **The structure routes** (`StructureRoutes.kt`): the clubs server's paths, parameters, requests and responses for age groups, teams, players and opponents, on the shared use cases, so the apps can call both servers the same way. Left out: staff, photos and logos, disabling players, the season record, full stats and the matches (step 3c-3).
    - **Kept away from the clubs-only tables:** the coach database has no `user_players` or `invites`, so `ClubRepository.getMemberships` (`club_members` only) finds the coach's space instead of `getClubsByUser`, and a player's linked guardians come from `PlayerContacts.guardiansLinked` (0 on the coach server) instead of the player repository.
    - **Shared services:** the in-memory buses (`KotlinFlowMatchBus`, `KotlinFlowClubMatchesBus`) moved to `:server:core`; the coach server sends no pushes yet (`NoPushNotifications`), until its own Firebase app.
    - **Tests:** `CoachAccessPolicyTest` (owner, staff, outsiders, another space's age group), `CoachSeasonsTest`, and `CoachSpaceTest`, which runs the first setup and the structure routes on the coach database and checks an outsider is refused.
- **The game routes, shared, as built** (2026-10-30, step 3c-3): `gameRoutes(tokens)` in `:server:web` (`presentation/routes/GameRoutes.kt`) serves the games at the same paths on both servers: `/matches` (the list and its pages, create, details, edit, delete, status, start, line-up, pause, resume, minute, events and score, the call-up, the record, the report), the two WebSockets (`/matches/{matchId}/live` and `/clubs/{clubId}/matches/live`), the season records and full stats (`/teams/{teamId}/…`, `/age-groups/{ageGroupId}/…`) and a player's season stats (`/players/{playerId}/season-stats`).
    - **Moved, unchanged:** the clubs server's `MatchRoutes.kt` and those endpoints from its team, age group, player and club routes. Each server mounts `gameRoutes` with its own tokens (clubs `JwtConfig`, coach `CoachTokens`), which the WebSockets check from their `token` query parameter, so a token of the other product is closed out there too. The use cases come from each server's Koin container (`:server:web` now uses `koin-ktor`).
    - **`GetMatchesUseCase`** moved to `:server:core` on the `AccessPolicy`: a team's matches behind `requireViewGames`, the club's behind `requireViewClub`, narrowed by `visibleAgeGroupIds` (the same calls as before on the clubs server).
    - **The coach server's wiring:** the game use cases, the match stats and report repositories, the live bus, and training, with the same Exposed repositories as the clubs server (until 2026-11-03 there was none, `NoTrainingSessions` and `NoTrainingRatings`). `PublicImageLinks` has no public URL: there are no pushes yet.
    - **Tests:** `CoachGameTest` (a game scheduled, called up, kicked off, a goal, full time, then the list, the season record, full stats and season stats; an outsider refused) and `CoachLiveTest` (the owner gets the live update; a clubs-audience token and an outsider are closed out), the first WebSocket tests in the project.
- **Staff invites, as built** (2026-10-30, the last coach-server step; the developer chose codes over emails):
    - **A code per person and age group:** `POST /v1/age-groups/{id}/invites` (the owner, `requireManageStaff`) returns a `StaffInvite`: six characters from an alphabet without 0/O, 1/I/L, shown as "K7Q-4MZ", valid 7 days. `GET` lists the codes still waiting, `DELETE …/invites/{code}` withdraws one.
    - **Using one:** `POST /v1/invites/{code}/accept`, signed in, typed in any case with or without the dash: the account joins the space (`club_members`, `MEMBER`) if it isn't in it, and becomes staff on the code's age group (`age_group_staff`, `COACH`). Refused when the code is unknown (404), used (409), expired (400), or the account owns that space or is already staff on that age group (409). Being in other spaces, its own included, doesn't matter (below). Single-use is enforced by marking the code used in the same transaction, only if it wasn't already.
    - **Taking someone off:** `DELETE /v1/age-groups/{id}/staff/{userId}` (the owner) removes the staff row; off their last age group of the space, the membership goes too. The owner can't be removed.
    - **A table of the coach's own:** `staff_invites` (`V2__staff_invites.sql`, `coachOnlyTables`), its rows going with their age group. `CoachSchemaTest` now checks `sharedTables + coachOnlyTables`.
    - **By email** (the developer, 2026-11-02; REQUIREMENTS §5c): `POST /v1/age-groups/{id}/invites` takes an optional `CreateStaffInviteRequest(email, language)`; no body (older app builds) or an empty address is a code to share by hand, as before. With an address, the code is stored with it (`staff_invites.sent_to`, `V3__staff_invite_email.sql`), returned as `StaffInvite.email`, and emailed by `CoachEmailService` (`StaffInviteMailer`) once the transaction commits: who invites, the age group and space, the code, until when, and how to join (☰ → Join with a code), in Portuguese for `language` "pt" and English otherwise (the owner's app language; the first coach email that isn't English only). Names are HTML-escaped in the body.
        - **The email only carries the code:** whoever gets it signs up with any address and enters it. It isn't bound to the address, so signing up with another one works, and nothing joins on sign-up as the clubs' `Invites` do.
        - **Refused (400, `ValidationException`):** an address that isn't one; more than `DAILY_EMAILED_INVITES` (20) emailed by the owner in the last 24 hours, so the app can't be used to send mail in bulk (a shared code isn't limited); and an email Resend didn't take, after which the code is withdrawn again, so no code is left that its person never got. `ResendSender.send` now returns whether Resend took the email for this; the other emails still ignore it. With no `RESEND_API_KEY` on a local server (and the tests, which clear the key so they never send), an emailed invite counts as sent and its code is logged (`CoachEmailService`, the developer, 2026-11-04: invites were refused when tried locally); deployed, a missing key still refuses it.
        - **The app:** Invite staff has a "Send a code by email" section above the codes (an address, checked before sending, `InviteEmail`, and Send); a 400 shows "Couldn't send the email. Try again later, or create a code and share it." Emailed codes show "Sent to …" in the list.
    - **Config:** `APP_ENV=staging` now counts as deployed like `production` (`CoachConfig.deployed`): the database host and password and `JWT_SECRET` are required, and the database is never created by the server.
    - **Tests:** `CoachStaffTest` (a code shared, used in lower case without the dash, the staff seeing and managing only that age group, refused to invite or create age groups, the code refused a second time and for the owner, a second age group, removed from both and out of the space; a withdrawn code; an emailed code refused for a bad address, and created locally with no Resend key), `StaffInvitesTest` (the code alphabet, typing it any way, an expired code), `EmailedStaffInvitesTest` (sent and stored with the address, nothing sent for a shared code, the daily limit, withdrawn when not sent, the email's languages and escaping, counted as sent locally with no key and not deployed) and the app's `InviteEmailTest`.
- **On Railway staging** (2026-10-30): the `coach-server` service (`server/coach/Dockerfile`, from `develop`, the Watch Paths above, a public domain on port 8080) and its own Postgres database, in the staging environment next to the clubs server. Its variables: `APP_ENV=staging`, its own `JWT_SECRET`, and `DATABASE_*` referencing the coach database's `PG*` variables. Railway waits for the commit's CI checks before deploying. Production comes with the coach app's launch: the same setup in the production environment, and `deploy-production.yml` deploying it on a release.
- **Then:** the app split (below).

**The app split:**
- **`app/shared`** keeps the screens, view models, use cases and the repositories both apps use.
- **A clubs module and a coach module**, each with its own Koin module (its own repository implementations where they differ, its own server URL), its own top-level navigation (the clubs app has the club switcher, Club settings, members, permissions; the coach app goes straight to the coach's space) and its own strings.
- **Entry points:** today's Android, iOS, web and desktop apps start the clubs module; a second Android app module and a second iOS target start the coach module.
- **Split-1, as built** (2026-10-30): **`:app:clubs`** (`app/clubs`), a Kotlin Multiplatform module on the same targets as `app/shared` (`api` on it). The clubs app looks and behaves exactly as before.
    - **In it:** the clubs app's shell, `App()` and its navigation graph (`AppNavigation`), its Koin (`clubsModule` and `initKoin`), the iOS entry (`MainViewController`, `startKoinIOS`), and the clubs-only screens with their view models: the club list (`dashboard`), the club's home and players (`clubdetails`), Club settings, members and permissions (`editclub`, `clubmember`), seasons (`createseason`), and staff from the club's members (`addstafftoagegroup`, `createstaff`). Their tests (`ClubThemeTest`, `ClubPagingTest`, `RoleLockTest`) moved with them.
    - **Still in `app/shared`:** every other screen, the routes (`Screen`), the navigator, the repositories and use cases, and training. Training stays shared: Age Group Details and Player Details embed it, and both apps have it (the coach app since 2026-11-03).
    - **Koin:** `app/shared`'s `startSquadcallKoin(appConfig, pushTokenProvider, appModules)` starts the shared modules plus an app's own; the clubs app's `initKoin` passes `clubsModule`, so the platform entry points didn't change.
    - **Resources:** the strings and images stay in `app/shared`, whose `Res` class is now public (same package, `squadcall.app.shared.generated.resources`), so the apps' modules use them as before. Two shared declarations the moved code uses became public (`SPLASH_ENTRY`, `shortFilterLabel`).
    - **Platforms:** `androidApp`, `desktopApp` and `webApp` depend on `:app:clubs`. The iOS framework is built by `:app:clubs`, still named `Shared` (so `import Shared` is unchanged); Xcode's build phase runs `:app:clubs:embedAndSignAppleFrameworkForXcode`.
    - **CI:** the staging and web workflows also run on changes under `app/clubs/**`.
- **Split-2a, as built** (2026-10-30): the coach app, from sign-up to the space's home.
    - **`:app:coach`** (`app/coach`, package `com.sportssoftw.squadcall.coach`): a Kotlin Multiplatform module on `app/shared` (`api`), Android and iOS targets only. In it: `CoachApp()` and its navigation (`CoachNavigation`: Splash, Sign in, Sign up, the first setup, the space's home), its Koin (`coachModule`, `initCoachKoin`), the space's repository and use cases (`GET`/`POST /v1/space`), and its own strings (`composeResources`, EN and PT, `Res` in `squadcall.app.coach.generated.resources`; shared text still comes from `app/shared`'s).
    - **`:app:coachAndroidApp`** (`app/coachAndroidApp`): app id `com.sportssoftw.squadcall.coach`, so it installs next to the clubs app; the clubs app's flavours (dev `.dev` on this machine's coach server at port 8090, staging `.stg` on the coach server's Railway domain, prod still a placeholder), named "Squadcall Coach Dev/Stg" and "Squadcall Coach". Its icon (the developer's, 2026-11-09) is the mark on white, the clubs app's on carbon: an adaptive icon (`@color/ic_launcher_background` and the mark's foreground per density) with a legacy `ic_launcher.png`; no round icon (Android 8+ shapes the adaptive one, Android 7 shows the square one). **The launch: one splash, the system's** (the developer, 2026-11-09: two splashes showed one after the other, Android's own and the app's; the splash mark the designer's, the same for both apps). On Android, `core-splashscreen` (1.2.0, so every version has it, not only 12+): the activity's starting theme (`Theme.Squadcall.Starting`, `Theme.SquadcallCoach.Starting`) draws `drawable-*/splash_icon` (240dp, the mark in its middle) on carbon, then `postSplashScreenTheme` is the app's theme; `installSplashScreen()` with `setKeepOnScreenCondition` keeps it on screen while the app's `SplashScreen` route is still there (`LaunchSplash`, which the route finishes when it leaves composition, after the navigation's transition), so the app opens straight onto Login or Home and the app's splash is never seen. Not after a rotation or a process restore (`savedInstanceState`), which don't start at the splash, and never longer than 20 seconds whatever happens (the session check's HTTP timeout is 15s). An error in the check doesn't hold it: only a 401 sends the user to Login, anything else lets them in with the stored session, and the next screen shows its own retryable error (`CheckAndRefreshSessionUseCase`). On iOS the launch screen can't be held, so `UILaunchScreen` shows `LaunchMark` on `LaunchBackgroundColor` (the same carbon) and the app's `SplashScreen` is drawn the same: the mark alone in the middle (`SquadcallMark`, 122dp: the dots 87pt wide, as `LaunchMark`), no name, so the hand-over doesn't show; on the web and desktop it's the only splash. **The coach app's mark is on white**, as on its icon (the developer, 2026-11-09; first put on the clubs app by mistake): `windowSplashScreenIconBackgroundColor` white on Android (`Theme.SplashScreen.IconBackground`; the disc is the icon's middle two thirds, 160dp, where the image keeps the mark; Samsung draws it as its own rounded square), on iOS a `LaunchMark` made from the Android image with a white tile drawn in (123pt), since a launch screen can't add one, and in the app the Compose splash and the login draw `SquadcallMark` on the same white tile (`LocalMarkOnTile`, provided by the coach app's `CoachApp.kt`; the tile is the mark's whole size). The tile is a rounded square (corners a third of its side, `TILE_CORNER`), not a circle (the developer, 2026-11-09: the login's circle didn't look like the launch splash, which Samsung's launcher draws as a rounded square; a Pixel draws Android's launch disc as a circle, which the app can't change). The clubs app's is the mark alone on carbon, as on its icon, at launch and in the app. **No Firebase wired yet** (no Crashlytics, no pushes). The developer registered the coach app on 2026-10-30 in its own Firebase project, `the coach Firebase project`, for the three ids (`.dev`, `.stg` and production): `app/coachAndroidApp/google-services.json`, committed like the clubs app's. The Google Services and Crashlytics plugins, and pushes, come later (below).
    - **The coach iOS app** (`app/coachIosApp`, 2026-11-02; the developer chose a project of its own, as the Android app is a module of its own): an Xcode project like `app/iosApp`, whose build phase runs `:app:coach:embedAndSignAppleFrameworkForXcode`. `:app:coach` builds the framework, named `Coach` (`import Coach`), with `MainViewController()` (`CoachApp()`) and `startCoachKoinIOS(baseUrl, isDebug, appVersion)`. Bundle id `com.sportssoftw.squadcall.coach`, the Android app's. Three build configurations, as the Android flavours, so all three install side by side: **Debug** (`.dev`, "Squadcall Coach Dev", `http://localhost:8090/v1`, the simulator's own machine), **Staging** (`.stg`, "Squadcall Coach Stg", the coach server's Railway staging domain; Release's settings with a `STAGING` Swift flag, and `KOTLIN_FRAMEWORK_BUILD_TYPE = release`, since the Kotlin plugin only knows Debug and Release) and **Release** ("Squadcall Coach", production, still a placeholder). The shared scheme `coachIosApp` runs Debug and archives Release; pick Staging in the scheme, or `xcodebuild -configuration Staging`. The version is `MARKETING_VERSION` 1.1.0 (the Android app's) and build 1. Its icon is the Android one's, the mark on white, at 1024 (the developer's, 2026-11-09). **No Firebase on iOS** (no Crashlytics, no pushes, `NoOpPushTokenProvider`): it isn't registered there yet, and there's no device to test pushes on (the developer, 2026-11-02; launch readiness, REQUIREMENTS Phase 9). Checked with `xcodebuild … -sdk iphonesimulator build` for the three configurations; this Mac is Intel and the iOS targets are arm64 only, so it isn't run in a simulator here, as with the clubs iOS app.
    - **Where sign-in leads, per app (`SignedInHome`):** Splash and Sign in are shared, and each asked for the user's clubs to choose between a single club and My clubs. They now ask the app's own `SignedInHome`, bound in its Koin module: the clubs app's `ClubsSignedInHome` makes the same choice as before (and keeps the clubs' colours); the coach app's `CoachSignedInHome` opens the space, or the first setup when `GET /v1/space` answers 404. A failed check opens the home, which shows its own error and retry. Sign in's callbacks became one, `onSignedIn(home)`, and its "Forgot password?" is hidden when the app passes no handler (the coach server has no password reset yet).
    - **Routes:** `Screen.CoachHome` ("space") and `Screen.SpaceSetup` ("space-setup") are declared in `app/shared`'s `Screen`, with every other route, because the saved back stack is a sealed-class list; their screens are in `:app:coach`.
    - **First setup** (`SpaceSetupScreen`, REQUIREMENTS §5c): one form for the space's name and sport, the first age group (one or two birth years, name, team size) and the first team's name, sent as one `SetUpSpaceRequest`. The season isn't asked for: the screen names the one running today (July to June, "26/27", as the server names it). A blank age group name is "Sub N" from the birth year, and a blank team name the age group's. A 409 (the account already has a space, e.g. set up on another device) opens the space. It reuses Create age groups' fields (`AgeGroupSpanTypeField`, `YearOfBirthField`, `TeamSizeField`), now public. The rules are in `SpaceSetupForm`, tested by `SpaceSetupFormTest`.
    - **The space's home** (`CoachHomeScreen`): the space's name and sport in the top bar, never called a club, and the age groups the coach sees (all of them for the owner, their own for staff), from `GET /v1/age-groups?clubId=` with the space's id. Opening one comes in Split-2b, with the shared screens.
    - **Spaces, their details and an age-group wizard** (the developer, 2026-11-09; designs "Os meus espaços", "Detalhes do espaço", "Assistente: Adicionar escalões"): the coach app shows the coach's **spaces**, each named after its coach ("Espaço de Ana Silva") with one opponents list, instead of a list of age groups. An age group is named after the club it plays for ("Povoense - Sub 11", the club's name being the part before " - ") and has that club's crest (`age_groups.logo_url`, §57); there's no club of its own, so a space with age groups of two clubs still has one opponents list. Sport stays per space (the designs' sport per age group isn't used).
        - **Space details** (`SpaceDetailsScreen`, `Screen.SpaceDetails(spaceId)`; `GET /v1/spaces/{id}`, `PROCESS_FLOWS.md` §13.7) is **"O meu espaço"** since Home v2 (below): the owner's only, from the ☰ menu. Tabs "Adversários" (the shared `OpponentsBrowser`) and "Definições" (`SpaceSettings.kt`: name and sport read-only, the Plan card, "Escalões deste espaço", each row opening its age group or, from its ⋮, Editar, where the age group is also deleted; import, delete the space). Side by side with no tabs on a wide window that isn't short (`isWide` and not `shortWindow()`: a tablet, an unfolded foldable, desktop), with "Novo adversário" floating in the opponents' pane; tabs otherwise, a phone lying down included, where the button would cover Definições (`mySpaceSideBySide`, `MySpaceLayoutTest`). The opponents list leaves room under its last row for the button. Staff don't get this screen: they join age groups, not spaces, and meet opponents only when creating a game. The older tab "Escalões" and the header with the pencil to My space are gone.
        - **Home v2: Home lists age groups** (the developer, 2026-12-03; replacing "Home is the coach's spaces", where Home listed each space as a card and a staff member saw "create your space" above the spaces they had joined). **Staff join age groups, not spaces** (the developer): Home is about the age groups the coach coaches, and the space is a background thing its owner reaches from the ☰ menu.
            - **Data:** `GET /v1/spaces` carries `SpaceAgeGroups.items: List<SpaceAgeGroup>` (each age group's teams' names, next match and `locked`, in the order of `ageGroups`; empty from an older server), built by the same private builder (`spaceAgeGroupItems`) as `GET /v1/spaces/{id}`, so Home is one call. The view model groups them in a pure, tested function: "Criados por ti" (the owner's space) then "Partilhados contigo" (staff elsewhere), each by name (case-insensitive), locked last; titles with a count only when both sections have age groups.
            - **Cards** (`HomeAgeGroupCard`): crest, name, "Teu" or "de {owner}", "Novo", "Bloqueado", birth years, "3 equipas · A, B, C" and a next-game strip. A locked card of the owner's space opens Plans; a locked card shared with you opens a dialog (it's locked on the owner's plan, not yours to change) with "Sair deste escalão". Pull to refresh keeps the content; the first load shows skeleton cards; two columns on a wide window (`isWide`), lying down included; `LargeWidth` only raises the content's width cap (792dp, 1040dp from there).
            - **States:** welcome ("Bem-vindo ao Squadcall") with two big `ChoiceButton`s, Criar os meus escalões and Entrar com um código, and no "+"; an owner whose space has none and who has none shared sees "Ainda sem escalões" and keeps the "+" (import needs it). **"+"** (`PrimaryIconFab`, `HomeAddSheet`): Criar escalões, Entrar com um código, Importar da app de clubes (the owner, flag on and the clubs app installed). Before the wizard and the import the app asks the server whether the plan has room (the app doesn't decide plan rules).
            - **☰ menu** (`HomeDrawer`): the user's initials, name and email; Os meus escalões; O meu espaço ("{space name} · {plan}", the plan only while plans are on), or "Ainda sem espaço" and Criar o meu espaço; Planos (an owner, plans on); Conta; the privacy options where required; Terminar sessão, which asks to confirm (a red confirm).
            - **Navigation:** `Screen.MySpace` is gone; `Screen.SpaceDetails(spaceId)` is the only space screen. The wizard returns to Home (not the space's details) with the new ids marked "Novo" and the "created" snackbar. A tapped notification opens over Home (`[CoachHome] + target`, `coachPushLinkBackStack`), no longer through a space's details.
            - **New shared pieces** (`app/shared`): `PasswordConfirmDialog`, `ChoiceButton`, `PrimaryIconFab`, `LargeWidth` and `AppNavigator.popToRoot()`.
            - **Left for later:** the offline strip (the app has no offline mode) and renaming the space or giving it an image (nothing edits them today; Definições shows them read-only).
        - **The age-group wizard** (`AddAgeGroupsScreen`, `Screen.AddAgeGroups`; `POST /v1/space/age-groups`, `PROCESS_FLOWS.md` §13.8), from Home, its ☰ menu and the space's details, replacing the first setup (`SpaceSetupScreen`, removed from the app; the server's `POST /v1/space` stays) and Create age groups in the coach app: (1) Clube: the crest (picked, optional) and name of the club the age groups play for, or one the space already uses ("Usados neste espaço", from its age groups' names and crests); no " - " in the name; (2) Escalões: one box per age group (the developer, 2026-11-09: a box, and a button for more, rather than a list of every year), starting with one: its birth year typed in (Sub 5 to Sub 19 of the season; the name follows it, "2016 · Povoense - Sub 11", `subName` being the season's last year minus the oldest year), how many players on the pitch, with **no default** (the coach picks one; the shared `TeamSizeSelector` takes none selected), and in futsal joining the next younger year; Seguinte shows what's wrong under each box (a year missing or out of range, already in a box above, or one the club already has this season, or no size); "Adicionar outro escalão" adds a box while the plan has room (its box when not); a box goes with its ×; a coach with no space picks its sport here (it's made with the first age groups, named "Espaço de {their name}"); (3) Equipas: 1 to 5 teams each ("A", "B"…), no summary (the developer, 2026-11-09). Back goes to the step before. Created at once; the crest is uploaded to each age group after; then the space's details, the new ones outlined with "Novo" and a message ("2 escalões e 4 equipas criados"). The designs' sport toggle shows only for a new space (sport stays per space). **Two clubs' age groups may share birth years** in one space (the developer, 2026-11-09): `CoachAccessPolicy.shareBirthYears` keeps the overlap check within a club, and the databases' unique birth-year constraint is gone (clubs V36, coach V12; the clubs server still refuses overlaps in code, `PROCESS_FLOWS.md` §4.3).
    - **Sign out** is on the setup and on the home for now, until the coach app has an Account screen (the coach server has no `/users/me` yet).
    - **The account, reused** (the developer, 2026-10-30): the coach app gets the clubs app's Account screen (profile, photo, change email, change password, sign out) and Forgot password, the same shared screens. The server side is built (below, "The account on the coach server"); the app next. What it needs:
        - **On the server:** the clubs server's account use cases (`GetCurrentUser`, `UpdateProfile`, `ChangePassword`, `RequestEmailChange`, `ConfirmEmailChange`, `RequestPasswordReset`, `ResetPassword`, and the profile photo's) moved to `:server:core`, and their routes (`/users/me…`, `/auth/password-reset/…`) to `:server:web`, shared like `gameRoutes`, so both servers serve them unchanged.
        - **Email:** the coach server sends the codes (password reset, email change) through Resend, on the same `squadcallapp.com` domain, with the coach product's own sender name and wording. The coach-server service needs the Resend API key.
        - **The photo:** the same image storage as the clubs server, configured on the coach-server service (below).
    - **Tests:** `SpaceSetupFormTest` and `CoachSignedInHomeTest` (`:app:coach:testAndroidHostTest`, the latter replaced by `CoachHomeTest` below), `ClubsSignedInHomeTest` (`:app:clubs:jvmTest`).
- **Split-2b, as built** (2026-10-30, the developer chose every option below): the shared screens under the coach's space.
    - **One navigation for the shared screens:** their routes moved from the clubs app's `AppNavigation` into `app/shared` (`presentation/navigation/SharedScreens.kt`, `ScreenRegistry.sharedScreens(navigator)`), unchanged: the age group, team, player, opponent, match, live game, record, report and stats screens, and training. Each app registers them and adds its own (the clubs app: sign-in, account, club list, club, Club settings, members, seasons, staff; the coach app: sign-in, the setup and the space's home). The results they pass back (`KEY_CLUB_STRUCTURE_CHANGED`, `setIfAlive`, `consumeAndCascadeStructureChanged`) moved with them.
    - **What an app leaves out: `AppFeatures`**, bound in each app's Koin module and read by the shared view models: `training`, `seasons`, `photos`, `clubMembers`. The clubs app has them all. The coach app has training and photos (and account deletion), not seasons or club members:
        - **Training** (on since 2026-11-03): the coach app has the Training tab and always asks the server; below Pro the sessions come back `PLAN_001` (`AgeGroupSessionsUiState.NotInPlan`) and the tab shows `TrainingNotInPlanMessage` ("Training comes with Pro", from the server's plans), the plans' 403 leaves their cards out, and Player Details shows no training figures.
        - **No seasons to pick:** Create age groups shows no season picker. It shows the season the server picks (`SeasonDateDefaults.automaticSeason`, July to June, "26/27"), sends none, and the coach server fills in the current one; birth years aren't pre-excluded, since the season's id isn't known in the app, so a clash comes back as the server's 409 with the rows marked. Create teams shows no season and uses the age group's. Add players doesn't ask for the seasons, which only named them.
        - **Photos and logos** (on since 2026-11-02, "Photos and logos, as built", below): Edit player's photo and the opponent form's logo.
        - **No club members:** a staff name in Age Group or Team Details opens nothing, and there's no Add staff (the details' `canAddStaff` and `canViewMembers` are turned off in the app). Staff join with invite codes, whose screen comes later.
        - Player emails needed nothing: no shared screen has them.
    - **The space's home** opens an age group (Age Group Details), and the owner has "+ Add age group" (Create age groups, in the space's sport). It reloads when a screen opened from it changed something.
    - **Tests:** `AppFeaturesTest` (the create screens without a season picker) and `SeasonDateDefaultsTest` (the automatic season).
- **One space of your own, staff in others** (the developer, 2026-10-30, when planning the invite screen): an account owns one space at most and can be staff in any number of others. Before, it was one space per account, so an owner couldn't use a code and someone who'd joined as staff couldn't create anything of their own.
    - **Server:** `GET /v1/spaces` (`GetSpacesUseCase`) returns a `SpaceAgeGroups` per space the account is in, their own first: the space, `isOwner`, and the age groups they have there (all of their own space's, the ones they're staff on in the others). Empty before they set up or join one, never a 404. `POST /v1/space` refuses only a second space of their own, and accepting a code no longer looks at other spaces.
    - **Nothing else changes:** `CoachAccessPolicy` already checks each space on its own (the caller's `club_members` row in that space, and their staff rows there), so being in several spaces needs no change to it.
    - **`GET /v1/space`** (one space, 404 before the first) was removed with the app's move to `/spaces` (below).
    - **The app** (below): the home is one flat list of every age group the coach has, each naming its space, with "Create age group" and "Join with a code" as buttons when it's empty and in a side menu (☰). Creating the first age group sets up their own space (name and sport, then the age group and team, as the first setup today). There's no forced setup after signing up anymore.
    - **Tests:** `CoachStaffTest.aCoachOwnsOneSpaceAndIsStaffInOthers` (an owner joining another space through a code and seeing only that age group of it, someone staff first setting up their own space, listed first, a second refused, an empty list for a new account).
- **The coach app on several spaces, with invites, as built** (2026-10-30; the developer chose the side menu, the flat list, Invite staff in ⋮, and a delete button with a confirmation):
    - **The home** (`CoachHomeScreen`, "My age groups") is the one place sign-in leads (`CoachSignedInHome` always opens it; there's no forced setup after signing up). It lists every age group from `GET /v1/spaces` in one list (`homeAgeGroups`): their own space's first, then the ones they're staff on, each space's youngest first, each row naming its space ("Born 2015 · Fontelas FC"). Once there are both kinds, the two are sections (the developer, 2026-11-04): "My age groups" with "+ Add age group" under them, then "As staff"; with only their own, no headers and the button at the end. When it's empty, "Create age group" and "Join with a code" are buttons in the middle; they're always in the ☰ side menu too, with Sign out.
    - **Create age group:** into their own space (Create age groups, in its sport), or, before they have one, the space's setup (`SpaceSetupScreen`, the same form, now opened from the home with a back arrow and no Sign out). Both come back to the home, which reloads.
    - **Join with a code** (`JoinWithCodeScreen`): one field, typed in any case with or without the dash (`JoinCode`), Join in the pinned bottom bar once six characters are in. `POST /v1/invites/{code}/accept`; the server's refusals become the app's own text: no such code (404), expired (400), used already or already on the age group (409). Joined, back to the home.
    - **Invite staff** (`InviteStaffScreen`, `Screen.InviteStaff`): from Age Group Details' ⋮, for whoever the server lets manage staff (the owner). "Create a code" in the pinned bottom bar, then each code waiting with its expiry, Share (the phone's share menu, with a short message naming the age group, the space, the code and until when), Copy, and Withdraw (after a confirmation). `GET`/`POST`/`DELETE /v1/age-groups/{id}/invites`.
    - **Removing staff:** the coach app's owner has a delete button on each staff row of Age Group Details' Members tab, which asks first ("Remove Ana Silva from Sub-12?"), then `DELETE /v1/age-groups/{id}/staff/{userId}` (`RemoveStaffFromAgeGroupUseCase`, in `app/shared`, the coach server's only for now). Off their last age group, the server takes them out of the space.
    - **In the shared Age Group Details:** `AgeGroupDetails.idleFor(features)` decides it. With club members (the clubs app) nothing changes. Without them, `canAddStaff` is turned off as before, and the server's `canAddStaff` (the owner) becomes `invitesStaff`: Invite staff in ⋮ and the delete buttons.
    - **Sharing text** (`TextSharing`, `rememberTextSharing()`, in `:app:coach`): Android's share sheet (`ACTION_SEND` chooser) and clipboard; iOS's `UIActivityViewController` and `UIPasteboard`.
    - **Small shared additions:** `SquadcallTopBar` takes a `leadingIcon` where there's no back arrow (the home's ☰); routes `Screen.JoinWithCode` ("join") and `Screen.InviteStaff` ("invite-staff").
    - **Tests:** `CoachHomeTest` (the list's order and spaces, where Create age group goes, the home after sign-in), `JoinCodeTest` (typing a code, when Join is offered, the refusals), and `AppFeaturesTest` (who invites and removes staff in each app); on the server, `CoachSpaceTest` and `CoachStaffTest` now read `/v1/spaces`.
- **The account on the coach server, as built** (2026-10-30, the first step of the developer's roadmap order; they chose English emails for now, "Squadcall Coach" as the sender's name, and no photo until the image storage):
    - **Moved, unchanged, for both servers:** the account use cases (`GetCurrentUserUseCase`, `UpdateProfileUseCase`, `ChangePasswordUseCase`, `RequestEmailChangeUseCase`, `ConfirmEmailChangeUseCase`, `RequestPasswordResetUseCase`, `ResetPasswordUseCase`) from the clubs server to `:server:core`, in the same package, and their routes (`GET`/`PATCH /users/me`, `POST /users/me/password`, `/users/me/email/request` and `/confirm`, `/auth/password-reset/request` and `/confirm`) to `:server:web`'s `accountRoutes()`, which both servers mount. Same paths, requests and answers on the clubs server; its use case tests stay where they were and still cover them (`randomResetCode` became public for them). The profile photo's routes stay in the clubs server's `userRoutes()` until the coach server has image storage.
    - **Sending email, shared:** `ResendSender` (`:server:web`) does the call to Resend's API, with each server's key and from address, never throwing. The clubs server's `ResendEmailService` keeps its texts and sender and sends through it.
    - **The coach server's emails:** `CoachEmailService`: the password reset code, the email change code and the email changed notice, as "Squadcall Coach", with no club in them. The club and age-group emails don't exist in the coach product; asked for, they only log. In English, like the clubs server's, for now (launch readiness: the device's language and a designed template with the app's logo).
    - **Configuration:** the coach-server service on Railway needs `RESEND_API_KEY` (the same key as the clubs server) and `RESEND_FROM_ADDRESS` (the clubs server's address with the name "Squadcall Coach", e.g. `Squadcall Coach <address>`), set by the developer. Without the key the server runs and only logs each email, as the clubs server does.
    - **Tests:** `CoachAccountTest` (on `squadcall_coach_test`): the profile read and changed, a wrong current password refused, the new password signing in and the old one not; an email change's code requested and a wrong one refused; Forgot password's 404 for an unknown email, a code requested, a wrong one refused.
- **The account in the coach app, as built** (2026-10-30; the developer chose Account in the ☰ menu next to Sign out, and no photo until step 5):
    - **One registration for both apps:** Account, Change email and Forgot password moved, unchanged, from the clubs app's `AppNavigation` into `app/shared`'s `AccountScreens.kt` (`ScreenRegistry.accountScreens(navigator)`), which both apps call. `KEY_PASSWORD_RESET_EMAIL` is public there, for each app's Sign in; the email-changed result stays inside it.
    - **The coach app:** Sign in shows "Forgot password?" again; the ☰ menu has Account (above Sign out, which stays). Account has the profile, the email change, the password and its own Sign out, as in the clubs app.
    - **The photo:** `AccountViewModel.showsPhoto` follows `AppFeatures.photos`: without it, Account shows the initials and no photo actions. On in both apps since 2026-11-02.
- **Account deletion, as built** (2026-10-30, the second step in order; the developer chose: deleted at once, an owner warned and then their space deleted with everything, the coach app only for now, a staff member's reports kept under the space's owner, and an email address for requests from outside the app):
    - **Server (coach only):** `GET /v1/users/me/deletion` (`GetAccountDeletionSummaryUseCase`: the space they own, if any, with its age groups, players, games and the people who lose access) and `POST /v1/users/me/delete` (`DeleteAccountRequest`: the current password, checked by `CurrentPasswordGuard`, then `DeleteAccountUseCase`, 204). Everything in one transaction, in `ExposedAccountDeletionRepository`: the space they own and everything in it (its matches take their call-ups, events, line-ups, stats and reports; then teams, staff and pool rows, age groups with their invite codes, players, opponents, seasons, members, the space); in other spaces, the match reports they last edited get that space's owner as their author (the column can't be empty, and changing the shared tables would have meant a migration on both databases), their staff rows and memberships go, and so do the codes they used; then their tokens, codes and the account. The shared tables' foreign keys are RESTRICT, so the order matters.
    - **App:** Account shows "Delete account" under Sign out when the app's `AppFeatures.accountDeletion` is on (the coach app; off by default, so the clubs app is unchanged). `DeleteAccountScreen` (`Screen.DeleteAccount`, "delete-account", in `:app:coach`): what goes (their team with its age groups, players and games, how many people lose access, and that they leave the age groups they joined, their reports staying under the owner), "This can't be undone", the password, a red "Delete my account" in the pinned bar and a last confirmation. Then the local session is cleared and Sign in opens. A wrong password says so; the third in a row signs them out (`SignedOutAlert`), as on Account.
    - **Outside the app** (Google Play): the store listing gives an email address for deletion requests, handled by hand. The address is still to be chosen (REQUIREMENTS, launch readiness).
    - **The clubs app** gets deletion later, with its own rules (the last admin of a club, parents' links, invites).
    - **Tests:** `CoachAccountDeletionTest` (on `squadcall_coach_test`: a staff member who owns a space deletes their account, a wrong password first; their report stays under the owner and they're off the staff; the owner's summary counts what goes, then their space goes and its staff lose it), `DeleteAccountTest` (when Delete is offered) and `AppFeaturesTest` (only an app that turns it on).
- **Crashlytics and notifications, as built** (2026-10-31, the third step in order; the developer chose one PR, the age group's people as the audience, the game schedule, live game, "someone joined" and a new "call-up ready" for both apps, team created too, and the Android code moved to shared code):
    - **Crashlytics:** the coach Android app applies the Google Services and Crashlytics plugins with its `google-services.json` (`the coach Firebase project`).
    - **Shared on the servers, unchanged for the clubs server:** `FirebaseAdminPushNotificationService` moved to `:server:web`, taking each server's service account (`serviceAccountJson`); `RegisterFcmTokenUseCase`/`RemoveFcmTokenUseCase` to `:server:core`; `fcmTokenRoutes()` to `:server:web`, mounted by both.
    - **Who gets what: `PushAudience`** (`:server:core`), per server. The clubs server's `ClubPushAudience`: games and new teams to the whole club (as before), a ready call-up only to the age group's staff. The coach server's `CoachPushAudience`: everything to the space's owner and that age group's staff, never to staff on its other age groups. `NotifyMatchEventUseCase`, `CreateTeamUseCase` and `CreateTeamsUseCase` ask it instead of listing the club's members.
    - **Never to whoever caused it** (the developer, 2026-11-02, both servers): `NotifyMatchEventUseCase` takes `causedBy` (the user who scheduled, rescheduled, cancelled, started, scored or ended the game) and leaves them out, as the team pushes leave out who created the teams and a ready call-up who saved it.
    - **Call-up ready, new on both servers** (`ManageCallUpsUseCase`, `sendCallUpReady`, key `push_call_up_ready`): a scheduled match's call-up saved with at least the match's size and different from what was saved, to the call-up audience except whoever saved it. In the match's notification thread; opens Match details. A failed lookup only skips the push, never the save.
    - **Someone joined, coach only** (`AcceptStaffInviteUseCase`, `sendStaffJoined`, key `push_staff_joined`): the space's owner is told who joined which age group; opens Age Group Details.
    - **The coach server's credentials:** `FIREBASE_SERVICE_ACCOUNT_JSON` on the coach-server service (the `the coach Firebase project` project's service account, set by the developer); locally `firebase-coach-service-account.json` in the repo root (gitignored). Without it, pushes are logged and skipped.
    - **Android, shared** (`app/shared/src/androidMain`, package `com.sportssoftw.squadcall.push`): `SquadcallMessagingService` (declared in `app/shared`'s manifest with `POST_NOTIFICATIONS`), `FirebasePushTokenProvider`, `PushNotifications` (`configure(context, launchActivity, smallIcon)`, the channels, `takePushLink`) and `RequestAppPermissions`, moved from the clubs app unchanged apart from what each app passes in; the notification's title is the app's own name. The push and channel strings moved to `app/shared`'s Android resources (EN, PT). The clubs app calls them from `SquadcallApplication` and `MainActivity`; the coach app from `CoachApplication` and `CoachActivity` (now `singleTop`), with its own `ic_notification` (the clubs mark, a stand-in like its icon).
    - **Where a tap lands, per app:** `SignedInHome.pushLinkBackStack(link, home)`. The target is shared (`pushLinkTarget`: Match, Team or Age Group Details); under it, the clubs app keeps its club (and My clubs), the coach app puts My age groups (`coachPushLinkBackStack`). Splash asks it on a cold start; each app's navigation opens a link tapped while running.
    - **Tests:** `CallUpReadyPushTest` (ready, again with changes, not below the size, unchanged or after kickoff, never to who saved it, a failed lookup still saves), `CoachPushAudienceTest`, the sender's never-throw tests, and `CoachHomeTest` (the coach back stack).
- **Photos and logos, as built** (2026-11-02, the fifth step in order; the developer chose all four images, a bucket of the coach server's own (keys under `coach/`), the owner and that age group's staff for players' photos and opponents' logos, the image code moved to shared code, a "My club or team" screen in the ☰ menu for the logo, and the logo on My age groups' rows):
    - **Moved to shared code, unchanged for the clubs server:** `LogoImage` and the image use cases (`ClubLogoUseCases`, `OpponentLogoUseCases`, `PersonPhotoUseCases`, `PublicImageUseCases`) to `:server:core`; `S3ImageStorage`, `LocalImageStorage` and `UnavailableImageStorage` to `:server:web` (with the AWS SDK); the image routes from the clubs server's club, opponent, player and user routes to `:server:web`'s `imageRoutes()`, and `publicImageRoutes()` with them. Same paths, bodies and caching on both servers. The clubs server's `UserRoutes.kt` is gone (it only had the photo).
    - **On the `AccessPolicy`:** the use cases ask it instead of `CheckUserPermissionUseCase`. The club's logo needs a new check, `requireEditClub` (clubs: coordinators and admins, as before; coach: the owner). A player's photo is `requireEditPlayer` with the player's age group, an opponent's logo `requireEditOpponent` with the form's age group, seeing a logo `requireViewClub`, seeing a player's photo `requireMember`: the same club checks as before, and on the coach server the owner, or that age group's staff (a player in no age group belongs to the whole space, as on Edit player).
    - **The coach server's storage:** its own Railway Storage Bucket, one per environment (the developer, 2026-11-02), with every key under `coach/` (`PrefixedImageStorage`). Not the clubs bucket: a Railway bucket's keys read and delete everything in it, so a shared bucket would give the coach server's keys the clubs' images, players' photos (mostly minors) included; its own keeps the two products apart, as their databases, Firebase projects and secrets are, and lets one product's images be measured or removed alone. The folder costs nothing and keeps the files labelled if they're ever moved. The paths under the API (the URL columns) are the same as on the clubs server. The same `STORAGE_*` variables as the clubs server, set on the coach-server service from its own bucket's reference variables. Locally, `server/coach/uploads/` (gitignored); its tests use `build/test-uploads`. Deployed without a bucket, uploads are refused. Moving an age group to a club later (REQUIREMENTS §5c) copies its files to the clubs bucket.
    - **Pushes:** the coach server now has a public address (`PUBLIC_BASE_URL`, else `RAILWAY_PUBLIC_DOMAIN`, else locally the LAN address), so its pushes carry our side's picture (since 2026-12-03 the age group's crest, else the space's logo, §57), an opponent's logo and a scorer's photo, as on the clubs server.
    - **Our side is the age group's crest** (2026-12-03, §57): `AppFeatures.spaces` also decides our side's logo on the shared game screens (`ourSideLogoUrl`) and shows the crest on Edit age group.
    - **Account deletion:** the space's logo, its players' photos, its opponents' logos and the user's photo are deleted with the account, after the transaction commits (`ExposedAccountDeletionRepository.delete` returns their keys). A file that can't be deleted is logged and left.
    - **The coach app:** `AppFeatures.photos` is on: the photo on Account, Edit player and the opponent form, and every image shown where the clubs app shows it. The space's logo has no screen any more: "O meu espaço" (`Screen.SpaceDetails`, Home v2) shows the name and sport read-only, and the coach server refuses logo uploads ("No space logo", above); `Screen.MySpace` is gone. The shared `UploadClubLogoUseCase`/`DeleteClubLogoUseCase` are no longer used by the coach app. My age groups' rows start with their space's logo, or its first letter (`SpaceLogo`).
    - **Tests:** `CoachImagesTest` (on `squadcall_coach_test`: the owner's logo, refused to staff, seen by members and in `/spaces`, public for pushes; a staff member's photos for their age group's players only; an opponent's logo; the account's photo; every file under `coach/` and gone after the owner deletes the account), `CoachAccessPolicyTest` and `ClubAccessPolicyTest` (`requireEditClub`), the clubs image tests on `ClubAccessPolicy`, and `CoachHomeTest` (each row's space).
- **Plans, as built** (2026-11-02; REQUIREMENTS §5c): Free, Basic and Pro, set by a platform admin until payments.
    - **Stored:** `space_plans` (coach only, `V4__plans.sql`: `club_id` PK → `clubs` ON DELETE CASCADE, `plan`, `updated_at`); a space with no row is on `FREE`. `SpacePlan` is in `common`. Order for the limits: `age_groups.created_at` (shared, set by the database; the clubs server's `V31`, the coach's `V4`, existing rows getting the migration's time) and, for staff, when they used their code (`staff_invites.accepted_at`, the latest if they rejoined; anyone without one last).
    - **What each plan allows** (`PlanLimits`, the coach server's only: each plan's id, name, features with their English and Portuguese lines, and limits, cheapest first): Free, Basic and Pro; age groups a season 1, 3, no limit; people on an age group, the owner included, 1, 3, no limit; stats from Basic; following live and training on Pro. `PlanLimits.stats`, `live`, `ageGroups`, `peoplePerAgeGroup` and `hasRoomForStaff` all read it; a space on a plan that's no longer there counts as Free. `CoachPlans` works out what's locked: in each season, the age groups after the first ones created; on each age group, the staff after the first to join, the owner taking one place.
    - **Enforced in `CoachAccessPolicy`:** every age-group check refuses a locked age group (for the owner too) and staff over their age group's limit; `visibleAgeGroupIds` leaves them out of the space's lists. Two checks on `AccessPolicy` with a do-nothing default, so the clubs server's `ClubAccessPolicy` is unchanged: `requireStatsInPlan(clubId)` (the season records, Full stats and player season stats, after their own read check) and `requireRoomForAgeGroups(clubId, seasonId, count)` (`CreateAgeGroupsUseCase`, and the import). `GET /v1/spaces/{id}/age-groups/room` (the owner's, the current season, creates nothing) is that check on its own: 204 when there's room, the 403 when not. The app asks it before the wizard or the import opens (Add age groups, the empty state's button, Import) and shows the plan's popup on the 403, with See plans (`AgeGroupsNotInPlanDialog`); any other failure goes on, and the server refuses again when the age groups are made. Staff codes: `CoachPlans.requireRoomForStaff` when a code is created and when one is used (the code stays unused). Every refusal is a `PlanLimitException`: a 403 with code `PLAN_001` (`PLAN_LIMIT_CODE`, `common`), which `allowed {}` also reads as no. While plans are off (`PLANS_ENABLED`, §84) `CoachPlans.planOf` says Pro for every space, so none of these limits or locks applies; the stored plans are kept.
    - **A played match's Stats tab:** `MatchDetails.statsInPlan`. Its player lines are still sent, since editing the record afterwards (on Free) needs them; the app shows the tab's note instead.
    - **Following live** (Pro only, the developer, 2026-11-03): one check, `AccessPolicy.requireLiveInPlan` (does nothing on the clubs server; `PlanLimits.live` on the coach server), asked in four places:
        - `GetAgeGroupDetailsUseCase` and `GetTeamDetailsUseCase`: refused, they send no `upcomingMatchScores` and a live game as before kickoff (`Match.asNotStarted`: SCHEDULED, no kickoff time). The Matches tabs only refresh on return to the app, so they never see the game go live.
        - The two live sockets (`GetLiveMatchUpdatesUseCase`, `GetClubMatchesUpdatesUseCase`): refused, the route closes the socket with the reason `PLAN_001`. The app reads it (`SocketEvent.NotInPlan`), and `keepConnected` ends the feed instead of retrying, with no "Reconnecting". The live game's screen doesn't need it for whoever records, whose changes never wait on the socket; it opens again on the next visit or return to the app, so a plan going up is picked up.
        - `NotifyMatchEventUseCase`: the live moments (kickoff, half time, second half, goal, full time) aren't pushed when refused; the schedule's (scheduled, rescheduled, cancelled) always are.
      The game's own screen (`GET /v1/matches/{id}`) is on every plan. Tested in `CoachPlansTest.belowProALiveGameIsListedAsNotStarted`, `CoachLiveTest.belowProTheSocketsAreClosedForThePlan`, `NotifyMatchEventUseCaseTest.withoutFollowingLiveOnThePlanOnlyTheScheduleIsPushed` and `LiveFeedTest.aSocketRefusedForThePlanIsNotTriedAgain`.
    - **Plan rules belong to the server** (the developer, 2026-11-03): the app always tries and shows what the server answers, so a plan can change without a new app. The app decides none:
        - A plan is an id, not a fixed list: `SpacePlan` is a value class over the id string ("FREE", sent as the bare string, and stored as text in `space_plans.plan`), so the server can add or rename a plan and an older app still reads it. The admin can only set one of `PlanLimits`' plans (else a 400).
        - `GET /v1/plans?language=` sends `PlansResponse`: every plan as `PlanDetails` (id, name, its features as `PlanFeatureLine`s, a key and the line the server wrote in that language, and its limits) and `currentPlan`, the plan of the space the coach owns (null: none). Feature keys are strings (`PlanFeature`), and the app lists a feature by its text, so an older app shows a new one as it is. `GetSpacesUseCase` (the coach app) loads them on each spaces load, best effort and in the device's language, into `OwnSpacePlan.plans`, which `CoachNavigation` provides as `LocalPlans`; the Plans screen loads them too when they aren't there, with a retry, and marks `currentPlan` as "Your plan" (`Screen.Plans` takes nothing).
        - `SpaceAgeGroups.ageGroupsLeft` (the owner's; null: no limit) is the room for new age group boxes, and `canAddAgeGroups` (the server's yes/no, false for staff and when the plan is full) decides whether the app shows the plan-full notice or refuses to open Create age groups, and `AgeGroupDetails.staffFullOnPlan` (the space's plan when the age group has no room for more staff, set by the coach server's `/age-groups/{id}/details` route from `CoachPlans.staffFullOn`, which `requireRoomForStaff` also uses; null on the clubs server) for the Members tab and Invite staff.
        - The boxes' wording comes from `LocalPlans`: plan names, the first plan with the stats, and for staff and age groups the own plan's limit and one sentence per later plan with more room. The Plans screen lists each plan's feature lines not in the plan before, then its two limits (formatted by the app from the numbers). Definições' Plan card reads the own plan's limits from `LocalPlans` (the count alone until they load), and colours its badge by the plan's place in the list (the cheapest grey, the top one solid green). Nothing in the app names a plan.
    - **The admin:** `GET /v1/admin/spaces` (every space, its owner's email and plan, `AdminSpace`) and `PUT /v1/admin/spaces/{id}/plan` (`SetSpacePlanRequest`), for a platform admin: an active account with `is_platform_admin`, or whose email is in `PLATFORM_ADMIN_EMAILS` (comma-separated, read on each request, so signing up after the deploy is enough). No admin screen yet: curl or Postman.
    - **The app:** `GET /v1/spaces` brings each space's `plan` and `lockedAgeGroupIds`; My age groups lists a locked one dimmed, not opened, with "Locked on the Free plan, kept until the plan allows it". `Throwable.isNotInPlan` (`app/shared`) tells the plan's 403 apart: the Age Group Stats tab, Team Details' record, leaders and Players tab, Player Details' season stats and Full stats show "Stats come with Basic" instead of an error (`NotInPlan` states), as does a played match's Stats tab; Create age groups, Invite staff (a code or an email) and Join with a code say the plan has no room. The shared strings are in `app/shared` though only the coach app shows them, since the screens are shared.
    - **Seeing the plan:** `SpaceAgeGroups.ageGroupsThisSeason` (the owner's: the space's age groups in today's season, locked ones included, from `CoachSeasons.currentOrNull`, which never creates a season; 0 for staff). "O meu espaço"'s Plan card (Definições) shows the plan as a badge, "Age groups: 2 of 3" (amber once the limit is reached) and people per age group, and See plans opens `Screen.Plans`: the server's plans as cards, what each adds, the space's own outlined and tagged; no prices, buying or contact line until payments. Every `GetSpacesUseCase` load keeps the coach app's `OwnSpacePlan` (an `OwnSpace`: id, plan, age groups this season and left; `app/shared` `domain/config`, and the plans), which `CoachNavigation` provides to the shared screens as `LocalOwnSpace`, with `LocalSeePlans`; the clubs app sets neither, so none of this shows there. Every plan limit is one shared `PlanLimitBox(title, message, ownSpace)` (`PlanLock.kt`): white with the sections' grey outline (`SectionShape`, `SectionBorder`), a padlock, the title and message, and See plans under them in line with the text, from `LocalSeePlans`, only when `ownSpace` (the developer, 2026-11-04: only the owner can change the plan). Whose space a box is in comes from `LocalShownSpace`, set with `ShownSpace(clubId)` around the content of Age Group Details, Team Details, Match Details and Player Details once their data loads, and compared with `LocalOwnSpace`; until it loads, and on Full stats (whose lock can only show if the plan changed after opening it, since it's opened from the leaders, which need the stats), there's no button. Its uses: `StatsNotInPlanMessage` and `TrainingNotInPlanMessage` for the stats and training locks, in place of their cards (the owner of the space shown reads that their plan hasn't them, anyone else that the owner can change the plan); `StaffNotInPlanNotice` on the Members tab's staff section (the space shown) and Invite staff (always the owner's); `AgeGroupsNotInPlanNotice` on Create age groups (only shown for the own space). The staff and age-group boxes follow the server: the Members tab for the coach app's owner (`invitesStaff`, since `canAddStaff` is off there) when `staffFullOnPlan` is set; Invite staff reads it from the age group's details and then shows only the box, no form or codes, until the plan changes; Create age groups when the own space's `ageGroupsLeft` is 0 (the box instead of the form; with some left, Add another stops there).
    - **Asking for a plan** (the developer, 2026-11-03; a stopgap until in-app subscriptions): `POST /v1/plans/request` (`RequestPlanRequest`, `RequestPlanUseCase`), for the owner of a space (403 otherwise), for a plan in `PlanLimits` other than theirs (400 otherwise), answered with the plans as `GET /v1/plans` sends them (`?language=`). On a local server (`CoachConfig.deployed` false: no `APP_ENV` of staging or production) the plan is set at once (`atOnce`), with no request and no email, so the plans can be tried without an admin; the app then loads the spaces again and Home reloads. Deployed, it's stored in `plan_requests` (coach only, `V5__plan_requests.sql`: `club_id` PK → `clubs` ON DELETE CASCADE, `plan`, `requested_by` → `users` ON DELETE CASCADE, `requested_at`): one a space, a new request replacing it. Once stored, every address in `PLATFORM_ADMIN_EMAILS` is emailed (`PlanRequestMailer`, `CoachEmailService.sendPlanRequest`, in English, with the admin call to make); an email that doesn't go doesn't undo the request, which `GET /v1/admin/spaces` also shows (`AdminSpace.requestedPlan`). Accounts marked `is_platform_admin` without their email in the variable aren't emailed. Setting the plan (`SetSpacePlanRequest`) deletes the request. `PlansResponse.requestedPlan` brings it to the app: Plans shows the line above Subscribe, and the app's `RequestPlanUseCase` keeps the plans the request answered with. Tested in `PlanRequestsTest` (deployed: recorded and emailed; locally: set), `CoachPlansTest.locallyAPlanAskedForIsSetAtOnce` and `OwnSpacePlanTest`. Target (the developer, 2026-11-03): local at once, staging on the stores' payment sandboxes, production on real payments. On Plans the owner taps a card to choose (`PlanCardView`, `selectable`), and Subscribe is enabled only for a plan other than theirs and the one asked for. In-app subscriptions replace the request later; choosing on Plans stays.
    - **Tests:** `CoachPlansTest` (on `squadcall_coach_test`: the plans from `GET /v1/plans`, in English and Portuguese, with the coach's own; only an existing plan can be set; `ageGroupsThisSeason` counting locked age groups and 0 for staff, `ageGroupsLeft` and `staffFullOnPlan` per plan; Free refuses a second age group, a code and every stats endpoint, with `statsInPlan` false; Basic allows three age groups and two staff; going down to Free locks the later age groups and the staff, going back up returns them; only a platform admin sets or lists plans; only the owner asks for a plan, an existing one other than theirs, the latest request standing until the plan is set), `PlansTest` (the locks per season and the owner's place), `NotifyMatchEventUseCaseTest` (whoever caused it isn't told), the app's `NotInPlanTest`, `CoachHomeTest`, `JoinCodeTest` and `OwnSpacePlanTest` (the own space's plan and the plans after each load, the last plans kept when they can't be fetched; a plan asked for shows once the server has it). The other coach integration tests set their spaces to Pro (`TestApi.setPlan`, the tests' admin `platform-admin@test.com`).
- **Next:** payments (REQUIREMENTS Phase 9).

**Accounts are not shared, for now.** Each server keeps its own users table, with the same login code from `:server:core`.
- **Why not one login server for both:** it would be a third service to host, and if it went down both products would stop. It would also mean moving the clubs app's login (refresh, password reset, email change) onto it.
- **What a shared login would give:** an easier move of an age group from a coach's space to a club later (REQUIREMENTS §5c), since the same person would already be known on both sides. That move isn't planned yet. When it is, choose between:
    - a shared login: a small login service of our own, whose signed tokens both servers verify with its public key (the developer, 2026-10-30). Not Firebase Authentication: its accounts belong to one Firebase project, and each product has its own (below);
    - or, without one, a one-time transfer: the coach app gives a code, a club admin enters it in the clubs app, and the clubs server fetches the age group from the coach server, matching staff by email.

**Hosting and deploys** (the developer, 2026-10-27):
- **Railway:** the coach server and its Postgres database are two new services in the same Railway project, in both environments (staging and production), next to today's server, database and web app. Same project, so one staging token and one production token still cover everything.
- **Staging deploys both servers when a change affects both.** As today (§17), each server service deploys from `develop` through Railway's GitHub integration, and its **Watch Paths** decide when:
    - **clubs server:** `server/core/**`, `server/data/**`, `server/web/**`, `server/clubs/**`, `common/**`, the root build files;
    - **coach server:** `server/core/**`, `server/data/**`, `server/web/**`, `server/coach/**`, `common/**`, the root build files.

  A change to the shared code (`common`, `:server:core`, a shared migration) redeploys both servers; a change only to one server's module redeploys only that one.
- **Migrations:** each server runs its own Flyway migrations on start, against its own database. A change to the shared game tables therefore comes with a migration in each server's folder, in the same PR, and the schema test above fails the build if one is missing.
- **Coach app on staging** (2026-11-01): Android builds go to Firebase App Distribution like the clubs app's (§17), from their own workflow, `.github/workflows/deploy-staging-coach.yml`, so a change to one app never sends a new build of the other to testers.
    - **When:** a push to `develop` touching what the coach Android app is built from: `app/coachAndroidApp`, `app/coach`, `app/shared`, `core`, the version catalog, wrapper and root build files, or the workflow itself (`common` isn't in it: no app module depends on it).
    - **Steps:** the app tests (`:app:shared:testAndroidHostTest`, `:app:shared:jvmTest`, `:app:coach:testAndroidHostTest`) as a gate, then `:app:coachAndroidApp:assembleStagingRelease` and `appDistributionUploadStagingRelease` with the run number as `versionCode` (`-stg.<n>`, as in §30).
    - **Credentials:** the `the coach Firebase project` service account, the same key as the coach server's (`firebase-coach-service-account.json` at the repo root, gitignored), from the GitHub secret `FIREBASE_COACH_SERVICE_ACCOUNT_JSON`. It needs the *Firebase App Distribution Admin* role. The release keystore is the clubs app's (the same two secrets).
    - **Testers:** the `squadcall-coach-testers` group in the `the coach Firebase project` project.
    - **Server:** the staging flavor talks to `https://stg-coach-api.squadcallapp.com/v1`, the coach-server service on Railway staging.
- **Production:** `deploy-production.yml` deploys both servers on a release, like the web app (§13).

**Shared services:**
- **Push and Crashlytics:** the coach's own Firebase project, `the coach Firebase project` (the developer, 2026-10-30), not a second app in the clubs' project: Android registered and wired (2026-10-31, above), iOS still to add. The coach server sends with that project's credentials and only to tokens in its own database.
    - **Why separate projects:** the same separation as the servers, databases and tokens. Each server's credentials reach only its own product's devices, a leaked key affects one product, and crashes, testers, access and quotas stay apart.
    - **What it costs:** two of everything (server credentials on Railway, App Distribution testers, iOS registrations, consoles), no view across both products, and no shared login through Firebase Authentication. A later shared login is our own service (above).
- **Email:** the same Resend domain (`squadcallapp.com`), with the coach product's own sender name and templates.
- **Images:** the same storage code as the clubs server (`ImageStorage`, S3 on Railway), but a bucket of the coach server's own, keys under `coach/` (the developer, 2026-11-02, changing the shared bucket planned on 2026-10-30; "Photos and logos, as built", above).
- **Account deletion:** the coach server needs an endpoint and the app a screen for it, because coaches sign up in the app (required by both stores). It deletes the user and, for an owner, the space with everything in it.

**Payments and ads (later):** subscriptions on Google Play Billing and Apple In-App Purchase directly, with no service in between (the developer, 2026-11-03: the subscriptions will be cheap, so no one else takes a share; RevenueCat, planned before, was dropped). The coach server checks each purchase with Google's and Apple's APIs and follows renewals, cancellations, refunds and expiry from their notifications (Google's through Pub/Sub, Apple's App Store Server Notifications), setting the space's plan; staging on the stores' sandboxes, production on real payments. How the developer's rules (REQUIREMENTS §5c) map onto the stores, to check when building:
    - **Going down at the next renewal** is what both stores do natively: Google Play with the `DEFERRED` replacement mode on the plan change, and Apple for a lower level in the same subscription group. Each plan is a product (and period) in one subscription group or subscription, ranked Pro over Basic. The server keeps the plan the store says is active and the one that is pending, and moves when the store's notification of the renewal comes.
    - **Going up at once, charging the difference for the days left** (REQUIREMENTS §5c): Google Play's `CHARGE_PRORATED_PRICE` replacement mode is exactly that for a higher plan with the same period (the renewal date stays). Apple upgrades at once too, but refunds the old plan's unused part and charges the new plan in full from that day, so the renewal date moves to the day of the change (10 January, not 1 February); what the coach pays overall is close, the date isn't. Google never refunds on a change: the unused days are credited, either as money off (`CHARGE_PRORATED_PRICE`, only when the new price per unit of time is higher) or as extra time on the new subscription (`WITH_TIME_PRORATION`, `CHARGE_FULL_PRICE`). Monthly to yearly is usually cheaper per month, so on Google the month's unused days likely become a few extra days on the year instead of money off; on Apple they're refunded. To check against both stores' current documentation when building, and tell the developer where it differs from the rule.
    - **A referral's free month** (up to 10) or **free year** (once) extends the referrer's subscription at no charge, from the server. Google Play has an API for it (deferring the next billing date). Apple's equivalent, extending a renewal date with the App Store Server API, is meant for service problems and limited (at most twice a year for a subscriber, up to 90 days each), so it can't give a monthly referrer their 10 free months, nor a free year; Apple's offer codes or promotional offers (a free period the subscriber redeems) are the likely way instead. To settle before building referrals, against Apple's current rules.
    - **Referral codes and counts** are the coach server's own (a code per subscriber, who used it, whether the reward was given), counted from the stores' notifications, never from the app.

**Payments, as built: Google Play** (2026-11-03):
- **Products** (`PlanLimits`, sent in `PlanDetails.storeProducts`): each paid plan is a Google Play subscription, `coach_basic` and `coach_pro`, each with the base plans `monthly` and `yearly`. The prices are set in Play Console and read by the app (`ProductDetails`), never sent by the server.
- **Android first** (the developer, 2026-11-04): the coach app launches on Google Play only; the App Store (the Apple Developer Program, $99 a year), Apple In-App Purchase and iOS's Firebase wait until the results on Android. The iOS target keeps building, and asks for plans meanwhile.
- **How plans change** (`PlansResponse.changeBy`, the server's choice): `INSTANT` on a local server, `STORE` on a deployed one with `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`, otherwise `REQUEST`. The app uses the store only with `STORE` and a store on the phone (Android); iOS asks.
- **Buying** (app, `PlansRoute`, `StoreBilling`, Play Billing 7.1): the purchase is tagged with `PlansResponse.storeAccountId` (the owner's user id) as the obfuscated account id. A change replaces the subscription the phone has (`storeReplacement`): a higher plan `CHARGE_PRORATED_PRICE`; onto a yearly one (a higher plan, or the same plan from monthly) `WITH_TIME_PRORATION`; a lower plan, or yearly to monthly, `DEFERRED`. Then `POST /v1/plans/purchases/google` with the product and token; a purchase not yet acknowledged is sent again whenever Plans opens (the app closed before sending it).
- **Checking** (`VerifyGooglePurchaseUseCase`): only the owner of a space; a product of a plan; read from Google's `purchases.subscriptionsv2` (`GooglePlayDeveloperApi`, the service account with Google's auth library), never from the app; the purchase's account id must be the caller's; test purchases only off production (`acceptsTestPurchases`), real ones only on production or locally (`acceptsRealPurchases`). Then `GoogleSubscriptions.apply` and Google's acknowledge (unacknowledged purchases are refunded after three days).
- **The space's plan** (`GoogleSubscriptions.apply`): each purchase is stored in `store_subscriptions` (coach only, `V7__store_subscriptions.sql`: the purchase token, the space and buyer (both ON DELETE CASCADE), store, product, base plan, plan, entitled, expiry, the plan pending at the renewal, test) as Google last told it. Entitled: active, cancelled but paid until the expiry, or in the grace period. The space's plan is the highest an entitled subscription gives, or Free once none does; the purchase a new one replaced (`linkedPurchaseToken`) stops counting. A plan going down at the renewal comes from the line item's `deferredItemReplacement`, sent as `PlansResponse.pendingPlan` / `pendingFrom`; `currentPeriod` is the entitled subscription's base plan.
- **Notifications** (`HandleGoogleNotificationUseCase`): Google's real-time developer notifications through a Pub/Sub push subscription to `POST /v1/store/google/notifications?token=<GOOGLE_PLAY_NOTIFICATIONS_TOKEN>` (refused without it, and for another package). Each one reads the purchase again from Google and applies it to its stored space, or the buyer's own space for a purchase the server hasn't seen; always answered 204 once handled, so Pub/Sub doesn't resend it.
- **Staging** is its own app in Play Console (the developer, 2026-11-04), `com.sportssoftw.squadcall.coach.stg`, never published, only on internal testing: its own products, prices, testers and notification topic, apart from the real app's, and it installs next to it. The coach server's `GOOGLE_PLAY_PACKAGE_NAME` defaults to it on staging and to `com.sportssoftw.squadcall.coach` elsewhere. (Staging on the production package, on the real app's testing track, was tried first: it shared the listing, the version codes and the testers with production.) Test purchases come from license testers.
- **To set up** (the developer, once for the staging app and again for the production one): in Play Console, the app with a build containing billing on the internal testing track, the payments profile, the two subscriptions with their base plans and prices, license testers, and, under Monetisation setup, the Pub/Sub topic for real-time notifications; in Google Cloud, the topic with `google-play-developer-notifications@system.gserviceaccount.com` as publisher, a push subscription to the URL above, and a service account invited in Play Console's Users and permissions with the financial and order permissions; on coach-server, `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` and `GOOGLE_PLAY_NOTIFICATIONS_TOKEN` (the package needs no variable: the environment's default).
- **Tests:** `GooglePurchasesTest` (a purchase sets the plan and is acknowledged; going up ends the old one; only the owner with their own purchase of a plan; staging test-only and production real-only; notifications move the plan, down at the renewal, cancelled, expired; Google's JSON and Pub/Sub's push read), `CoachPlansTest` (the products in `GET /v1/plans`, `INSTANT` locally, no store purchases checked locally, notifications refused without the secret), the app's `StoreReplacementTest`. Not tested against Google itself: that's the developer's first test purchase on staging.

**Ads, as built** (the developer, 2026-11-06): AdMob on the Free plan, after Google's consent form (UMP), which the EU requires.
- **Which spaces:** the coach server's: `CoachPlans.showsAds` says a plan's ads (`PlanLimits` marks Free; while plans are off, every space has them), and each space in `GET /v1/spaces` carries `showsAds`. The app keeps them in `CoachAds` with each load of the spaces and decides no plan rule. Plans says so on each plan: Free's line "With ads (never during a live game)", the paid plans' "No ads" (`PlanFeature.ADS` / `NO_ADS`; Pro has it from Basic, as the cards list what a plan adds).
- **Where** (the developer, 2026-12-21; until then only Home, an age group, a team and player details): an anchored adaptive banner on every screen after sign-in but the live game, forms, Plans, the account, the call-up, the report and the training screens included. Never on the live game, nor before sign-in (Splash, Sign in, Register, Forgot password), where no space is known and the consent form hasn't been asked. Fixed, never in the scroll: at the bottom of a screen without buttons there, and on a screen with a bottom button bar, just above the buttons (`AdOverBar` for a Scaffold's `bottomBar`; a plain `AdBanner()` above an action bar drawn in the content). On a wide report the buttons are in the side rail, so the banner is alone at the bottom. Through `AdBanner` in `:app:shared` (`LocalAdBanner`, set by the coach app, null in the clubs app, so the clubs app's screens are unchanged). Not on a window under 480dp tall (a phone lying down), nor while the keyboard is open, so a form keeps its room to type (the Android apps take the keyboard off the whole app, so a bottom bar rides above it). No interstitials, rewarded or app-open ads.
- **Which space a screen's banner is for:** the screen's own `LocalShownSpace` when it knows it (Home: the coach's own space, else the first they're in; an age group, a team, a player, a match, My space). A screen that doesn't load its space (a form, the training screens, opponents, the account, Plans) uses the last space a screen showed, since it's opened from one, and Home's before any (`CoachAds.bannerSpace`); a space the spaces no longer list (left or deleted) is forgotten. Tests: `CoachAdsTest`.
- **Consent first:** the form is asked for only once a space has ads (`AdsConsentEffect`), so paid users never see it; ads load once `ConsentInformation.canRequestAds()`, and the ads SDK starts once, off the main thread, its ads rated PG (coaches of children's teams). Privacy options in the menu reopen the form where it's required (the EU and UK).
- **Ids:** the AdMob app id is in the APK (`app/coachAndroidApp/build.gradle.kts` manifest placeholder, per flavor): the ads SDK reads it when the app starts, so it can't come from a server. The banner's unit is served with the feature flags as `adBannerUnitIdAndroid` (2026-11-27), from the coach server's `AD_BANNER_UNIT_ID_ANDROID`, so it changes without a release. `CoachAds.bannerUnitId` takes the flag's unit and falls back to the build's (`BuildConfig.ADMOB_BANNER_ID`, set per flavor). Staging's server sets Google's test unit, and production's the developer's real one, so no test build serves or clicks real ads. Android only; iOS shows none.

When a subscription ends, the space falls back to Free: nothing is deleted, stats keep being calculated, and the other members lose access until it's paid again.

## 73. Date and Time Pickers in the App's Colours

The developer, 2026-10-27: the kick-off time sheet and the calendars didn't match the app. The sheets were white (`containerColor = Color.White`), but Material's `DatePicker`, `DateRangePicker` and `TimePicker` took their colours from the colour scheme, and `SquadcallTheme` follows the phone's dark mode (`DarkColorScheme`). So with dark mode on, a dark calendar or clock sat between the white title and the white button, and the selected values used the dark scheme's grey `primary`.

Now every picker takes fixed colours from `components/PickerColors.kt`: `squadcallDatePickerColors()` (Date picker sheet, Full stats' custom range) and `squadcallTimePickerColors()` (Time picker sheet).

- **White surfaces, carbon text**, as the sheet around them.
- **The selection in the accent** (`PitchGreen`, the club's colour on a club screen): the selected day and year, today's border, the clock's hand and selected number. A range's days in between and the time box being edited get the accent at 12%, like the More panel's icon tiles.
- **Light grey** (`ScreenBackground`) for the clock dial and the time box not being edited.
- The sheet title is a small grey label above the value, as in the date picker.

Previews show both sheets in landscape and with dark mode on.

## 74. A Match's Own Team Size

The developer, 2026-10-28: a team's size (`Team.teamSize`) is its usual format, but a 9-a-side team can still play a 7-a-side game. So a match can say how many a side it's played.

- **Stored on every match, required** (`matches.team_size`). V29 added it. V30 filled each existing match with its team's count (11 for a team without one) and made it NOT NULL. A new match takes its team's count unless another is picked.
- **A match keeps its count.** The developer's rule: a team that moves from 9-a-side to 7-a-side mustn't turn its games played 9-a-side into 7-a-side ones. So nothing falls back to the team's current size. A first draft used `null` for "the team's", which would have done exactly that.
- **One value for every reader:** `Match.teamSize` drives the call-up's minimum, the pitch (positions, default formation, formation check) and kickoff's starter count, on the server and in the app (`MatchDetails.teamSize`).
- **Allowed sizes:** the club sport's (`SportType.teamSizes`), checked on every write, as for teams. `MatchDetails.teamSizeOptions` gives the app the list.
- **When it can change** (`Match.canChangeTeamSize`): before kickoff, or for a game whose result was entered afterwards (§70). Never once the game was followed live: its line-up, minutes and timeline were played with that count. The developer asked for this lock.
- **Where it changes:**
  - Schedule match: a "Format" control (`TeamSizeSelector`, a `SegmentedFilter`), starting on the chosen team's own count.
  - Edit match, before kickoff.
  - On the pre-kickoff pitch, in the formation sheet. A new size starts from its default formation.
  - On the Enter result screen, for a game not followed live.
- **Before kickoff the pitch follows.**
  - From the formation sheet, `SetMatchLineupRequest.teamSize` carries the size with the new formation and the positions still on the pitch. That is one write, so the formation always fits the count.
  - From Edit match, `UpdateMatchUseCase` resets the formation to the new size's default and keeps whoever stands in a position that still exists.
  - Either way, every device hears it through `LiveMatchUpdate`.

## 75. Live Sockets That Reconnect

The developer, 2026-11-02: watching a live game on one phone while someone else ran it on another, the watcher's screen stopped showing the events. The live game already had its own WebSocket (`/matches/{matchId}/live`, §6), and the server sends every action on it. But a dropped socket was never reopened: the error was swallowed, and the screen stayed frozen until it was left and opened again. A phone locking, or moving between Wi-Fi and mobile data, is enough to drop it. The clubs app's Matches tab socket (§28) had the same gap.

- **`keepConnected`** (`app/shared`, `domain/service/LiveFeed.kt`): wraps one connection's flow and opens a new one whenever it ends or fails, for as long as it's collected, waiting 1s, 2s, 5s, then every 15s. The waits start over once a connection has held for 30 seconds, so a socket the server closes at once (an expired token) isn't retried every second. It reports `Connected` (each time the socket opens), `Update` and `Disconnected`. The repository's socket flows emit `SocketEvent.Open` once the handshake is done, so a reconnect is known even in a quiet spell of the game; each reconnect reads the current token, which the reload's REST calls refresh if needed.
- **Catching up:** whatever was sent while the socket was down never arrives, so each reconnect after a drop reloads. The live game (`LiveMatchViewModel.reloadAfterReconnect`) reloads the match, events and score. It waits for this phone's own actions and lineup saves first and takes the server's pitch, which has them, so it never undoes one. It also forgets the lineup echo it was waiting for, which may have been missed. The Matches tab reloads its list (`refreshMatches`).
- **In the background:** the live game's socket closes when the app goes to the background and reopens, then reloads, when it's back (`LifecycleStartEffect` → `onBackground`/`onForeground`). That saves a dead connection and the battery. The Matches tab does the same (`MatchesTab`'s `LifecycleStartEffect`, in place of its `DisposableEffect`): closed in the background, and on return the list reloads and the socket reopens at once, rather than after up to 15 seconds of waits.
- **Lists with no socket** reload their matches when shown again (`OnReturnToApp`: the app back from the background, or the screen back on top; not when it first opens), quietly, with no spinner, so a game that started or finished meanwhile shows. Live updates on them would need a socket per age group or team; not done.
    - **Age Group Details** (both apps): `AgeGroupDetailsViewModel.refreshMatches` swaps in the fresh match lists (not played, upcoming with live scores, results) and opponents, leaving the rest of the screen as it is.
    - **Team Details** (both apps): `TeamDetailsViewModel.refreshMatches`, the same.
- **Shown:** while the live game's socket is down, "Reconnecting… the score may be behind" sits under the scoreboard, in both layouts (the developer's choice).
- **Both apps:** all of it is in `app/shared`, except the Matches tab, which only the clubs app has. The servers didn't change.
- **The client's 15-second socket timeout** (`HttpTimeout`) was a suspect. On Android, Ktor passes it to OkHttp as a read timeout, which OkHttp turns off on an upgraded WebSocket, and the server pings every 15 seconds anyway. It wasn't changed: a drop for any reason is now recovered from.
- **One server copy:** live updates go through each server's in-memory bus, so they reach the watchers connected to the same copy. Each Railway service runs one; more replicas would need a shared bus (e.g. Postgres `LISTEN/NOTIFY`).
- **Tests:** `LiveFeedTest` (the waits, starting over after a connection that held, an open socket kept), and `LiveMatchSyncTest` (a dropped socket reconnects and shows the goal it missed, the background and return, a catch-up that waits for a lineup save and keeps it).

## 76. Pull to Refresh on Screens Without a Socket

The developer, 2026-11-02: the screens that show games but have no live socket (§75) get pull-to-refresh rather than sockets. The pattern is My clubs' (`DashboardScreen`): `PullToRefreshBox` around the loaded content only. A pull reloads with the content left on screen under the small indicator, never the full-screen spinner (that's for a cold start or a retry after an error). A failed refresh keeps what's shown and says "Couldn't refresh. Check your connection and try again." once (`msg_refresh_failed`, a snackbar).

- **Each view model:** `isRefreshing` (a `StateFlow`), `refreshFailed` (a one-off), and `refresh(id)`, which reloads without passing through `Loading`.
- **Age Group Details** (both apps): the details (every tab's lists), the season record and full stats fetched quietly (their cards don't flash a spinner), and plans and sessions through their own loaders, which keep their content while reloading.
- **Team Details** (both apps): the details, and the season record with its full stats (Team leaders) fetched quietly. It gained a snackbar for the refresh error.
- **Match details** (both apps): the match again, keeping a call-up being picked (as on return); a game that kicked off meanwhile moves on to the live game. Before and after the game alike. On a played game's Timeline, which steps through the game rather than scrolling, a pull may not catch. It gained a snackbar for the refresh error.
- **Opponent details** (both apps): the opponent and your games against it, keeping the chosen season. A failed refresh used to be silent here; it now says so. It gained a snackbar for that.
- **Club Home** (clubs app): its figures, Next up and Needs you again (`ClubDetailsViewModel.refreshHome`, `ClubDetailsUiState.Idle.isRefreshingHome`), the failure as a snackbar over the tab. The Matches tab already refreshes itself (§75).
- **Player details** (both apps): the profile, the season stats (keeping the season and filter on screen) and, with training, the training figures. It gained a snackbar for the refresh error.

## 77. Shots, Fouls and Corners in the Live Game

The developer, 2026-11-03 and 2026-11-04 (REQUIREMENTS, "More in the live game"): the live game records shots, shots on goal, fouls and corners, in both apps.

- **Events:** four new `EventType`s, stored like the others in `match_events` (the type is a name, so no migration there). `SHOT`, `SHOT_ON_GOAL` and `FOUL` are our called-up player's or the opponent's as a team (no player; the opponent's shots were added 2026-11-17); `CORNER` is either side's, never a player's. `AddMatchEventUseCase` refuses anything else. They don't change the score or the pitch and send no push.
- **Counted as in football** (`MatchTallies.kt` in `common`, used by the server and the app alike): a goal is also a shot on goal, a shot on goal also a shot (`playerTallies`, `matchTallies`). The coach records each attempt once, with how it ended; a goal is already one. Each side's goals count as shots on goal even without a scorer. The opponent's shots are the team's, from the opponent's sheet. In a match with nothing beyond goals recorded (older matches: `MatchTallies.recorded` false) the opponent's shots weren't recorded, so theirs are unknown (`null`, shown "–"); once anything is recorded they are counted, so a match where only our shots were logged shows the opponent's goals as theirs.
- **The live console:**
    - **A player's sheet:** Shot and Shot on goal side by side under Goal and Own goal, then Foul next to the cards.
    - **A side's sheet:** tapping a team's score, crest or name on the scoreboard (`ScoreSide.onTeam`, both layouts) opens it: Goal (green), and for the opponent Own goal beside it (an `OWN_GOAL` with `isOpponent` and no player, scoring for us, as the score and the match record already counted it), then, for the opponent, Shot and Shot on goal side by side (the opponent's shots, 2026-11-17: `SHOT` and `SHOT_ON_GOAL` with `isOpponent` and no player), then Corner, and for the opponent Foul. Our own goals, and our shots, stay on each player's sheet. The live event line, the full-time summary (under our goals, "Fontelas (OG)") and the finished match's Events show it as ours, in green. The score box no longer logs a goal straight away (the developer, 2026-11-04): Goal in the sheet does, unattributed for us or the opponent's.
    - **No count on the Events tab** (the developer, 2026-11-04): a goal with its assist is two events but one line, so the number didn't match the list.
    - **The event feed** lists them like the rest ("Shot · Tomás", "Corner · AD Vila").
- **Stored per player:** `match_player_stats.shots`, `shots_on_goal` and `fouls` (clubs `V32__match_tallies.sql`, coach `V8__match_tallies.sql`), worked out by `MatchPlayerStatsCalculator` with the rule above. Older lines get their goals as their shots and shots on goal, and 0 fouls, so a season adds up the same way.
- **A finished match:** `MatchDetails.tallies` (each side's, from all the events; sent to everyone who sees the match, since players and parents only get the goals in `events`). The Stats tab shows a Teams card comparing both sides (home on the left) once anything beyond goals was recorded (`MatchTallies.recorded`), then the player table with Shots, On goal and Fouls columns. Its Events tab lists them too.
- **The season:** `PlayerSeasonMatch`, `FullStatsLine` (Full stats' Shots, On goal and Fouls columns) and the player's season card ("12 shots (5 on goal) · 3 fouls"). `TeamSeasonMatch` carries each side's corners and fouls (`MatchEventRepository.getTalliesByMatches`, one query), added up in `TeamRecordTotals`: Team Details' season record ("Corners 14–9 · Fouls 21–25"), only once some were recorded. The age group's Results by team showed them too until 2026-12-06; the developer found them not needed there and they went.
- **Not in the match record** (the developer's choice): `SaveMatchRecordUseCase` doesn't edit them (`isEditable`) and the editor leaves them out (`draftEvents`), so a correction keeps them. A game entered after the fact has none. The player profile's recent events leave them out too.
- **The Timeline tab** shows the pitch's changes, so they aren't on it (nor are goals).
- **Older apps:** an app from before this doesn't know the new event types, so it fails to read a match that has them. Staging only for now.
- **Tests:** `MatchTalliesTest` (both sides counted, the season's totals, the record editor leaving them out), `MatchPlayerStatsCalculatorTest` (counted as in football), `AddMatchEventUseCaseTest` (each side's rules), `SaveMatchRecordUseCaseTest` (kept through a correction), `GetTeamSeasonRecordUseCaseTest` (each side's corners and fouls).

## 78. Rankings With Two Decimals

The developer, 2026-11-04: every ranking (an average of ratings) is shown with two decimals, "8.90" rather than "8.9", in both apps.

- **Worked out to two decimals** where they're averaged (`SeasonStats.kt` `roundToTwoDecimals`, `FullStats.kt` `averageOrNull`), so "8.87" isn't first rounded to "8.9".
- **Shown with one formatter**, `Double.twoDecimals()` (`SeasonStatsComponents.kt`), always two places ("10.00", "0.05"): the player's season card, Full stats' three rankings, team and age group leaders, the Players tabs, a team's average, the training averages, and the match report's "avg" (`ratingSummary`). It replaced `oneDecimal()` and the training screens' `oneDecimalString()`.
- **Not rankings:** a single match rating is a whole number given by the coach ("8"), and a training rating is shown as it was typed; both stay as they are.
- **Tests:** `FullStatsSortTest.rankingsShowTwoDecimals`, and the averages in `FullStatsTest`, `SeasonStatsTest`, `TeamLeadersRankingTest` and `MatchReportLogicTest` now expect two decimals.

## 79. Player Details in Tabs

The developer, 2026-11-04: Player Details splits its body into tabs under the dark header, in both apps.

- **General:** a Season summary card, then Player Information. The card has the season pill and:
  - **Two averages side by side** (staff): every game and training rating of the season once, unrated ones left out (`overallRating`, `PlayerTabs.kt`). On the left a missed training (Absent) is left out; on the right it counts as 0, the Full stats final ranking for one player. Only the same season's training counts. One "i" between them, the one from Full stats (`RatingInfoButton`, now shared), opens a sheet explaining both: an intro, a "–" line for left and for right, and an example with a "–" line each (one match rated 8, 2 of 3 trainings at 9: left (8 + 9 + 9) ÷ 3 = 8.67, right (8 + 9 + 9 + 0) ÷ 4 = 6.50). Without training (the coach app) there's one average, the games'.
  - **Games played and goals**, and with training, **Training** as attended of the ended sessions ("4/6", "6/6" when at every one).
- **Which average is which:** the Games tab's average is the game ratings only; the Training tab's leaves Absent out; General's mixes both, once with Absent left out and once with Absent as 0.
- **Games:** the Season stats card as its header (season pill, All / Official / Friendly filter, totals and average rating), then the season's games in that filter, each with its rating for staff (no match type tag on the rows). With no games yet, the card explains why and the list is left out.
- **Training:** the training card as its header (attendance and the average, Absent left out), then every ended session of that season, newest first: its rating as typed, "Did not take part" for Absent, or "Not rated". The season is the one picked in the Games tab, else the latest with training.
  - **Data:** `PlayerTrainingSeason.sessionLines` on `GET /players/{id}/training-stats`, added with a default, so older apps ignore it.
  - **Only with training:** the tab shows when that endpoint returns seasons: staff who rate, in the clubs app. The coach app (no training) and players and parents see General and Games.
- **Landscape:** the two-column layout (totals beside the match list, design 30e) is gone; the tabs do that job in either orientation.
- **Headline tiles** (the season stats card and the summary): each value and its label centred in their column.
- **Tests:** `PlayerTabsTest` (including the overall rating), and `TrainingSessionUseCasesTest` checks the session list, Absent and not rated included.

## 80. One Person Manages a Game While It's On

The developer, 2026-11-07, both apps: two phones changing the same game at once (a substitution on one,
a swap on the other) is how a game gets into a state nobody meant. So during the game (live or at half
time) one person manages it: whoever kicked it off, kept on the match (`matches.live_manager_user_id`,
`Match.liveManagerUserId`, clubs V34 and coach V10). Only they log events (goals, cards, shots, corners,
fouls, substitutions), delete them, change the pitch (swaps, formation), run the clock (pause, resume,
set the minute) and call half time, the second half and full time. Every one of those use cases calls
`Match.requireLiveManager(userId)` after its permission check, which refuses anyone else with a
`ConflictException` (409). Before kickoff and after full time it doesn't apply: placing the starters,
and editing the record after the game, stay as they were.

**Taking over.** Whoever kicked off may not be able to go on (a dead phone, they left), so anyone else
who may manage the live game can take it over (`TakeOverLiveMatchUseCase`, `POST
/v1/matches/{id}/take-over`), behind a confirmation. "Who may" is the existing permission, unchanged:
in the clubs app the club's coordinators and admins and the age group's staff (the club's
`MANAGE_LIVE_MATCH` setting); in the coach app the space's owner and the age group's staff. Anyone else
in the club never could. The take-over is broadcast on the live socket with the match; every phone
whose game shows a different manager fetches the details again, since who may act depends on who's
asking: `MatchDetails.liveManagedByOther` and `liveManagerName` are worked out per caller. A phone that
isn't managing gets the live screen's view-only mode (the one people without the permission already
had), with "Ana Silva is managing this game" and Take over.

**Older games and apps.** A game kicked off before this has no manager: anyone with the permission
manages it, as before. An older app doesn't know the new fields, so it shows its usual controls; the
server still refuses its actions while someone else manages the game, and it shows that as an error.

## 81. Copying an Age Group Between the Clubs and Coach Apps

**Status:** built on `feature/age-group-import` (PR #231), with the developer's tests on device. What it does and its phases are in `REQUIREMENTS.md` §8 (Phase 9, "Copying an age group between the two apps"). This section records how. It is the first coach feature that also changes the clubs server: both directions are needed, so both servers export and import.

**The problem.** The two apps have separate accounts on separate servers and databases (§72: "Accounts are not shared"). The importing app can't ask the other server anything: its user isn't known there.

**Access: a handoff through the other installed app.**
1. The importing app shows Import only when the other app is installed. Android: `<queries>` declares the other app's three ids (production, `.stg`, `.dev`); with more than one installed, the user picks.
2. Import opens the other app, signed in there, which asks the user to allow it and asks its own server for an **export grant**: short-lived, single-use, read-only, tied to that user. It returns the grant and its server's address to the importing app.
3. The importing app sends both to **its own** server, which calls the source server with the grant. The phone moves no data. A grant is used up by the bundle even when the import then fails, so a failed import closes the dialog and the next try asks the other app for a new grant.

**Server to server.** The target server pulls the list of exportable age groups, then one age group's **bundle** (the age group, teams, players, the opponents its matches use, its matches that aren't in progress with all their data, later its training and images), maps the ids and writes it in **one transaction**: a failure imports nothing.

**Trust.** A grant is redeemed by calling back the server that issued it, so there are no shared secrets between servers. Each server has a list of the servers it may pull from. The same environment is open to every user with the right role; another environment (staging into production and back) only to platform admins (`PLATFORM_ADMIN_EMAILS`), so test data can't be pulled into production by a user who happens to have both apps.

**Who may.** Each server checks its own rule through its own `AccessPolicy`, for exporting and importing alike: the coach server, the space's owner; the clubs server, the club's admins and coordinators.

**Where the code goes.** The bundle model in `common`; the export and import use cases in `:server:core`, shared by both servers as the game use cases are; the routes in `:server:web`.

**Remembering what was imported.** Two new tables in each database (a Flyway migration per server): `import_links` (the source server and source age group, the target age group) and `import_records` (per record, its source id and target id). An age group is copied **once**: importing it again is refused, and the list shows it as imported. The records are kept so a copy's links to its source stay known. Deleting a copy removes its link (cascade) and its rows, but not its records, so a copy made again first forgets the records of that source age group; otherwise they would point at rows that no longer exist. Re-import as an update was dropped by the developer (2026-11-15). The update branches for records were removed: every import writes new rows, and the records are only saved for the links.

**Matching.** A player with the same name and birth date in the target is reused, and an opponent with the same name (ignoring case and accents); otherwise each is created. The season is the target's with the source season's dates: an age group from a season the target doesn't have (other dates) is refused, and no season is made for it (the developer, 2026-11-15: a space on 26/27 imports only 26/27 age groups).

**The list and its refusals.** `ListImportableAgeGroupsUseCase` gives each offered age group its reason, if it can't be copied: `ALREADY_IMPORTED`, `OTHER_SPORT` (the source club's sport differs from the target's), `OTHER_SEASON` (another season's dates), `BIRTH_YEARS_TAKEN` (the target has an age group for those birth years in the same season: the reason names it and its years), or `NO_ROOM_IN_PLAN` (the coach server's plan has no room, shown once above the list with See plans). The app shows these rows with the button off. The import refuses a birth-year clash, a plan with no room and a second import, before anything is written. It doesn't check the sport: the bundle doesn't carry the source club's sport, so only the list enforces it. On a plan without training (Free, Basic), the age group is still copied and its training is left out, not refused: `ImportAgeGroupResult.trainingSkipped` tells the coach app, which says so in a snackbar after the import (the developer, 2026-11-15, after a Free import failed with "Training is on the Pro plan").

**A long request.** The app's copy request has its own 3-minute timeout (`IMPORT_TIMEOUT_MILLIS`), not the client's default 15 seconds: the server pulls the age group from the other server, then writes every record and copies every photo and logo. On staging (2026-11-17) a copy took longer than 15 seconds: the app gave up (the server logged `499`, client closed request), the server went on and finished the copy, and the app showed an error for age groups that had been imported. A copy that still gets no answer in time (`isNoAnswerInTime`: a request or socket timeout) isn't reported as failed: the dialog closes and a snackbar says the import is still running and may take a few minutes, and to pull down to refresh (a real error from the server still says it couldn't import). The `499`s on `GET /players/{id}/photo/...` in the same logs are the image loader cancelling requests for rows that scrolled away, and aren't errors.

**Finished matches.** A finished match arrives as it was: `createMatch` writes its full time, the end of its first half, its formations and whether it was entered after the game (it wrote none of these before, so a copy lost them). Each player's stored minutes and whether they started travel in the bundle (`BundleMatch.minutes`) and win over the ones worked out from the line-ups and substitutions, because a result typed in after the game has neither: its minutes exist only as typed. The rest of a line (goals, cards, shots, fouls) is counted from the copied events, and the ratings are put back. A bundle from a server that sends no minutes keeps the worked-out ones. Copies made before this fix have no minutes and no full time: delete the copied age group and copy it again.

**Exercises.** `BundleExercise` carries the exercise designer's eight fields (§104): `playersNeeded`, `areaLengthM`, `areaWidthM`, `diagram`, `tags`, `format`, `ageFrom` and `ageTo`. They have defaults, so a bundle from a server from before them still reads. The import stores them as sent, because the source server checked them when the exercise was saved: a drawing or tags that break a rule are only logged as a warning, not refused. The database's own checks (players, space, ages) still apply.

**Left out.** Staff (accounts differ between the apps). A match in progress (the next update brings it, finished). iOS (Android first).

**Configuration (age group import).** Each server accepts imports only from the addresses in `IMPORT_SOURCES` (comma-separated origins, e.g. `https://stg-club-api.squadcallapp.com`), and imports from an address in `IMPORT_SOURCES_CROSS_ENVIRONMENT` only by a platform admin. The clubs server's platform admins are the users with `is_platform_admin`; the coach server's are `PLATFORM_ADMIN_EMAILS` and the same flag. The consent screen (`ExportAgeGroupsActivity`) answers only the Squadcall apps' packages (`CLUBS_APP_PACKAGES`, `COACH_APP_PACKAGES`); every other app is refused at once.

## 82. Feature Flags

**What it is.** `GET /v1/feature-flags` on each server (the clubs and the coach server, unauthenticated, under `/v1`): the flags the apps read when they start, as one `FeatureFlags` object (`common`'s `model/FeatureFlags.kt`). A flag is on or off, from the server's own environment: `FEATURE_AGE_GROUP_IMPORT=true` turns on the age group import (§81). Missing or any other value means off. New features add a field to `FeatureFlags`, defaulting to off.

**Both sides check it.** Each server refuses the signed-in import endpoints (`/import/source/age-groups`, `/import/age-groups`) with a 403 while the flag is off, so the import can't start from anywhere. The export endpoints are read by the other app and stay open. Each app reads the flags at startup, through the root gate below, and shows the import button only when the flag is on and the other app is installed.

**Startup gate (both apps).** `FeatureFlagsStore` has a status: `LOADING`, `LOADED` or `FAILED`. The app root (`App` in clubs, `CoachApp` in coach) wraps the navigation in `FeatureFlagsGate`, so no screen opens, not even Login, until the flags have been read with a 200:
- **Loading:** the carbon splash look. On Android the system splash stays up until the splash screen runs.
- **Failed:** a full-screen message asking for a connection, with Retry. The session is never touched: only a 401 from the refresh endpoint clears it (`CheckAndRefreshSessionUseCase`).
- **Retry:** on Retry, when a network connection comes back (Android's default network callback, `ACCESS_NETWORK_STATE`; no signal on iOS for now, web or desktop), and when the app comes back to the front. A retry runs only while the status is `FAILED`.
- **Once read,** a later failed read changes nothing: the app stays open with the flags it has.
- **Restored apps:** Android can restore the app on an inner screen without the splash. The gate sits above the navigation, so that case is covered too.
- **Offline start:** a signed-in user with no connection at startup sees only the connection message, not the last screen.

**Forced update (§85).** The flags also say `updateRequired`, from the app's build headers. The app shows a full-screen update message while its build is below the minimum.

**Plans (§84).** `FeatureFlags.plansEnabled` is the third flag, from `PLANS_ENABLED` on the coach server (off by default). Off, the coach app hides the plan UI and the coach server treats every space as Pro.

## 83. Client Cache of Reads

**Why.** Each read is a request the server pays for. The apps keep a read for a period, so opening a screen again within it makes no request.

**Where.** Ktor's own `HttpCache` isn't used: it takes its period from response headers (our servers send none), can't take it from the feature flags, and keys by address only. Instead `ResponseCache` (shared, `data/cache`) lives on the authenticated client (`ResponseCacheKey` attribute). The repositories read through `cachedGet`, which decodes the stored text with the client's JSON settings.

**Periods.** `FeatureFlags.cacheSeconds` (general reads) and `matchCacheSeconds` (a game's status and results), from `CLIENT_CACHE_SECONDS` and `CLIENT_MATCH_CACHE_SECONDS` on each server. 0 (the default, or any invalid value) turns caching off. The feature flags request itself is never kept.

**Keys.** The user (the `sub` claim of the access token), the full address with its parameters, and the app's language. A signed-out read is never kept.

**Never kept:** the feature flags, the room check, the live match console (`/matches/{id}`, its events, score and report), the match record and report forms, invites, and account deletion. The match details screen reads `/matches/{id}` through `ViewMatchDetailsUseCase`, kept for the game period; its pull-to-refresh reads the server. Training ratings are kept for the game period, since several coaches rate the same session: a coach can see another's change up to that period late, and a save sends only the changed ratings.

**Pull-to-refresh.** A refresh starts its coroutine with `ForceRefresh` (`launch(ForceRefresh)`): the reads under it go to the server and keep the new answer. Coroutines launched from it inherit the marker, so helper loads take it through a context parameter. Each refreshing screen's view model exposes `isRefreshing` (a `RefreshFlag`) for the indicator, and keeps the content on screen while the refresh runs. The screens: coach Home, "O meu espaço" (its opponents and settings), the opponents list, club players, club member details, full stats, plans, account (unsaved edits are kept), exercise library, and the week, month and season plans. Empty states don't pull, since nothing there scrolls.

**Clearing.** A successful write (anything but a GET) clears the cache, so the change shows at once. The token refresh doesn't clear. Logout, login and a forced logout clear it too.

**Across restarts.** Kept in the app's settings too, and given back after a restart (§95).

## 84. Plans Off at Launch

**Why.** The coach app goes live with plans and ads off, to bring in users before charging for them (the developer, 2026-11-16). The developer turns them on later, once there are users.

**The switch.** `PLANS_ENABLED` on the coach server; only `true` turns plans on, so the default is off. It's read at startup (a restart changes it). The flag reaches the apps in `FeatureFlags.plansEnabled` (§82). The clubs server has no plans and always sends it off.

**Off, on the coach server.** `CoachPlans(plans, plansEnabled)` is the one point where a space's plan is read for the rules: `planOf` returns Pro while plans are off, so the age group and staff limits, training, stats, live games, the ad-free rule and the room checks all read Pro. The stored plan isn't changed. `GET /v1/spaces` and `GET /v1/plans` say Pro as the space's plan, and `showsAds` is true for every space (`CoachPlans.showsAds`): ads run while plans are off, so the apps show them before plans are sold. Plan requests (`RequestPlanUseCase`) and store purchases (`VerifyGooglePurchaseUseCase`) are refused first with a 403, "Plans are not on yet", so nothing can change a plan while off. Google's notifications are still recorded, so the stored plans are right when they turn on. A platform admin can still set a stored plan.

**On again.** A space falls back to its stored plan: Free for everyone without a purchase, or the plan an admin set. The downgrade rules of §72 apply at once, with no grace period: the extra age groups and staff lock, training and stats hide, the ads come back. A store subscription's lower plan still waits for its renewal (§72, going down).

**In the coach app.** `LocalPlansEnabled` (shared, provided by the coach navigation from the flag) hides the Plans item in the menu, the plan in the ☰ menu's "O meu espaço" line, and Definições' plan card. `LocalSeePlans` is null while off, so the shared plan boxes can't open Plans. The boxes don't appear anyway: Pro has no limits. `GetSpacesUseCase` doesn't fetch `GET /v1/plans` while off, and a Plans screen that's reached closes at once.

**Tests.** `PlansSwitchTest` (server): Pro while off with ads and no locks, only Free's ads while on, the stored plan again while on, and the refusals. The end-to-end plan tests run with `PLANS_ENABLED=true` (`server/coach/build.gradle.kts`). `OwnSpacePlanTest` (app): spaces load with no plans fetched while off.

**Turning them on.** Set `PLANS_ENABLED=true` on the coach service's environment (staging first, then production), then restart it. Check each space's plan and locks in the app afterwards.

## 85. Forced Update

**Why.** A breaking server change needs the old app builds out. The server decides, from the build each app sends, so no rule lives in the app (rules stay on the backend: the developer's rule for plans, §84).

**What the app sends.** Each request from the Android and iOS apps carries `X-App-Platform` (`android` or `ios`) and `X-App-Build` (the Android `versionCode`, the iOS `CFBundleVersion`), set on the public client's default request (`Koin.kt`) so the authenticated client inherits them. Web and desktop send neither, so they are never refused. The constants are shared (`common`'s `model/AppHeaders.kt`).

**The minimums.** `MIN_ANDROID_BUILD` and `MIN_IOS_BUILD` on each server (clubs and coach separately, each with its own apps' builds). Unset, 0 or any invalid value means no minimum. Read at startup, so a change needs a restart. The Android numbers are the CI run numbers: each Firebase workflow passes `-PversionCode=${{ github.run_number }}`, and the clubs and coach workflows count separately. iOS build numbers are set by hand (`CURRENT_PROJECT_VERSION`), so `MIN_IOS_BUILD` works only if that number goes up with each release.

**The refusal.** `AppVersionGate` (`server/web`, installed by `installSquadcallApi`) answers every request from a build below its platform's minimum with **426 Upgrade Required** and `ErrorResponse` `APP_001`, before routing: every endpoint, and the live game's socket on connect. A request with no headers passes (the other server's export calls, tools, Google's notifications). The flags endpoint (`/v1/feature-flags`) is exempt, so an old app can still read that it must update.

**The flags.** `FeatureFlags.updateRequired` is true when the asking build is below its minimum. It's computed per request from the headers, not stored.

**The app.** `FeatureFlagsStore` has the status `UPDATE_REQUIRED`: set when the flags say `updateRequired`, or by `reportUpdateRequired()` when any response is 426 (the public client's validator, `mapNetworkErrors`). The gate (`FeatureFlagsGate`) then shows "Update needed" with an Update button that opens the app's store page (`AppConfig.storeUrl`: the Play listing of the package, or the App Store). The gate sits above the navigation, so the update screen covers the app, live game included. The session is never cleared: a 426 is not a 401.

**Coming back.** The app reads the flags again when it comes back to the front, or on a connection (the same triggers as §82), so lowering a minimum unblocks an app that's open. A build left open with the minimum raised keeps running until its next request, then gets 426.

**Not covered.** Builds already in the stores don't send the headers, so they aren't refused; only builds from this change on are. The App Store page is the generic `apps.apple.com` until the iOS app's id is set. Production store builds aren't produced by CI yet, so their minimum has no build number to match.

**Tests.** `AppVersionGateTest` (server, with `MIN_ANDROID_BUILD=50`, `MIN_IOS_BUILD=50` in the test task): a build below its minimum gets 426, one at the minimum passes, each platform has its own minimum, no headers pass, and the flags say `updateRequired`. `FeatureFlagsStoreTest` (app): the status from the flags, from a 426, and a failed read while updating.

## 86. Goalkeeper on Goals Against

**Why.** The developer wants to know which goalkeeper was in goal when the opponent scored (2026-11-17), to see goals conceded per goalkeeper later.

**What is stored.** `MatchEvent.goalkeeperPlayerId`, a nullable column on `match_events` (`goalkeeper_player_id`, V38 on the clubs server, V14 on the coach server), a foreign key to `players`. Only a `GOAL` by the opponent has one; null means not known. An own goal doesn't (it isn't a shot the goalkeeper faced). Both servers store it, since the events, the record editor and the import are shared code.

**Live game (the server decides).** `AddMatchEventUseCase` sets it when an opponent's goal is logged: `goalkeeperOnPitch` (`common`, `Formation.kt`) takes whoever the pitch has in slot 0 at that moment, from the saved arrangement and the substitutions and red cards since it (`currentPitchSlots`, the same rule every device uses to draw the pitch). The app sends nothing for it. After a goalkeeper is sent off, the coach puts another player in goal on the pitch, and the next goal records that player; until then the slot is empty and the goal records none. A game kicked off before the pitch view places its starters by position.

**Record editor (after the game).** On an opponent's goal the event sheet has a Goalkeeper field listing everyone called up, whether or not they played (a goalkeeper may have been sent off and replaced), with "No goalkeeper" first. It is optional. `PUT /matches/{matchId}/record` takes `MatchRecordEvent.goalkeeperPlayerId`: refused unless the event is an opponent's goal and the player was called up. This is also how a goal logged live is corrected afterwards: the editor sends back the goalkeeper the goal has.

**Where it shows.** On the goal in the events list, "Goal · Benfica (goalkeeper Rui Costa)", in the live console and in a finished game's Events tab and record editor.

**Goals conceded.** Each player's stats line has `goalsConceded` (`match_player_stats.goals_conceded`, V39 clubs, V15 coach): the opponent's goals with them as the goalkeeper, counted by `MatchPlayerStatsCalculator` whenever the line is worked out (full time, every save of the record, and the import), so editing a goalkeeper in the record editor updates it. It is shown as a **Conceded** column in Full stats (age group and team, sortable like the others; only the games the player played count), and as "N goals conceded" in a player's season stats when it isn't 0. Not in a match's own Stats table, which already has many columns, and no per-game average yet. Lines from before this have none.

**Import.** `BundleEvent.goalkeeperPlayerId` travels in the bundle and is mapped to the copy's player; the goalkeeper's player is added to the bundle even if they have no other event (§81). Deleting an age group keeps a player who is still a goalkeeper in another game.

**Moving a substitution (§97)** never changes a recorded goalkeeper, even when the move makes the goalkeeper's spell on the pitch no longer cover the goal: the recorded goalkeeper is not a clash. It stays as recorded, and the record editor corrects it.

**Not covered.** Goals logged live before this change have none, and can be filled in through the record editor. An old app that saves a record sends no goalkeeper, which clears it, so saving a record from an old build drops the goalkeepers (the forced update, §85, is how old builds are retired).

**Tests.** `GoalkeeperOnPitchTest`, `AddMatchEventUseCaseTest`, `SaveMatchRecordUseCaseTest` and `MatchPlayerStatsCalculatorTest` (clubs), `CoachGoalkeeperOnGoalsAgainstTest` (coach, end to end: the stats line, Full stats and the copy), `MatchRecordEventSheetTest` and `GoalsConcededStatsTest` (app).

## 87. App Ids and Package Name

**Why.** The developer doesn't want their name in the app ids or the Kotlin package. The store listing's package name is permanent once uploaded, so it had to be final before the first Play release.

**What changed.** The Kotlin root package is `com.sportssoftw.squadcall` everywhere (apps, shared, `common`, `core`, every server module, Gradle `group` and `namespace`, the server main classes). The app ids are `com.sportssoftw.squadcall.club` (clubs) and `com.sportssoftw.squadcall.coach` (coach), on Android and iOS. The `.dev` and `.stg` suffixes are unchanged. On iOS the clubs bundle id no longer carries `$(TEAM_ID)`; `TEAM_ID` is still used for signing.

**Where the ids are listed.** The import handshake lists (`AgeGroupHandoff.kt`, `CLUBS_APP_PACKAGES` and `COACH_APP_PACKAGES`), each app's `<queries>` in its manifest, and the baseline profile targets all follow the new ids. Change them together.

**Issuer.** `JwtTokens.ISSUER` is `com.sportssoftw.squadcall`. It is a label inside each token, so the change has no other effect, but every token signed under the old label stops verifying: testers sign in again. The new app ids are fresh installs with no saved session, so this costs nothing extra.

**Firebase.** Each Android app is registered in Firebase with its three ids (`.dev`, `.stg`, production); `app/androidApp/google-services.json` and `app/coachAndroidApp/google-services.json` name them.

**Servers.** The start command is the Dockerfile's `ENTRYPOINT ["java", "-jar", "app.jar"]`; the main class is in the jar's manifest, from `mainClass` in each server's `build.gradle.kts`. Railway has no start command field set, so nothing changes there. `GOOGLE_PLAY_PACKAGE_NAME` is not set on Railway: the coach server defaults it from `APP_ENV` (`.stg` on staging, the production id otherwise, `CoachConfig`).

**Tests.** `:server:clubs:test` and `:server:coach:test` pass; the Android apps compile with the new `google-services.json` files.

## 88. Release Pipeline and Tags

**Why.** A release has to be traceable to a commit and a store build. The release workflow runs on every merge of `develop` into `main` (the production release), and each build it ships needs a version code that only goes up.

**The coach Play release** (`.github/workflows/release-coach-android.yml`, 2026-11-23). The version code is the workflow's run number plus 1 (`GITHUB_RUN_NUMBER`), computed in its first step, so the first automatic upload is code 2 (the 1.0.1 build, after the 1.0.0 build in review as code 1). The version name is the coach app's `versionNameProp` (`app/coachAndroidApp/build.gradle.kts`), which the developer bumps on `develop` before the merge to `main`. The bundle is uploaded to Play's internal testing track (production is held by Play until the account is ready for it, 2026-11-24); only after that succeeds does the workflow create an annotated tag `coach-android-<version name>-<version code>` (for example `coach-android-1.0.1-2`) and push it. A re-run whose tag already exists does nothing. The job has `contents: write` for the push.

**Not automatic.** `MIN_ANDROID_BUILD` on the coach server (§85) is set by hand in Railway, only when a release needs a forced update: not every server release does.

## 89. The Squadcall Rename

**Why.** "Squadify" was taken on Play (a lineup-builder app and a Teams app), and the coach app had not reached production yet. The product is now Squadcall, on `squadcallapp.com`.

**What changed.** Every Kotlin package, class, theme, generated resource package, Gradle name and build property is `squadcall` (`squadcallEnv`, `squadcall.devHost`, `SquadcallApplication`, `Theme.Squadcall`). The app ids are `com.sportssoftw.squadcall.club` and `com.sportssoftw.squadcall.coach` with the same `.dev` and `.stg` suffixes; the display names are "Squadcall", "Squadcall Coach" and their Dev and Stg variants. Database defaults are `squadcall_dev`, `squadcall_production`, `squadcall_coach_*`. The JWT issuer and realms, push payload keys and the public-photo HMAC key use the new name too.

**Hosts.** Production clubs API `club-api.squadcallapp.com`, clubs staging `stg-club-api.squadcallapp.com`, coach API `coach-api.squadcallapp.com`, coach staging `stg-coach-api.squadcallapp.com`. The clubs web app is `club.squadcallapp.com` (staging `stg-club.squadcallapp.com`), and the coach web app is `coach.squadcallapp.com` (staging `stg-coach.squadcallapp.com`). The clubs server's `WEBAPP_BASE_URL` must be the exact origin of the web app it serves: it is the one CORS-allowed origin and the base of email links. The web app reads its API address at container start (`API_BASE_URL`, §13). Email uses `no-reply@squadcallapp.com` and `support@squadcallapp.com`. The legal pages are served from `legal.squadcallapp.com` (Cloudflare Pages; first `squadcall.pages.dev`). The root domain `squadcallapp.com` is the public marketing page (`site/`, a static folder uploaded to Cloudflare, with `app-ads.txt` at its root for AdMob); its privacy link follows the page language to the legal site.

**Firebase.** Two new Firebase projects, `squadcall-club` (clubs) and `squadcall-coach` (coach), each with the `squadcall` app ids. Their `google-services.json` files are in the repo. The Play release service account (`PLAY_SERVICE_ACCOUNT_JSON`) was created again for the new Play app.

**Play.** The release workflow now uploads to package `com.sportssoftw.squadcall.coach`, which is a new Play app. Merging to `main` before that app exists fails the release; the first bundle is uploaded by hand in Play Console.

**Keystore.** A new upload key, `keystore/squadcall-keystore.jks`. The new fingerprints go into both Firebase projects; the old key stays until the old app is unpublished.

**Not yet done.** The baseline profiles were renamed by text and must be re-recorded: `:app:coachAndroidApp:generateBaselineProfile` (and the clubs counterpart) runs on a USB-connected phone, as their modules set `useConnectedDevices`. The clubs and coach `google-services.json` files name the new packages (`3b548f09`).

## 90. The Call-up Flow

**Why** (the developer, 2026-12-04). The game screen before kickoff was one long list: the whole squad with ticks, "Save call-up", then "Start match". It didn't say where the game stood or what came next, and people who could only view the game saw no players. The flow is now four steps, each with its own button: call up, close the call-up, set the starting team, start the game. The screens are shared (`app/shared`), so both apps get it. There are no server changes. The design is in `docs/superpowers/specs/2026-12-04-call-up-flow-design.md`.

**Saving closes the call-up.** "Fechar convocatória" saves the call-up with the existing request (`ManageCallUpsUseCase`) and goes back to the game screen, which reloads (the `KEY_CLUB_STRUCTURE_CHANGED` flag in the saved state, as other screens do). The other choice, a draft kept on the server and a separate "publish" step, needs a new state on both servers and isn't needed while parents aren't notified of call-ups (see "Later" below).

**"Closed" and "saved" are worked out from data the server already sends**, in `ui/matchdetails/MatchSteps.kt`:
- The call-up is **closed** when it has at least the game's team size (`callUps.size >= minimumCallUp()`), as "ready" was before.
- The starting team is **saved** when every slot `0 until teamSize` is filled in `storedSlots()`. Slots past the team size (left from a game changed to fewer a side) don't count.
- `preKickoffView()` turns the game's status, the two rights (`canManageCallUps`, `canManageLiveMatch`) and those two facts into the section and the one button the game screen draws. Tested in `PreKickoffViewTest`.
- A starting team is only possible once the call-up is closed.

**The game screen** (Match details, before kickoff). The header, status band and details card are unchanged. Below them, the call-up section: "Ainda não há convocatória" with **Convocar** (can call up), "A convocatória ainda não foi feita" (can start the game only), or once closed the players, read-only, sorted goalkeeper to striker, with "Editar" in the section header (can call up). The one bottom button is **Definir equipa inicial**, or **Ver equipa inicial** once the team is saved (can start the game). A cancelled game follows the same rule for who sees the players. From 600dp wide the details and the players sit side by side. Live, half time and finished games are unchanged.

**The call-up screen** (`Screen.CallUp(matchId)`, `ui/callup/`: `CallUpScreen`, `CallUpViewModel`, `CallUpUiState`, and the table in `CallUpTable.kt`).
- **Ranking source.** The age group's Full stats (`GET /age-groups/{id}/full-stats`, the data Full stats already uses), filtered on the device by the period, worked out with Full stats' own code. Only the **final ranking** (games and trainings together, an absent training as 0), shown with two decimals ("8.40", not a comma: §78) in the `RatingPill` colour bands; an unrated player shows "—". The ranking is only loaded for people who edit the call-up.
- **`CallUpPeriod`:** `LAST_7_DAYS` (the default), `LAST_MONTH`, `SEASON`, `CUSTOM`. "Último mês" is the last **30 days, a rolling window** like the 7 days (my call: the developer's examples were rolling). "Esta época" cuts no dates (`null to null` in `CallUpPeriod.range`): the age group's Full stats data is already one season, so all of it counts. "Personalizado" uses Full stats' date pickers. Only the ranking uses the period.
- **Position filter** only filters the rows shown: a ticked player hidden by it stays called up, and the footer count still counts them.
- **Sorting** by tapping Jogador, Posição or Ranking, again to reverse, with the arrow by the header, as in Full stats. It opens on Ranking, highest first; unrated players always last; positions sort goalkeeper to striker.
- **Without ranking.** When the person may not see ratings (a clubs-app permission setup) or the coach plan has no Full stats, there is no Ranking column and no period chip, and the table opens sorted by position. The server decides, as it does today (§82, §84).
- **Starters.** A player in the saved starting team carries a small "Equipa inicial" tag (my call). If the save would untick starters (`startersLeaving`), a confirmation comes first: "{Nome} está na equipa inicial. Ao sair da convocatória, a posição fica vazia." (several: "{n} jogadores estão na equipa inicial…"). The wording is for the developer to check.
- **Leaving with changes** shows the existing "discard changes?" dialog. Disabled players can't be newly ticked (the server refuses them).

**A starter removed with the call-up row.** The starting team is stored on each player's call-up row (`pitch_slot`), and saving a call-up without a player deletes their row (`ExposedMatchRepository.manageCallUps`). So their position empties on the server and the team is no longer complete: the game screen shows **Definir equipa inicial** again and the starting team opens in editing. This already worked; `CoachCallUpStarterTest` (`server/coach`) pins it.

**The starting team's two modes** (`ui/livematch/StartingTeamContent.kt`, `StartingTeamMode.kt`; the pitch's own interactions are unchanged).
- **EDITING:** the pitch as before. Each change is **still sent as it's made**, so other staff phones see it live. "Faltam {n} posições" while positions are empty. One button, **Guardar equipa inicial**, enabled once every position is filled and the pending saves have finished.
- **SAVED:** the pitch read-only, the bench ("Suplentes"), the half length ("Duração da parte", "Duração do jogo" for a one-period game), **Editar** and **Iniciar jogo**. Someone who can't start the game gets the same read-only look.
- **Which opens:** SAVED only when the stored team is complete and no edit was asked for, EDITING otherwise. A half-done team stays on the server, so leaving and coming back carries on.
- The old separate "Guardar" (leave keeping the team) is gone, since every change is already stored. Landscape keeps the two-pane layout with these buttons.

**Copy.** The starting team is the "equipa inicial", never "onze" or "XI": games are 5, 7, 9 or 11-a-side (the developer's rule). The older strings `label_starting_xi` and `msg_tap_to_add_to_xi` keep their keys but say "starting team".

**Later: a draft mode for parents.** In the clubs app, players and parents who can open a game (`ClubAccessPolicy.requireViewGames` lets them) already see its call-up once it's closed, that is saved with at least the game's team size. That is intended (the developer: view-only people see the call-up once it's done). The draft mode matters when parents are **notified** of call-ups (REQUIREMENTS "Parent/Player Notifications", not started): saved on the server but not yet published, so they aren't told about a call-up still being built. Today saving closes it. The same note is by the "closed" rule in `MatchSteps.kt`.

## 91. Half Length by Sport and Age Group

**Why** (the developer, 2026-12-04). Each game has a half length, and it depends on how old the players are: a Sub-13 half is 30 minutes, a senior half 45. The coach used to type it in on the live console, so it was often missing or wrong. Now it's worked out from the age group when the game is scheduled, and only changed by hand when it differs.

**The default** (`defaultHalfLengthMinutes`, `common/model/Models.kt`): futsal is always 20. Football is by the age group's birth year (`endYear`) in the game's year, the age the players are then:

| Age group | Half length |
|-----------|-------------|
| Sub-10 to Sub-13 | 30 |
| Sub-14 and Sub-15 | 40 |
| Sub-16 and older (Sub-17, Sub-19, Seniores) | 45 |

**Where it's set.**
- **Schedule match:** a "Duração da parte" field inside the Partes card, under the halves picker, in the same card. It starts on the default and shows no default marker or hint; the value follows the default until another value is picked, so changing the date's year can still move it. Picks: 20, 25, 30, 40, 45. With one half it's "Duração do jogo".
- **Edit match:** the same field, editable only before kickoff. After kickoff it shows locked ("O jogo já começou: não pode ser alterada.") with the value.
- **Starting team:** the tactic, the team size ("Futebol 7") and the length ("2 × 30 min", "30 min" with one half) sit in one row of chips. Each opens its bottom sheet while editing, with a ▾; locked once saved. The length sheet picks one or two halves and the minutes together (`onSetDuration`). It's changed while editing and locked once saved. Saving the team doesn't show a status line any more: the save button alone says where the team stands.

**What's stored.** `Match.plannedHalfLengthMinutes` (nullable, `matches.planned_half_length_minutes`). A match from before it has none; the details then show no length. The edit sheet's default for such a match is worked out from the sport, the age group and the match's year. The request fields are optional: an omitted `halfLengthMinutes` on create means the default, and on update means no change. Values must be 1 to 60 (`requireHalfLengthMinutes`).

**Changing it.** Allowed while the match is SCHEDULED only (`UpdateMatchUseCase`, 409 otherwise), like the halves. The game keeps its value when its date moves, so a game played at 40 minutes stays at 40.

**Match details carry the sport.** `MatchDetails.sport` comes from the club (`GetMatchDetailsUseCase`), so the edit sheet can work the default out without another request. It defaults to football when a server predates it.

**Shared segment style.** The field uses `ChoiceSegments` (`presentation/ui/components/ChoiceSegments.kt`): equal segments, at least 48 dp, the label centred in both directions, the selected one filled with the club's accent (`PitchGreen`, the club's colour when themed). No default dot. It breaks into rows of three when the bar is under 280 dp or the text is at 200%. `HalvesSelector`, `VenueSelector` and `TeamSizeSelector` use it too, so the Schedule match form and the edit sheet look the same. The stats filters keep `SegmentedFilter`.

**Schedule match's Formato card** is always offered when the sport has a choice of sizes, preset to the team's own size (the design's Formato card), not only once a team is picked. The Tipo de jogo card has no hint line; its options carry their own descriptions, and only an error line shows under them.

**Schedule match on a wide screen.** Two columns from a medium-width window (up to 960 dp): Equipa, Tipo, Local and Formato on the left; Adversário, Partes and Duração, Quando and Detalhes on the right. A phone keeps one column in the same order.

Covered by `CreateMatchUseCaseTest` (the default and the picked value), `CreateMatchHalfLengthTest` (the state's default, its "changed" rule and futsal's 20), and `GetMatchDetailsUseCaseTest` (the sport).

## 92. Open Items on the Age Group Home

**Why** (the developer, 2026-12-06). The clubs app's club Home lists what's still open ("Needs you"); the coach app had nothing like it, and an age group's screen showed nothing open in either app. The age group now opens on a **Home** tab (it replaced Teams): its teams, then "Open items". The age groups lists show how many items are open in each.

**One rule set, visibility from each server.** The rules (call-ups within 5 days with none sent, games never started 2 hours past kickoff, finished games with no completed report, training sessions with players unrated) moved out of `GetClubHomeUseCase` into `server/core` (`OpenItems`). The clubs-only permission classes stay out of core: each caller says which teams each rule applies to. The club Home passes its configurable-permission team sets; `GetAgeGroupOpenItemsUseCase` asks the server's `AccessPolicy` per team (`requireManageCallUps`, `requireManageLiveMatch`, `requireManageMatch`, `requireRateTraining`, and `requireTrainingInPlan` so a coach space without training gets no ratings items). `GetClubHomeUseCaseTest` is unchanged and green.

**What each Home shows.**
- **Club Home:** unchanged, plans included.
- **Age group Home:** no plan items. "No coach" on the clubs server only (`checksCoach`): a coach space's owner coaches every age group without a staff row.

**Counts on the lists.**
- **Coach app:** `SpaceAgeGroup.openItems`, from the same use case per unlocked age group, in the spaces call (0 when locked).
- **Clubs app:** no new call. It counts the club Home's items per age group (`openItemsFor`): match items now carry their team's `ageGroupId`, and a call-up day counts once for each age group with a game that day. Plans aren't counted.

**Cost.** Call-ups are still looked up one match at a time, but only for scheduled games in the next 5 days, so the number stays small; the age group Home loads all its teams' matches, as the club Home does for the club. Time zone: the server's default, as the club Home.

**Copy.** The heading is neutral, "Por resolver" / "Open items", not the design's "Precisa de ti": shared Portuguese strings serve both the informal coach app and the formal clubs app. The club Home keeps "Precisa de si".

**The card.** `OpenItemsSection` (`app/shared/.../components/OpenItems.kt`) is shared by both Homes:
- Rows of at least 56dp.
- Three or more of a kind collapse into one row with an amber counter, and expand into rows indented on a faint tint.
- A green check and "Nada por resolver" when empty (age group Home only; the club Home hides the section).
- `OpenItemsCountBadge` is the lists' amber pill.

**The clubs lists look like the coach app's** (the developer, 2026-12-06). The clubs Age groups tab uses the coach app's age group card and the Teams tab the age group Home's team card (`TeamSummaryCard`, shared; the age group Home passes players used, rating and W/D/L, the clubs Teams tab the last five results; both put the next game in `NextGameStrip`, the coach age group card's strip, as its `footer`, in place of the old "PRÓXIMO" chip; the developer preferred that look, 2026-12-06). The clubs age group card has no next game (it is on the Teams tab) and no crest (the clubs app sets no age group logo). The card lines ("Nascidos em", the teams, the next game) moved to shared `AgeGroupCardLines.kt`. No new call: the club Home already had each team's next game, and now carries each team's last five results (`ClubHome.recentResults`, scores from one batched query).

**Section headings** (the developer, 2026-12-06). The age group's Home and Members headings had more space around them than the Games tab's, and the "Agendar" on Games and on Team Details' Matches could only be tapped on its text. One shared `SectionHeading` (`components/SectionHeading.kt`) now draws all of them: a row only as tall as its text, as Games was, and a green action whose 48dp-tall touch area (12dp past the text on each side) overflows into the gaps around the row without taking layout space (`touchAreaBeyondBounds`, a layout modifier that reports the size without the padding).

## 93. The Coach Web App

**Why** (the developer, 2026-12-06). The coach app should also be in the browser, with its ads.

**What it is.** `:app:coachWebApp`, the coach app's screens (`:app:coach`, now with js and wasmJs targets) in the same Compose for Web bundle as the clubs web app (`app/webApp`, §13), on `coach.squadcallapp.com` (staging `stg-coach.squadcallapp.com`, from `develop` via `deploy-coach-web.yml`, its own Railway service). Production is a manual run of the same workflow (environment = production). Its ads wait until the site is approved for AdSense.

**Platform pieces.** Only five parts of the coach app differ per platform, and the browser gets a `webMain` actual for each:
- **Plans:** no Play Billing and no web checkout, so the browser gets `NoStoreBilling` (moved to common code, from iOS): plans are requested ("Request plan"), as on iOS.
- **Sharing:** `navigator.share` where the browser has it, else the clipboard (the invite codes).
- **Consent and ads:** see below.
Everything else is shared with the clubs web app (fetch, localStorage tokens, history, FileKit, the no-op push and app handoff). The coach app binds the browser history like the clubs app (each screen has its own `#` address, Back and Forward move through the app, and a shared link opens its screen over Coach Home). The history binding skips any address whose screen the coach app doesn't register, so an address from the clubs app can't crash it.

**Ads on the web: AdSense, not AdMob.** AdMob is mobile only. On the web the banner is Google AdSense (publisher `ca-pub-…`, the same Google account). Compose for Web draws the whole app into one `<canvas>`, so a banner can't be a composable: `PlatformAdBanner` (`CoachAds.web.kt`) lays out the slot's rectangle in Compose, reports its place in the window, and the page (`index.html`'s `window.squadcallAds`) puts an AdSense `<ins>` element over that rectangle in canvas pixels (device pixels ÷ the device pixel ratio, plus the canvas's place and the scroll). The element is removed when the slot leaves its screen, so it never outlives the screen that asked for it.
- **Which screens and which spaces:** the same as Android (`CoachAdBanner`, `spacesWithAds`, the server's `showsAds`). Nothing new decides who sees ads.
- **Which unit:** the server's feature flag `adBannerUnitIdWeb` (`AD_BANNER_UNIT_ID_WEB`, an AdSense slot id). The publisher id is the web app's own setting (`AD_CLIENT_WEB` in `config.js`). Staging has no ads at all: neither `AD_CLIENT_WEB` nor the unit id is set there, so the AdSense script isn't loaded. Production has no ads until AdSense approves the site; then it sets `AD_CLIENT_WEB` and the unit id, and leaves `AD_TEST` unset.
- **Consent:** AdSense's own "Privacy & messaging" (Google's certified banner, EU and UK) replaces the UMP form the Android app uses. The page loads it and it holds the ads until answered; the menu's Privacy options call `googlefc.showRevocationMessage()` where it's required. Its script is pasted into `index.html` once turned on for the site (a placeholder comment marks where).
- **Ads.txt:** `/ads.txt` is a resource of the web app, served from the root.
- **Android App Links** (the developer, 2026-12-19): a link to the web app (the marketing site's "Use in your browser", or one shared by message) opens the installed Android app instead, on its home screen. The app's `CoachActivity` has an auto-verified `https` filter for the web app's host (`appLinkHost` per flavor: `coach.squadcallapp.com` in prod, `stg-coach.squadcallapp.com` in dev and staging; dev is never verified there). The web app serves `/.well-known/assetlinks.json`, written at container start by `40-squadcall-config.sh` from `ANDROID_APP_LINK_PACKAGE` and `ANDROID_APP_LINK_SHA256` (the Play app signing key's fingerprint, from Play Console, not the upload key's), so each environment names its own package and nothing is in the repo. Unset: no file, nginx answers 404 (never `index.html`) and links stay in the browser. Works from the release that adds the filter; older installs keep opening the browser.
- **The marketing site** (`site/`, the developer, 2026-12-19): AdSense reviews a domain, not a subdomain, so the review is of `squadcallapp.com`, which keeps the `google-adsense-account` tag and `ads.txt`; approval covers `coach.squadcallapp.com`. A one-screen page was turned down as low-value content, so the site now has real pages (Home, FAQ, About, Contact), ported from a Claude Design canvas: plain static HTML in Portuguese and English (`css/site.css`, `js/site.js`, the choice kept in `localStorage`, `?lang=en` forces English), every page with the Play badge and "Use in your browser" (the web app). Guides (articles for coaches, `guides.html` and one `guide-*.html` per article, each language written in full) are the content AdSense reviews; grouped by topic (training, match day, formations, season planning, and using the app). The coaching guides give general advice and send readers to the federation's or association's regulations for rules that vary; where they mention the app, and in the app guides, they use the app's own labels. Formations are written without the goalkeeper, as in the app (2-3-1, not 1-2-3-1). `sitemap.xml` lists every page by the URL the host ends on (it drops `.html`, so `/guides`, not `/guides.html`), and `robots.txt` allows everything and points to it; Cloudflare's managed robots.txt adds its own rules (no AI training crawlers) in front, which leaves Googlebot and the AdSense crawler alone. The site shows no ads yet; when it does, ad slots go between an article's sections, never above the content. **Deploy:** `deploy-site.yml` uploads `site/` as-is to the Cloudflare Worker that serves the domain (static assets only) on every push to `develop` that touches `site/`, or by hand; it needs the secrets `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` and the variable `CLOUDFLARE_SITE_WORKER`. Unlike the apps, the site goes live from `develop`, without waiting for a release to `main` (the developer, 2026-12-21). The job copies `site/` outside the checkout and writes its own Wrangler config there, so the root `wrangler.jsonc` (the legal pages' Worker) is never picked up.
- **Limit:** the banner is an HTML element above the canvas, so a Compose dialog or sheet opened over it isn't kept clear of it by the app. With the banner on the forms too (2026-12-21), the forms' date and time pickers and sheets are the likeliest to meet it. Checked by hand on staging before the site goes to production.

**Server.** The coach server allows the web app's origin only (`WEBAPP_BASE_URL`, exact origin; every localhost origin locally), with the same CORS rules as the clubs server (`configureCors`, `CoachCorsTest`). Nothing else changes: email and password sign-in with a Bearer token, the live game's WebSocket `?token=`, raw-bytes uploads, and the version gate, which only checks Android and iOS, so the browser is never refused a version.

**Not on the web:** push notifications, saving passwords, haptics, copying age groups from the clubs app, buying plans, and forced updates (a reload always gets the latest build).

**Hosting.** The web app's container (`app/coachWebApp/prebuilt`) writes `config.js` at start from `API_BASE_URL`, `AD_CLIENT_WEB` and `AD_TEST`, refusing values that would break the script. One image for every environment, as the clubs web app.

## 94. Server Cost on Railway

**Why** (the developer, 2026-12-08). The staging bill comes from the two JVM servers, not from users. Their memory is billed every minute whether anyone uses them or not, and their CPU stayed busy with nobody on the app.

**How Railway bills** (docs.railway.com/reference/pricing, /pricing/understanding-your-bill). Memory costs about $10 per GB-month and CPU about $20 per vCPU-month, billed for the time a service runs, idle or not. Egress costs $0.05 per GB. Object storage costs $0.015 per GB-month with free egress. A Hobby plan includes $5 of usage, which is subtracted from the bill. Serverless (App Sleeping) puts a service to sleep after 5–10 minutes with no outbound traffic. An open database pool or a WebSocket ping counts as traffic and keeps it awake, and the first request after sleeping may return 502.

**Baseline before phase 1** (Railway, workspace Usage, period Nov 16 to Dec 16, read 2026-12-08, still running). Hobby plan, $5 included. Total current usage $10.13, estimated bill $14.72. Project Squadify: current cost $9.36. Its graphs: CPU about 0.1 vCPU, flat; RAM mostly about 2 GB with spikes to 4.14 GB; network egress rising to about 1 GB; volume about 0.5 to 1 GB. RAM is the largest cost. The project FireBook ($0.71) is not part of Squadcall and isn't counted here. Project Settings → Usage (the Squadify project, read 2026-12-08): project cost $9.37 for the period. Memory $9.165 of it (98%: 39,592 GB-minutes at $0.000231), CPU $0.10, egress $0.054 (1.08 GB), volume $0.047. By service: Squadcall Club $3.64 (RAM $3.57); Squadcall Coach $2.07 (RAM $2.04); a second Squadcall Coach service $1.96 (RAM $1.93); another Coach service $0.57, a Club database $0.46, a Coach database $0.36, a Club web app $0.29, two small Coach services under $0.01 together; deleted services $0. The two JVM servers (Club and Coach) are about $7.67 of $9.37 (82%). The developer confirmed the first two lines (Club and the first Coach) are staging, so the second Coach server ($1.96, almost all RAM) is production, idle most of the time.

**What was done (phase 1, no API change).**
- **Logging at INFO.** The root logger was at TRACE, which logged every SQL statement. Exposed is at WARN (`EXPOSED_LOG_LEVEL`); `LOG_LEVEL` turns the root level back up on one service.
- **Errors are logged once.** Expected answers (403 for a plan, 404, a refused value) are not logged; only 5xx responses log their stack trace. Before, each one printed a stack trace.
- **JVM memory.** Both Dockerfiles start the JVM with `-Xmx384m -Xss512k -XX:MaxMetaspaceSize=160m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError`, set through `JAVA_OPTS`. Without these the heap could grow to a quarter of the plan's memory limit.
- **Smaller database pool.** `DB_POOL_SIZE` (5 deployed, 3 locally) and `DB_MIN_IDLE` (1 by default). Staging sets `DB_MIN_IDLE=0` and a 60-second idle timeout, so it can sleep. `PoolSettings` reads them.
- **gzip and compact JSON.** Responses of 1 KB and more are gzipped when the client asks, which the app's HTTP clients do by themselves. Images are not compressed again. JSON is no longer pretty-printed.
- **Indexes for the lookups every request makes.** Migrations `coach/V17__lookup_indexes.sql` and `clubs/V41__lookup_indexes.sql` add indexes on `match_events(match_id)`, the team and club columns of `matches`, `teams`, `age_groups`, `opponents` and `players`, the staff and membership lookups, and the token and player columns. Before, only primary keys and unique constraints were indexed, so a game's score and a coach's staff role were found by scanning whole tables.

**Staging sleep.** Turn on Serverless for the staging coach and clubs services in Railway, after the phase 1 deploy. The staging web apps (nginx) also sleep unless something calls them on a timer; find that caller first.

**What was done (phase 2, no API change).** Fewer queries per request, so the work grows with what a screen shows, not with each match or age group in it.
- **Scores in one query.** The age group and team details, the team and age group season records and Full stats read every score with `getScoresByMatches` (one query) instead of `getScoreByMatch` once per match. `MatchEventRepository.scoresOf` skips the query when there's no match. The age group details also read each team's matches once, not twice.
- **`/spaces` and `/spaces/{id}` read a space once.** Its teams, its opponents and those teams' matches are read once (`GetAgeGroupOpenItemsUseCase.games`, `AgeGroupGames`; the matches with the new `MatchRepository.getMatchesByTeams`) and shared by every age group's next game and open items, instead of each age group reading the teams, the opponents and each team's matches again. The age group Home (`items` without them) reads only its own.
- **Access checks share their lookups within a request** (coach server). One screen makes several checks (each team's call-ups, results and reports, training, live), and each read the caller's account, their role in the space, the team's age group, the staff row and the plan again. `RequestMemo` (`server/core`, `domain/access`), a coroutine context element, keeps those reads for the request: `CoachAccessPolicy` and `CoachPlans` read through `memoized`. The coach server installs one for every GET that isn't a WebSocket. A write gets none, since it may change what a later check in it reads (a new age group, a member leaving), and neither does a WebSocket, which stays open for hours while staff and plans change. The clubs server is unchanged.

**Tested** (2026-12-14, the developer on a Galaxy Z Fold5 against the phase 2 branch running locally, dev databases). The coach and clubs dev apps were used across the screens phase 2 touches: Home and space details (next game, open-items badge, opponent count), the age group and team screens (scores, win/draw/loss, upcoming order), season records and Full stats, a live game's score on the lists after a goal, staff in another space (their own age groups only; others refused), removing staff taking effect at the next refresh, and the writes (create match, call-up, start, events). Everything looked right. The server logs showed push failures from stale device tokens (one token per install, left behind by a reinstall and never removed, so each push reports one failure); that's a separate change, not part of this PR. **Not measured yet:** the Railway bill. The numbers above are the phase 1 baseline; compare them after this ships.

**What was done (phase 3: fewer calls).** One PR, server and apps. The server ships first; the old routes and response shapes stay for older app builds, and every change is an addition.
- **`GET /age-groups/{id}/overview`** (both servers; `?training=false` leaves training out, for an app without it). One body with the age group's details, Home's open items, the season record, Full stats and the training plans and sessions, in place of six calls (also on pull-to-refresh). `GetAgeGroupOverviewUseCase` (`server/core`) reads each part through the use case behind its own route, one after the other (the database pool is small, and the coach server's `RequestMemo` shares the access lookups), so every part keeps its own access check and plan rule. A part the caller can't have doesn't refuse the screen: it comes back with no value and a reason (`Section<T>(value, issue)`, `SectionIssue`: `NOT_IN_PLAN` for `PlanLimitException`, `HIDDEN` for `ForbiddenException`, `FAILED` for anything else, logged as a warning). Only the details can refuse the whole thing, with the status they always did. The coach server builds the details as its `/details` route does (the plan's `staffFullOnPlan` and `canLeaveAgeGroup`).
- **`GET /teams/{id}/overview`** (both servers, in the shared game routes). The team's details, season record and Full stats, three calls in one, by `GetTeamOverviewUseCase` with the same rule for missing parts.
- **The apps show the same states as before.** `AgeGroupOverviewStates.kt` and `TeamOverviewStates.kt` turn each part into the state the separate read gave: a record the plan lacks shows the plan's box, plans are hidden for a role or a plan without them, sessions show the box, Home keeps its items when a refresh fails. The single-part loaders stay for targeted reloads (after an edit, on return to the app).
- **Live match writes return the state.** `POST /matches/{id}/events?include=state` answers 201 with `MatchEventAdded` (the event, the match's events and its score) and `DELETE .../events/{id}?include=state` answers 200 with `MatchEventsState` (events and score). Without the parameter they answer as before (201 with the event, 204), so older apps work. The live match screen takes its events and score from the answer, with no read after the write. A substitution still uses the plain write.
- **Invite staff reads one route.** `GET /age-groups/{id}/invites/summary` (coach server) answers `StaffInvitesSummary`: the codes and `staffFullOnPlan`. The screen read the full age group details only for that field. The old list route stays.
- **My space reads `/spaces/{id}`** for the space it was opened for, not the whole `/spaces` list and `/plans` (the owner's own space still uses the list when opened without an id).
- **Splash does less.** It skips `POST /auth/refresh` while the access token (48 hours) has more than an hour left, reading `exp` from the token (`expiryMillisOf`); an expired one still refreshes, and a 401 still ends the session. It posts the device's push token only when the user or the token changed since the last call that worked (`fcm_registered` in the preferences, `RegisterCurrentFcmTokenUseCase`); a login always posts it.
- **Clubs impact.** The age group and team screens, `RegisterCurrentFcmTokenUseCase` and `CheckAndRefreshSessionUseCase` are shared, so the clubs app gets all of this; the clubs server has both overview routes. `MatchRepository.deleteMatchEvent` returns the events and score now. The invites summary and My space are coach only.
- **Tests.** Coach server: the age group overview equals the separate routes on Pro, a Free space gets the plan's missing parts (not a 403), `?training=false`, and an outsider is refused; the team overview the same; the invites summary; live events with `?include=state`. App: the live match takes its score from the answer with no read after it, the splash token and refresh rules, My space from `/spaces/{id}`, and what each overview part becomes on screen.

**Phase 4 is done** (§95): the persistent client cache, with a stored copy shown at once, ETags and 304s, and targeted clearing for training writes.

**Not yet** (phase 2's images): serving images from the bucket instead of through the server. Photos of people are stored as JPEG from 2026-12-15 (§57); the older PNGs stay as they are. These cut work per user and grow with the number of users, so they matter more than phase 1 once the app has users. The images wait for a check of what each app's image loader does with a redirect to the bucket (the web app needs the bucket to allow its origin); images already have a year-long cache in the apps.

## 95. Persistent Client Cache (Server Cost, Phase 4)

**Why.** Phase 1 turned the in-memory cache on (§83). It started empty at every launch, so each open re-read Home and the screens. Phase 4 keeps the reads on the device, shows the last copy at once, and lets an unchanged answer cost a 304 (the developer, 2026-12-14).

**What was done.**
- **Stored between runs.** `ResponseCache` keeps its entries (text, time, `ETag`) through a `CacheStorage` (`SettingsCacheStorage`: the app's settings, so SharedPreferences, UserDefaults and localStorage all work with one implementation; the plan said okio files, and settings avoided a file layer per platform). One JSON text, at most 200 entries and about 1.5 MB (the web's localStorage is a few MB for the whole site), oldest out first. An entry older than a week, or a text that can't be read, is dropped when it's restored. The key is still user + language + address; logout, login and a forced logout clear it, storage included. The stored text is plain, in the app's private settings, as the session tokens are.
- **A stored copy shown at once.** `storedGet` gives the last copy of a read whatever its age (up to a week), or null. Coach Home (`GetSpacesUseCase.stored`), the age group overview and the team overview show it as soon as the screen opens, then read the fresh answer and replace it. If the fresh read fails, the stored copy stays on screen (without one, the error shows as before). The stored copy is only given while caching is on (a period above 0), so the switch of §83 still turns all of it off. The coach Home's welcome name (a second read) comes with the fresh answer.
- **ETag and 304.** The servers put a weak `ETag` (a hash of the body) on every JSON answer to a GET, and answer 304 with no body when `If-None-Match` has it (`configureEtags` in `SquadcallApi.kt`, before the gzip step, so the hash is of the body and the same with or without gzip; Ktor's own `ConditionalHeaders` runs after the compression and can't see the bytes). The server still does the queries to know; the 304 saves the body going out and the app decoding it. A read past its period sends the stored `ETag` (`fetchConditional`); a 304 keeps the stored text and starts a new period. A pull-to-refresh sends no `ETag`, so it always gets the whole answer.
- **Targeted clearing.** Any write cleared everything (§83). A write to an age group's training (`/age-groups/{id}/training-plans`, `/training-sessions`, `/exercises`) now clears only that age group's reads, Home (`/spaces`), the training sessions, exercises and stats, and the players' reads; teams, opponents, matches and clubs stay. Every other write still clears everything, on purpose: a game, a player or a team feeds the records, Home and the overviews, and a missed link would show a stale number. The token refresh and the push token (sent at each start) change nothing a read shows, so they don't clear: without that, every launch would empty the stored copy.
- **Not kept, as before:** the live match, events and score, call-ups, reports, invites, the room check, purchases, ratings and deletion status (§83's list).
- **The flags are kept for a start with no connection (the developer, 2026-12-14).** `FeatureFlagsStore` saves the last flags the server sent (`FeatureFlagsKeeper`, `SettingsFeatureFlagsKeeper`). When the read at launch fails *only* because there is no connection (`NoConnectionException`, which `FeatureFlagsRepositoryImpl` throws for a request that got no answer: no network, unknown host, refused connection, timeout, the web's fetch failure, iOS's request error; see `isNoConnection`), and flags are kept, the gate opens on them, so the stored screens show. Any other failure (an answer the app can't read, a 4xx or 5xx) still shows the waiting screen, so a build the server turns away (an old APK) never gets past it. While the app runs on the kept flags, a return to the app or a connection reads the server's again, and they replace the kept ones. Flags that say the build must update are never kept and clear what was; a build that was fine when it last had a connection can open offline, and its first request after that gets the 426 and the update screen (§85). A first launch with no saved flags still needs a connection. The cache periods come from the flags, so the stored copy is used offline too.

**Clubs impact.** `ResponseCache`, the repositories and both overview screens are shared, so the clubs app stores and shows the same way; the clubs server has the ETag too (it uses `installSquadcallApi`). The coach Home part is coach only.

- **Clubs app screens (2026-12-14).** The stored copy first also covers the clubs list (My clubs, and the home a single-club user opens: when the fresh list can't be read, the kept one picks the home) and the club screen (`GetClubDetailsUseCase.stored`: the club, teams, seasons and age groups, all kept or none; plus Home and opponents). A failed fresh read leaves them on screen; with nothing kept the error shows as before. The club screen's Home and opponents fall back to their kept copy too when their own read fails (the details can still come from the cache while Home's shorter period has run out), and the age group's open items no longer turn to an error over the kept overview. Not covered yet: the clubs app's other screens (players, members, matches pages, opponents screen).

**Tests.** Server (`CoachEtagTest`): an ETag on JSON, a 304 with no body for the same one, a new one when the body changes, the same one with gzip, none on images. App (`PersistentResponseCacheTest`): a fresh answer survives a restart, a stored copy past its period (and not when caching is off or after a week), a 304 keeps the stored body and starts a new period, a changed answer replaces it, a pull-to-refresh sends no ETag, a training write keeps teams and clears the age group's reads, any other write clears all, the push token clears nothing, clearing empties the storage, and an unreadable storage starts over. `FeatureFlagsStoreTest`: a read is kept, no connection opens the app on the kept flags and a later read replaces them, no connection with none kept waits, any other failure waits even with flags kept, and update-required flags are never kept. `NoConnectionTest`: what counts as no connection. `AgeGroupHomeTest`: the kept overview shows at once and stays when the fresh read fails, the fresh one replaces it, and with none kept a failure is an error.

## 96. Dead Push Tokens Are Removed

**Why.** `FirebaseAdminPushNotificationService` only logged `failureCount`. A token for an uninstalled app, or one the app rotated, stayed in `fcm_tokens` forever and was sent to on every push (a club-wide live-match push goes to every member's tokens). The user can have several tokens (one per device, §21); only the dead ones should go (the developer, 2026-12-15).

**Rule.** After each `sendEachForMulticast` chunk with failures, `deadTokens(tokens, errorCodes)` picks the tokens to delete from Firebase's per-token answer:
- `UNREGISTERED` (app uninstalled, token expired or rotated): always deleted.
- `INVALID_ARGUMENT`: deleted only when another token of the same send went through, so it is the token that is malformed. If every token fails that way the message is the likely cause, and nothing is deleted (a bad message must never wipe the table).
- Anything temporary (`UNAVAILABLE`, `INTERNAL`, `QUOTA_EXCEEDED`, `SENDER_ID_MISMATCH`, …): kept, the next push retries.

**How.** The service takes `onDeadTokens: suspend (List<String>) -> Unit` (default: nothing); both servers pass `FcmTokenRepository.deleteTokens(tokens)` in a transaction (`WHERE token IN (…)`, whoever owns it; unknown tokens ignored). Still best effort: a failure to delete is logged as a warning and never fails the push or the use case that triggered it. A device whose token was deleted but is still installed registers it again on its next start (the splash posts it when the user or token changed, and a login always posts it), so a wrongly deleted token comes back.

**Clubs impact.** The service and `FcmTokenRepository` are shared (`server/web`, `server/core`, `server/data`), so the clubs server prunes the same way; `FcmTokenRepository` gained `deleteTokens`. No API or schema change, no app change.

**Tests.** `FirebaseAdminPushNotificationServiceTest`: unregistered tokens are dead; an invalid token is dead only when another token of the send went through, and none when all are invalid; temporary failures keep their tokens.

## 97. Changing a Substitution's Minute

**Why.** A coach sometimes forgets to log a substitution when it happens and logs it later, so it carries the wrong minute (the clock's minute when it was logged). They need to move it to the real minute, during the game and after it, without ever being able to produce a game that couldn't have happened (player B can't go off at 9' if he only came on at 10'). The developer, 2026-12-15 (design in `docs/superpowers/specs/2026-12-15-edit-substitution-minute-design.md`).

**What changes.** The minute and half of a substitution. The two records (`SUBSTITUTION_OUT` and `SUBSTITUTION_IN`) always move together and keep the same minute and period; no other record is ever changed by a move (goals, cards, `goalkeeperPlayerId`, `match_lineup_changes`), and the moved records keep their `createdAt`. Who went off or came on is not editable (delete it and log it again during the game, as before), and a substitution can't be added after the game.

**The order of things.** One timeline, ordered by (half, minute, `createdAt`). Starters are on from the start of half 1; state carries over the break. For goals, assists and the other player events a player counts as on the pitch **during minute M of half H** if he was on at any moment of it: he came on at or before (H, M) and had not gone off before (H, M). Coming on at 15' and scoring at 15' is valid, and so is going off at 15' and scoring at 15'. For the substitutions themselves the log order breaks ties: at the moment of a substitution the player going off must be on the pitch, and the player coming on must be off it and not sent off.

**The rule** (`checkSubstitutionMove`, `common/model/SubstitutionMove.kt`, a pure function with no `java.*`, since the apps compile it too). It refuses, in this order:
1. `NOT_A_SUBSTITUTION`: the two ids aren't one of our pairs as `substitutionPairs` finds them (two OUTs, another match, an opponent's record, different minutes).
2. `HALF_NOT_PLAYED`: `period` isn't a half of the match (`matchHalves(match, liveMinute)`: half 2 only for a two-half game whose second half has started).
3. `MINUTE_OUTSIDE_HALF`: the minute isn't inside the half: half 1 runs from 0 to the live clock while it runs, or to its stored end (stoppage time included) after it; half 2 from the half length to the live clock, or to the stored full-time minute. During the live game a minute is never past the clock (the clock's own minute is allowed, +1 is not); at half time the first half ends at `firstHalfEndMinute`.
4. A **new clash**. The game is replayed before and after the move and only clashes that appear in the second list refuse it. A clash is identified by (kind, player, the offending record's id), so one already in the game (a goal or assist already in the record by a player who never came on, say) neither blocks the move nor is fixed by it. Checked: `OUT_PLAYER_NOT_ON_PITCH` (the player going off isn't on), `IN_PLAYER_ALREADY_ON_PITCH`, `IN_PLAYER_SENT_OFF` (names the red card), and `EVENT_PLAYER_NOT_ON_PITCH` for a goal, own goal, assist, shot, shot on goal or foul by one of our players not on the pitch during that minute. The earliest new clash in timeline order is the one reported.

**Not clashes** (the developer, 2026-12-15): cards (a player on the bench can be booked); saved arrangements (`MatchLineupChange`, what the app saved rather than what the coach entered: the case "a substitution forgotten, then a position change, then the late log" must be fixable); and the recorded goalkeeper on an opponent's goal (§86; it stays as recorded and is correctable in the record editor). Saved arrangements are adapted when the timeline is replayed instead (§66's Timeline tab: the replacement takes the slot).

**The route.** `PATCH /v1/matches/{matchId}/substitutions` with `MoveSubstitutionRequest(outEventId, inEventId, minute, period)` (`GameRoutes.kt`, `MoveSubstitutionUseCase`). The answer is `MatchEventsState` (events and score), as `DELETE …/events?include=state` returns. A refusal is a 400 `SUB_001` (`SubstitutionClashException`) whose `ErrorResponse.substitutionClash` is a `SubstitutionClash` (kind, player, record id and type, minute, period), so the app words it in the user's language ("Rodrigo scored at 12' and wouldn't be on the pitch"). `substitutionClash` is a new nullable field, so old apps keep working.

**Who and when.** `requireManageLiveMatch` (the age group's staff, as the match record). While the game is LIVE or HALF_TIME also `requireLiveManager`, as for logging events. Only LIVE, HALF_TIME and FINISHED games can be moved, and not a game entered after the fact (it has no substitutions); a scheduled or cancelled game is a `ValidationException`. The status is checked in the use case, not in the shared rule (the rule is about timing; the app only offers the action in those states).

**One transaction.** Load the match, call-ups and events; check with the live minute (`elapsedMatchSeconds / 60` while LIVE, none at half time or after); update both events; if the game is FINISHED and has stats (`fullTimeMinute != null`), rebuild `match_player_stats` with `MatchPlayerStatsCalculator`: each player keeps his `started` and `rating` and takes the recalculated `minutesPlayed` (and the other counts); a player who had no line gets `started` from the call-up and no rating. A finished game without stats (`fullTimeMinute == null`) is editable and nothing is rebuilt. After the answer is built, each moved event is published on the live socket (`LiveMatchUpdate(event, score)`) and the club's matches socket gets the score. The save is atomic: a refusal changes nothing.

**Shared pairing.** The pairing code existed three times (the pitch, the live console's rows, the timeline). `substitutionPairs` (`SubstitutionMove.kt`) is now the only one: our OUTs by (minute, `createdAt`), each matched to the first unpaired IN with the same minute **and the same period** (`null == null`). Requiring the period too (the plan's ruling 2) keeps a 46' substitution of half 1 from cross-pairing with one at 46' of half 2; an OUT and an IN logged together share a period, so existing data pairs as before. Records stored without a period (from before it existed) are placed in a half by `eventHalf`: 1 if logged before `secondHalfStartedAt`, 2 after, as `minutesFor` does. Moving a pair into a minute that already holds another substitution still pairs both correctly (pinned by a test).

**Decisions made while planning** (deviations from the design's wording):
1. `checkSubstitutionMove` takes no `lineupChanges`: once saved arrangements stopped being clashes the rule no longer reads them.
2. Pairing also requires the same `period` (above).
3. The match status is checked in the use case.
4. The answer is the existing `MatchEventsState`.
5. Refusals use the new `SubstitutionClashException` (`SUB_001`, 400); `ErrorResponse` (and the app's `ApiException`) gain a nullable `substitutionClash`.
6. After the game the edit is offered from the finished match's Events tab only, since timeline entries carry no event ids; the Timeline tab shows the result. The design said "events and timeline"; the developer was told.
7. The sheet uses a minute stepper rather than a grid of minutes: when the current minute is refused, its reason shows under it and Save is disabled (`substitutionMoveOptions` gives every minute's verdict for the picker).

**App.** Tapping a substitution row opens the "Change minute" sheet (`components/SubstitutionMinuteSheet.kt`): the two players, a 1st half / 2nd half choice for a two-half game whose second half has started, and a − / + minute stepper bounded to the half. A minute the shared rule refuses (`substitutionMoveOptions`) shows its reason under the stepper and Save stays disabled, as it does while nothing has changed. A refusal from the server (`substitutionClash`) shows under the minute that was sent, and only while that minute and half are still picked (`substitutionMoveReason`). The reasons are worded by `substitutionClashCopy` (goal and own goal, assist, or shot or foul). The sheet and the rows follow the Claude Design canvas: a 64dp stepper (`RoundStepButton`'s `size` and `symbol`) with a 56sp minute, the range and "Logged at" lines, a fixed reason slot, and everything locked at 38% while saving; an editable substitution row shows its minute as `EditableMinuteChip` (minute and pencil), and on the live console splits into the tap body and a separate 48dp ✕ target (red while pressed).
- **Live console:** only whoever manages the game (the rows that offer the ✕), while LIVE or HALF_TIME; the sheet is dark like the console, and its bounds use the running clock. `LiveMatchViewModel.onMoveSubstitution` applies the answer's events and score; a refusal keeps the rows and shows the reason as the console's error line. The ✕ still deletes.
- **Errors are a popup, not a line (the developer, 2026-12-16).** A server error in the live console (`LiveMatchUiState.Idle.error`) and a refused after-game move (`MatchDetailsUiState.Idle.transientError`) show as a `MessageDialog` (title "Couldn't do that", the reason, OK) that the user dismisses; dismissing calls `clearError()` / `clearTransientError()` and the error is gone. While the "Change minute" sheet is open for its own move, the reason shows inside the sheet and the popup is held back (no double display); closing the sheet after a refusal clears it.
- **After the game:** the finished match's Events tab only, for `canManageLiveMatch` and not `enteredAfterGame`; the sheet is light. `MatchDetailsViewModel.onMoveSubstitution` reads the details again after saving (events, timeline, minutes and stats come from the server's rebuild); a refusal is the screen's transient error.
- **The live socket:** an event the console already shows is now replaced by id and the list re-sorted. Before, it was skipped, so a move made on another phone never appeared until a reload. Older app builds keep the old handler, so on their phones a move shows only after a reload; that's acceptable under the forced-update policy (§85).

**Timeline.** `matchTimeline` replays in (half, minute, `createdAt`) and takes an optional `secondHalfStartedAt` (the finished match screen passes the match's) for records without a half; see the Timeline tab in §66.

**Concurrency.** Two devices editing at once: last save wins. The check runs inside the save's transaction, but under Postgres READ COMMITTED with no row lock, two moves saved at the same moment by different staff after the game can each pass against the game before the other and together make an impossible one. That is very unlikely (two people correcting the same game's substitutions in the same instant) and accepted. During the game only the live manager can move, from one phone. An open live console takes the moved events from the socket (App, above).

**Clubs impact.** The rule, `substitutionPairs`, the use case, the route, `SubstitutionClashException` and the timeline order are shared (`common`, `server/core`, `server/web`) and registered in both servers' modules, so the clubs server has the feature, and the clubs app gets the sheet and both entry points through the shared app code. `ErrorResponse.substitutionClash` is an additive field. No schema change.

**Removing a substitution** (the developer, 2026-12-16; a bug: with A→B, B→C and D→B, deleting B→C left B "on" while coming on again and C never on, and the coach stuck). The same rule guards the delete. `checkEventsRemoval(match, callUps, events, removedEventIds, liveMinute)` (`SubstitutionMove.kt`) replays the game with and without the removed records and refuses with the earliest *new* clash, through the same diff as the move (`firstNewClash`): `Allowed` or `Refused(clash)`, nothing else. `DELETE /v1/matches/{matchId}/events/{eventId}` (`DeleteMatchEventUseCase`) builds the removal set (the event, the assists linked to it, and, for a substitution record that belongs to a pair per `substitutionPairs`, its partner), runs the check passing the live minute (only while LIVE) only to mirror the move check: it has no effect on the answer today, and on a refusal throws the existing `SubstitutionClashException` (`SUB_001`, 400, `ErrorResponse.substitutionClash`) before anything is deleted. The set is judged together, so the pair goes as a unit (taking only one record out would give another, wrong answer). Otherwise it deletes every record and publishes one `LiveMatchUpdate(deletedEventId)` per record. Removing a goal or a card is never refused by itself, unless the game already had a clash that the card was masking (e.g. a red card followed by a sub-in of the same player); a clash that was there before is never blamed on the removal. **One call removes the whole substitution**: the app (`LiveMatchViewModel.onDeleteSubstitution`) sends the OUT id once and drops both rows. A build from before this change sends a second DELETE for the IN id, which is already gone: it answers 404 and shows an error. Accepted by the developer (the forced-update policy, §85). A refusal shows as the console's error line with the prefix "Can't remove this substitution:" ("Can't remove this event:" when `onDeleteEvent` removes something that isn't a substitution record) and the same reason text the minute sheet shows (`substitutionClashMessage`); the clash names the later record that would break, e.g. "Bruno is already on the pitch at 20'". **Clubs impact:** the rule, the use case (shared, `server/core`) and the app change are shared with the clubs server and app; the Koin wiring is unchanged (`now` is defaulted). Tests: `SubstitutionRemovalTest`, `DeleteMatchEventUseCaseTest`, `CoachSubstitutionMoveTest` (HTTP), `MatchRepositoryImplMoveSubstitutionTest` (the clash on the DELETE's `ApiException`), `LiveMatchSyncTest`.

**Tests.** `SubstitutionMoveTest` (the rule: allowed and refused moves, boundaries, ties, the null-period fallback, pairing), `MatchTimelineTest` (minute-order replay, the replacement slot), `MoveSubstitutionUseCaseTest` (permission, status, live manager, the half-time bound, atomic refusal, stats rebuilt keeping `started` and `rating`, both events published), `CoachSubstitutionMoveTest` (coach server, end to end). App: `MatchRepositoryImplMoveSubstitutionTest` (the request and the refusal's clash), `SubstitutionClashTextTest` (every clash's copy, and when the server's refusal shows), `LiveMatchSyncTest` (a move from the answer, a move from the socket, a refusal) and `MatchDetailsMoveSubstitutionTest` (the details read again, a refusal).

## 98. The Live Squad Tab

**Why.** The Squad tab showed minutes and a fair share, but the coach also wants to see who scored, assisted, shot and fouled while the game runs. The developer's design "Plantel ao vivo" (2026-12-16, Claude Design canvas; its Spec, Row anatomy and Squad tab artboards) rebuilt it around per-player numbers. Where the written spec and the canvas's own numbers differed, the canvas's won.

**The tab** (`SquadTab.kt`, `SquadMinutesTab`).
- **A fixed header** that doesn't scroll: the team card (Shots, On goal, Fouls, Corners as "us – them", ours white and theirs dimmer) and five equal sort buttons (Minutes, Goals, Assists, Shots, Fouls, each with the icon of its column so they are its legend). Lying down, both sit in one row on top, and the page below is two `LazyColumn`s: On pitch on the left, Bench and Sent off on the right.
- **A row** is the whole tappable surface (on the pitch: the player's actions; the bench: who goes off; sent off, or a viewer: not tappable and no arrow). Line 1: badge, name, tags, minutes, arrow. Line 2: five equal columns, always in the same order, so they line up from row to row: goals (green icon), assists, shots ("on target/total", 3/4), fouls, card (a filled yellow rectangle, red once sent off). A stat at zero is its icon at 22% alpha with no number. The thin minutes bar stays (not in the compact density).
- **Density.** Compact (smaller badge, name and minutes, no bar, tighter gaps) when more than 14 are called up, as before; a window under 375dp wide takes tighter columns and the short "N conc." label. Items are keyed by player id so the list doesn't jump when an event arrives.
- **The goalkeeper** is whoever stands in slot 0 of the pitch now (the same `currentSlots` the pitch view uses). Their tag reads "GK · N conceded": goals conceded are counted **per player** from the opponent's goals' `goalkeeperPlayerId` (§86), so when another player goes in goal the tag moves to them with their own count, and whoever leaves keeps their stats but loses the tag. A goal logged with no known keeper counts for nobody.
- **Own goals.** The design left it open, so the suggestion was followed: an "OG" (PT "AG") tag beside the name, with the count after it when more than one. An own goal is never one of the player's shots.
- **Sorting** never mixes the groups: each of On pitch, Bench and Sent off is ordered on its own. By a stat, the most comes first and ties keep the group's default order (On pitch and Sent off: most minutes, then shirt number; Bench: fewest minutes, then shirt number). By Minutes it is that default order itself, which is why the old "Fewest minutes first / By number" toggle is gone. The chosen sort is remembered while the tab is open (`rememberSaveable`), not stored.

**What was removed** from the tab, as the design lists: the fair-share header and "N not played · N below share", the "below share" tags, the spell line ("on for 18'", "off since 9'", "Not played yet"), the bench's sort toggle, the half-time "Prepare 2nd half" plan card, the substitution confirmation line and the "minutes paused" line (the pause shows in the clock and in the amber minutes). With the substitution line gone, nothing showed the clock correction's line either, so the whole confirmation (`LiveFlash`, `LiveMatchUiState.Idle.flash`, `clearFlash`) went with them. Kept because other places use them: `MinutesRow`, `stintLine` and the minutes bar in the substitution pickers, and the share (`SquadMinutes.showShare`, `barFraction`) behind the pitch tokens' bar.

**Numbers** come from the events the screen already has; no endpoint or server change. `livePlayerStats` (`LiveSquadStats.kt`) builds each player's `PlayerLiveStats` with the shared `playerTallies` (`common`, `MatchTallies.kt`: a goal is also a shot on goal, a shot on goal also a shot, so the strip and the full-time stats agree); `teamSummary` takes our side from `matchTallies` and the opponent's shots from `playerTallies` too, so their goals count as shots on goal even when nothing else was recorded. `SquadPlayerRow` now carries the `PlayerLiveStats`; `deriveSquad` fills it.

**Where the design and the build differ.** The badge is the shared `PlayerBadge` (photo with the number under it, or the number alone), not the canvas's tinted circle, so players look the same as everywhere else in the console. The amber is the canvas's `#F5A623`. The sort buttons are built for this tab (`SortButtons`), since the shared chip rows are light-screen controls and the canvas draws icon-over-label buttons. The five new icons are `ic_stat_*` drawables from the canvas's paths.

**Tests.** `LiveSquadStatsTest` (`jvmTest`): per-player stats (the goal-implies-shot rule, assists, fouls, cards, own goals, opponent events ignored), goals conceded per keeper when the keeper changes, the team summary us and them, and every sort (each key, never across groups, ties by default order, bench fewest-first by Minutes). The layout itself is checked by the previews (portrait, 360dp, lying down).


## 99. Filtering the Events Tab

**Why.** A game's Events list grows to dozens of lines, and what the coach wants at the side of the pitch is usually one kind ("only the substitutions", "their shots"). The developer's design "Eventos com filtro" (2026-12-16, Claude Design canvas) offered two options; the chip row (option A) was chosen, the funnel button and filter sheet (B) was not built. Where the written spec and the component's own numbers differed, the component's won. It replaces the finished match's old All / Goals / Substitutions / Cards segmented filter.

**What it looks like** (`components/EventsFilterBar.kt`, shared by the live console, dark, and the finished match, light). A 48dp row of chips above the list, scrolling sideways: **Side** (a menu: Both, Us, Opponent, radio items; green when it isn't Both), a separator, **Goals, Substitutions, Cards, Shots, Fouls, Corners** (M3 `FilterChip`s, 32dp high in a 48dp target, 8dp corners, a tick when on, the count after the label at 75% and at 40% when 0; a chip at 0 stays tappable), a separator, **Player** (opens a bottom sheet of only the players). The types that are on move to the front, right after Side, so none is scrolled out of sight. While a filter is on, a 40dp line shows "N of 41 events" (a polite live region) and a Clear text button. A filter with no result shows the empty state ("No events match these filters", "Try another type or side.", Clear filters). Accessibility: type chips are checkbox toggles reading "Goals, 3", the side chip is a drop-down with radio items, the player rows are radios, the row's description is "Filters, N on" while anything is on, and every target is 48dp (the status line's Clear is drawn at 40dp with its touch target expanded to 48dp). A load of the same game again, as after a rotation, keeps the filter and the selected tab; another game starts empty.

**The rules** (`EventsFilter.kt`, pure functions over `DisplayEvent`, the lines both tabs already build, so a goal and its assist are one line and a substitution's two records are one line). Types add up (OR); side and player restrict (AND). Goals = goal + own goal (an assist logged on its own, from before assists were linked, also reads as a goal); Shots = shot + shot on goal; Cards = yellow + red. Side is the event's `isOpponent` (a substitution is always ours). A player matches every line they are in: what they did, the assist they gave (the line shown is the goal's, with its assist) and a substitution they went off or came on in. Picking a player while Side is Opponent switches Side to Both (the opponent's lines have no players). A type's count respects the side and player, whichever types are on, so it is what turning that type on would show; the player sheet's count is every line the player is in, whatever else is chosen.

**It is only a view.** Rows keep everything: tapping a substitution opens Change minute (§97), the cross deletes after confirmation, and a finished match's rows are tappable only for staff who may edit it. A new event (from this phone or another) appears at once if it passes the filter; if not, only the total grows ("10 of 42"), with no notice. The filter bar is shown to those who see the full record; anyone else on a finished match still gets only the goals, with no filter.

**Where it is kept.** In the match screen's state, so it survives switching tabs and rotating and starts empty on opening the match: `LiveMatchUiState.Idle.eventFilter` (set with `onEventFilterChange`, copied along with every update), and for a finished match `MatchDetailsViewModel.eventFilter`, a flow of its own because a reload replaces the screen's state. The two aren't shared. No server change, no new endpoint.

**Where the design and the build differ.** The empty state's Clear filters is the shared `SecondaryButton` (58dp), not the design's 48dp. The Side and Player chips are one small `MenuChip` (a `Surface`, not a `FilterChip`, since they open something and aren't toggles). The player sheet lists every called-up player by name, with a zero for who has no line; the design didn't say who is listed. A chip's count at 40% when 0 is the design's choice and falls under 4.5:1 contrast on the dark screen, as it dims a disabled-looking value that is still tappable. The type icons are `ic_ev_*` drawables from the canvas's paths.

**Tests.** `EventsFilterTest` (`jvmTest`): types as an OR, each type's grouping, a goal and its assist as one line, an assist alone as a goal, side, a player (did, assisted, came on, went off), type with player, the side switch on picking a player, counts respecting side and player, player counts, the empty result and Clear, a new event passing or not, the order of the chips and of the sheet. `LiveMatchSyncTest` (the filter survives tabs and updates) and `MatchDetailsMoveSubstitutionTest` (the finished one survives a reload).

## 100. Editing a Goal or a Card in Place

**Why.** A goal logged to the wrong scorer, a card to the wrong player, a card that was a red and not a yellow, a goal logged at the clock's minute rather than the real one: the coach could only delete and log again, and a deleted goal takes its assist with it. The developer (2026-12-16; design in Claude Design: `EditEventSheet`, `EditSpec`, `EventRows`) asked to edit these records where they are, during the game and after it, with the same promise as §97: never a game that couldn't have happened. This is the server and the shared rule; the sheet is the app's.

**What can be edited** (`EditMatchEventRequest`, `common/model/EventEdit.kt`; every applicable field is sent, a PATCH that replaces them): our `GOAL` (minute, half, scorer or none, assist-giver or none), the opponent's `GOAL` (minute, half, `goalkeeperPlayerId`: our goalkeeper who conceded, or none), `OWN_GOAL` (minute, half only), `YELLOW_CARD` / `RED_CARD` (minute, half, the player for ours, and `type` to turn a yellow into a red or back). A field that doesn't apply to the record is ignored. Not editable: a goal into an own goal (or the reverse) and a card into a goal (`EVENT_NOT_EDITABLE`: delete and log again), substitutions (§97), assists on their own (they ride on their goal), shots, fouls and corners. No event is added. The score never changes (type and side are not editable).

**The rule** (`checkEventEdit`, same file; pure, no `java.*`). It refuses, in this order: `EVENT_NOT_EDITABLE` (not found among the match's events, a type that isn't editable, or a type change other than yellow/red); `HALF_NOT_PLAYED` and `MINUTE_OUTSIDE_HALF` (the same bounds as §97: `matchHalves`, never past the running clock while live); `ASSIST_WITHOUT_SCORER`, `ASSIST_IS_SCORER` (the scorer can't also give the assist); `PLAYER_NOT_CALLED_UP` (a scorer, assist-giver, goalkeeper or card player who wasn't called up; only a player the edit *changes* is checked, so an old record isn't blamed); then the **new clashes**, found exactly as §97 does (`firstNewClash`: the game is replayed with `eventsAfterEdit` and without the edit, and only a clash that appears in the second is refused, by (kind, player, record id), so a clash already in the game is never the edit's fault). The replay's existing clashes cover everything the edit needs: a scorer and an assist-giver must be on the pitch at the new minute and half (`EVENT_PLAYER_NOT_ON_PITCH`, the record named is the goal or the assist: `eventType`), and **cards stay unrestricted about being on the pitch** (a yellow for a bench player is fine). A red card, though, takes its player off: a red that is new, moved earlier, given to another player or turned from a yellow is refused if that player has later events ("Afonso shot at 44' and wouldn't be on the pitch"); a red moved later, turned back to yellow, or whose player has nothing after it is allowed. The opponent goal's goalkeeper is never required to be on the pitch (§86: it is a record, correctable).

**The linked assist.** `eventsAfterEdit(events, eventId, request, newAssistId)` is the one place that says what the edit does to the list, used by the rule (with a placeholder id) and by the use case (with a real one). The assist is the `ASSIST` whose `relatedEventId` is the goal: it follows the goal's minute and half; a changed assist-giver rewrites that record in place (same id and `createdAt`); a goal that had none and gets one creates it (same `createdAt` as the goal, as when logged together); none removes it. Nothing else is ever touched. An edit that changes nothing writes nothing and publishes nothing (no stats rebuild, no `LiveMatchUpdate`, no `ClubMatchesUpdate`): it answers with the events and score as they are.

**The use case** (`EditMatchEventUseCase`, `server/core`; `PATCH /v1/matches/{matchId}/events/{eventId}` in `GameRoutes.kt`, wired in both Koin modules). Modeled on `MoveSubstitutionUseCase`: `AccessPolicy.requireManageLiveMatch`; LIVE and HALF_TIME for the live manager only (`requireLiveManager`, the clock bounds the minute), FINISHED for whoever can edit unless `enteredAfterGame` (that one is edited through the record), anything else `ValidationException`; an unknown event is `NotFoundException`; the rule runs inside the save's transaction and a refusal throws the existing `SubstitutionClashException` (`SUB_001`, 400, `ErrorResponse.substitutionClash`, the same plumbing, with the four new `SubstitutionClashKind`s) before anything is written. Then it writes only the difference (`updateEvent` for rewritten records, `addEvent` for a created assist, `deleteEvent` for a removed one: no repository change was needed), rebuilds the players' stats after full time (each keeping `started` and `rating`, a match with none gets none) and publishes a `LiveMatchUpdate(event, score)` for every changed or created record and `LiveMatchUpdate(deletedEventId)` for a removed assist, plus `ClubMatchesUpdate(score)`. The answer is `MatchEventsState`. An edit that changes nothing writes and publishes nothing.

**The picker** (`eventPlayerOptions(match, callUps, events, minute, period, scorerId, liveMinute)`): every called-up player, in the call-up's order, as `EventPlayerOption(playerId, availability, minute)`: `ON_PITCH` (choosable), `COMES_ON` / `WENT_OFF` / `SENT_OFF` (with the minute), `DID_NOT_PLAY`, or `IS_SCORER` when picking the assist-giver. It uses the same replay as the rule (`findClashes` now returns the spells and the sent-off positions through `replay`), so the app never offers what the server would refuse and never duplicates the replay.

**Clubs impact.** `common`, the use case and the route are shared: both servers expose the new route; an old app never calls it. The four new `SubstitutionClashKind`s are only ever returned by it, so older apps (which only read a refusal of the substitution move) are unaffected; the app's exhaustive `when` over the kinds (`substitutionClashCopy`) now words them (§101).

**Tests.** `EventEditTest` (the rule: scorer and assist on the pitch, scorer is the assist-giver, bounds, every card case, own and opponent goals, not-editable types, pre-existing clashes not blamed, the assist after an edit, the picker, and that the picker agrees with the rule), `EditMatchEventUseCaseTest` (permissions in each status, assist created / changed / removed, nothing else touched, score unchanged, publishes, an atomic refusal, stats rebuilt), `CoachEditMatchEventTest` (HTTP, coach server).

## 101. The Edit Goal / Edit Card Sheet

**Why.** §100 made a logged goal or card editable on the server; this is the app side (the developer, 2026-12-16; design in Claude Design: `EditEventSheet`, `EditSpec`, `EventRows`). It is the Change minute sheet (§97) with the record's own fields, opened from the same two Events tabs.

**Where it opens.** Live Events tab (`LiveMatchScreen`): the whole row of a goal (ours, the opponent's, an own goal) or a card is the tap target, with the substitution's chip (minute and a pencil, `EditableMinuteChip`); the cross stays a separate 48dp target after a divider (`EditableEventRow`, the substitution row made generic). Only while LIVE or HALF_TIME and only for the phone that manages the game (`canManage`); a viewer, a game that hasn't started and a finished game get plain rows. Finished Events tab (`FinishedMatchBody`): the whole card is the target for the staff who can change the record (the same gate as the substitution's: `canManageLiveMatch`, FINISHED, not `enteredAfterGame`), with the chip on goals and cards (`RecordEventRow(chipOnGoalsAndCards)`); everyone else has no chip and no tap. Shots, fouls and corners keep their plain minute. The match record screen (§66) still uses its own editor and shows no chip.

**The sheet** (`components/EditEventSheet.kt`, a `ModalBottomSheet`; dark on the live console, light after the game, like `SubstitutionMinuteSheet`). It has three parts: a fixed head (the title "Edit goal" / "Edit card", with a summary line that changes while editing: mark, then the Events row's words), a body that scrolls, and Cancel + Save pinned at the bottom. Step 1: the half (`ChoiceSegments`, only in a two-half game whose second half has started), the stepper (`RoundStepButton`, the range line), then the fields: our goal has Scorer and Assist; the opponent's goal has Our goalkeeper; an own goal has none; a card has Player and Colour (yellow | red, `ChoiceSegments` with a `leading` colour swatch). The opponent's and own goals also show "to change a goal into an own goal (or back), delete it and log it again". A fixed 44dp slot under the fields holds the reason (a red minute and the reason) or "Logged at 30' · 2nd half". Step 2, in the same sheet: a back arrow, the title "Scorer" / "Assist" / "Player" / "In goal", "at 30' · 2nd half", then "No scorer" / "No assist" / "Not recorded" when allowed, then **ON THE PITCH** (choosable) and **NOT ON THE PITCH AT 30'** (dimmed, not tappable, with why: comes on at 34', went off at 28', sent off at 40', did not play, is the scorer), from `eventPlayerOptions` (§100). A goalkeeper and a card's player list every called-up player (a card never needs its player on the pitch; a red or a changed colour is checked by the rule instead). Choosing goes back to step 1.

**One rule, three places.** Every change (minute, half, who, colour) runs `checkEventEdit` (§100) in the sheet: a refused edit shows its reason in the slot, turns the minute red and disables Save; Save is also off while nothing has changed and while saving (a spinner and "Saving...", everything else faded). The server runs the same rule again when it saves; its refusal (`SUB_001`) stays in the slot until something is changed (`lastSaved == draft`). The reasons are `editClashCopy` (`EditEventDraft.kt`): scorer or assist-giver off the pitch is worded by what they were doing then ("only comes on at 34'", "went off at 28'", "was sent off at 40'", "didn't play"), the scorer-is-the-assist, "an assist needs a scorer", "isn't in the squad", "can't be edited", and a red card refused for later events says what they did ("scored / assisted / had a shot / committed a foul at 44' and would have been off"). `substitutionClashCopy` delegates the four kinds that §100 added to it (the placeholder branch is gone). Names are the full name, as in every existing reason (the app has no first-name-with-article helper).

**State.** `EditMatchEventUseCase` / `MatchRepository.editEvent` (`PATCH /matches/{id}/events/{eventId}`, answer `MatchEventsState`, `SUB_001` mapped to `ApiException.substitutionClash`). `LiveMatchViewModel.onEditEvent` is one `runSubmitting` action: it does nothing unless the game is LIVE/HALF_TIME and this phone manages it, and replaces the events and score from the answer (so the assist rewritten, created or removed is exactly the server's; no optimistic list, like the move). `MatchDetailsViewModel.onEditEvent` reads the details again (the stats are rebuilt), like the move. The server's rule refusal is `editRefusal` (a field of both Idle states, cleared by the next action and by dismissing): the sheet shows it, there is no popup. Any other failure is `editFailure` (a field of both Idle states): its own popup titled "Couldn't save", worded by what failed: 404/409/400 without a clash is "The game has changed. Reload it and try again.", 403 the permission text, anything else "Check the connection and try again." (never "Nothing was changed": the save may have gone through). After such a failure the game is read again (the live console reloads events and score, the finished screen the details), so the rows are the server's. On the finished screen the save and the re-read are told apart: once the save went through, a failed re-read is "Saved, but the game could not be refreshed" (`editSavedNotRefreshed`) and the sheet closes. A live edit that isn't sent (not LIVE/HALF_TIME, or not this phone's game) is `editFailure` "This game can't be edited right now.", never a silent close. Other errors (`error` / `transientError`) keep the generic title. A refusal that arrives with no sheet open (it was dismissed meanwhile) is shown in the same popup. The sheet closes when a save is back with none of them. The open sheet (the record's id, the draft, the open picker and the draft last sent) is saveable, so a rotation keeps it.

**Deviations from the design.** Cancel and Save are the shared `SecondaryButton` / `PrimaryLoadingButton` (58dp, 16dp corners), not the mock's 48dp pills. The goalkeeper picker lists every called-up player as choosable, with no ON THE PITCH / NOT ON THE PITCH groups: the server only requires a goalkeeper to be called up. Picking "No scorer" also clears the assist, picking the assist-giver as scorer clears it too, and the Assist field is dimmed (with a screen-reader reason) while there is no scorer. In the assist picker the scorer is listed dimmed, "is the scorer", at the end of ON THE PITCH, not under NOT ON THE PITCH as the mock has it (they are on the pitch). A red card's consequences have their own words: "A red card would take X off the pitch before the substitution at 10'", "A red card at 3' would send X off before they come on", and for a later own goal "X scored an own goal at 30' and would have been off". Back (system gesture or scrim) closes the sheet from the picker too; only the arrow goes back one step. Reasons use the full name without "O" / "A" (no article helper exists). The row's pressed state is the substitution's. Landscape is two columns when the window is wider than tall and at least 600dp wide; the 360dp padding is 20 for windows up to 360dp.

**Reused and added components.** `RoundStepButton`, `ChoiceSegments` (new optional `leading`), `SecondaryButton`, `PrimaryLoadingButton`, `EditableMinuteChip`, `PersonPhoto`; new in `EditSheetControls.kt`: `PickerFieldRow`, `PlayerChoiceRow`, `SheetBackButton`, `SheetInk` (each with a `@Preview`).

**Clubs impact.** `app/shared` is shared: the clubs app gets the same sheet and rows, its server has the route (§100).

**Tests.** `EditEventDraftTest` (what is editable, the half, the draft and the request of every kind, the summary, the wording of every refusal, and the shared rule's refusal worded from the same replay), `LiveMatchSyncTest` and `MatchDetailsMoveSubstitutionTest` (the view models: the answer replaces the rows, the rule's refusal is the sheet's reason and not a popup, other failures are the popup, who may edit), `MatchRepositoryImplEditEventTest` (the PATCH and the clash).

---

## 102. Moving a Player to a Position That Does Not Exist Yet

**Why.** A formation change meant opening the formation sheet and re-placing players by hand, because changing the formation keeps every player's slot number (a defender's slot becomes midfield, and so on). Coaches change shape with a substitution (2-3-1, a striker on for a defender, wanting 1-3-2); they want to drag that player to the attack and have the shape follow (the developer, 2026-12-16; design in Claude Design: `PitchDrag`, `PitchDragSpec`).

**No server change.** `SetMatchLineupUseCase` (§8.0b) already takes any formation that adds up to the team size with the whole arrangement in one `PUT`, and during the game keeps each arrangement with its minute for the Timeline. So a move is one lineup save, exactly like a swap.

**The rule** (`common/model/Formation.kt`, `moveToZone(formation, slots, fromSlot, toZone, toIndex)`): the player leaves their zone's list and is inserted into the target zone's list at `toIndex` (past the end is the end); the new formation is the three list sizes and the slots are the lists laid end to end. Everyone else keeps their zone and order, an empty position (after a red card) stays empty in its zone, a zone may be left with no one, and the same zone only reorders. Null for the goalkeeper, an empty position, a slot outside the formation and a zone that isn't 1 to 3.

**The app** (`PitchZoneMove.kt`, `PitchPanel`). While a player on the pitch is held (`PitchDragState.source` a slot other than 0, and dragging enabled with `onArrange` set), `PitchField`'s new `underlay` draws three bands, the limits half way between the zones' lines (defence 20 to 45.5%, midfield 45.5 to 72.5%, attack 72.5 to 98.3% from our goal; the goalkeeper's area is never one). Each band is a `PitchDropKey.Zone` drop target (below tokens and above the bench area in `hovered()`'s order, so dropping on a token still swaps). Where among the zone's players the finger is, is `zoneInsertIndex(count, across)`, with `across` the finger's place along the band from our left to our right (turned round for a pitch lying down with our goal at the end, `acrossFraction`). Over a new zone the formation chip becomes `FormationPreviewChip` (the result, what changed in amber, "was 2-3-1"); the pointer is still where the finger let go when the drop is handled, so the same maths gives the saved arrangement. After a formation change `FormationMoveToast` ("Formation now 1-3-2", Undo, a bar emptying over three seconds, `FormationMoveUndoMillis`, the developer 2026-12-17) sits over the bench; Undo saves the arrangement from before. Swiping it sideways, either way, 80dp or more, dismisses it earlier. It is shown only while the pitch is as the move left it. The same move is in the Change-position sheet (`MoveToZoneRows`; before kickoff a "Move to a new position" section of the slot's options), a tap having no finger to say where, so it puts them at the end of the zone.

**Differences from the design.** The other players do not slide to their new places while the finger is over a band (the tokens keep their slots until the drop; a dashed line shows where the player would stand). Lying down, the formation chip stays in its corner of the pitch rather than the side column. Before kickoff, where the formation is shown in its own row, the preview chip appears on the pitch only while hovering. The sheet rows have no zone icon.

**Clubs impact.** `common` and `app/shared` are shared, so the clubs app gets the same drag and sheet; no server or API change.

**Tests.** `FormationTest` (`moveToZone`: a defender to attack at either end, midfield to attack, a zone left empty and filled again, reordering, an empty position staying empty, the team size and players never changing for every slot, zone and place, the refusals, an index past the end) and `PitchZoneMoveTest` (`zoneInsertIndex`, `acrossFraction` for upright and lying down, turned round and past the edges). Not run on a device yet.

---

## 103. Opponent Players (the Scouting List)

**Decision.** A coach scouts the opponent's players in a game and keeps them for the next one. The players belong to the **opponent** (the club's or the space's), not to a game: a game links to the players seen in it, and a player is reused across games. The free-text "Best players" box on the report is gone; it's replaced by this list. The spec is `docs/superpowers/specs/2026-12-17-opponent-players-design.md`.

**The model.** `opponent_players` (one opponent's player: shirt number, name, birth year, position, notes; every field optional, a row with all of them empty is refused) and `match_opponent_players` (which players were seen in a game; the key is the pair, so linking again changes nothing). Either side's delete removes the link (the player when the opponent goes, the link when the game goes). Clubs `V42`, coach `V18`, both shared tables. The shirt number is 1-99, the birth year 1900 to this year, the name at most 255 characters.

**Who sees and changes what.**
- Reading (the report's list, the Players tab, a player's details, the add sheet's suggestions): the report's read gate, `requireSeeRatings`. Players and parents never see it.
- Listing a player in a game, or taking one off: the report's edit gate, `requireManageMatch`. It's saved straight away, outside the report's own save.
- Editing a player: `requireEditOpponent` on the opponent. Deleting one: `requireDeleteOpponent`.
- A game lists only the players of its own opponent: an existing player of another opponent is refused, and a new player takes the opponent from the game, never from the request.
- Only a finished game can list players (the report exists only then).

**Pre-match.** `MatchDetails.playersToWatch` (at most five, the most recently seen first) with `playersToWatchCount` (all of them) and `canSeePlayersToWatch`. A player qualifies when seen in a game of this age group, or born in the age group's years (`startYear` and `endYear`, either order). The section is shown **before kickoff only**, and only to the report's readers. After kickoff it's gone, not empty. The phone's tab order (Detalhes, Convocatória, Adversário, default Adversário) is the app's choice, not the server's.

**Implementation.** `OpponentPlayerReader` turns players into what the screens show: the opponent, how many games they were seen in, and the last of them. It reads each table once for the whole list, so a page of players costs the same few queries as one player. `PlayersToWatchReader` uses that for the pre-match list. The pre-match rule is computed in memory from the opponent's players, their links and the opponent's games (three batched reads), not as one SQL join: the list is small, and a join is the next step only if it ever gets slow.

**The report's players.** `MatchReportDetails.opponentPlayers` lists the game's players. `match_reports.opponent_best_players` is dropped in the same migration (alpha, so the old text isn't kept), and the bundle no longer carries it.

**Routes** (shared `gameRoutes`, both servers): `POST /matches/{id}/opponent-players`, `DELETE /matches/{id}/opponent-players/{playerId}`, `GET /opponents/{id}/players?q=&matchId=`, `GET /opponent-players?clubId=&opponentId=&position=&birthYear=&q=&limit=&offset=` (the Players tab, paged with a total), `GET|PATCH|DELETE /opponent-players/{id}`.

**Known limit.** Club-level reads (the Players tab, a player's details, the suggestions without a `matchId`) need a coordinator or admin in the clubs app, because the club-level scope has no age group. An age group's staff can still read a game's players through the report and the suggestions with `matchId`. Widening the Players tab to staff, by the age groups they can read, is a follow-up.

**Tests.** `OpponentPlayerUseCasesTest` (a game lists only its opponent's players; a new player takes the game's opponent and is trimmed; an empty row, the shirt and year limits, an unfinished game and a staff member are refused; unlinking keeps the player; suggestions match by name, accents folded, and by number; only a coordinator deletes; the games seen and the last one); `PlayersToWatchReaderTest` (seen in this age group; born in the years; excluded when seen only in another age group and born out of range; excluded with no year and not seen here; most recent first; five shown with the full count; an opponent with no players); `GetMatchDetailsUseCaseTest` (shown before kickoff; gone after kickoff; hidden from a parent); `CoachOpponentPlayerRoutesTest` (the routes are mounted behind sign-in); the schema checks (`ClubsSchemaTest`, `CoachSchemaTest`).

**Clubs impact.** The tables and the dropped column reach the clubs database; the clubs app's report, Opponents and match screens change in the app commits of this PR.

**The coach app.** The report's opponent tab shows the players to watch; one bottom sheet adds, edits and takes them off. `OpponentPlayerRepository` (`suggestions`, `linkToMatch`, `unlinkFromMatch`, `update`) is the client of the routes above. The sheet's state, `OpponentPlayerSheet`, is pure and lives in `OpponentPlayerSheetState.kt` (`OpponentPlayerSheetStateTest`); the report's flows are tested in `MatchReportPlayersViewModelTest`. Taking a player off a game calls `unlinkFromMatch` only. The row's menu has no delete, and the edit sheet has no removal button, so the opponent's player stays on the list. The report gets the opponent's logo from `OpponentRepository.getOpponentDetails(match.opponentId)`, after the report loads; if that fails the chip shows initials. The sheet's form uses the new `PillPrimaryButton` and `PillSecondaryButton` (48 dp pills, sentence case); the rest of the app keeps `PrimaryLoadingButton`. **Known gap:** the form fields are the shared `FormTextField`, which has a 56 dp minimum height, not the design's 52 dp. **Pre-match tabs.** Before kickoff the match details show Detalhes | Convocatória | Adversário on the phone (`preMatchTabs`, `PreMatchTab`), and the Adversário tab lists the players to watch (`PlayersToWatchSection`, rows from `ObservedPlayerRow`). The server decides who sees the tab (`canSeePlayersToWatch`) and what it lists; the app only shows it. The tab row is the shared `UnderlineTabRow`. A tapped row opens the player's detail (`OpponentPlayerDetailsScreen`, `OpponentPlayerDetailsViewModel` loading `OpponentPlayerRepository.details`). There edit reuses the report's `PlayerSheet` form, and delete asks first and removes the player from every game and the opponent's list (`OpponentPlayerRepository.delete`, the server's delete right). Those two live only on the detail; the report's rows keep their menu without delete. The opponent's details screen has the design's tabs (Matches | Players | Info, `OpponentDetailsScreen`): the Players tab is the referenced players (`OpponentPlayersViewModel` over the server's `GET /opponents/{id}/players`, rows with the number badge, facts and games line), tapped to the player's details. The club-wide list (`presentation/ui/referencedplayers`) is the same data as the Players tab with a search and three filter chips (opponent, position, birth year). The chips' choices come from `GET /opponent-players/filters` (`OpponentPlayerFilterOptions`): only the opponents, positions and birth years the club's saved players have, read from the whole club rather than the pages loaded. A chip with nothing to choose from is hidden, unless a choice is already set (so it can be cleared). The scout's **rating** (`OpponentPlayer.rating`, 0 to 10, one decimal place; the form accepts a point or a comma) is checked by the same shared `checked()` rule on the server and by `PlayerForm` on the client. The list's rating filter is "rating above N" with the whole-number choices the club's ratings allow. Rows are grouped by club (one header per club with its count, clubs newest sighting first; players newest first, ordered on the client within the pages loaded, since the server pages by shirt number). It is one composable in two places: the clubs app's More menu opens it as a screen, and the coach app's space shows it as a tab between Adversários and Definições. Not built yet: the design's "Ver todos" (waits for the Players tab), the result pill ("V 3–2") on each row (not in `ObservedPlayerRow`), and opening a player from the list.

---

## 104. Exercise Designer

**Decision** (the developer, 2026-12-21). A coach draws a training exercise on a pitch, animates it in steps, and fills in its details and tags. The spec is `docs/superpowers/specs/2026-12-21-exercise-designer-design.md`; what the coach sees is in `REQUIREMENTS.md` §5b, and the server flow in `PROCESS_FLOWS.md` §9b.6.

**Data, not an image.** A drawing is an `ExerciseDiagram`: the pitch (full, half, or none: a plain green or court), the items, and where each one is at every step. It's stored as JSON in `training_exercises.diagram`, and the app draws and plays it. Why:
- It can be opened again and changed. An image or a GIF can't.
- It's small and sharp at any size, and needs no file in the image storage and no GIF encoder on each platform.
- An exercise isn't shared outside the app, which was the only thing a GIF was good for.
- It refers to nothing outside itself (no player ids, no age group), so the age group copy (§81), and later Squadcall's own exercises, can copy it as it is.

**The model** (`common/model/ExerciseDiagram.kt`). `x` and `y` run from 0 to 1 across the area shown, from its top left (a half pitch has its goal at the top), and the rotation is in whole degrees, 0 to 359. Every step places every item, and no other. The sport isn't in the drawing: the pitch follows the space's or club's sport, which `TrainingSessionDetails.sport` brings to the app. `version` is 1; any other is refused.

**One place for the rules.** The drawing's and the tags' rules are in `common` (`ExerciseDiagram.problem()`, `exerciseTagsProblem()`), and `TrainingExercisesUseCase` (`:server:core`) refuses what breaks them, with a 400, on both servers. The app's board (`DesignerBoard`) uses the same limits and is tested to only make drawings that pass `problem()`. The number ranges (players, space, ages, format length) aren't in `common`: the use case and the app's `ExerciseForm` each have them, and the database checks them too, so a change goes in all three.

**Limits.**
- 10 steps and 40 items.
- A label of 1 to 3 characters after trimming, only on players and goalkeepers. Characters are counted as the user sees them (`visibleLength`), so an emoji or a flag is one.
- A colour only on players, goalkeepers, cones, discs and poles.
- 64 KB of JSON (`MAX_DIAGRAM_BYTES`, 64 × 1024 bytes, checked after trimming the labels), because `problem()` limits how many items and steps there are, not how long an id is. The biggest drawing the app makes is under it (tested). This one is the server's only.

**Old apps: `extras`.** What the designer adds travels in `SaveExerciseRequest.extras`. **Absent, the stored values are kept**: an app from before the designer doesn't send it, and editing a name there would otherwise wipe the drawing. **Present, it replaces them all**, so a null in it clears that value.

**Tags** (`common/model/ExerciseTags.kt`). A fixed enum, not free text, so the filters work and the names are translated. The tag's code is its enum name, stored as a JSON list in `training_exercises.tags`, so **an entry is never renamed**.
- **By sport:** each tag lists its sports, always written out. **A new sport has no tags until its own list is added**, and a group with none isn't shown.
- **Tags the app can't show are kept:** another sport's after a change of sport, or one from a newer version. They travel as text codes, not as the enum, so an older app can still read the exercise; its form keeps every code and sends them all back on save. The server accepts another sport's tag, but refuses an unknown or repeated code, and more than one difficulty.

**Playback** (`DiagramPlayback.kt`). `positionsAt(seconds)` is pure: one second a step, items moving in a straight line between steps and turning the shortest way round (350° to 10° is 20°, not 340°). From the last step they glide back to the first, so the loop lasts as many seconds as there are steps. `ExerciseDiagramView` draws one step or plays them all, and is the same view for the board, the details and the thumbnails (step 1, without labels). On the board, `pathsInto(step)` gives the dashed lines from where each item was.

**The app** (`presentation/ui/training`, shared by both apps).
- **`ExerciseDesignerScreen`:** the board, then the details. `DesignerBoard` is an immutable class without Compose, so it's unit-tested: every change gives a new board, and up to 50 can be undone. An item added on any step is at the same spot in all of them; moving or turning it changes only the current step; a new step is a copy of the current one, after it; step 1 can't be deleted. An empty board saves no drawing.
- **A new exercise** is created and then added to the session. If adding fails, trying again doesn't create a second one.
- **`ExerciseDetailsScreen`** opens from an exercise on a session, or from a drawing's thumbnail in the library. It looks in the session first and only then in the library, because players and parents can see a session but not the library.

**Filters** (`filterLibrary`, `tagsInUse`, in the app over the loaded library). Within a group an exercise needs **any** of the tags picked, and it must match **every** group that has one picked. Only the sport's tags that some exercise in the library has are offered. The search also looks at the format. Exercises already ticked stay ticked when a filter hides them. They're a sheet, or a panel beside the list on a wide window.

**Database.** Eight columns on `training_exercises` with their checks (`PROCESS_FLOWS.md` §12.1, §12.2), the same SQL on both servers: clubs `V44__exercise_designer.sql` (then `V45__exercise_players_text.sql`), coach `V20__exercise_designer.sql` (then `V21__exercise_players_text.sql`).

**Clubs impact.** The screens, the use case and the table are shared, so the clubs app and database get all of it.

**Tests.** `ExerciseDiagramTest`, `ExerciseTagsTest` and `TrainingExercisesUseCaseTest` (the rules, and `extras` absent or present), `BundleExerciseJsonTest`, `CoachTrainingTest` and `CoachAgeGroupImportTest` (the endpoints and the copy, on a real database); in the app, `DesignerBoardTest` (the board and playback), `DiagramGeometryTest`, `ExerciseDesignerTest`, `ExerciseDetailsTest` and `ExerciseLibraryTest`.
