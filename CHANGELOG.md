# Changelog

Every change to the app, newest first. Each improvement round links its full audit report in `docs/audits/`.

## Fixes and a more efficient UI — 2026-12-24

From a review of the whole app by four independent agents. Plan: [docs/specs/efficient-ui.md](docs/specs/efficient-ui.md), decisions: [ADR 0009](docs/decisions/0009-efficient-ui.md) and [ADR 0005](docs/decisions/0005-episode-state-in-backup.md), now accepted.

### Added
- **New episodes** from all your podcasts at the top of the Podcasts tab, and a half-heard episode to continue.
- **What an episode is about**, in its sheet.
- **Undo after a big jump** in the player, and on Mark as played (which also brings your place back).
- **Podcast listening in the Drive backup:** where you were in each episode, what you have played, and your episode bookmarks come back on a new phone (`library.json` version 2). Tested by `ListeningRestoreTest` and `SnapshotPodcastsTest`.
- **Import several books at once:** choose several files, or a folder with several books in it. Tested by `BookGroupingTest`.
- **Free up finished books** in one go (Settings → Google Drive). Each copy in Drive is still checked before anything leaves the phone.
- **Mark finished** in the player's More, and tapping the title opens the book's or podcast's page.

### Changed
- **Player:** Speed, Bookmark and Sleep under the controls; audio output is in More. A bookmark is one tap, with Add note in its toast. The time left in the book sits under the scrubber.
- **Speed sheet:** speed and skip silence first; Sound and Ambience have their own sheets.
- **Podcast page:** smaller header, quieter rows, and download in the episode's sheet. New episodes stay marked until you play or open them, or tap Mark all as seen.
- **Library:** Continue hides when the mini player already has the book, and the import tile shows only when nothing is left to listen to. "All books" is called Unfinished.
- **You and Settings:** Drive shows on You only when it needs you, the night timer moved to the sleep sheet, the update choices sit with the update, and covers per row are choices instead of sliders.
- Tapping the tab you are on scrolls to the top, and a book's page is still open when you come back to the Library.
- Hints wrap to two lines instead of being cut off.

### Fixed
- A sleep timer from last night no longer stops the book the next day. Tested by `PlaybackEngineTest`.
- Go back after the sleep timer returns to where you were last awake, not to where you pressed play. Tested by `HistoryTest` and `SessionRecorderTest`.
- A podcast that streams goes on by itself after a tunnel or a lift.
- A book stopped in its last seconds is finished. Tested by `PlaybackEngineTest`.
- Automatic downloads no longer pile up, and one you removed stays away. Tested by `AutoDownloadTest`.
- A bookmark's note is kept when you swipe its sheet away.
- Go back to a book that is only in Google Drive now says why it can't.
- A chapter no longer says "Now playing" while the book is paused or not loaded.
- The night timer's hours are backed up, a new-episode notification opens its podcast, and a book's folder in Drive follows its new title. Tested by `DriveApiTest`.
- Podcasts are checked again on the next visit when the phone was offline last time.

## Favourites, podcast order and a faster way to Settings — 2026-12-16

Grilled with Magnus. Plan: [docs/specs/favourites-and-podcast-order.md](docs/specs/favourites-and-podcast-order.md), decision: [ADR 0007](docs/decisions/0007-favourites-and-podcast-order.md).

### Added
- **Favourite episodes:** a heart in the episode sheet and the player's More, with Undo. Hearted rows show a small heart, each podcast page can filter All / Favourites, and a Favourites row on Podcasts gathers them all, newest first. Backed up to Drive and brought back after a restore. Tested by `FavouriteRestoreTest`, `SnapshotPodcastsTest` and `MigrationTest`.
- **Your own podcast order:** long-press a podcast on the Podcasts tab and drag it, in the list and the grid. TalkBack gets Move earlier and Move later. Backed up to Drive.

### Changed
- **Settings** opens from a gear top right on You; the row at the bottom is gone.
- **The app update** is the first row in Settings. The update switches stay under Updates.

## Stronger background tone — 2026-12-16

### Changed
- **Background tone** steps are much bigger: light mode goes down to a clear grey and dark mode up to a charcoal grey. Light can't get much whiter and dark can't get much blacker, so those sides change less. Tested by `BackgroundToneTest`.

## Background tone — 2026-12-16

Plan: [docs/specs/background-tone.md](docs/specs/background-tone.md).

### Added
- **Background tone** (Settings → Appearance): a 0–10 slider that makes the background and surfaces a little darker or lighter, with 5 as before. Light and dark keep their own step, and the player's cover glow and wash follow it. Backed up to Drive. Tested by `BackgroundToneTest`.

## More podcast feeds and covers — 2026-12-16

From the research doc "Podkastfeeder og cover: hva appen må tåle" (points 1–5, no spec change).

### Added
- **Covers from more places:** a show's or episode's picture is now also read from `podcast:image` (square, widest first, not banners or social cards), `podcast:images`, `media:thumbnail`, `media:content` and Atom's logo and icon. The iTunes image still wins when a feed has one. Tested by `FeedImagesTest` and `FeedParserTest`.
- **A cover even when the feed has none:** a pasted feed without a show image borrows its newest episode's picture, or else the same podcast's artwork from Apple's catalogue (matched by feed address, or by title and publisher). Tested by `PodcastSearchTest`.
- **Atom feeds** can be followed: entries with an enclosure link become episodes.
- **Media RSS episodes:** an episode whose only sound is a `media:content` now plays.

## Listening extras — 2026-12-16

Chosen by Magnus from the research on other audiobook, podcast and music apps. Plan: [docs/specs/listening-extras.md](docs/specs/listening-extras.md), decision: [ADR 0006](docs/decisions/0006-listening-extras.md).

### Added
- **Sleep timer at night** (Settings → Playback, off by default): pressing play between 22:00 and 06:00 starts the sleep timer by itself, with the length you picked last in the sleep sheet (30 minutes if you never picked one). The hours can be changed (from 21:00–00:00, until 05:00–08:00). Turning the timer off keeps it off until you next press play. Tested by `NightSleepTest`.
- When Android Auto connects, a running sleep timer stops, and the night timer never starts in the car.
- **Download new episodes** (each podcast's settings, off by default): keeps the next 3 unplayed episodes on the phone, over Wi-Fi only. Newest first, or the next three in order for a podcast heard oldest first. It runs when you turn it on and after every feed check. Tested by `AutoDownloadTest`.
- **Notify about new episodes** (each podcast's settings, off by default): one notification per podcast when its feed has new episodes. Tapping it opens the app.
- **Feed chapters:** episodes whose feed has Podcasting 2.0 chapters (`podcast:chapters`) get chapters like a book: the chapter pill, the chapter list with each chapter's picture, and "End of chapter" in the sleep timer. They are fetched when the episode starts and kept on the phone.
- **Transcript** (More, for episodes whose feed has one): the publisher's transcript. WebVTT, SRT and Podcast Index JSON follow the audio: the line playing now is highlighted and kept in view, and tapping a line jumps there. HTML and plain text are shown as text. Nothing is transcribed on the phone. Tested by `TranscriptTest` and `PodcastingTwoTest`.
- **Sound** part in the speed sheet: Skip silence and Voice boost moved under it, joined by **Mono** (both sides in each ear), **Even volume** (lifts quiet voices, tames loud parts) and **EQ** (Off, Clarity, Less boom). All are remembered per book and per podcast and travel in the Drive backup (database version 8). Tested by `SoundProfileTest`.

### Changed
- "Remove played downloads" now starts at 1 day instead of Never, so played episodes no longer pile up on the phone. A choice you already made stays.
- The player library Media3 moved from 1.8 to 1.11. All playback still runs through the app's media service, which keeps it inside Android 17's new rules for background audio.
- A download you start yourself now goes ahead even when an automatic one for the same episode is waiting for Wi-Fi.
- Every feed is read in full once after this update, so older episodes also get their chapters and transcript.
- New-episode notifications only mention episodes published in the last week.
- On a podcast with feed chapters, the sleep timer's "End of chapter" on the last chapter stops at the end of the episode.

## Magnus's requests — 2026-12-16

### Added
- A podcast's page can search its episodes: tap the magnifier next to "Episodes" and type part of a title. Back or Cancel shows all episodes again.
- Every podcast now shows a publisher under its name. When the feed names none, it says "Unknown publisher".
- Edit on a podcast page has a Publisher field, so you can name the publisher yourself. Leave it empty to use the feed's again. Your publisher travels in the Drive backup (database version 7).

## Magnus's requests — 2026-12-15

### Changed
- The player's cover no longer has a thin frame around it. It floats on a soft shadow tinted by its own colour.
- The player's light theme has a fresh pastel background instead of a blurred, greyish copy of the cover: pale tints of the cover's upper and lower colours fade into the background above the title. The dark theme keeps its blurred glow. Tested by `CoverAccentTest`.
- The play button, the scrubber's played part, the outlines of the skip buttons and the date or chapter pill take the cover's colour, so the whole player matches what plays.

### Added
- The player takes its accent colour from the cover: the scrubber, the speed and sleep controls and the player's sheets use the cover's main colour, made readable on light and dark backgrounds. Grey, black or white covers keep the usual blue. Tested by `CoverAccentTest`.
- Settings → Appearance has two sliders, "Books per row" and "Podcasts per row", from 1 to 4. 1 shows a list with small covers; 2 to 4 show a grid of covers. Books start at 2 (as before on a phone) and podcasts at 1 (the list as before). Both travel in the Drive backup.

### Changed
- The player's background glow fills the whole width and fades softly into the background above the title, like Apple Music. It used to be a blurred copy of the cover with hard edges that stopped halfway down the cover.
- Switching tabs fades the new tab in while it rises a little from below. It used to look like it grew out of the top-left corner: a tab that was still loading measured smaller for a moment and the screen's size was animated. Screen changes no longer animate size at all.

### Fixed
- Connecting Google Drive tells a real "not now" apart from a Google screen that closes by itself. When Google's screen closes within 1.5 seconds, or Google sends back a reason, the app says the app's Google Cloud setup needs a look and shows Google's reason in small text below, instead of "Google Drive wasn’t connected. Try again when you’re ready." After a closed Google screen the app shows how long it was open next to Google's code, because Google answers INTERNAL_ERROR (8) both when you back out and when it refuses the app. A Drive API that is turned off in Google Cloud is also reported as a setup problem, not as a network problem.

## Round 20 — 2026-12-13

Audit: [docs/audits/round-20-2026-12-13.md](docs/audits/round-20-2026-12-13.md)

### Changed
- Updates install with one tap again, as agreed from the start. The app still checks and downloads in the background and then says "Version X is ready — Install". Round 17 had made updates install silently, so a broken build could reach the phone without anyone choosing it (B3). A new switch in You → Updates, "Install updates automatically" (off by default), turns the silent install back on. The release pipeline is unchanged.
- The player's header follows the prototype: close, the kind of item and More. The extra grab handle above it is gone (UX 1).
- Dragging the player down to close it only starts on the header or the cover, so moving the scrubber, using a sheet or the system back gesture can no longer close the player by accident (UX 3).
- Choices in Settings (theme, skip lengths) grow to fit their labels, and with large text they move under their label at full width, so no choice is cut off (UX 6).
- More sizes and colours come from theme tokens: hairline borders, the segmented control's inset and gap, small icon buttons (now the same 20 dp as other row icons), the Up next and podcast search covers (one mini size), the podcast list cover, the episode row's touch targets and the generated cover's tint and text (UX 11, §6).

### Fixed
- Books marked "Backed up" are checked against Google Drive once a day. If their files were deleted or trashed in Drive and the phone still has them, they go back to "On this phone" and upload again. Freed-up books are never touched (B1). Tested by `DriveCopyCheckTest`.
- The library backup in Drive is checked again just before it is written. If another phone wrote it in between, the two are merged again instead of one overwriting the other (B2). Drive has no If-Match for files, so the check compares Drive's checksum.
- A small photo with a rotation tag is now always saved the right way up, even when the upright copy isn't smaller (B4). Photo rotation now uses the AndroidX ExifInterface, which reads more formats.
- Looking up a book's details or covers without a connection says "Can’t search right now. Check your connection and try again." instead of "No matches" (B5).
- Changing a podcast's speed or Skip silence applies at once while one of its episodes plays (B6).
- A book marked not finished no longer counts in "Finished this year" (B7). Tested by `StatsTest`.
- Android Auto never waits for the network while asking for a podcast cover; the cover is fetched in the background and shown next time (B8).
- Podcast pages redraw their episode list once a minute while playing, instead of every few seconds (B9).
- Saving your place can no longer write an older position over a newer one (B10), and a seek can't stay stuck after loading a new item (B11).
- An update waiting for Android's install answer goes back to "Install" after three minutes instead of staying on "Installing" (B14).
- Unsubscribing from a podcast also removes its feed cache tags and its saved Android Auto artwork (B16).
- The home-screen widget stops watching the player when the last widget is removed (B17).
- The backup's change fingerprint uses a full SHA-256 instead of a 32-bit hash, so two different states can't look the same (B19).
- Damaged settings storage no longer crashes the app; it starts from the defaults (B22).
- A picked "image" larger than 30 MB is refused instead of filling storage (B23).
- Covers restored from Drive are shrunk like imported ones (B24).

### Rejected
- Dropping the "Audiobook"/"Podcast" label from the player and showing only the chapter name in the chapter pill: the prototype has both, and it is the frozen spec.
- "Time left in book" under the scrubber: not in the prototype.
- Merging the library's two import entry points: both are in the prototype.

### Deferred
- Chapter tap ordering (B12), the Assistant search run twice (B13), the stable-channel downgrade path (B15), confirmBook (B18), download vs delete (B20) and the progress notification failure (B21).
- Tests for the Drive workers and `DriveSync.freeUp`, the Updater state machine and screenshot tests.
- The "Lydbøker" folder name in one constant, the glow fallback on Android 10 and 11, and the remaining raw widths (toast, sheets).

### Needs Magnus's decision
- Podcast listening state in the backup (ADR 0005, still proposed).
- Shipping the R8 build.
- "Also delete from Google Drive" when deleting a book.
- The type scale, a two-line player title and the SPEC's player row.
- Bluetooth auto-resume on Android 12, and the sleep fade (10 s now, or the whole last minute).

## Round 19 — 2026-12-13

Audit: [docs/audits/round-19-2026-12-13.md](docs/audits/round-19-2026-12-13.md)

### Fixed
- Hotfix: a library backup written by an older app version (without an install id) is now merged like another phone's backup instead of being replaced, so that phone's books are kept (B7). Tested by `LibraryMergeTest`.
- Hotfix: deleting a book or unfollowing a podcast while a backup runs can no longer lose the note that keeps it from coming back. The lists of deleted and carried-over items are changed under one lock and written to a temporary file first, so a crash never leaves half a file (B4). Tested by `RemovalsTest`.
- Back now closes the full player first, never a library search or author list hidden behind it (B1).
- Podcast and episode artwork shows in Android Auto's lists. The car only loads pictures the app hands it as files, so the feed's image is fetched once and kept on the phone (B2).
- A cover picked from the camera roll is saved the right way up, also when the photo is small (B3). Tested by `ImageShrinkTest`.
- Removing an item from Up next while it is reordered or while the next item starts can no longer bring it back (B5).
- Another app can no longer make playback start by pretending to be the Assistant: only a sender Android can vouch for starts sound; anyone else just opens the player with the match ready (B6).
- Listen again and Play from the start no longer play the old spot for a moment before jumping (B8).
- A file name inside an imported folder can no longer choose the copy's file ending; anything that isn't a known audio ending is saved as ".mp3" (B10). Tested by `ImportFilterTest`.
- The book page says "Will try again shortly" while a transfer waits after an error, and "Waiting for Wi-Fi" only when it really waits for a network (B11).
- Library backup in Drive now includes shake to extend, fade out and "Remove played downloads". Older backups without them keep the defaults (audit §4.4).
- Drive, metadata search, podcast search and update checks stop at once when you leave the screen, instead of finishing a network call nobody waits for (B13).
- A code comment about the fade length now says 10 seconds, as the app does (B12).

### Changed
- The book page shows at most one note under the storage line: a failed download, then "Checking Google Drive…", then why a book was kept. They no longer stack up (UX 5).
- TalkBack says "Loading" on the Play button while a stream connects, and reads the skip buttons once ("Skip back 15 seconds") instead of the label and then "-15" (UX 10, UX 11).
- Holding a row in Up next near the top or bottom of the list scrolls it, so a long queue can be reordered end to end (UX 12). Tested by `QueueOrderTest`.
- Fixed sizes now come from theme tokens: line widths, the sheet grab handle, the new-episode dot, the weekly chart and list heights in sheets. Every scrolling list in a sheet is now the same height (460 dp; chapters were 520, bookmarks 420) (UX 8).

### Rejected
- Showing only the chapter name in the player's chapter pill (UX 1): the prototype's pill shows the chapter with its time, and the prototype is the frozen spec.
- One section-heading style (UX 2): the book page's headings follow the prototype's group headings and the You tab's quiet labels follow its group labels. They are two different things in the prototype.
- Dropping an import entry point (UX 3): the header "+", the ghost tile and the empty-library button are all in the prototype.
- The 3 dp padding inside segmented controls stays: it is the kit's own segmented padding, not a spacing step.

### Deferred
- The last chapter dropped at import when its start is past the length the file reports (round 18 B9): keeping it would let a chapter jump seek past the end before the file is measured, which can end the book and mark it finished. A safe fix needs chapter marks kept aside until the real length is known.
- Lock screen and car timeline per file (B9), If-Match on the Drive library write (B14), tests for the workers and DriveSync, the narrator field, and the rest of the UI list (Continue book shown twice, podcast "1×", Play rules, mini player progress, undo toast for jumps).
- Up next holding chapters, and "All" hiding finished books, stay as before (frozen spec; finished books stay hidden as decided earlier).

### Needs Magnus's decision
- Podcast listening state in the backup (ADR 0005, still proposed).
- Shipping the R8 build (stays on the debug build type until you say yes).

## Round 18 — 2026-12-13

Audit: [docs/audits/round-18-2026-12-13.md](docs/audits/round-18-2026-12-13.md)

### Fixed
- Hotfix: a library backup in Google Drive that this phone can't read (damaged, or cut off) is never replaced any more. Before, the backup quietly overwrote it with only this phone's books, so another phone's books could be lost. Backups now pause and the Google Drive row says "Can’t read the library backup in Drive", in the calm warning colour; Retry, or the next change, tries again (B1, a regression from round 17). Tested by `LibraryMergeTest`.
- Hotfix: a book you delete or a podcast you unsubscribe from is remembered in `library.json` for 180 days, so merging with another phone's backup never brings it back, and a restore on a new phone skips it too. Importing the same book or following the podcast again clears the note. Older app versions ignore the list (B2). Tested by `LibraryMergeTest`.
- A single audio file whose name has no audio ending (some file pickers and cloud apps hand those over) is recognised from its first bytes or its file type, so an M4B, M4A, OGG, FLAC or WAV is no longer saved as ".mp3" and refused by the player (B4). Tested by `AudioTypeTest`.
- "Remove download" tapped just as an episode download starts now wins: the download stops instead of starting anyway, and a failed try can't bring a removed download back (B6).
- A book download from Drive stops once Drive is disconnected or the book was deleted while it waited, and a flaky network that keeps moving a few bytes gives up after 30 tries instead of retrying forever (B7).
- An MP4 or M4B whose first chapter list is damaged still gets its chapters from the second list (B8).
- After a playback error, an app update no longer waits for an item that can't play, and seeking can't get stuck (B12, B15).
- The sleep timer's minutes only count while sound plays, so a stream that buffers doesn't eat into the time you chose (B13).
- Connecting a car or earbuds on Android 16 can no longer start playback twice (B16).
- Podcast feeds with a default XML namespace now show their episodes, and text like `&amp;lt;` in a title is no longer decoded twice (B17). Tested in `FeedParserTest`.
- Following a podcast keeps the feed's cache tags from the preview, so the first refresh doesn't fetch the whole feed again (B18).
- Up next shows time left at each item's own speed, and shows no time for an episode whose length isn't known yet instead of "0 min" (B23).
- The sleep sheet's "Fade out" hint now says what the app does: it lowers the volume over the last 10 seconds, as SPEC.md says (B3, copy only).

### Changed
- In dark mode a switch that is on has a dark thumb on the light blue track, so it is easy to see (UX 1).
- The chosen segment in every segmented control (sleep minutes, theme and others) is a raised filled surface with a hairline, like the kit's segmented control, so it is clear in sunlight (UX 2).
- TalkBack reads the sleep timer choices as "5 minutes", "15 minutes" and so on instead of bare numbers (UX 3).

### Needs Magnus's decision
- Fade-out length (B3): SPEC.md says the last 10 seconds, the prototype's sheet says the last minute. Both are frozen, so the app keeps 10 seconds and the hint now says so. Pick one and the other gets updated.
- Player bottom row (UX 8): SPEC.md lists Speed, Sleep, Chapters, Bookmark and More; the app follows the prototype (Speed, Output, Sleep).

### Rejected
- Leaving the Continue book out of the grid (UX 5): the prototype's "All books" grid shows it too, so it stays.
- Book-wide time left in the player (UX 7): the prototype's player shows only the chapter's time left, and it is frozen. Worth adding to the prototype first if wanted.
- "All" filter renamed (UX 4): All hides finished books, as the prototype does.

### Deferred
- B9 (last chapter mark dropped at import): the fix touches how zero-length chapters and file lengths are handled, and needs a test on a real book first.
- B5, B10, B11, B14, B19–B22, UX 6 and UX 9–11.
- Still waiting as before: the R8 build, and ADR 0005 (episode state in the backup) stays Proposed.

## Round 17 — 2026-12-13

Audit: [docs/audits/round-17-2026-12-13.md](docs/audits/round-17-2026-12-13.md)

### Fixed
- A second phone (or a reinstall) can no longer wipe your library backup in Google Drive. Each install now signs `library.json` with its own install id, and when the file in Drive was written by another install, its books and podcasts that this phone doesn't have are kept in the new backup instead of dropped. This phone's own entries still win (B1). Tested by `LibraryMergeTest`.
- Updates can install without a tap after the first one: the app declares "update without asking" and tells Android no tap is needed. If Android still wants a tap, the "Update ready" notification works as before (B2).
- With "Experimental builds" off and no stable release published yet, Updates says "No stable build yet" instead of a false "Up to date" (B3).
- A book imported from a folder of MP3s is named after the album tag, then the folder, instead of the first track's title ("01 - Prologue") (B4). Tested in `ChapterPlanTest`.
- Podcast episodes are matched on refresh by their id or, when a feed changes ids, by their audio address, so a feed that rewrites its ids no longer doubles every episode. Episodes that left the feed and that you never touched (not played, downloaded, bookmarked or in Up next) are removed, so the list no longer grows forever (B5). Tested by `EpisodeMatchTest`.
- A first chapter mark a moment after the start (up to 1.5 s) no longer makes a tiny extra chapter (B6).
- The app no longer waits on the main thread for playback settings at start-up (B7).
- Disconnecting Drive while a book is downloading can no longer mark a book "backed up" whose files never arrived (B8).
- "Remove download" during the last step of an episode download can no longer leave an episode marked downloaded with no file (B9).
- Voice search from an unknown app finds the book but doesn't start playing it; the assistant and Android Auto still play at once (B10).
- A failed update check no longer forgets an update it already found (B11).
- The Speed sheet shows the current speed when it was changed from the car or the notification while the sheet was open (B13).
- Times like "1:05:09" are written the same way on every phone language (B15).
- Shaking to extend the sleep timer now gives a short buzz, so you know it worked (B16, U7).
- An import is only refused for lack of space when it really can't fit: the check now counts cache Android would clear.
- `MigrationTest` now also upgrades databases made by versions 4 and 5, the ones most phones have, not only version 1.

### Changed
- Tab screens (Library, Podcasts, You) have the prototype's 30 pt large titles (U1).
- The player's position line and the speed slider are the prototype's thin line with a small round thumb that grows while held, instead of Material's tall bar (U2). Built once as `ThinSlider`.
- The sleep sheet keeps the timer choices on top and puts "Shake" and "Fade out" under their own "While it runs" heading (U3).
- Confirm sheets (Delete book, Free up space, Disconnect, Unsubscribe) end in real buttons: a quiet Cancel and the action, outlined red when it deletes something, as in the prototype (U4).
- Speed presets follow the prototype: 0.8×, 1×, 1.2×, 1.5×, 1.75× and 2× (U9).
- The You tab shows a small dot when an update is waiting (U10).
- Cover sizes come from one `CoverSize` scale in the theme (U8).
- [ADR 0005](docs/decisions/0005-episode-state-in-backup.md) (still Proposed) now names the matching rule the refresh really uses.
- Removed an unused text.

### Rejected
- U5 (finished books in "All"): All hides finished books, as the prototype does since round 13.
- Moving "Shake" and "Fade out" to Settings (U3 as written): the prototype shows them in the sleep sheet, so they stay there, set apart.

### Deferred
- B12 (Ready rebuilt from the downloaded file after a restart), B14 (auto-resume on Android 12, against the frozen spec), U6, U11–U14.
- Tests for free-up end to end, connect and restore, the transfer workers and the updater.
- Needs Magnus's decision: ADR 0005, shipping the shrunk (R8) build, "Also delete from Google Drive", the type scale, the two-line player title, the SPEC's player bottom row.

## Round 16 — 2026-12-13

Audit: [docs/audits/round-16-2026-12-13.md](docs/audits/round-16-2026-12-13.md)

### Added
- Book details found online now also suggest the series and its number when the shop writes them in the title ("The Way of Kings: The Stormlight Archive, Book 1", "Leviathan Wakes (The Expanse, #1)", "Discworld Book 3 - Equal Rites"). The match shows the series under its title; picking it fills Title, Series and Number, which you can still change. The title keeps only the book's own name.
- The sleep timer sheet has the prototype's two switches: "Shake for 10 more minutes" and "Fade out". With shake off, a jog or a bumpy bus can no longer keep a book going; with fade off, the timer stops without lowering the volume (B13, U2).

### Fixed
- "Free up space" no longer loops forever when a book's file changed on the phone after it was backed up. The app now saves the file's new checksum before uploading it again, so the new copy really goes up, and says the change is on the phone, not in Drive (B1). Tested by the free-up rule tests.
- Only the app's own "Update ready" notification can start an update install. Before, any app could open the main screen with the install action and trigger an install and restart (B8).
- An update whose checksum GitHub doesn't list is refused instead of trusted (B8).
- Android Auto's lists refresh while the car screen is open: a new book, a finished one, a followed podcast or an Up next change shows at once instead of after reconnecting (B2).
- On Android 10-12, the system's "resume" media card shows the last book or episode instead of the first folder of the car menu (B3).
- A skip from the home-screen widget while the app was closed is saved before Android is told the tap is handled, so it can no longer be lost (B4).
- The first skip after the app was started by earbuds, the widget or the car uses your own skip lengths, and the notification shows them from the start, instead of the default 15/30 s (B5).
- Podcast feeds are only downloaded again when they changed: each refresh asks the host "changed since?" with the feed's ETag and date, and a "not changed" answer costs a few hundred bytes instead of 1-5 MB, four times a day per podcast (B6).
- An app update now also waits for a running episode download and for the library backup to Drive, not only for book transfers and imports (B7).
- The Wi-Fi wake lock is only held while streaming; books and downloaded episodes keep just the processor awake (B9).
- A Wi-Fi login page or a host's error page is never saved as an episode: a text or HTML answer fails the download (it retries) instead of leaving a file the player can't read (B10).
- The mini player's progress line can't draw past its end during a seek, and now uses the shared progress line (B11, U5).
- An import that can't fit on the phone says so before copying, instead of failing after minutes. A file the phone's file picker can't open gives a clear error instead of a crash path (B14).
- The memory of recent bookmark adds (used so a turned phone doesn't add a bookmark twice) is limited to the last 32 instead of growing for as long as the app runs.
- Lint `UseKtx` warnings fixed (preferences edits and image scaling use the AndroidX helpers).

### Changed
- [ADR 0005](docs/decisions/0005-episode-state-in-backup.md) (still Proposed): the round 16 audit found a hole in the plan. An older app ignores unknown keys when reading `library.json` but drops them when writing, so the episode state would be erased by the next backup from a phone that hasn't updated. The ADR now offers two fixes and recommends bumping the backup format version, so an older app refuses to overwrite the file instead of damaging it.

### Rejected
- B6's "background refresh on unmetered networks only": with "changed since?" a refresh of an unchanged feed is tiny, and new episodes should still arrive when you are out. Manual and background refresh keep working on mobile data.
- U3, U8, U10 and the remaining U1 toasts ("Rewound 12 s", "Skipped intro"): Undo toasts exist since round 11 for remove from Up next, delete bookmark and mark finished; more notes would add noise without a clear gain.

### Deferred
- B12 ("Mark not finished" on a book heard to the end still counts it in "finished this year"): the app can't yet tell that menu choice apart from Undo of "Mark finished", and Undo must never remove a real finish. Needs its own path from the menu.
- B15 (reconnecting Drive with another Google account), B16 (stream vs download seeking), B17 (measuring all file lengths at import).
- Splitting `PlaybackEngine` and `DriveSync` into smaller classes; worker, service and DAO tests.
- Needs Magnus's decision: ADR 0005 (episode state in the backup), the type scale, the two-line player title, the SPEC's player bottom row, auto-resume on Android 12, "Also delete from Google Drive", shipping the shrunk (R8) build.

## Round 15 — 2026-12-13

Audit: [docs/audits/round-15-2026-12-13.md](docs/audits/round-15-2026-12-13.md)

### Fixed
- A downloaded podcast episode is no longer thrown away at the very end when the server sent no length and no version for it. Before, the finished file was deleted, the download started again up to six times and then gave up (B1, a slip in round 14).
- When the app checks that an episode without a stated length really is complete, a server that ignores the request and sends the whole file again is recognised by its version, and the file isn't downloaded a second, third and fourth time (B2).
- The download loop now lives in `EpisodeFetch` and is tested against a fake podcast host: no length and no version, a server that ignores Range, 416 answers, and a body cut off half way that resumes on the next try.
- A sleep timer is no longer switched off without a word when you pick another book or episode. Minutes keep counting; "End of chapter" moves to the chapter (or episode) the new item starts in (B3).
- Changing "Wi-Fi only" no longer restarts uploads that had given up (for example because Google Drive was full); they still wait for Retry (B4).
- Covers found inside audio files or in an MP3 folder, and your own podcast images, are stored at up to 1024 px like picked covers, so backups stay small and fast (B5).
- Loading a book or episode, tapping a chapter or using History's Go back while paused keeps the place but no longer moves the item to the top of Continue or marks a new book as In progress. Only listening does (B6).
- Opening the player again while it is still sliding away after a drag no longer leaves it shifted down (B8).
- Resume when connected now waits for the chosen car or earbuds to become the audio output, not just any Bluetooth device that was already connected (B9).
- Episode links in a feed must be web addresses; a feed can no longer point the player at a file on the phone (B10).
- Skip lengths restored from a backup are moved to the nearest choice Settings offers, so a damaged backup can't set 0 or 9999 seconds (B11).
- A Drive download part that doesn't start where the file stopped is no longer spliced in; the next try starts clean (B12).
- MP3 chapter marks are found in more files: a 2.4 tag frame written with a plain size (older iTunes) no longer stops the reader before the chapters (B13).
- Starting an import can no longer crash the app when Android refuses to keep it in the foreground (Android 15's daily limit); the import simply runs without the keep-alive (B14).
- An update is never downloaded twice at the same time by the hourly check and a tap (B15).

### Changed
- Play on the Library's Continue card now opens the player, as Play on the book page and in the prototype does. Pausing it there stays on the Library.
- The full player has a small grab handle at the top, so it is clear it can be dragged down to close.
- The sleep timer sheet is about half as tall: the minutes are one row of choices (5 · 10 · 15 · 30 · 45 · 60) instead of six rows.
- The speed presets are a segmented row: the chosen one is filled and TalkBack reads it as selected, not shown by colour alone.
- The You tab has one way into Settings, the Settings row, as the prototype's You header has no buttons. The Library keeps both its + and the dashed Import tile, as the prototype has both.
- Library and Podcasts show quiet cover-shaped placeholders if their list takes more than a moment to load, instead of a blank screen.

### Rejected
- A progress bar on the book page (again): the prototype shows progress in the Play button.
- Moving Download and Up next off the episode rows: the frozen prototype has them in each row (they were made quieter in round 11).
- Wi-Fi only for episode downloads: rejected in rounds 9 and 11, still rejected.

### Deferred
- B7, episode listening state and episode bookmarks in the Drive backup: written up as a proposal in [docs/decisions/0005-episode-state-in-backup.md](docs/decisions/0005-episode-state-in-backup.md). It touches ADR 0003, so it needs Magnus's yes first.
- B16, not creating the player at every app start: small gain, touches start-up order; later.
- Needs Magnus's decision (frozen spec or prototype): a larger type scale (body 16 sp, titles 28–30 sp), a two-line player title, the SPEC's description of the player's bottom row, auto-resume on Android 12, also deleting a book's Drive copy, shipping the shrunk (R8) build.

## Round 14 — 2026-12-13

Audit: [docs/audits/round-14-2026-12-13.md](docs/audits/round-14-2026-12-13.md)

### Changed
- Settings have their own page. The You tab now holds your stats, History and the Google Drive status (with any problem and Retry), and a gear in its header, or the Settings row under Drive, opens Settings: Playback, Appearance, Google Drive, Podcasts, Devices (resume when connected), Updates and About. "Resume when connected" is now the Devices group (§5.3).
- The full player can be dragged down to close, as on iOS: it follows the finger, closes past a quarter of the screen or on a quick flick, and otherwise springs back. The chevron still closes it (§5.2).
- Going into a book or podcast and back returns to the same place in the Library or Podcasts list, and switching tabs keeps each tab where it was, instead of jumping to the top (M4).
- Android Auto shows Books and Podcasts as a grid of covers, and Continue and Up next as rows (§5.9).
- Undo and other notes at the bottom of the screen stay up longer for anyone who asked Android for more time to act (Accessibility > Time to take action) (§5.8).
- The week figures on the You tab say "Last 7 days", which is what they count (L10).
- Covers picked from the phone or the web are stored at up to 1024 px, so a 12 MP photo no longer makes the backup slow and large (L6).
- Android Auto, the app itself and the system's own media controls may still choose what plays; any other app connected to the player can only play, pause, seek and skip (L1).

### Fixed
- A paused podcast download continues only when the server still has the same file (same address, same ETag or date). Otherwise it starts again, so a resumed episode can no longer be stitched together from two different versions. A cut-off download without a stated length is now noticed, and "already complete" is accepted only when the size matches (M1).
- The daily "remove played downloads" never deletes the file of the episode loaded in the player, even a played one; such an episode switches to streaming from the same place (M2).
- A full Google Drive, or missing permission to it, now says so on the book page ("Google Drive is full") and on the You tab, with Retry, instead of failing silently or retrying for ever. Uploads that keep moving still give up after 30 runs (M3).
- A wrong length measurement of a book file (a bad tag, a half-downloaded file) no longer deletes chapters or moves bookmarks: a length that differs from the stored one by more than half or double is ignored (M5).
- A damaged settings file no longer brings deleted books back from Drive at the next connect (L3).
- Undoing an Up next removal when the item was deleted in the meantime no longer causes an error (L4).
- Cover downloads in Edit get 45 seconds on a slow network, and a failed one says "Couldn’t get that cover" (L5).
- The widget tries an offline podcast's cover again instead of staying blank until the cover changes (L7).
- "Checking for new episodes" shows only while a check really runs, instead of flashing on every podcast page (L9).
- The player and settings open with your saved skip lengths and theme, instead of showing the defaults for a moment (L11).
- Disconnecting Drive during a book download removes the half-downloaded files (L12).

### Added
- Tests for resuming a download safely, reading Drive's quota and permission errors, keeping the loaded episode's file, ignoring an unbelievable file length, which apps may choose what plays, and the Android Auto grid/list choice.
- The acceptance lists of the step 1–4 specs are ticked where the code does what they say. Two Android Auto items stay open: they need a phone or a car.

### Rejected
- Keeping two measurements before changing stored chapters (M5's second idea): the "believable length" check covers the real cases without a database change.

### Deferred
- M6, shipping the shrunk (R8) release build: needs Magnus's decision (test the minified APK manually first).
- L2, one queue entry per file of a multi-file book in Android Auto: needs a device or the Desktop Head Unit to check the fix.
- L8, auto-resume suppressed right after a car connects: unverified and depends on the car.
- Keeping the original chapter table so a wrong cut can be undone (M5) needs a database migration.
- Narrator field, pull-to-refresh, "Hide played", tests for DriveSync and the workers, cover size tokens and the Library's first-frame fade.
- Needs Magnus's yes: SPEC.md's player row (the app follows the prototype) and "Also delete from Google Drive" from round 13.

## Round 13 — 2026-12-13

Audit: [docs/audits/round-13-2026-12-12.md](docs/audits/round-13-2026-12-12.md)

### Changed
- All in the Library shows what's next, as the prototype does: finished books are under Finished (and still found by search). This reverses the choice made in round 1 and kept in later rounds; the frozen prototype is the spec here (U1).
- "Time left" means the same everywhere: the time that will really pass at the book's or podcast's speed. The Continue card, book tiles, the book page and episode rows now agree with the player (U2).
- Listen again on a finished book's page starts it from the beginning and opens the player, like Play does (U6).
- Notes at the bottom of the screen sit just above the import banner, mini player and tabs, however tall those are now, instead of at a fixed height that could float too high or cover the banner (U4).
- A long author or podcast name under the player's title ends with "…" instead of being cut mid-letter (U5).
- The app reads the Light/Dark choice before its first frame without holding up the phone: the window's own background shows for those few milliseconds instead (B10).
- Drive asks Google Play services for a sign-in token once every 40 minutes instead of before every request, which was more than 130 extra calls for a 1 GB upload (B9).

### Added
- MP3 books that carry their chapters in the file (ID3 chapter frames, common from audiobook shops and converters) keep those chapters and their names at import, instead of chapters found at long pauses. Versions 2.3 and 2.4 of the tag are read, with titles in any of its text encodings (§4.1). Spec: [docs/specs/id3-chapters-and-played-downloads.md](docs/specs/id3-chapters-and-played-downloads.md).
- "Remove played downloads" in a new Podcasts group on the You tab: Never (the default), 1 day or 7 days. Once a day, played episodes downloaded that long after their last listening lose the file and can still be streamed. The episode in the player keeps its file (§4.3).
- A thin ring turns around the play button, and the mini player's line moves, while a stream takes more than a moment to start, so a Pause button with no sound never looks broken (U3).
- A paused episode in the player can have its download removed; it then streams from the same place, so the player stays as it was (B5).

### Fixed
- A book download whose file doesn't match what was backed up no longer downloads again and again. The app first checks that Drive's copy is still the one backed up, and a full download that still doesn't match is tried once more, then stops with the usual "couldn't download" note (B1).
- Hidden files in an imported folder (Mac "._01.mp3" files, ".trashed-…" files, "__MACOSX" folders) and audio files too small to be real are skipped, so they no longer become empty chapters that stop the book (B2).
- An update never restarts the app while something plays or is about to, within 15 minutes of a pause (a phone call, a stop in the car), while Android Auto is connected, or while a book is uploading or downloading. Before, only playing, an import and a Drive connect counted (B3).
- "+30" in the last seconds stops a second before the end instead of finishing the book and starting the next item in Up next (B4).
- A book that couldn't be restored is no longer carried in the Drive backup twice, and is dropped once the same book is on the phone again (B6).
- Podcast feeds are read without their DOCTYPE, so a feed with its own entity list can't make the app expand text without end (B8).
- A change made just before the app was closed (a bookmark seconds before swiping it away) is backed up at the next start instead of waiting for another change (B12).
- An unused "backup needed" flag is gone (B11).

### Deferred
- B7, a signing-certificate check for Android Auto and the assistant: a wrong certificate list would silently break Android Auto, and it can't be tried without a car.
- Needs Magnus's decision: "Also delete from Google Drive" when deleting a book. ADR 0003 keeps the Drive copy on delete, so old audio stays in Lydbøker (§4.2). The earlier list (two-line player title and larger body text, a speaker icon for audio output, the empty library, Resume when connected on Android 12, one time readout in the player) still waits too.
- B13: committing the schemas for database versions 1–5 needs a build of each old version.
- Manual "Restore from Drive", the R8 release, UI tests, Android Auto grid style, the widget following the app's theme, and the U7–U14 ideas not listed above.

## Round 12 — 2026-12-12

Audit: [docs/audits/round-12-2026-12-12.md](docs/audits/round-12-2026-12-12.md)

### Added
- "By series" with no series yet says how to make one ("Add a series name in Edit to group books here") instead of showing an empty area (B7).
- Tests for the Google Drive client against a fake Drive server: a trashed or missing file is never a backup, a stale token is dropped and tried once more, refused access asks to reconnect, an upload continues after the bytes Drive already has, an expired upload session starts a new one, an upload that stops moving fails instead of looping, and a download continues where it stopped (or starts over when the server sends the whole file).
- The rule that guards against losing a book ("free up space only when Drive holds the same file") is now one small function with its own tests: a missing, trashed, different-size, unknown-size or different-checksum copy never allows a delete.
- Tests for how a library change schedules the Drive backup.
- CI builds the shrunk (R8) release on every push as a separate check, so its keep rules are proven before such a build is ever shipped. It publishes nothing, and a failure there never blocks the update. CI also lists the lint warnings, a count per check, so they can be worked down.

### Changed
- The You tab is grouped the way the prototype draws it: History, Google Drive, Playback, Resume when connected, Appearance and Updates each sit in their own rounded card under a quiet label, instead of one long list under bold headings.
- Icons use one size scale across the app (14, 16, 20 and 24 dp) instead of five slightly different sizes.
- Android asks to allow notifications when something first plays or a book is first imported, which is when they start to matter, instead of on the very first screen before anything is explained.
- Only the mini player and the full player now redraw as the position moves. The app frame, the book page and the podcast page used to redraw twice a second during playback, which cost battery (B3).
- History is worked out off the main thread, like the stats next to it, so the You tab and the player's History sheet stay smooth while something plays (B2).

### Fixed
- A library change no longer waits for hours behind a Drive backup that is retrying. A backup that is sleeping in its retry delay is replaced by a fresh one, a change made during a backup queues exactly one more after it, and retries wait a steady 2, 4, 6… minutes instead of doubling up to 5 hours (B1).
- Adding a bookmark to an episode that vanished while the sheet was open (an unsubscribe or a feed refresh) shows "Couldn't add the bookmark" instead of closing the app (B8).
- Finding chapters in an MP3 can no longer hang an import when the phone's decoder never reports the end of the file: it stops after a few seconds without progress and keeps what it measured, or splits evenly (B13).
- An episode is only treated as played when it was marked played. Before, a saved place near the length the feed or an earlier stream reported could restart it from the beginning (B5).
- Undo after "Mark finished" (and "Mark not finished") also takes the book back out of "Books finished this year" (B4).
- Undo after "Mark played" in the player works even after Up next has moved on to the next item (B9).
- Following a podcast that is already followed at another address (its old address before it moved, or http instead of https) opens the one you have instead of adding it twice (B14).
- The "Update ready" notification now shows on Android 10 to 12. It checked for a notification permission that only exists from Android 13, which older phones always report as missing.
- Lint warnings went from 83 to 1 (the reminder to target the newest Android). 31 icons and one text the app no longer uses are gone; two links use Android's own `toUri`; an always-true Android version check and an old resource folder are gone; the widget layout skips baseline work; the widget's Android 12-only attributes, the 24- and 32-bit audio constants, the exported playback service and plain http for podcasts are marked as deliberate, each with the reason next to it; and Android's own cloud backup is switched off explicitly for Android 12 and later, as it already was before (the library is backed up to Google Drive by the app itself). "A newer library version is available" warnings are turned off: upgrades are a step of their own.

### Rejected
- B6, the decimal comma in the series number: it already works (a typed "2,5" is turned into 2.5 as you type, since round 8); the audit read the pattern without the line above it.
- UX 1, one time readout in the player: the approved prototype shows the chapter time in the pill and the times under the scrubber, as the app does.
- Wi-Fi only for episode downloads (§4.6) and showing finished books under All (§4.11): rejected in earlier rounds, and still so.

### Deferred
- Needs Magnus's decision (they change the frozen spec or prototype): a larger two-line player title and a 15–16 sp body size (UX 2 and 6); a speaker icon instead of the cast icon for audio output (UX 3); the empty library (SPEC says the ghost tile only; the app also shows a short welcome and a button); Resume when connected on Android 12 (SPEC says 12+, the app needs 13); one time readout in the player.
- Shipping the shrunk release instead of the debug build: first the new R8 check has to pass for a while.
- B10 (smart rewind while a saved place is still waiting), B11 (a carried book written twice to library.json), B12 (old audio left in Drive), B15, B16, B17, and the UX ideas 4, 7, 8, 9, 11–15 (swipe gestures, chip-style speed and sleep choices, tile meta line, toast placement).
- Tests for the upload, download and backup workers with WorkManager's test builder, and Compose screenshot tests.

## Round 11 — 2026-12-12

Audit: [docs/audits/round-11-2026-12-12.md](docs/audits/round-11-2026-12-12.md)

### Added
- Short notes at the bottom of the screen after an action, as in the prototype, with Undo where it can be taken back: removing something from Up next, deleting a bookmark, and marking a book finished or an episode played (and back). A note made inside an open sheet shows in that sheet.
- A light tick under the thumb for play, pause, the skip buttons and adding a bookmark, so they can be felt with the eyes closed.
- The sleep timer sheet shows which minutes option is set, and has "10 more minutes" while a minutes timer runs (shaking the phone still works too).
- Opening a book or podcast page slides it in a little and fades it in; going back does the reverse; switching tabs cross-fades. Before, screens swapped instantly.
- Engine tests: a skip made before a book's file lengths are known never overwrites the saved place; a book deleted while it is loaded leaves the player; and letting go of an item waits for a load that is still running.

### Changed
- The library keeps its order while it is open. Before, the book playing jumped to the first tile every few seconds, so tiles could move under your finger. The newest order is used the next time the Library opens (B4).
- Messages that are not errors are no longer red: why a book was kept on the phone, "No connection" in the player, a failed download from Drive and a failed Drive connect now use calm colours. Red is kept for actions that destroy something and for broken files.
- An episode row's download and Up next icons are a step smaller and sit together with Play as one quiet group, so the title gets the room. All three keep their full touch area.
- Chapters, Bookmarks, Up next and Add podcast scroll only their own lists, not the whole sheet around them, so flinging and dragging behave as expected.
- File sizes are written the English way ("1.1 GB"), like every other number in the app, whatever language the phone uses.
- All internet calls share one connection pool. Podcast feeds are refreshed four at a time instead of one by one, each feed may take at most 45 seconds, and a feed fetch stops at once when the screen that asked for it goes away (B12, B13).
- Drive uploads and downloads record their progress once per percent instead of every 256 KB (B6).
- "Free up space" checks the book's files on the phone again, byte for byte, against the copy in Drive just before it deletes them, instead of trusting the checksum taken at upload (B14).

### Fixed
- Skipping or dragging the scrubber before a book's file lengths were measured could save the wrong place (often the start) over the real one. Skips now move from the saved place, the new place waits with it, and nothing is saved until it can be placed. A file that can never be measured gives up after a minute of listening instead of 15 seconds (B1).
- Deleting a book, freeing its space or unfollowing a podcast while it was just being loaded could leave a ghost in the mini player. Letting go of an item now waits for a load in progress, a book is marked freed before the player lets go of it, and an item deleted from anywhere leaves the player (B2).
- Play on earbuds, the widget, the lock screen or the car, and the mini player after a restart, continue the last thing you have not finished. Before, a finished book or played episode started over and lost its Finished mark (B3).
- Choosing Light or Dark no longer flashes the phone's own theme for a moment when the app opens (B7).
- The full player opens again after Android closed the app in the background, if it was open (B8).

### Rejected
- "Unfollow" instead of "Unsubscribe" (UX 13): the approved prototype and the glossary use "Unsubscribe".
- Wi-Fi only for episode downloads (B10): rejected in round 9, and still so. That switch is for Google Drive, and an episode download you just asked for shouldn't silently wait.
- Moving download and Up next out of the episode row (UX 2): the prototype has all three actions in the row; they are made quieter instead.

### Deferred
- B5, the import keep-alive as an expedited WorkManager job: the import service is only started from the file picker while the app is on screen, which Android allows. Not changed without a phone to test on.
- B9, checking the signing certificate of Android Auto and other trusted callers, not only their package names.
- B11, forgetting bookmark tokens after use (a few bytes per bookmark sheet).
- B15, Resume when connected needs Android 13 while SPEC says 12: the frozen SPEC needs Magnus's yes to change.
- Type scale (UX 3), player title on two lines (UX 8), output icon (UX 9), library sort options (UX 10), Up next placement (UX 14) and size tokens (UX 15): these change the frozen prototype or need Magnus's choice.
- A minified release build, Drive and worker tests with a fake server, a ViewModel layer, and the podcast additions in section 4.

## Round 10 — 2026-12-12

Audit: [docs/audits/round-10-2026-12-12.md](docs/audits/round-10-2026-12-12.md)

### Added
- Tests that play real audio through the real player engine (`PlaybackEngineTest`): a book loads at its saved place, resuming with the app closed loads the files at the saved place, a book is marked finished only when it plays to its end, Up next starts when a book ends, "End of chapter" stops and never starts Up next, and a book made of several files maps positions across them. Only the clock and the sound output are fake, so they run in moments on every build.
- The database's schema (version 6) is now kept in the repository (`app/schemas/`), and the build prints any new or changed schema, so it can be added next to the change that made it.

### Changed
- The player has the prototype's soft glow of the cover behind it (Android 12 and later; older phones keep the plain background).
- An episode in the player shows the day it came out under its title, as in the prototype.
- The player's More sheet has "Edit title and cover" for a book and "Edit name and image" for a podcast, as in the prototype.
- A podcast page doesn't fetch its whole feed again when it was checked less than 5 minutes ago.
- Smart rewind steps back before the sound starts, so the old spot is never heard for a moment first (B8).
- Deleting a book leaves its page first, so the delete can never pull you back from wherever you went next (B9, part).
- Updates the app finds on its own download on Wi-Fi only. The Google Drive "Wi-Fi only" switch no longer decides this; an update you ask for still downloads on any network (B15).
- Durations ("4h 12m") and automatic chapter names ("Chapter 3") come from the app's text resources, as the English-strings decision says (B11).
- The build check prints Kotlin compile errors in its problems step, so a failed build says why (B16).

### Fixed
- Play from the car, Resume when connected, the widget's skip buttons and the mini player after a restart continue the last thing that can play. Before, they did nothing when the last item was a book that is only in Google Drive (B1).
- The lock screen, notification and car get the book cover or podcast image through the app's cover link instead of a private file they can't open (B2).
- Adding a bookmark, deleting it and adding one at the same spot again makes a new bookmark. Before, the second one said "Bookmark added" but saved nothing (B3).
- A podcast refresh writes the whole feed in one go and leaves unchanged episodes alone, so open lists re-read once instead of once per episode (B4).
- The You tab works out its listening figures off the main thread, and only redraws when they change (B5).
- An episode is no longer cut off at the length its feed claims. Streams with added ads are often longer, and the outro skip and "Played" waited for the wrong end. The feed's figure is still shown until the player has measured the real length (B6).
- A book upload whose copy in Drive keeps coming out different is tried twice, then shows "Upload failed – Retry", instead of uploading the whole book again and again. The phone's own checksum is worked out again before it decides (B7).
- Restoring from Drive saves a book and its bookmarks together, so a crash in between can't lose the bookmarks (B10).
- An episode marked downloaded whose file is gone streams and offers Download again (B13).

### Rejected
- A progress bar on the book page (section 4.5): the prototype's book page shows progress in its main button ("Resume · 3h left"), and a second bar would add clutter.
- Skip silence and voice boost in the player's More sheet (section 4.6): they are in the Speed sheet already, next to speed, and a second copy would add clutter.

### Deferred
- B9, keeping the "Free up space" result when you leave the page while Drive is checked.
- B12, checking Android Auto's signing certificate as well as its package name.
- B14, renaming a book's Drive folder after its title is confirmed.
- B17, release notes that include pushes whose builds were cancelled.
- Android 12 support for Resume when connected, deleting a book's Drive folder from the app, hiding the per-file queue in Android Auto, and new-episode notifications.
- UI items U1 to U12 not listed above.

## Round 9 — 2026-12-12

Audit: [docs/audits/round-09-2026-12-12.md](docs/audits/round-09-2026-12-12.md)

### Added
- Search the web for a cover (spec: [docs/specs/covers-and-series.md](docs/specs/covers-and-series.md)). The Edit book sheet has Search the web and From phone under the cover, as in the prototype. Search the web looks in Google Books, Apple Books and Open Library for any words you type (it starts with the title and author) and shows the covers three to a row. A tap takes the cover only; Save keeps it.
- MP3 folders that come with their own cover image (cover.jpg, folder.jpg and the like) get that cover when the audio has no picture of its own.

### Changed
- "By series" shows each series under its own heading with its number of books, the books in order, and each book's number quietly in front of its title, as in the prototype. The count at the top counts series (U6).
- A book that lives only in Google Drive says "In Drive" with the Drive mark under its cover, and books that are downloading or uploading show how far along they are there too. TalkBack reads it as well (U2).
- The series number no longer sits in front of every book title in the other views, where "1  Title" read like a typo (U3).
- Editing a bookmark's note shows just that bookmark and its field, so the field is never pushed off-screen by a long list (U5).
- The Library tab stays selected while a book page is open (U7).
- The speed slider moves in steps of 0.05×, so TalkBack's volume keys land on real speeds; the steps are invisible (U9).

### Fixed
- Pause on a book's page pauses the book in place. Before, it kept playing and opened the full player (B1).
- A folder of long MP3 parts keeps one chapter per file, named after the files. Only a book in one file is split at its pauses, as the spec says. Before, every long part was split and the chapters read "Chapter 1, Chapter 2, Chapter 1…" (B2).
- Listening is saved while it happens. Before, a stretch was only written when it ended, so the app being killed or updating itself lost it from the stats and History (B3).
- Play from earbuds, the widget or the car with the app closed passes over a book that is only in Drive and continues the last thing that can play (B5).
- Up next can no longer replace something you picked in the moment after an item ended (B6).
- Turning the phone right after Add bookmark no longer adds the bookmark twice (B7).
- A chapter left with no length after the player measured its file is dropped, instead of showing as a 0:00 chapter (B8).
- "No connection" no longer sticks to a later error that has nothing to do with the network (B9).
- Importing a different book from a cloud drive or network share that reports no file sizes no longer says "Already in library" (B10).
- A car or earbuds without an address are unpaired again instead of being left half-added (B12).
- Finding chapters in a single-file book reads 24- and 32-bit audio correctly, and splits evenly for any format it can't read, instead of finding nonsense breaks (B13).
- Searching book details with an empty title no longer sends Google a broken query (B14).
- A damaged settings file starts over instead of crashing the app on every start (B15).
- A podcast that moved its feed (itunes:new-feed-url) is followed to its new address on the next refresh.

### Rejected
- B11, removing a downloaded episode while it plays: the podcast page already hides Remove download for the episode that is loaded, and the player's own sheet only shows "Downloaded".
- Episode downloads following "Upload on Wi-Fi only": that switch is about Google Drive, and an episode download is something you just asked for; making it wait silently for Wi-Fi would look broken. Streaming already uses mobile data.
- B16: the code (the ended item leaves Up next) is right; the Up next spec was updated to say so.

### Deferred
- Engine tests with a real ExoPlayer (media3-test-utils under Robolectric) and splitting `PlaybackEngine` into smaller parts. The new rules this round (session checkpoints, chapters that lose their length, Up next never replacing your pick, the next playable item on resume) sit in small tested pieces or behind one lock, but the engine as a whole still has no test.
- Committed Room schema files (B4): they can only be generated on a build machine. `MigrationTest` still checks every upgrade from version 1.
- Undo for one-tap actions (U4), a drag handle in Up next (U8), book time left in the player (U10), the episode date in the player's pill (U11), Edit in the player's More sheet (U12), moving the remaining raw sizes into theme tokens (U13), and Reset for chapter names (U14).

## Round 8 — 2026-12-12

Audit: [docs/audits/round-08-2026-12-12.md](docs/audits/round-08-2026-12-12.md)

### Added
- Chapters for MP3 books in one file (spec: [docs/specs/mp3-auto-chapters.md](docs/specs/mp3-auto-chapters.md)). When you import a long file without chapters, the app listens through it for the long pauses narrators leave between chapters and starts a chapter at each one, just before the voice comes back. Pauses between sentences never count, and no chapter is shorter than five minutes. If a file has no clear pauses, or can't be read, it is split into parts of about 30 minutes instead. The banner shows "Finding chapters" while this runs; chapters are named Chapter 1, 2… and can be renamed in the player.
- "Bookmark added" from the prototype: Add bookmark in the player's More sheet saves the bookmark at once and shows where it is (chapter and time), with an optional note. Skip keeps it without a note; Save note adds one.

### Fixed
- The lock screen, notification and car show progress through the whole book for books made of many MP3 files, and their scrubber moves through the whole book (B4, deferred twice before). Single-file books already showed the whole book. Chapter-by-chapter progress there was left out on purpose: Android only refreshes the shown length on a track change, so a per-chapter bar would be wrong until then.
- A book whose earlier files have no known length no longer starts at its very beginning, stops saving your place and then jumps mid-listening (B2). It starts at the first file of unknown length, the player measures the files one by one and places you within a second or so, and if a file can't be measured at all your place is saved normally after 15 seconds of listening. These automatic moves don't show up in History.
- A notification sound or the assistant during the sleep timer's last 10 seconds no longer cancels the timer, which let the book play all night (B3). Only pausing yourself ends it.
- Pausing now sends your place to the Google Drive backup a few minutes later, instead of up to half an hour later (B6).
- Closing the player can no longer get stuck after the playing book was deleted, freed or unfollowed: the next Play doesn't suddenly open the full player, and Back works again (B5).
- Changing speed from Android Auto or another controller is remembered for the book or podcast, like a change in the app (B7).
- Editing a book's title or cover updates the notification, lock screen, car and widget at once, without pausing (B8).
- "End of chapter" follows the chapter's corrected end when the player measures a file's real length (B9).
- "End of episode" on a stream that doesn't know its length yet now shows as set right away, and stops at the end once the length is known (B10). Before, the sheet closed and the timer looked off.
- Marking a book finished from its menu now counts in "books finished this year" (B12).
- A series number typed with a decimal comma ("2,5") is accepted (B13).
- Covers and podcast images sent to Google Drive carry their real type (PNG, WebP or JPEG) instead of always JPEG (B14).
- Episode bookmarks keep the time they were made (B15).
- The background backup never overwrites a library.json written by a newer version of the app (B16), just as connecting already refused to read one.
- Only Android Auto, the phone's system (lock screen, media controls, Bluetooth), the Google assistant and the app itself can browse your library or read covers (B17). Other installed apps can no longer list what you listen to. Playback controls are unchanged, so headsets and the lock screen work as before.
- An update that is ready no longer installs the moment you switch to another app (B18). It installs once the app has been away for five minutes, or on the hourly check as before, so copying a link from another app never restarts it.
- Cleaning up after an unfinished import only touches folders older than ten minutes, so an import that starts at the same moment can't lose its files (B19).

### Rejected
- B1, Up next losing the foreground service between two items: Media3 1.8 keeps the service in the foreground for ten minutes after playback stops (its "user engaged" timeout, checked in the library's source), so the few hundred milliseconds between one item ending and the next starting are safe. No change needed.

### Deferred
- B11: a listening stretch that is still open when Android kills the app is not saved. Low impact; it needs a provisional row written every few seconds.
- Chapter-by-chapter progress on the lock screen (see B4 above).
- ID3 chapter frames inside MP3 files, and finding chapters again for a book that is already imported.
- An R8 build, committed Room schemas, engine tests with a real ExoPlayer, web cover search and series grouping.

## Round 7 — 2026-12-12

Audit: [docs/audits/round-07-2026-12-12.md](docs/audits/round-07-2026-12-12.md)

### Added
- Bookmarks in podcast episodes (spec: [docs/specs/episode-bookmarks-and-order.md](docs/specs/episode-bookmarks-and-order.md)). While an episode plays, More has Add bookmark and Bookmarks, with the same notes, editing and tap-to-jump as in books. They go away with the episode when you unfollow the podcast, and like episodes they are never put in Google Drive.
- Episode order per podcast: Newest first or Oldest first, in the podcast's settings. Oldest first suits story podcasts you follow from the start. The choice is backed up to Google Drive with the podcast.

### Fixed
- Play from earbuds, the widget, the lock screen or the car after the app was closed resumes your book again (audit C1, critical). Since round 6 it started an empty player, marked the book or episode as finished and jumped to Up next. The engine now gives the player the files itself, only skips loading when the player really holds them, and never marks an item finished or starts Up next when nothing actually played to the end. Tests cover both rules.
- Saving the Edit book sheet can no longer crash the app (M3). A picked image is copied into the app the moment you pick it, because Android's permission to read it ends when the app is closed; Save waits while a cover is still being copied or downloaded, and if saving fails the sheet says so instead of closing. The Edit podcast sheet works the same way, and leftover preview images are cleaned up.
- Connecting Google Drive on a new phone no longer shows a book twice when you had already imported the same files again (M2). A book counts as on the phone by its id or by its audio's fingerprint, so the Drive copy isn't restored a second time.
- "Play Dune on Audiobook" from Assistant on the phone plays the best match and opens the player (M1). With no title it continues what you last listened to. Before, the app just opened.
- A book or episode that was in Up next while it played is taken out of Up next when it ends, instead of starting over from the beginning (M5).
- A failed upload now waits for Retry on the book page instead of being tried again on every app start (M6), so the tile no longer flips between "Upload failed" and "Uploading".
- The notification, lock screen and car show your own skip buttons (for example "15" back and "30" forward) instead of "previous/next track" icons, and they follow the lengths you pick on the You tab.
- The Library shows a calm note when Google Drive can't be reached: "Can't reach Google Drive. New books upload when you're back online." as in the design.
- A podcast page says "Checking for new episodes…" while its feed loads.
- The Continue card says "Now playing" while that book plays.
- Free up space tells a Drive error apart from having no internet (L5); in both cases nothing is deleted.
- The You tab's listening stats move on to a new day at midnight even when nothing was played (L7).
- Leaving the Podcasts tab while podcasts refresh no longer holds back the next refresh for 15 minutes (L3), and unfollowing a podcast during its refresh no longer logs a database error (L4).
- Picking a device for Resume when connected sets it up once, not twice (L10).
- On Android 15, a very long import stops its notification politely when Android's daily limit for background copying is reached, instead of the app being closed (L2).
- A compiler warning in the tab bar is gone (L11).

### Deferred
- Progress across the whole book on the lock screen, notification and car for books made of many MP3 files (M4). Doing it means either a custom timeline in the session player or joining the files into one media source; both change how positions are mapped everywhere and need a phone to test. The app's own player already shows the whole book.
- Engine-level tests with a real ExoPlayer under Robolectric (they need `media3-test-utils` and a fake store). The C1 decisions are now pure, tested functions instead.
- Locking down which apps may control playback or read covers (L8) and the install entry point (L9): low impact, and a wrong allow-list could break Android Auto or System UI without a way to test here.
- Silence splitting and ID3 chapters for single-file MP3 books, web cover search, series grouping, a one-tap Bookmark in the player (the prototype keeps it under More), an R8 build, committed Room schemas.

## Round 6 — 2026-12-12

Audit: [docs/audits/round-06-2026-12-12.md](docs/audits/round-06-2026-12-12.md)

### Added
- Android Auto (build step 4, last part; spec and how to switch it on in [docs/specs/step4-android-auto.md](docs/specs/step4-android-auto.md)). In the car the app has four tabs: Continue (what you were listening to), Up next, Books and Podcasts (each podcast opens its newest episodes). Rows show the cover, the author or podcast, and how far you are. Picking one plays it from its saved place with its own speed and skips, just like on the phone, and the car's buttons use your skip intervals. Voice search ("play Dune on Audiobook") finds books and episodes by title or author. Books that are only in Google Drive are left out in the car. Because the app comes from GitHub, Android Auto's "Unknown sources" developer setting must be on once.
- Search the library: the search button next to + on the Library tab finds books by title, author or series. It ignores capitals and accents, and every word you type must match, so "nesbo sno" finds "Snømannen" by Jo Nesbø. Back or Cancel closes it.
- An audio output button in the player, between speed and the sleep timer, as in the design: it opens Android's own picker for the phone, earbuds, car or speakers (Android 14 and later).

### Fixed
- The Drive backup no longer runs again and again while you listen (audit B1). Round 2 grouped positions into 30-minute steps, but the database reports every 5-second position save as a change even when the backed-up details are the same, so each save still started a backup. Equal reports are now ignored, and a test keeps it that way.
- An app update no longer gets stuck on "Downloading" when you leave the You tab or turn the phone (B2). The download now belongs to the app, not the screen; if it is stopped, nothing half-written is left and the update can be downloaded again.
- Importing a big book keeps going when you leave the app (B3). A quiet "Importing audiobook" notification with progress shows while it copies, which also stops Android from closing the app half-way.
- Sheets scroll, and the player's cover shrinks instead of pushing the controls off screen, so every button stays reachable with large text.
- The widget's skip buttons work when the app was closed (B6): they load what the widget shows, paused, and move it.
- The widget no longer cuts off its buttons at its smallest size (B7).
- Resume when connected no longer takes over when another app is already playing, or during a call (B8).
- An episode download that had finished but wasn't kept yet (the app stopped in between) now completes instead of failing (B9).
- Podcasts whose feed has no episode ids but adds changing tracking values to the audio links no longer show the same episodes as new on every refresh (B10).
- A wrong link that sends endless data can no longer fill the phone's memory: feeds, cover images and search answers have a size limit (B11).
- A background upload or backup that was running when you disconnected Google Drive can no longer connect it again (B12).
- Free up space now also refuses when Drive doesn't report the copy's size (B13); the MD5 check was already required.
- A transfer that Android doesn't allow to show its notification is now logged instead of failing silently (B14).
- Downloads from Drive and episode downloads show a download icon in their notification, not an upload icon (B15).
- A picked or found cover in the Edit book and Edit podcast sheets is kept when the phone turns (B16).
- Plain http is still allowed for podcast feeds, which often need it, but no longer for Google Drive, sign-in, GitHub updates or the book-details searches.
- File sizes use the phone's own units and language, and the speed sign is in the app's texts (decision 0004).
- TalkBack reads segmented choices (skip intervals, Search/RSS) as a choice, "selected, 2 of 3", instead of as tabs.

### Changed
- Removed an unused navigation library and three texts nothing showed.

### Deferred
- Android Auto has only been checked by CI, not in a car: the first drive is its real test.
- B4: an MP3 book whose earlier files have no readable length can still start at its first file until the player has measured them. Needs a phone to test the fix.
- B5: the lock screen and notification still show progress per file for MP3 books (a custom Media3 timeline, needs a phone).
- B14 in full: user-initiated data transfer jobs on Android 14+ for very large first uploads.
- Room schema files (they can only be generated on a build machine; MigrationTest covers the upgrade path), R8 release build in CI, engine/Drive integration tests, episode bookmarks, per-podcast episode order, web cover search, series headers, silence split.
- Not changed on purpose: Chapters and Bookmark stay under More in the player. The approved prototype has Speed, audio output and Sleep in that row, and it is calmer.
- Shake for 10 more minutes and the fade-out are always on (they already work); separate switches for them were left out to keep the sleep timer simple.

## Round 5 — 2026-12-12

Audit: [docs/audits/round-05-2026-12-12.md](docs/audits/round-05-2026-12-12.md)

### Added
- A home-screen widget, "Now playing" (build step 4, fourth part; spec in [docs/specs/step4-widget.md](docs/specs/step4-widget.md)). It shows the cover, title and author of what you're listening to (or listened to last), with skip back, play/pause, skip forward and the sleep timer. Play works even when the app is closed, the same way a headset's play button does. The skip labels follow your skip settings, the moon turns blue while a sleep timer runs, and tapping the moon opens the player with the sleep timer. It follows the phone's light or dark mode.
- Rename chapters: the Chapters sheet (from the book page or the player) has a Rename action. Tap a chapter, type its new name, Save. The player shows the new name at once, and it is part of the Drive backup.
- Remove a device from Resume when connected: "Remove a device" on the You tab lists your cars and earbuds; one tap forgets one, and Android's pairing with the app ends too.
- Disconnect Google Drive, on the You tab, after a short confirm. Nothing in Drive is deleted. Uploads and downloads stop until you connect again, and connecting again never brings back books you deleted meanwhile.

### Fixed
- MP3 books with a file whose length is still unknown no longer start at their last file or skip a file (audit B1). A position now stays in the first file whose length isn't known yet, until the player has measured it.
- Bookmarks and History entries keep pointing at the same moment when the player corrects a file's length (B2). Before, everything after that file was off by the difference.
- Connecting the car or earbuds no longer starts a finished book or played episode over and marks it unfinished (B3). Nothing resumes then.
- A broken answer from Google Books, Apple Books or Open Library can no longer crash the app while searching for a book's details, and the search no longer gets stuck on "Searching" (B4).
- A broken answer from GitHub can no longer crash the app at start while checking for an update (B5). Any background task that fails is now logged instead of closing the app.
- A podcast episode's length measured by the player is no longer replaced by the feed's rounded guess on the next refresh (B6).
- When an item ends, Up next skips a book that is only in Google Drive but keeps it queued, instead of quietly dropping it (B7).
- Pausing during the sleep timer's fade-out now ends the timer and brings the volume back, instead of playing quietly and stopping a few seconds later (B8).
- A "Mark finished" or a measured length is no longer undone for a moment by an older database row while the item is loaded (B9).
- Backing out of Google's sign-in screen now says it was cancelled, not that something went wrong (B10).
- A cover file that was deleted, or podcast art that won't load, now shows the calm generated cover instead of an empty box (B11).
- A skip interval or podcast skip that isn't one of the choices (for example from a backup) now shows the closest choice instead of the first (B13).
- A podcast page no longer flashes "No episodes" while it opens (B14).
- Large books on a slow connection no longer end up as "Upload failed" because Android paused the upload many times (B16). A run that moved bytes never counts as a failure; the same goes for downloads from Drive.
- Small buttons (Follow, Go back in History, the play button in episode rows) now take taps across a full 48 dp (B17).
- Back on the Podcasts or You tab now goes to the Library tab first, instead of closing the app (U14).
- The bookmark note field uses the app's field style and stays above the keyboard (U9).

### Deferred
- B12: a picked cover preview is still lost if the phone turns while the edit sheet is open.
- B15 and U6: the lock screen and notification still show progress per file for MP3 books and use track icons for skip. This needs a custom Media3 timeline and must be tried on a phone.
- B18 (historical only), B19 ("Also delete from Google Drive" when deleting a book).
- R8 release build, Android Auto, splitting a single MP3 by silence, episode bookmarks, web cover search, undo snackbars, the audio output picker, show notes, and the remaining hardcoded strings (U13).
- Not changed on purpose: the chapter pill stays its size (Compose already gives small targets a 48 dp touch area, and a taller pill would crowd the player).

## Round 4 — 2026-12-12

Audit: [docs/audits/round-04-2026-12-12.md](docs/audits/round-04-2026-12-12.md)

### Added
- Playback settings, theme and Resume when connected (build step 4, third part; spec in [docs/specs/step4-settings-bluetooth.md](docs/specs/step4-settings-bluetooth.md)):
  - The You tab has a Playback group: Skip back (10, 15 or 30 s), Skip forward (15, 30 or 60 s) and a Smart rewind switch. The player, the lock screen, the notification and Bluetooth buttons use the new intervals at once; with Smart rewind off, Play continues exactly where you stopped.
  - An Appearance group with Theme: System, Light or Dark. The status bar follows the chosen theme too.
  - Resume when connected (Android 13 and later): Add device opens Android's own device picker (no Bluetooth permission needed). With a device switched on, connecting your car or earbuds continues the last book or episode, but only once the sound actually goes to Bluetooth, never on the phone speaker, and only once if the device reconnects within a minute.
  - Skip intervals, smart rewind, theme and the Wi‑Fi rule are now part of the Drive backup and come back on a new phone's first connect.

### Fixed
- Books made of MP3 files no longer lose your place or drift out of their chapters (audit B1). The length of each file read at import can be wrong (VBR MP3s) or missing; the player now measures every file and corrects the book's timeline, chapter times and total length, and saves them. A file with no readable length at import is asked a second way, and a saved place that can't be placed yet waits for the player's measurement instead of falling back to the start.
- Reconnecting Google Drive after the sign-in expired no longer brings back books you deleted or podcasts you unfollowed meanwhile (B2). Restoring from Drive now happens only the first time this phone connects.
- Books that were still uploading on an old phone are no longer erased from the Drive backup when a new phone restores (B3). They are kept aside and written back into every backup.
- "Play now" in Up next only takes an item out when it actually starts. A book that is in Google Drive only stays queued, with a note to download it first (B4).
- Seeks from the lock screen, notification and Bluetooth now behave like seeks in the app: they cancel smart rewind and move an "End of chapter" timer with you (B5).
- Skipping while an episode plays near its end no longer marks it played at once, and skips no longer cause extra saves: a seek's short wait for audio is no longer treated as a pause (B6). The play button also stops flickering during seeks.
- The app no longer starts streaming the last episode every time it opens (B7). The mini player shows it; nothing is read until you press Play.
- The Edit book sheet scrolls and makes room for the keyboard, so Save is always reachable (B8).
- A book download waiting for Wi‑Fi now says "Waiting for Wi‑Fi" and offers "Use mobile data" for that one book (B9). An upload waiting for Wi‑Fi says "Backs up on Wi‑Fi".
- "End of chapter" in a book's last chapter now counts the book as finished when it stops a moment before the very end (B11).
- "Not finished" from the player and from the book page now give the same result: not started at the very start, in progress otherwise (B12).
- Quick taps on Up next can no longer give two items the same place or move the wrong one (B13).
- Picking something to play just as an item ends is no longer replaced by the next item in Up next (B14).
- The number of authors in the library matches the author list, and authors sort without caring about capital letters (B17).
- History shows times in the phone's own 12- or 24-hour clock (B20).

### Improved
- The book page is calmer: three round actions as in the design (Up next, Edit, Free up). Mark finished moved to the page's More menu, next to Delete (U4).
- The big button on the book page says Pause while that book is playing (U3).
- Speed presets are 1×, 1.25×, 1.5×, 1.75× and 2× (the slider still goes from 0.5× to 3×), and TalkBack reads the speed as "1.25×" (U8).
- TalkBack hears progress bars as a percentage, and the sleep timer button is announced once instead of twice (U13, U14).

### Safety net
- New unit tests for learning file lengths (longer, shorter and unknown files, chapters moving with them, and when a saved place can be placed), for books carried through a restore, for settings in library.json and for when a connecting device should resume.

### Not done (and why)
- U2, fewer controls in episode rows: the frozen design prototype has download, Up next and play in each row.
- B10, B15, B16, B18, B19 and the rest of B20: small or theoretical risks; left for a later round.
- A Drive-only badge on tiles (they are already dimmed), undo for a deleted bookmark (it is deleted from its own edit sheet on purpose), filter chips and the notification's skip icons: left for a later round.
- Tests for Free up, upload/download and the playback engine on a build machine (audit §7): still planned.
- Removing a device from Resume when connected (turn its switch off instead), and Resume when connected on Android 12: left for later. Whether Android reports a classic Bluetooth connection to the app depends on the phone, so this needs a test in the car.
- The widget and Android Auto: the last parts of step 4, next.

## Round 3 — 2026-12-12

Audit: [docs/audits/round-03-2026-12-12.md](docs/audits/round-03-2026-12-12.md)

### Added
- Listening stats and History (build step 4, second part; spec in [docs/specs/step4-stats-history.md](docs/specs/step4-stats-history.md)):
  - The You tab opens with the last 7 days: total time, seven quiet bars with today in accent, and four figures: books finished this year, listening streak, podcasts this week, and time saved by speed and skip silence.
  - History lists big jumps (a minute or more, also made while paused) and sleep timer stops, with Go back to where you were. On the You tab it covers everything and opens the player; in the player's More sheet it covers what is playing now.
  - Every stretch of listening is saved on the phone (not in Drive) and kept for two years.

### Fixed
- "End of chapter" in a book's last chapter, and "End of episode", now really stop, also with something in Up next. Before, the next item could start at full volume while you slept (audit B1). "End of episode" now stops where a skipped outro begins.
- Adding a bookmark, Mark played, Cancel download, Remove download and Up next from a sheet are no longer lost when the sheet closes at once (B2). A cancelled episode download no longer comes back as "Queued" and downloads again on the next start.
- One cover or podcast image that Drive refuses can no longer stop every library backup (B3). library.json is always written; failing images are tried again later, and a backup that keeps failing gives up after a while instead of retrying forever.
- Up next no longer moves the wrong item after a queued book is deleted or a podcast unfollowed (B4). Gone items are cleaned out of the queue, so its count is right too.
- A finished book played from Up next, or resumed from headphones, starts over instead of ending at once and jumping to the next item (B5).
- Resuming a streamed episode from headphones or the lock screen starts at once, instead of reading the whole stream up to where you were (B6).
- When bringing a book back from Google Drive fails, the book page says so instead of quietly showing Download again (B7).
- Unfollowing a podcast always goes back to the Podcasts tab instead of leaving a blank page (B8). A podcast page that is gone says so, with a way back.
- Turning the phone no longer starts an update install again (B10).
- A damaged M4B file can no longer crash the import (B11). Import errors now say what went wrong: no free space, or files the app can't read.
- Book and podcast ids from library.json are checked before they are used as folder names on restore (B12).
- New-episode dots no longer disappear when the phone turns on a podcast page; tapping Follow twice no longer says "Couldn't follow"; changing Wi-Fi only without Drive connected no longer queues uploads (B13).

### Improved
- Free up space shows "Checking Google Drive…" while it checks, instead of nothing for a few seconds.
- The highlighted chapter or choice in a list is announced as "selected" by TalkBack, and each switch row is one switch for TalkBack instead of a row and a switch.
- The series number field no longer clips at large text sizes.

### Safety net
- A new test upgrades a database made by the very first version through every migration, and Room checks the result against the app's tables column by column, exactly as it does on the phone. A migration mistake now fails the build instead of stopping the app from opening after an update (B9). Robolectric runs Room for this on the build machine.
- New unit tests: what happens at the end of an item with each sleep timer, safe restore ids, the M4B guards, stats, History and the session recorder. The migration test now also covers the new listening table (version 5).

### Not done (and why)
- U7, a bigger chapter pill: Compose already widens small touch areas to 48 dp, and a taller pill would crowd the calm player.
- Committed Room schema files: they can only be made on a build machine, and the migration test now covers the same risk.
- Calmer episode rows (U4), a Drive-only badge on tiles, "Waiting for Wi-Fi", undo for deleted bookmarks and chips instead of the filter sheet: left for a later round.

## Round 2 — 2026-12-12

Audit: [docs/audits/round-02-2026-12-12.md](docs/audits/round-02-2026-12-12.md)

### Added
- Up next (build step 4, first part; spec in [docs/specs/step4-up-next.md](docs/specs/step4-up-next.md)):
  - One queue that mixes books and episodes and survives restarts.
  - Add to Up next from the book page, from each episode row and from the episode sheet. The same button shows when something is already queued, and takes it out again.
  - The Podcasts tab starts with an Up next row ("3 items, books and episodes" or "Nothing queued"), and the player's More sheet has an Up next row with the count.
  - The Up next sheet shows cover, title and time left for each item, with Play now and Remove. Long-press a row and drag it to change the order; TalkBack offers Move up and Move down.
  - When a book or episode plays to its end, or an episode reaches its skip outro, the first item in Up next starts. A minutes sleep timer keeps counting; a sleep timer that stops playback never starts the next item. Items that can't play (a book only in Drive) are skipped.
- Played episodes are shown in a quieter colour instead of faded, so they stay readable.

### Fixed
- An episode download that was running is no longer thrown away when the screen turns or the theme changes (audit B1). Interrupted downloads are picked up once when the app starts, and only if nothing is downloading them already.
- "Mark finished" on the book you are listening to, and "Mark played" on the episode playing, now stick instead of flipping back a few seconds later (B2). Finishing pauses; "Not finished" near the end starts over. Playing a finished item from well before its end makes it in progress again, as before.
- A change made while the library backup was being written is no longer left out of Drive: the backup runs once more (B3).
- Listening no longer rewrites the Drive backup every few minutes, also over mobile data (B4). Your place still reaches Drive about every half hour while you listen, and at once with any other change. The backup file is also smaller.
- Podcasts restored from Drive on a new phone now get new episodes in the background every 6 hours (B5).
- An app update never installs in the middle of an import or while connecting to Drive (B6).
- Unsubscribing now stops downloads that are still waiting or running (B7).
- Leaving the screen while Google asks about Drive access no longer leaves every Connect button stuck on "Connecting" (B9).
- A streamed episode with no connection says "No connection. Press Play to try again" instead of calling the file damaged (B11).
- A crafted file name in the Drive backup can no longer place a file outside the book's folder on restore (B12).
- "End of episode" on a stream that doesn't know its length yet now sets the timer as soon as the length is known (B13).
- M4B chapter titles stored as UTF-16 read correctly instead of as garbled text (B14).
- Podcast feeds in windows-1252 and other encodings Android's parser doesn't know now load on the phone (B15).
- Play on a book page opens the player only when that book loaded, never on another item (B16).
- The notification permission is asked once per launch, not again on every screen rotation (B17).
- Upload and download notifications now show real progress instead of a bar that never moves (B18).

### Improved
- Text actions (Retry, See all, Search, Cancel, the library filter) have full-size touch targets, as one shared component.
- Slider tracks in the player and speed sheet are easier to see.
- TalkBack no longer reaches the screens behind the open player, the scrubber reads "12:03 of 40:00" instead of a percentage, and generated covers no longer repeat the title.
- Buttons, segmented controls and the player's speed and sleep pills grow with large text instead of clipping it.
- The podcast page has one way to Settings instead of two, says when new episodes couldn't be checked, and Follow says when it fails.
- The episode sheet shows a pause icon next to "Pause".
- Back from one author's books goes to the author list instead of leaving the app.
- Builds installed from GitHub are no longer debuggable, so they run faster and nothing on a cable can read the app's data. Local builds are unchanged.

### Not done yet (from the audit)
- B8 (learning real file lengths from the player to fix drifting VBR MP3 positions) needs a device to test; next round.
- Shrinking the app with R8 and a true release build: waits until it can be tested on a phone.
- Room schema files and migration tests, chapter renaming, bookmarks on episodes, a Drive disconnect row, swipe to dismiss the mini player, and moving business flows out of screens.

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
