# Step 4e: Android Auto

## Spec
SPEC.md: "Android Auto from the start" (platform) and build order 4: "Android Auto". The prototype has no car screen (Android Auto draws its own media UI), so this follows Android's media app template.

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet. Open boxes need a phone or a car to check._

- [ ] The app shows up in Android Auto's media apps, with the app's icon and name.
- [x] Its browse screen has four tabs, in this order:
  - **Continue**: books and episodes listened to recently and not finished, newest first (at most 10).
  - **Up next**: the Up next queue, in order.
  - **Books**: every book that is on the phone, the one listened to most recently first, then by title.
  - **Podcasts**: every followed podcast; opening one lists its newest 30 episodes.
- [x] Every row has the title, the author or podcast, and the cover. Books and episodes show how far you are (Android Auto's progress bar) when started.
- [x] Picking a row plays it from its saved place, exactly as in the app (smart rewind, speed and skips per book or podcast, the sleep timer rules).
- [x] The car's play/pause, skip back and skip forward use the app's skip intervals, as the lock screen does.
- [x] Books that are only in Google Drive are left out (they can't play in the car); a podcast episode streams.
- [x] Nothing in the car asks for typing. Voice search ("play … on Audiobook") finds books and episodes by title, author or podcast name.
- [ ] Phone playback, the notification, the lock screen and the widget work exactly as before.

Out of scope:
- A car-only settings screen, and Up next editing in the car.
- Showing chapters as a browsable list (Android Auto's queue would show them as files, which confuses multi-file books).

Logic the prototype does not show:
- The car asks the app's playback service for a browse tree. The service becomes a Media3 `MediaLibraryService`; the existing session player and callbacks stay.
- When the car picks a row, the app loads it through the same `PlaybackEngine.load` the phone uses, then tells the car "this is what plays now". Items with ids that are already loaded are not loaded twice.
- Covers on the phone are files only the app can read. A small read-only `CoverProvider` serves them to the car as `content://` links, by book or podcast id (never by file path), so nothing else in the app's storage can be read through it. Podcast art from the web is passed as its https link.

## Plan
Files to touch:
- New `auto/` package:
  - `BrowseTree` (pure, tested): the node ids, the four tabs and their order, what goes into Continue and Books, voice search matching.
  - `CarLibrary`: reads the database and turns the tree into Media3 `MediaItem`s.
  - `CoverProvider`: the read-only cover `ContentProvider`.
- `player/PlaybackService.kt`: `MediaLibraryService` with a `MediaLibrarySession` whose callback answers the browse calls and plays a picked item through the engine.
- `player/PlaybackEngine.kt`: `sessionItemsNow()` (what the car is told plays now), and the session player ignores a "set items" for the item that is already loaded.
- `data/PodcastDao.kt`: recently played episodes, and a podcast's newest episodes.
- `AndroidManifest.xml`: the library service intent filters (`MediaLibraryService` and the legacy `MediaBrowserService` Android Auto uses), the Android Auto `meta-data`, and the provider.
- `res/xml/automotive_app_desc.xml`, strings for the tab titles.

Reused from the app:
- `PlaybackEngine.load`, `ListeningStore`, `UpNext.entries`, `LibrarySearch` (voice search uses the same matching as the Library search).

Check per step:
1. ktlint on changed files; `BrowseTreeTest` with kotlinc.
2. CI: lint, unit tests, APK.

## How to try it in the car (or on the desk)
The app is installed from GitHub, not Google Play, so Android Auto hides it until "unknown sources" is allowed:
1. On the phone, open Android Auto's settings (Settings > Connected devices > Connection preferences > Android Auto, or the Android Auto app).
2. Scroll to the bottom and tap **Version** about ten times until it says developer settings are on.
3. In the menu (⋮) open **Developer settings** and turn on **Unknown sources**.
4. Back in Android Auto's settings, open **Customise launcher** and make sure Audiobook is ticked.
5. Connect to the car. Audiobook appears among the media apps.

Without a car, the Desktop Head Unit (DHU) from Android Studio's SDK Manager shows the same screens on a computer: turn on "Start head unit server" in Android Auto's developer settings, connect the phone by USB, and run `desktop-head-unit`.
