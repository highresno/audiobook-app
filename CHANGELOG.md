# Changelog

Every change to the app, newest first. Each improvement round links its full audit report in `docs/audits/`.

## Round 1 — 2026-12-12

Audit: [docs/audits/round-01-2026-12-12.md](docs/audits/round-01-2026-12-12.md)

### Added
- Podcasts (build step 3, spec in [docs/specs/step3-podcasts.md](docs/specs/step3-podcasts.md)):
  - Find podcasts with search (Apple's podcast directory) or by pasting an RSS link (feed://, itpc:// and links without https:// work too). A link that isn't a feed, or a network problem, gets its own clear message.
  - The Podcasts tab lists the podcasts you follow with how many new episodes each has, and ends with a dashed "Add podcast" row.
  - Each podcast has its own page: cover, name, speed and skips, Settings and Edit, and the episode list with date, length or time left, Played, download state and a play button. New episodes have a small dot until you leave the page.
  - Episodes stream by default and play in the same player, mini player, lock screen and notification as books, and remember where you stopped. Long streams seek quickly, and tracker redirects from http to https work.
  - Download an episode by hand from its row or its sheet; it shows progress, resumes after a drop, and then plays from the phone. Remove the download to stream it again.
  - Per podcast: speed, skip silence and voice boost (remembered for the podcast), skip intro (15–60 s) and skip outro (30 or 60 s).
  - Rename a podcast and give it your own image from the phone, or go back to the feed's image.
  - Unsubscribe asks first and deletes downloaded episodes from the phone.
  - New episodes are fetched when you open the Podcasts tab (at most every 15 minutes), when you open a podcast, and every 6 hours in the background.
  - Followed podcasts, their names, images and settings are part of the Drive library backup and come back on a new phone. Episodes never go to Drive.
  - The player says "Podcast" for episodes, the sleep timer offers "End of episode", and More offers Mark as played and the download instead of chapters and bookmarks.

### Fixed
- A copy of a book in the Google Drive trash no longer counts as a backup. Before, "Free up space" could delete the only copy on the phone while Drive's copy sat in the trash (audit B1). Free up space now also checks that the file sizes match.
- Books now upload to Drive even when the phone is low on storage, so "Free up space" can actually help a full phone (B2). Downloads still wait for free space.
- If the library backup in Drive can't be read (damaged, or written by a newer app), connecting stops with a clear message instead of replacing it with this phone's library (B3).
- Listening again to a finished book marks it in progress again, and "Not finished" on a book that played to the end starts it over (B4). Play on the lock screen after the end of a multi-file book now starts the whole book over (B17).
- Tapping a chapter or bookmark of a book that is only in Drive no longer moves the position of the book that is loaded (B5).
- "All books" now shows every book, finished ones included (B6).
- When a file can't be played, the player and mini player say so instead of looking paused (B8).
- A failed upload now shows "Upload failed" with Retry on the book page and a small warning on its tile, instead of quietly looking like "On this phone only" (B9). It is also retried on the next app start.
- An expired Google token is refreshed once before the app asks you to reconnect Drive (B10).
- "End of chapter" on the sleep timer follows you when you skip or jump to another chapter, so it no longer stops at once without fading (B12).
- Fixing a typo in a bookmark note now always gets backed up (B13).
- Books with no author can be opened in "By author", listed as "Unknown author" (B15).
- A cover picked in the edit sheet is only saved when you tap Save (B16).
- The series number field no longer accepts values like 1.2.3 that were silently dropped.
- The library backup recreates the Lydbøker folder if it was deleted, instead of silently skipping.
- A book whose Drive copy is missing stops retrying a download that can never work.
- A restored book's cover can no longer be removed by start-up cleanup.

### Improved
- Importing no longer blocks the app. A quiet bar above the mini player shows progress with Cancel, and importing a book you already have says so.
- Connecting to Google Drive gives advice that fits what went wrong (cancelled, network, app setup, unreadable backup) instead of always blaming the internet.
- The chapter pill in the player shows the time in the chapter, as in the prototype: "Chapter · 12:03 / 41:10".
- Skip buttons and their screen reader labels follow the skip settings instead of fixed "-15"/"+30" text.
- "Back up now" shows "Backing up…" while it runs.
- The sleep timer's "Turn off" row shows how much time is left.
- Round actions on the book page (Edit, Free up, Finished) have a visible outline like the player's buttons, and the duplicate Edit in the More sheet is gone.
- A book that no longer exists shows "This book is no longer in your library" with Back, instead of a blank page.
- Touch targets are 48 dp, the Android accessibility size.
- Online matches show the publication year when known.
- "1 minute" and "Restored 1 book" read correctly (plurals).
- The Delete dialog says honestly what happens to the audio in Google Drive.
- The Library no longer re-reads the database twice a second while playing.

### Under the hood
- Drive's JSON parsing lives in `DriveFiles` with unit tests, including the trashed flag.
- `library.json` has a version check (`LibrarySnapshotJson.VERSION`).
- `insertBook` no longer uses REPLACE, which would have wiped a book's files and bookmarks through the cascade.
- GLOSSARY.md and COMPONENTS.md are up to date with the code.

### Not done yet (from the audit)
- Reading real durations from the player to correct drift in some MP3 files (B7).
- Running imports in a background worker so they survive the app being closed (B11).
- Committed Room schemas and a migration test.
- Chapter renaming, web image search for covers, "Delete everywhere".

## 2026-12-12
- The app now updates itself to every new build: CI publishes a signed APK as a GitHub release on each push, and the app checks, downloads and installs it when nothing is playing. You tab has an update row and an Experimental builds switch.
- The signing password ignores stray spaces and line breaks.

## Step 2 — Google Drive (2026-12-10)
- Every imported book is uploaded to the Lydbøker folder in Google Drive, resuming interrupted uploads and checking each file's MD5.
- "Free up space" removes a backed-up book's audio from the phone; "Download" brings it back.
- `library.json` (positions, bookmarks, custom details) is backed up to Drive and restored when connecting on a new phone.
- Connecting to Drive finishes in the background.

## Step 1 — Library, import and player (2026-12-09 to 2026-12-10)
- Library tab with Continue card, cover grid and filters; Podcasts and You tabs.
- Import an M4B file or a folder of MP3s; chapters from M4B tags or one per MP3 file, in natural order.
- Title, author and cover suggestions from Google Books, Apple Books and Open Library.
- Player with chapters, speed, skip silence, voice boost, smart rewind, bookmarks and a sleep timer (minutes or end of chapter, fade out, shake for 10 more minutes).
- Lock screen, notification and headset controls skip back and forward.
- Spec, glossary, decision records and the approved prototype.
