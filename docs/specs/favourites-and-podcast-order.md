# Favourites, podcast order and Settings from a gear

## Spec
Prototype: none; decided in the grill round of 2026-12-16 (ADR 0007).

Acceptance criteria:
- [x] You has a gear top right that opens Settings; the Settings row at the bottom is gone.
- [x] Settings starts with the version and update row (check, download, install, release notes, allow installs).
      The experimental and auto-install switches stay under Updates.
- [x] The episode sheet and the player's More have Add to favourites / Remove from favourites, with Undo.
- [x] A favourite episode row shows a small heart next to its date.
- [x] A podcast page with at least one favourite shows an All / Favourites filter under Episodes.
- [x] The Podcasts tab shows a Favourites row under Up next once there is a favourite; it opens a sheet with every
      favourite, newest first. Tap plays; the heart removes it (Undo).
- [x] Long-press a podcast (list or grid) and drag to move it. The order is saved and stays after restart.
- [x] New podcasts go last. The update starts from today's A to Z order.
- [x] Favourites are never pruned when they leave the feed.
- [x] library.json keeps each podcast's place and favourites; a restore brings both back.

Out of scope:
- Favourite books, favourites in Android Auto, sorting podcasts by other keys.

Logic the prototype does not show:
- Restore marks favourites after the first feed refresh (`PendingFavourites`), matched by guid, then audio address.
- Undo puts back the original favourite time, so the episode keeps its place in Favourites.

## Plan
Files to touch:
- data: `Episode.favouritedAt`, `Podcast.sortOrder`, `PodcastDao`, `AppDatabase` (v9).
- podcast: `Podcasts.setFavourite/setOrder`, `PendingFavourites`, `FavouriteRestore`.
- drive: `LibrarySnapshot`, `DriveSync` (write and restore), `AppContainer` backup trigger.
- ui: `YouScreen`, `SettingsScreen`, `UpdatesSection`, `PodcastScreen`, `PodcastSheets`, `PlayerSheets`,
  `PodcastsScreen`, new `ui/favourites/`, new `components/GridReorder.kt`.

Reused from the app:
- `QueueOrder.move` and `edgeScroll` (Up next's drag), `Segmented`, `ListRow`, `Toast` with Undo, `EpisodeMatch`.

Check per step:
1. `MigrationTest` v8 → v9, `SnapshotPodcastsTest`, `FavouriteRestoreTest`; CI Build workflow.

Risks:
- Lazy grid drag: the held item must stay composed; edge scrolling keeps it on screen.
