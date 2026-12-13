# Step 4a: Up next

## Spec
Prototype: `docs/prototype/index.src.html` (`queueView`, `queueItem`, the Up next row at the top of `podsScreen`, the Up next row in the player's More sheet, the Up next icon on the book page and on episode rows, the "Move on to Up next" note under Skip outro). SPEC.md "Up next" and the data model's `QueueItem`.

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] One queue, Up next, that mixes books and episodes, kept in Room (`queue_items`), surviving restarts.
- [x] Add to Up next from the book page (round action) and from each episode row and the episode sheet. An item already in Up next shows that, and the same action takes it out again.
- [x] The Podcasts tab starts with an "Up next" row: "N items, books and episodes" or "Nothing queued". The player's More sheet has an Up next row with the count. Both open the Up next sheet.
- [x] Up next sheet: one row per item with cover, title, "Audiobook · 3h 2m left" or "Podcast name · 45m", Play now and Remove. Empty state: "Your queue is empty. Add books or episodes with Up next."
- [x] Reorder by long-pressing a row and dragging it. TalkBack gets "Move up" and "Move down" actions.
- [x] Play now takes the item out of Up next and plays it, opening the player.
- [x] When a book or episode plays to its end, or an episode reaches its outro skip, the first item in Up next is taken out and starts playing. A minutes sleep timer carries over; a stopped sleep timer never starts the next item.
- [x] Items that are gone (deleted book, unsubscribed podcast) disappear from Up next; an item that can't be played (a book only in Drive) is skipped.

Out of scope (later in step 4): stats and history, widget, Android Auto, Bluetooth auto-resume. Up next is not part of library.json (it is short-lived).

Logic the prototype does not show:
- One entry per item: adding something already in Up next does nothing. The item that is loaded can be added too; when it ends it is taken out of Up next instead of starting over (changed in round 7, see `QueueOrder.afterEnd`).
- Play now on the item that is loaded just opens the player.

## Plan
Files to touch:
- `data/QueueItem.kt` (entity, `QueueDao`, `QueueEntry` row for the sheet), `data/AppDatabase.kt` (version 4, migration 3→4).
- `player/UpNext.kt` (add, remove, toggle, move, take next) and `player/QueueOrder.kt` (pure reorder logic, unit-tested).
- `player/PlaybackEngine.kt`: on reaching the end, ask for the next id and load it.
- `AppContainer.kt`: wire `UpNext` into the engine.
- UI: `ui/upnext/UpNextSheet.kt` (new), `ui/podcasts/PodcastsScreen.kt` (row), `ui/player/PlayerSheets.kt` (More row), `ui/book/BookScreen.kt` (round action), `ui/podcasts/PodcastScreen.kt` + `PodcastSheets.kt` (episode action), `ui/AppShell.kt` (play now opens the player), `strings.xml`.

Reused from the app:
- `Sheet`, `ListRow`, `CoverImage`, `IconAction`, `RoundAction`, `hoursMinutes`, `ListeningStore` ids (episode ids carry a prefix, so one text column names a book or an episode).

Check per step:
1. Queue logic tests (`QueueOrderTest`).
2. CI: ktlint, lint, unit tests, assembleDebug.

Risks:
- The migration must match the entity exactly, or Room refuses to open. Kept to one simple table and one unique index.
- Auto-advance must not fire when the user pauses near the end, or when the sleep timer stops playback.
