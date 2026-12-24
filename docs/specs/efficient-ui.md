# Fixes and a more efficient UI

## Spec
Prototype: none. Magnus asked four independent reviewers to judge the whole app on 2026-12-24, read their combined
report and answered "do both parts as completely as you can" (the fixes, and the UI changes). Decision: ADR 0009.

Acceptance criteria:

Player
- [ ] The row under the controls is Speed, Bookmark, Sleep. Audio output is in More.
- [ ] Bookmark saves with one tap, changes nothing else on screen, and offers "Add note" in a toast. A note is kept however its sheet is closed.
- [ ] The chapter's name (with a small arrow) opens the chapters. Its length shows once, under the scrubber, with "left in book" between the two times.
- [ ] A move of a minute or more by scrubbing, a chapter or a bookmark shows a toast with Undo.
- [ ] Picking a chapter, a bookmark or Go back plays from there.
- [ ] Tapping the title opens the book's or podcast's page.
- [ ] The speed sheet holds Speed and Skip silence, and rows for Sound and Ambience that show what is on and open their own sheets.
- [ ] More holds Bookmarks, Up next, History, the episode's actions or Mark finished, Audio output and Edit.
- [ ] "Sleep timer at night" is in the sleep sheet.

Library and book page
- [ ] Continue shows only when the player holds something else, and starts with the time left.
- [ ] The dashed import tile shows only when nothing is left to listen to. The filter "All books" is now "Unfinished".
- [ ] A chapter on the book page says "Now playing" only while it plays. The chapters of a book in Drive only can be read, not tapped.
- [ ] Several files can be imported in one go, and a folder with several books becomes several books. The banner says which one is being copied.

Podcasts
- [ ] The tab starts with a half-heard episode (when the player holds something else) and the three newest new episodes of all podcasts, with See all.
- [ ] An episode stays new until it is played, marked, opened or 30 days old; "Mark all as seen" clears the rest. Opening the podcast alone clears nothing.
- [ ] The podcast page has the cover beside the name, one gear, and rows with Up next and play. The episode's sheet has what it is about and its download.
- [ ] "Download new episodes" never brings back a download the listener removed, and lets go of its own older ones.
- [ ] Mark as played has an Undo that also brings the place back.

You and Settings
- [ ] Google Drive shows on You only while it needs the listener. History shows three rows and See all, and a Go back that can't work says so.
- [ ] Settings: the update and its two choices together, covers per row as choices instead of sliders, no Android Auto row, and "Free up finished books".
- [ ] Hints wrap to two lines instead of being cut off, and choices stay readable with large text.

Playing
- [ ] A sleep timer that nothing has played under for 30 minutes is gone at the next play.
- [ ] A stream cut off by a lost network goes on by itself when the network is back, for up to 5 minutes, unless the listener paused.
- [ ] A book paused in its last 30 seconds is finished.
- [ ] After the sleep timer stops, Go back returns to where the listener last set or extended the timer.

Backup
- [ ] `library.json` holds the place, played state and bookmarks of episodes (ADR 0005) and the night timer's choices.
- [ ] A book's folder in Drive follows its title when that is edited.

Out of scope:
- Splitting the sleep timer out of `PlaybackEngine`: no visible gain, and a risk to the part that works best.
- A sleep button in the playback notification: how phones show it can't be checked from here.
- Anything on the standing no-list (AI, Wear OS, iOS, servers, other users).

Logic the prototype does not show:
- A folder is split into books by its subfolders. "CD1", "Disc 2", "Part three" and plain numbers belong to the folder above. Several large M4B files with different names are one book each; anything unclear stays one book.
- Automatic downloads the listener started, favourited, queued or has in the player are never removed.
- An app that only knows version 1 of `library.json` refuses to write over version 2 instead of losing data.
- "Free up finished books" checks every file against Drive's copy (MD5, size, not trashed) just before deleting it, one book at a time, exactly as the book page does. The loaded book is left alone.

## Plan
Files to touch: `player/`, `podcast/`, `drive/`, `importer/`, `data/` (database version 11), and the screens under `ui/`.

Reused from the app: `Toast`, `Sheet`, `ListRow`, `Segmented`, `EpisodeMatch`, `DriveSync.freeUp`, `CoverImage`.

New shared parts: `ContinueRow`, `ChoiceRow`, `EpisodeStateRows`, `FinishedRow`, `BookGrouping`, `ListeningRestore`.

Check per step:
1. Data and backup: `MigrationTest` (10 to 11), `ListeningRestoreTest`, `SnapshotPodcastsTest`, `DriveApiTest`.
2. Downloads and import: `AutoDownloadTest`, `BookGroupingTest`, `FeedParserTest`.
3. Playing: `PlaybackEngineTest`, `SessionRecorderTest`, `HistoryTest`.
4. Screens: rendered in light, dark and large text and looked at one by one.
5. Everything: `./gradlew ktlintCheck lintDebug testDebugUnitTest`.

Risks:
- Not testable here: a real phone, Bluetooth, Android Auto and a real Google Drive.
- The first start after the update changes the database. Covered by `MigrationTest` from version 1 up.
