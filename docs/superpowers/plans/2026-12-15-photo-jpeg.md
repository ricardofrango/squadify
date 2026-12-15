# New Photos Stored as JPEG Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline, chosen by the developer, 2026-12-15) to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** New player and profile photos are stored as JPEG (`{imageId}.jpg`, `image/jpeg`); existing PNG photos and all logos keep working unchanged.

**Architecture:** The file extension becomes part of an image's address. `ImagePaths` builds and parses keys and URLs with an extension; the routes and get use cases take the extension from the request; photo uploads encode JPEG; export and import keep each image's real content type.

**Tech Stack:** Kotlin, Ktor, `javax.imageio` (JPEG writer), Exposed, JUnit/kotlin.test on `:server:clubs` and `:server:coach`.

**Spec:** `docs/superpowers/specs/2026-12-15-photo-jpeg-design.md`

## Global Constraints

- New photos (player, user avatar) are JPEG, quality 85, a centred square of at most 512×512, on a white background; extension `jpg`, content type `image/jpeg`.
- Logos (club, age group, opponent) stay PNG (`png`, `image/png`).
- Existing PNG photos are not converted; `{imageId}.png` keeps working.
- An extension other than `png` or `jpg` in a request is a 404.
- Shared server code: the clubs server gets the same change; no API shape or schema change.

## Review Focus

1. A photo with transparent pixels becomes a JPEG on white, not black. Test: `LogoImage.toPhotoJpeg` on a transparent PNG gives white corners.
2. Replacing a PNG photo with a new one deletes the old `.png` file; replacing a JPEG deletes the old `.jpg`. Test: `PersonPhotoUseCasesTest` upload-then-replace over a `.png` photo and a `.jpg` photo.
3. A request for `.png` of a `.jpg` photo (and the reverse) is refused. Test: get use case with the wrong extension throws NotFound.
4. Account and age group deletion remove both kinds of photo file. Test: `ImagePathsTest` `keyOf` returns `.jpg` keys for `.jpg` urls.
5. A JPEG copied between clubs and coach stays a JPEG; an old PNG export still imports as PNG. Test: `AgeGroupImportUseCase` / export content-type test.

---

### Task 1: Extension-aware image paths

**Files:**
- Create: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/ImageFormat.kt`
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/ImagePaths.kt`
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/ImagePathsTest.kt`

**Interfaces:**
- Produces:
  - `object ImageFormat { const val PNG = "png"; const val JPEG = "jpg"; fun contentType(extension: String): String?; fun extensionFor(contentType: String): String; fun isSupported(extension: String): Boolean }`. `contentType("png")` = `"image/png"`, `contentType("jpg")` = `"image/jpeg"`, anything else `null`. `extensionFor("image/jpeg")` = `"jpg"`, any other content type `"png"`.
  - `ImagePaths.key(ownerId: String, imageId: String, extension: String = ImageFormat.PNG): String`
  - `ImagePaths.url(ownerId: String, imageId: String, extension: String = ImageFormat.PNG): String`
  - `ImagePaths.keyOf(ownerId: String, imageUrl: String): String?`: accepts `.png` and `.jpg`, returns the key with the URL's own extension.
  - `ImagePaths.parseFile(file: String): Pair<String, String>?`: splits a route segment such as `abc.jpg` into `(imageId, extension)`; null unless the id is a UUID and the extension is supported.

- [ ] **Step 1: Write the failing tests** in `ImagePathsTest.kt`: `key` and `url` with `jpg` end in `.jpg`; `keyOf` of a `.jpg` url returns the `.jpg` key; `keyOf` of a `.png` url still returns the `.png` key; `keyOf` of `/users/me/avatar/../../etc.jpg` is null; `parseFile("00000000-0000-0000-0000-000000000001.jpg")` is `(id, "jpg")`; `parseFile("...001.gif")` is null; `parseFile("...001")` is null.
- [ ] **Step 2: Run them, expect FAIL** (`./gradlew :server:clubs:test --tests '*ImagePathsTest'`).
- [ ] **Step 3: Implement** `ImageFormat` and the extension-aware `ImagePaths` as in Interfaces. `keyOf` strips the matching suffix (`.png` or `.jpg`) and parses the UUID as today.
- [ ] **Step 4: Run them, expect PASS.** Run `./gradlew :server:clubs:test` too; existing tests must stay green.
- [ ] **Step 5: Commit** `feat: image paths carry their extension (png or jpg)`.

### Task 2: JPEG photos

**Files:**
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/util/LogoImage.kt`
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/PersonPhotoUseCases.kt` (`replacePhoto` only)
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/util/LogoImageTest.kt`, `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/PersonPhotoUseCasesTest.kt`

**Interfaces:**
- Produces: `LogoImage.toPhotoJpeg(bytes: ByteArray): ByteArray`: the same crop and downscale as `toPhotoPng`, drawn on a white `TYPE_INT_RGB` square, written with `ImageIO` JPEG writer at quality 0.85. Same validation (empty, over 5 MB, format).
- Consumes: Task 1's `ImageFormat.JPEG`, `ImageFormat.contentType`, `ImagePaths.key(…, extension)`.
- Changes: `replacePhoto` encodes with `toPhotoJpeg`, stores under `paths.key(ownerId, imageId, ImageFormat.JPEG)` with `ImageFormat.contentType(JPEG)`, and returns `paths.url(ownerId, imageId, ImageFormat.JPEG)`.

- [ ] **Step 1: Write the failing tests.** `LogoImageTest`: `toPhotoJpeg` output starts with JPEG magic bytes `0xFF 0xD8`; a 400×300 photo gives a 300×300 square; a transparent PNG's corner pixel is white (`0xFFFFFF`); a 200×200 source is not enlarged. `PersonPhotoUseCasesTest`: after uploading a player photo, the returned url ends in `.jpg`; after replacing a photo, the old `.jpg` key is deleted from the fake storage.
- [ ] **Step 2: Run them, expect FAIL.**
- [ ] **Step 3: Implement** `toPhotoJpeg` and the `replacePhoto` change. Keep `toPhotoPng` (tests and any other caller).
- [ ] **Step 4: Run, expect PASS** (`./gradlew :server:clubs:test`).
- [ ] **Step 5: Commit** `feat: store new player and profile photos as JPEG`.

### Task 3: Routes and get use cases read the extension

**Files:**
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/ClubLogoUseCases.kt`, `AgeGroupLogoUseCases.kt`, `OpponentLogoUseCases.kt`, `PersonPhotoUseCases.kt`, `PublicImageUseCases.kt` (get use cases only: add `extension: String = ImageFormat.PNG` and pass it to `url`/`key`)
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/PublicImageLinks.kt` (`isValidPhotoLink` takes `extension: String = ImageFormat.PNG`)
- Modify: `server/web/src/main/kotlin/com/sportssoftw/squadcall/presentation/routes/ImageRoutes.kt`, `server/web/src/main/kotlin/com/sportssoftw/squadcall/presentation/routes/PublicImageRoutes.kt`
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/PersonPhotoUseCasesTest.kt`, `PublicImageUseCasesTest` (existing file, if present; otherwise add to `PersonPhotoUseCasesTest`)

**Interfaces:**
- Consumes: Task 1's `ImagePaths.parseFile` and `ImageFormat`.
- Each `Get…UseCase.invoke` gets a trailing `extension: String = ImageFormat.PNG` and compares `url(ownerId, imageId, extension)` with the stored url. A mismatch is `NotFoundException`.
- Routes: replace `call.parameters["file"]?.removeSuffix(".png")` with `ImagePaths.parseFile(call.parameters["file"] ?: "")`; null → `NotFound`. Pass the extension to the use case. `respondImage(bytes, extension)` sets content type from `ImageFormat.contentType(extension)`. Public routes do the same, and `Cache-Control` stays as it is.
- Photo links: `GetPublicPlayerPhotoUseCase` gets the extension from the route; `isValidPhotoLink(playerId, imageId, extension, expires, sig)` signs the url with that extension.

- [ ] **Step 1: Write the failing tests.** `PersonPhotoUseCasesTest`: `GetUserAvatarUseCase` with `extension = "jpg"` returns the bytes when the stored url ends in `.jpg`; with `extension = "png"` on a `.jpg` photo it throws `NotFoundException`; the reverse case too. Public player photo: a signed link for a `.jpg` photo validates with `jpg`, and fails with `png`.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** the signature changes and route parsing. Default arguments keep every existing caller compiling.
- [ ] **Step 4: Run `./gradlew :server:clubs:test :server:coach:test`, expect PASS.** Add a route-level check only if an existing route test pattern exists; otherwise the use-case tests cover it.
- [ ] **Step 5: Commit** `feat: serve photos by their extension (png or jpg)`.

### Task 4: Export and import keep each image's type

**Files:**
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/AgeGroupExportUseCases.kt` (`image`)
- Modify: `server/core/src/main/kotlin/com/sportssoftw/squadcall/domain/usecase/AgeGroupImportUseCase.kt` (`putImage`)
- Test: `server/clubs/src/test/kotlin/com/sportssoftw/squadcall/domain/usecase/AgeGroupImportUseCaseTest.kt` (existing file, or the export test beside it)

**Interfaces:**
- `image(key: String)` labels the content type from the key's extension: `ImageFormat.contentType(extension) ?: "image/png"`.
- `putImage(paths, ownerId, image, previousUrl)` stores under `ImageFormat.extensionFor(image.contentType)`: `image/jpeg` → `jpg`, anything else → `png`. The returned url carries that extension.

- [ ] **Step 1: Write the failing tests.** Export of a player with a `.jpg` photo labels `image/jpeg`; a `.png` logo labels `image/png`. Import of a bundle with `image/jpeg` stores a `.jpg` key and returns a `.jpg` url; `image/png` stores `.png`.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** both mappings.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat: keep the photo type when copying an age group`.

### Task 5: Docs and final verification

**Files:**
- Modify: `TECHNICAL_DECISIONS.md` (§57 image storage: JPEG photos, extension in the address, existing PNGs kept; §94: photo cost change)
- Modify: `PROCESS_FLOWS.md` (any upload or image flow that says PNG for photos; grep `png` first)
- Modify: `REQUIREMENTS.md` only if a roadmap line mentions photo storage

- [ ] **Step 1: Update the docs** named above, same change.
- [ ] **Step 2: Run the full server suites** `./gradlew :server:clubs:test :server:coach:test :server:web:test` and confirm all pass.
- [ ] **Step 3: Check nothing still assumes `.png` for photos**: `grep -rn 'removeSuffix(".png")' server/*/src/main` must return nothing.
- [ ] **Step 4: Commit** `docs: photos are stored as JPEG (cost phase 2 images)`.
