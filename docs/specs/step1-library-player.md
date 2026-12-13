# Step 1: Library, import and player

## Spec
Prototype: `docs/prototype/index.html` (Library tab, book detail, player, speed, sleep timer, chapters, bookmarks sheets).

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] Empty library shows only the ghost tile "Import audiobook".
- [x] Import an `.m4b` file: files copied into app storage, title, author, cover and chapters read from tags.
- [x] Import a folder of MP3s: files sorted naturally (1, 2, 10), one chapter per file, total duration correct.
- [x] Metadata sheet proposes matches (Google Books, then iTunes, then Open Library); Magnus can pick one, edit fields, or keep tags.
- [x] Cover can be replaced with an image from the phone.
- [x] Library grid with Continue hero and filter (All, In progress, Not started, Finished, By author, By series).
- [x] Player: play/pause, back 15 s, forward 30 s, scrubber, chapter list, chapter-relative time.
- [x] Playback continues with the screen off; notification and lock-screen controls work; Bluetooth buttons work.
- [x] Position saved every 5 s and on pause; reopening the app resumes the same spot.
- [x] Speed 0.5–3.0, skip silence and voice boost remembered per book.
- [x] Smart rewind on resume per SPEC.md.
- [x] Sleep timer: minutes, end of chapter, 10 s fade, shake for +10 min.
- [x] Bookmarks with note; tap to jump.
- [x] Edit book (title, author, series, number, cover), mark finished, delete.
- [x] Dark and light theme follow the system, Refined Futurism tokens.

Out of scope:
- Drive (step 2), podcasts (step 3), Up next, stats, widget, Android Auto, auto-resume, update button (step 4).
- Silence-based splitting of a single long MP3 (comes with step 4 polish).

Logic the prototype does not show:
- Import copies files with a progress indicator; a cancelled or failed import leaves nothing behind.
- If the same file set is imported twice, offer to open the existing book.
- Metadata lookups time out after 5 s and fail quietly to the tag values.

## Plan
Files to touch (new project):
- Gradle setup: version catalog, `app` module, ktlint plugin, GitHub Actions workflow that builds the debug APK and runs the check on every push.
- `ui/theme/` tokens from `docs/prototype/kit/tokens.json` values (colours both themes, spacing, radii, type, motion).
- `data/` Room entities and DAOs for Book, BookFile, Chapter, Bookmark.
- `import/` M4B chapter reader (MP4 `chpl`/QuickTime chapter track via Media3 metadata), MP3 folder reader.
- `metadata/` Google Books, iTunes, Open Library clients.
- `player/` PlaybackService (MediaSessionService), SmartRewind, SleepTimer, PositionSaver.
- `ui/library/`, `ui/book/`, `ui/player/`, `ui/components/`.

Reused from the app: nothing yet; components go into COMPONENTS.md as they are made.

Check per step:
1. Project skeleton + theme + CI: APK builds in GitHub Actions.
2. Room + import (M4B and MP3): unit tests for natural sort and chapter mapping.
3. Library and book screens: screenshot from emulator in CI or from Magnus's phone.
4. Playback service + player screen: install APK, play a book with screen off.
5. Speed, smart rewind, sleep timer, bookmarks: unit tests for SmartRewind and SleepTimer.
6. Metadata lookup and edit sheet.

Risks:
- Cloud sessions cannot download the Android SDK, so every build is verified in GitHub Actions, not here.
- M4B chapter parsing differs between files; test with several real books from Magnus.
- Voice boost uses LoudnessEnhancer on the audio session; may behave differently across phones.
