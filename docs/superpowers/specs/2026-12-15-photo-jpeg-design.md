# New photos stored as JPEG (server cost, Phase 2 images leftover)

Approved approach: the developer, 2026-12-15.

## Why
People's photos are stored as 512 px PNGs, several times the size of a JPEG of the same picture. Every download of a photo costs bucket storage and server egress (images still pass through the server). Storing new photos as JPEG makes each one smaller from the day it ships, with no app release.

## Goals
- New **player photos** and **user profile photos** are saved as JPEG (quality 85, still a centred square of at most 512×512) under `{imageId}.jpg`, served as `image/jpeg`.
- Photos already uploaded stay PNG under `{imageId}.png` and keep working unchanged.
- Works for every installed app (coach, clubs, web) without a release: the apps use the address the server gives them.

## Non-goals
- No conversion of existing photos (the developer: leave them as PNG).
- Logos and crests (club, age group, opponent) stay PNG: they need transparency.
- No redirect to the bucket, no app-side resizing (a separate improvement, only if the bill shows memory peaks).

## Anti-goals
- An old `.png` photo that stops loading, or a file left behind in the bucket because deletion didn't recognise `.jpg`.
- A JPEG served as `image/png` (or the other way round).

## Approaches
1. **Server encodes JPEG, `.jpg` address** (picked): only the server changes; the format shows in the path, so routes, deletion and copies can tell them apart.
2. App shrinks and encodes before upload (rejected): needs a release on every platform, old apps still send originals, and the server must still check and crop.
3. JPEG bytes under the old `.png` path (rejected): no route change, but every name and content type would lie.

## Design
- **Encoding** (`LogoImage`): a photo is cropped and downscaled as today, drawn on a **white** background (JPEG has no transparency), and written as JPEG at quality 85.
- **Paths** (`ImagePaths`): `key`/`url` take the extension (`png` default, `jpg` for new photos); `keyOf` recognises both `.png` and `.jpg` and keeps the extension, so deletion (account, age group, photo replace/remove) and export find either file.
- **Routes** (`ImageRoutes`, `PublicImageRoutes`): the `{file}` segment is split into image id and extension; only `png` or `jpg` is accepted (anything else 404 as today). The get use cases compare the stored URL with the one for that id **and** extension, and the response's content type follows the extension.
- **Signed photo links for pushes** (`PublicImageLinks`): work with either extension (the signature already covers the full photo URL).
- **Clubs ↔ coach copy**: export labels each image with its real type (from the key's extension); import stores it under the extension of its content type (`image/jpeg` → `.jpg`, anything else `.png`), so a JPEG copied across stays a JPEG.
- **Clubs impact**: all of this is shared server code; the clubs server stores new photos as JPEG too. No API shape or schema change (`photo_url`/`avatar_url` are already free text).

## Left to the builder
- Exact helper names and how the extension is carried (a parameter, a small value type).
- Tests: JPEG output (format, size, white background on a transparent source), `keyOf` for both endings, routes serving each with the right content type, a `.png` request for a `.jpg` photo (and vice versa) is 404, export/import keeping the type.
- Docs: TECHNICAL_DECISIONS §57 (image storage) and §94 (cost), PROCESS_FLOWS where the upload flow names PNG.
