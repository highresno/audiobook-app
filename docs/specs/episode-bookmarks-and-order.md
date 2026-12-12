# Episode bookmarks and episode order

## Spec
Prototype: `docs/prototype/` (player More sheet, Bookmarks sheet; podcast settings). SPEC.md: "Bookmark: bookId or episodeId" and "Settings per podcast: … new-episode order".

Acceptance criteria:
- [x] While an episode plays, the player's More sheet offers Add bookmark and Bookmarks, like for a book.
- [x] Episode bookmarks have the same list, note editing, delete and tap-to-jump as book bookmarks (one sheet, `BookmarksSheet`).
- [x] Unfollowing a podcast removes its episodes' bookmarks with the episodes.
- [x] A podcast's settings have "Episode order": Newest first (default) or Oldest first. The podcast page lists episodes in that order.
- [x] The order is backed up with the podcast in `library.json` and restored on a new phone.
- [x] Database upgrade 5 → 6 is covered by `MigrationTest`.

Out of scope:
- Episode bookmarks in the Drive backup (episodes never go to Drive, so their bookmarks don't either).
- Using the order for Up next or auto-download (there is no auto-download).

Logic the prototype does not show:
- Episode bookmarks live in their own table (`episode_bookmarks`, foreign key to `episodes`, cascade), because the book bookmark table's `bookId` is a foreign key to `books`. `Bookmarks` (data/Bookmarks.kt) hides the difference from the UI.
- Feed refresh inserts with IGNORE, so a refresh never deletes an episode row and its bookmarks.

## Plan
Files to touch:
- data/EpisodeBookmark.kt, EpisodeBookmarkDao.kt, Bookmarks.kt (new); AppDatabase.kt (v6, MIGRATION_5_6); Podcast.kt, PodcastDao.kt.
- ui/player/PlayerSheets.kt (More sheets, BookmarksSheet); ui/podcasts/PodcastSheets.kt, PodcastScreen.kt.
- drive/LibrarySnapshot.kt, DriveSync.kt (order in the backup).

Reused from the app:
- `BookmarksSheet`, `ListRow`, `Segmented`, `Sheet`.

Check per step:
1. MigrationTest upgrades v1 → v6 and uses both new parts.
2. CI: ktlint, lint, unit tests, APK.

Risks:
- A migration that doesn't match the entity stops the app from opening: the `oldestFirst` column has `@ColumnInfo(defaultValue = "0")` to match `DEFAULT 0` in the ALTER.
