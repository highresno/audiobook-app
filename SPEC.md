# Audiobook – spec

Status: frozen 2026-12-10. Approved prototype: `docs/prototype/index.html` (live: https://claude.ai/artifact/EXdX4grcr15uioGyW7rVk5). Changes after this point are deliberate and recorded in `docs/decisions/`.

## Goal
One calm, Apple-clean Android player for Magnus's own audiobooks and his podcasts. Books are imported once, backed up to Google Drive automatically, and can be freed from the phone and fetched back on demand. Success: he stops using other audiobook and podcast apps.

## User
Magnus only. One Google account. No server, no other accounts.

## Platform
- Android phone (minSdk 29, target latest). Portrait first.
- Android Auto and a home-screen widget.
- Distributed as a signed APK from GitHub Releases, with the standard update button (`app-updates`, adapted to Android).

## Screens and flows (match the prototype)
Three tabs: **Library**, **Podcasts**, **You**. A mini player sits above the tab bar whenever something is loaded. Tapping it opens the full player.

### First run
Welcome screen, then "Connect Google Drive" (or "Not now"). Empty library shows the ghost import tile only.

### Library
- "Continue" with the last book, only when the player holds something else, then a cover grid. Filter: Unfinished, In progress, Not started, Finished, By author, By series.
- + at the top imports. A dashed **ghost tile** "Import audiobook" shows only when nothing is left to listen to (ADR 0009).
- Import: system file picker for one or more files, or a folder with one or several books. The app copies the files into its own storage, reads tags and chapters, proposes metadata (Google Books, then iTunes, then Open Library), and Magnus confirms or edits title, author, series + number and cover. Cover can come from the search results, a web image search result or a local image.
- Upload to Drive starts after import (WorkManager, Wi-Fi only by default, resumable). Progress is shown on the tile.

### Book detail
Cover, title, author, series, progress, chapters, bookmarks. Actions: Play, Add to Up next, Edit, Free up space (only when the Drive copy is verified), Download (when freed), Mark finished, Delete.

### Player
Large cover, title (opens the book's or podcast's page), chapter name (opens Chapters), scrubber with chapter-relative time and what is left of the whole, round outline buttons for back 15 s / play-pause / forward 30 s. Secondary row: Speed, Bookmark (one tap; a note can be added from its toast), Sleep timer. More at the top right: Bookmarks, Up next, History (undo a mis-seek), the episode's actions or Mark finished, Audio output, Edit. A move of a minute or more can be undone from a toast (ADR 0009).
Speed sheet: 0.5–3.0 and skip silence, then Sound (voice boost, mono, even volume, EQ) and Ambience (ADR 0008), each in its own sheet.

### Sleep timer
Off, 5/10/15/30/45/60 min, End of chapter. Fades out the last 10 s. Shake the phone to add 10 min while it runs.
A timer left over from a stretch that ended more than 30 minutes ago is dropped at the next play.
Optional "Sleep timer at night" (in the sleep sheet): pressing play between two chosen hours starts the timer with the last length. Android Auto stops a running timer (ADR 0006).

### Podcasts
- At the top: a half-heard episode the player doesn't hold, and the three newest new episodes of all podcasts with See all. An episode is new until it is played, marked, opened or a month old; "Mark all as seen" clears them (ADR 0009).
- List of subscriptions in the listener's own order: long-press and drag to move one, new ones go last (ADR 0007). + at the top adds one; the dashed ghost row "Add podcast" shows only while there are none.
- Favourite episodes (heart in the episode sheet and the player's More). A Favourites row under Up next gathers them once there is one; each podcast page can filter All / Favourites (ADR 0007).
- Add: search (iTunes Search API) or paste an RSS link.
- Podcast detail: episodes, stream by default, manual download from the episode's sheet, which also says what it is about. Settings per podcast: custom name, custom image, speed, skip intro (s), skip outro (s), new-episode order, download new episodes (Wi-Fi, 3 unplayed; older automatic ones go, and one the listener removed stays away), notify about new episodes (ADR 0006).
- Feed chapters (`podcast:chapters`) show like a book's chapters; a feed transcript (`podcast:transcript`) opens from More and follows the audio (ADR 0006).
- Played downloads are removed after 1 day by default.
- Episodes can be added to Up next.

### Up next
One queue that mixes book chapters and episodes. Reorder, remove, play.

### You
Listening stats (this week, streak, totals) and history. Google Drive shows here only while it needs the listener. A gear top right opens Settings (ADR 0007, 0009): the update with its channel first, then skip intervals, smart rewind, theme, Drive (status, Back up now, Free up finished books, Wi-Fi only) and auto-resume Bluetooth devices.

### States
Every list has empty, loading and error states as in the prototype (for example "Drive not connected", "Upload failed – Retry").

## Playback rules
- Position saved every 5 s and on pause, per book and per episode.
- Stopped within 30 s of the end counts as finished (book) or played (episode).
- A stream that loses its network goes on by itself when it is back, for up to 5 minutes.
- Speed and every Sound choice are remembered per book and per podcast.
- Smart rewind on resume: 0 s under 1 min pause, 3 s under 5 min, 10 s under 1 h, 30 s otherwise.
- Skip intervals default back 15 s, forward 30 s, configurable.
- MP3 books without chapters: one chapter per file; if a single file, split by long silences. Chapter names editable.
- Bluetooth auto-resume only for devices Magnus has chosen (CompanionDeviceManager, so it works on Android 12+).
- Media3 `MediaSessionService` drives notification, lock screen, Bluetooth buttons, Android Auto and the widget.

## Data model (Room)
- `Book`: id, title, author, series, seriesIndex, coverPath, durationMs, positionMs, chapterIndex, speed, skipSilence, voiceBoost, status (notStarted / inProgress / finished), storage (local / uploading / backedUp / freed), driveFolderId, addedAt, lastPlayedAt.
- `BookFile`: bookId, index, localPath, driveFileId, md5, sizeBytes, durationMs.
- `Chapter`: bookId, index, title, startMs, endMs, fileIndex.
- `Podcast`: id, feedUrl, title, customTitle, imageUrl, customImagePath, speed, skipSilence, voiceBoost, introSkipS, outroSkipS.
- `Episode`: id, podcastId, guid, title, publishedAt, audioUrl, durationMs, positionMs, played, downloadPath, description.
- `Bookmark`: id, bookId or episodeId, positionMs, note, createdAt.
- `QueueItem`: order, bookId or episodeId.
- `ListenSession`: itemId, startedAt, endedAt, fromMs, toMs, awakeMs (feeds stats and history).
- `library.json` in the Drive folder: books (metadata, positions, bookmarks, custom names and covers), podcast subscriptions with custom names and images, the place, played state and bookmarks of their episodes (ADR 0005), settings. Written after changes, debounced.

## Tech stack
Kotlin, Jetpack Compose (Material 3 as base, styled with Refined Futurism tokens), Media3 ExoPlayer + MediaSessionService, Room, DataStore, WorkManager, Google Sign-In / Authorization API + Drive REST v3 (drive.file scope), OkHttp, Coil, kotlinx.serialization. No DI framework at start (manual container); add Hilt only if needed.

## Decisions
See `docs/decisions/` (0001–0009).

## Not in v1
AI summaries, Wear OS app, bookmark audio clips, multi-device sync, other users, Spotify/Audible import, podcast episodes in Drive, iOS.

## v2 list
Bookmark audio clips. Sync positions between devices. Wear OS controls. Car mode screen. Per-chapter speed.

## Build order
1. Library, import (M4B + MP3 folder), metadata confirm, player with chapters, sleep timer, position memory.
2. Google Drive: connect, upload at import, verify, free up space, download again, library.json backup and restore.
3. Podcasts: search, RSS, streaming, downloads, per-podcast settings.
4. Up next, stats and history, widget, Android Auto, Bluetooth auto-resume, update button.
