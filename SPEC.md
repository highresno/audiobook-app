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
- "Continue" hero with the current book, then a cover grid. Filter: All, In progress, Not started, Finished, By author, By series.
- Last tile in the grid is a dashed **ghost tile** "Import audiobook".
- Import: system file picker for an `.m4b` file or a folder of MP3s. The app copies the files into its own storage, reads tags and chapters, proposes metadata (Google Books, then iTunes, then Open Library), and Magnus confirms or edits title, author, series + number and cover. Cover can come from the search results, a web image search result or a local image.
- Upload to Drive starts after import (WorkManager, Wi-Fi only by default, resumable). Progress is shown on the tile.

### Book detail
Cover, title, author, series, progress, chapters, bookmarks. Actions: Play, Add to Up next, Edit, Free up space (only when the Drive copy is verified), Download (when freed), Mark finished, Delete.

### Player
Large cover, title, chapter name, scrubber with chapter-relative time, round outline buttons for back 15 s / play-pause / forward 30 s. Secondary row: Speed, Sleep timer, Chapters, Bookmark, More. Sheets: Speed (0.5–3.0, then Sound: skip silence, voice boost, mono, even volume, EQ, then Ambience (ADR 0008)), Sleep timer, Chapters, Bookmarks, Up next, History (undo a mis-seek).

### Sleep timer
Off, 5/10/15/30/45/60 min, End of chapter. Fades out the last 10 s. Shake the phone to add 10 min while it runs.
Optional "Sleep timer at night": pressing play between two chosen hours starts the timer with the last length. Android Auto stops a running timer (ADR 0006).

### Podcasts
- List of subscriptions in the listener's own order: long-press and drag to move one, new ones go last (ADR 0007). Last row is the dashed ghost row "Add podcast".
- Favourite episodes (heart in the episode sheet and the player's More). A Favourites row under Up next gathers them once there is one; each podcast page can filter All / Favourites (ADR 0007).
- Add: search (iTunes Search API) or paste an RSS link.
- Podcast detail: episodes, stream by default, manual download per episode. Settings per podcast: custom name, custom image, speed, skip intro (s), skip outro (s), new-episode order, download new episodes (Wi-Fi, 3 unplayed), notify about new episodes (ADR 0006).
- Feed chapters (`podcast:chapters`) show like a book's chapters; a feed transcript (`podcast:transcript`) opens from More and follows the audio (ADR 0006).
- Played downloads are removed after 1 day by default.
- Episodes can be added to Up next.

### Up next
One queue that mixes book chapters and episodes. Reorder, remove, play.

### You
Listening stats (this week, streak, totals), history, Drive status and "Back up now". A gear top right opens Settings (ADR 0007): the update row first, then skip intervals, smart rewind, auto-resume Bluetooth devices, Wi-Fi only uploads, theme and the update channel.

### States
Every list has empty, loading and error states as in the prototype (for example "Drive not connected", "Upload failed – Retry").

## Playback rules
- Position saved every 5 s and on pause, per book and per episode.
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
- `Episode`: id, podcastId, guid, title, publishedAt, audioUrl, durationMs, positionMs, played, downloadPath.
- `Bookmark`: id, bookId or episodeId, positionMs, note, createdAt.
- `QueueItem`: order, bookId or episodeId.
- `ListenSession`: itemId, startedAt, endedAt, fromMs, toMs (feeds stats and history).
- `library.json` in the Drive folder: books (metadata, positions, bookmarks, custom names and covers), podcast subscriptions with custom names and images, settings. Written after changes, debounced.

## Tech stack
Kotlin, Jetpack Compose (Material 3 as base, styled with Refined Futurism tokens), Media3 ExoPlayer + MediaSessionService, Room, DataStore, WorkManager, Google Sign-In / Authorization API + Drive REST v3 (drive.file scope), OkHttp, Coil, kotlinx.serialization. No DI framework at start (manual container); add Hilt only if needed.

## Decisions
See `docs/decisions/` (0001–0008).

## Not in v1
AI summaries, Wear OS app, bookmark audio clips, multi-device sync, other users, Spotify/Audible import, podcast episodes in Drive, iOS.

## v2 list
Bookmark audio clips. Sync positions between devices. Wear OS controls. Car mode screen. Per-chapter speed.

## Build order
1. Library, import (M4B + MP3 folder), metadata confirm, player with chapters, sleep timer, position memory.
2. Google Drive: connect, upload at import, verify, free up space, download again, library.json backup and restore.
3. Podcasts: search, RSS, streaming, downloads, per-podcast settings.
4. Up next, stats and history, widget, Android Auto, Bluetooth auto-resume, update button.
