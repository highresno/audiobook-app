# Step 3: Podcasts

## Spec
Prototype: `docs/prototype/index.src.html` (`podsScreen`, `podScreen`, sheets `addPod`, `podSettings`, `edit` for podcasts, `unsub`). SPEC.md "Podcasts". Decision: `docs/decisions/0003-drive-backup-and-offload.md` (episodes never go to Drive).

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] Podcasts tab: header with +, one row per followed podcast (cover, name, author, "N new"), and a dashed "Add podcast" row at the end. Empty state is the same dashed row.
- [x] Add podcast sheet with two modes: Search (iTunes Search API, results with Follow / Following) and RSS link (Fetch, preview with episode count, Follow; a clear error when the link is not a feed).
- [x] Podcast page: back, big cover, name, author, a caption with speed and intro/outro skips, Settings and Edit round actions, and the episode list (date, title, length or time left or Played, download state, play/pause).
- [x] Episodes stream by default. Download is manual per episode, shows progress, and a downloaded episode plays from the phone.
- [x] Episodes play in the same player, mini player, lock screen and notification as books, and resume where they stopped.
- [x] Per podcast: speed, skip silence, voice boost (set in the player's speed sheet), skip intro (Off/15/30/45/60 s) and skip outro (Off/30/60 s) in Podcast settings.
- [x] Edit name and image (image from phone). Custom name and image win over the feed's.
- [x] Unsubscribe asks first and deletes downloaded episodes from the phone.
- [x] Feeds refresh when the Podcasts tab or a podcast page opens (at most every 15 minutes for the tab), and every 6 hours in the background on any network.
- [x] library.json includes followed podcasts (feed, custom name, settings) and custom images; a fresh install restores them when Drive connects. Episodes and downloads never go to Drive.

Out of scope (step 4): Up next queue and "Add to Up next", outro moving on to the next item (the episode just ends), stats/history.

Logic the prototype does not show:
- Playing a played episode starts it over. An episode within 30 s of the end, or reaching the outro skip, is marked Played.
- Skip intro only applies when an episode starts from the beginning.
- Streams follow http→https redirects (podcast trackers), and plain http feeds and enclosures are allowed.
- Unsubscribing from the podcast that is playing unloads the player first.

## Plan
Files to touch:
- `data/Podcast.kt`, `data/Episode.kt`, `data/PodcastDao.kt`, `data/AppDatabase.kt` (version 3, migration 2→3).
- `podcast/FeedParser.kt` (SAX, namespaces, lenient dates and durations), `podcast/PodcastSearch.kt` (iTunes Search parser + HTTP), `podcast/Podcasts.kt` (follow, refresh, unsubscribe, edit, downloads), `podcast/EpisodeDownloadWorker.kt`, `podcast/FeedRefreshWorker.kt`, `podcast/IntroOutro.kt`.
- `player/PlayableItem.kt`, `player/ListeningStore.kt`; `PlaybackEngine` plays a `PlayableItem` (book or episode) instead of only books.
- UI: `ui/podcasts/PodcastsScreen.kt`, `PodcastScreen.kt`, `AddPodcastSheet.kt`, `PodcastSheets.kt`; `RoundAction` moves to `ui/components/`.
- Drive: `LibrarySnapshot` gets `podcasts`; backup uploads custom podcast images; connect restores podcasts.

Reused: Sheet, ListRow, ToggleRow, CoverImage (now also loads https artwork), GhostCover, IconAction, PrimaryButton, ProgressLine, TransferNotification, MetadataSearch's HTTP client.

Check per step:
1. Pure parts (feed parser, search parser, durations, dates, intro/outro) with unit tests.
2. CI build green.
3. On the phone: search and follow, paste an RSS link, stream, download, settings, rename, unsubscribe, reinstall and restore.

Risks:
- Room validates the migrated schema against the entities; the migration SQL must match exactly.
- Some feeds are malformed; the parser skips bad items instead of failing the whole feed.
