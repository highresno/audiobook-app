# Glossary

One row per concept. Code names are generic and stable. UI names can change.

| UI name | Code name | Where defined | Notes / old names |
| --- | --- | --- | --- |
| Book | `Book` | data/Book.kt | An imported audiobook (one M4B or one MP3 folder). Never "audiobook" in code. |
| Book file | `BookFile` | data/BookFile.kt | One audio file inside a book. |
| Chapter | `Chapter` | data/Chapter.kt | From M4B tags, or one per MP3 file, or split by silence. Renamed from the Chapters sheet (`PlaybackEngine.renameChapter`). |
| Podcast | `Podcast` | data/Podcast.kt | A followed RSS feed. `shownTitle` and `artwork` apply the custom name and image. |
| Episode | `Episode` | data/Episode.kt | One podcast item. Streamed unless downloaded. Never in Drive. Ids start with `ep_`. |
| Follow / Unsubscribe | `Podcasts.follow` / `Podcasts.unsubscribe` | podcast/Podcasts.kt | Start or stop following a podcast. UI says Follow, Following, Unsubscribe; never "subscribe". |
| Feed | `Feed` / `FeedParser` | podcast/FeedParser.kt | A podcast's RSS feed as read by the app. |
| Search (podcasts) | `PodcastSearch` / `PodcastHit` | podcast/PodcastSearch.kt | iTunes Search API results. |
| Search (library) | `LibrarySearch` | ui/library/LibrarySearch.kt | Finds books on the phone by title, author or series. Not the podcast search. |
| Search episodes | `EpisodesHeader` (search mode) | ui/podcasts/PodcastScreen.kt | Filters one podcast's episodes by title, with `LibrarySearch.matches`. Not the podcast search. |
| Publisher | `Podcast.author` / `customAuthor` / `shownAuthor` | data/Podcast.kt | Who makes a podcast (the feed's `itunes:author`). The listener can set their own in Edit; "Unknown publisher" when neither names one. In `library.json`. |
| Android Auto / car | `auto` (`BrowseTree`, `CarLibrary`, `CoverProvider`) | auto/ | The car's browse tree: Continue, Up next, Books, Podcasts. UI says "Android Auto"; code says car. |
| Download (episode) | `DownloadState` / `EpisodeDownloadWorker` | data/Episode.kt, podcast/ | Download of one episode to the phone, by hand or by "Download new episodes" (`Episode.autoDownloaded`). Not the same as a book's Drive download. |
| Partial download | `PartialDownload` / `PartMeta` | podcast/PartialDownload.kt | An episode's `.part` file plus its `.meta` (address, ETag or Last-Modified, size). Resumed only with `If-Range`, so the server's file must be the same one. |
| New (episode) | `Episode.isNew` | data/Episode.kt | Arrived in the feed and not yet played, marked or opened, for at most 30 days. Shown as "N new", a dot, and under New episodes. |
| New episodes | `NewEpisodesSection` / `NewEpisodesSheet` | ui/podcasts/NewEpisodes.kt | The new episodes of all podcasts together, on the Podcasts tab. |
| Mark all as seen | `Podcasts.markSeen` / `markAllSeen` | podcast/Podcasts.kt | Nothing is new any more, in one podcast or in all. Does not mark anything played. |
| Played / Finished | `Episode.played` / `BookStatus.FINISHED` | data/ | Played is an episode, finished is a book: heard to the end, or stopped within 30 s of it (or at an episode's outro skip). |
| Item | `PlayableItem` | player/PlayableItem.kt | A book or an episode, whatever the player holds. `NowPlaying.item`. |
| (none) | `ListeningStore` | player/ListeningStore.kt | Loads items and saves position, pause, speed and finished state for books and episodes alike. |
| Library | `library` | ui/library/ | Tab with books. Its first filter, Unfinished (`LibraryFilter.UNFINISHED`), was called All. |
| Continue | `ContinueRow` | ui/components/ContinueRow.kt | The last book (Library) or half-heard episode (Podcasts), shown only when the player holds something else. |
| Import audiobook | `importer` / `ImportController` | importer/ | Pick files or a folder, copy, read tags, confirm metadata. Books queue up one after the other. `BookGrouping` decides which files are one book. `ImportService` keeps the app alive while it copies. |
| Metadata match | `metadataMatch` | metadata/ | Proposal from Google Books, iTunes or Open Library. |
| Series guess | `SeriesGuess` | metadata/SeriesGuess.kt | A series and number read out of a catalogue title ("Title: Series, Book 2"); offered with a metadata match. |
| Cover | `cover` | | Custom image wins over fetched image. "Search the web" (`MetadataSearch.covers`) finds covers in Google Books, Apple Books and Open Library; a folder's own cover.jpg (`FolderCover`) fills in when the audio has none. |
| In Drive | `StorageState.FREED` | data/Book.kt | A book whose audio is only in Google Drive. Tiles say "In Drive". `StorageState.hasAudio` is false for it and for a book still downloading. |
| Player | `player` | ui/player/ | Full-screen player. |
| (none) | `sessionPlayer` | player/PlaybackEngine.kt | What lock screen, notification, headphones and car control. Maps previous/next to skip back/forward. |
| Mini player | `miniPlayer` | ui/player/ | Bar above the tabs. |
| Speed | `speed` | | Saved per book and per podcast. |
| Skip silence | `skipSilence` | | Saved per book and per podcast. |
| Voice boost | `voiceBoost` | | Loudness and clarity boost, per book and podcast. |
| Smart rewind | `smartRewind` | player/SmartRewind.kt | Rewind on resume based on pause length. |
| Sleep timer | `SleepTimerMode` / `SleepTimerLogic` | player/SleepTimerState.kt | Minutes or end of chapter, fade out, shake (or "10 more minutes" in the sheet, `extendSleep`) for +10 min. End of chapter follows the listener when they seek. |
| Toast | `Toast` / `ToastAction` / `Toaster` | ui/components/Toast.kt | The short note at the bottom after an action, with one button: Undo, or another such as Add note. Never "snackbar". |
| Bookmark | `Bookmark` | data/Bookmark.kt | Position plus optional note. Added with one tap in the player; the note comes from the toast's "Add note" (`BookmarkNoteSheet`). |
| Up next | `UpNext` / `QueueItem` / `queue()` | player/UpNext.kt, data/QueueItem.kt | One queue mixing books and episodes. When an item plays to its end (or an episode reaches its outro skip), the first item in Up next is taken out and plays, unless the sleep timer meant to stop there (`EndOfItem`, player/EndOfItem.kt). |
| Play now | `UpNextSheet` `onPlay` | ui/upnext/UpNextSheet.kt | Take an item out of Up next and play it at once. |
| Listening session | `ListenSession` / `SessionRecorder` | data/ListenSession.kt, player/SessionRecorder.kt | One unbroken stretch of playing, from play or a seek to the next pause, seek or end. Stays on the phone. |
| History | `History` / `HistoryEvent` / `HistorySheet` | stats/History.kt, ui/you/HistoryList.kt | Big moves (60 s or more) and sleep timer stops, found from listening sessions, each with Go back. |
| Go back | `PlaybackEngine.playAt` | player/PlaybackEngine.kt | Play from where the listener was before a History event. After the sleep timer: where they last touched the timer (`ListenSession.awakeMs`). |
| Stats | `Stats` / `ListeningStats` / `StatsSection` | stats/ListeningStats.kt, ui/you/StatsSection.kt | Last 7 days, streak, books finished this year, podcasts this week, time saved by speed and silence. Computed from listening sessions. |
| Google Drive | `drive` | drive/ | Folder "Lydbøker", drive.file scope. |
| Backed up | `StorageState.BACKED_UP` | data/Book.kt | Drive copy verified by MD5. |
| Upload failed | `StorageState.UPLOAD_FAILED` | data/Book.kt | Upload gave up; the book page and tile offer Retry (`DriveSync.retryUpload`). |
| Drive problem | `DriveProblem` | drive/DriveProblem.kt | A lasting reason Drive refuses uploads: `FULL` ("Google Drive is full") or `NO_PERMISSION`. Stored in settings, shown on the book page and You tab, cleared by Retry or a good upload. |
| Free up space | `freeUp` / `freeUpFinished` | drive/DriveSync.kt, AppContainer.kt | Delete local files after Drive's copy matches (MD5, size, not trashed). State `FREED`. One book from its page, or every finished book from Settings. |
| Download | `enqueueDownload` / `DownloadBookWorker` | drive/ | Fetch a freed book's audio back from Drive. Never called "restore". |
| Restore library | `restoreMissing` | drive/DriveSync.kt | The first time an install connects, bring back books listed in `library.json` that the phone lacks, as Drive only, and the podcasts it follows. A reconnect never restores. |
| Carried books | `CarriedBooks` | drive/CarriedBooks.kt | Books in `library.json` that could not be restored (audio not fully in Drive). Written back into every backup so they are never lost. |
| Learned duration | `FileDurations` | player/FileDurations.kt | A book file's real length as measured by the player, replacing the length read at import, with chapters moved to match. |
| Library backup | `LibraryBackupWorker` / `LibrarySnapshot` | drive/LibraryBackupWorker.kt | `library.json` in the Drive folder, layout version 2. A file the app can't read stops the connect instead of being overwritten. |
| Listening restore | `ListeningRestore` / `PendingListening` / `SnapshotEpisode` | podcast/ | Puts episodes' places, played state and bookmarks from `library.json` back once the feed has been read (ADR 0005). |
| Disconnect (Drive) | `DriveSync.disconnect` | drive/DriveSync.kt | Stop using Drive on this phone. Deletes nothing in Drive; stops transfers. A later connect is a reconnect, so it never restores. |
| Connect failure | `ConnectFailure` | drive/DriveAuth.kt | Why connecting to Drive failed (cancelled, network, setup, unreadable library), so the message fits. |
| Playback error | `NowPlaying.playbackError` | player/PlaybackEngine.kt | The file can't be played; shown in the player and mini player. |
| Import banner | `ImportBanner` | ui/library/ImportBanner.kt | Non-blocking import progress above the mini player. |
| Auto-resume | `autoResume` | | Start playback when a chosen Bluetooth device connects. |
| Skip intro / outro | `introSkipSec` / `outroSkipSec`, `IntroOutro` | data/Podcast.kt, podcast/IntroOutro.kt | Seconds, per podcast. Intro only when starting from the beginning; reaching the outro marks the episode played. |
| Ghost tile | `GhostTile` | ui/components/ | Dashed "add" tile, shown only in an otherwise empty list. |
| Update channel | `UpdateChannel` | update/Releases.kt | Stable follows `main`, Experimental follows `experimental`. A build follows the channel it was built from until changed in You. |
| App release | `AppRelease` | update/Releases.kt | One CI build published as a GitHub release. Tag `v0.1.<run>` (stable) or `v0.1.<run>-exp`. |
| Updater | `Updater` | update/Updater.kt | Checks, downloads and installs new app builds. |
| Playback prefs | `PlaybackPrefs`, `PlaybackSettings` | settings/AppSettings.kt, player/PlaybackSettings.kt | Settings' skip intervals, smart rewind on/off and theme. `PlaybackSettings` is the engine's copy. Backed up in `library.json`. |
| Mix with other apps | `mixWithOthers` | settings/AppSettings.kt, player/PlaybackEngine.kt | Settings toggle (off by default): the player gives up audio focus, so music or sound from another app plays alongside instead of pausing it. Stays on the phone, not in `library.json`. |
| Theme mode | `ThemeMode` | settings/AppSettings.kt | System, Light or Dark. |
| Background tone | `BackgroundTone`, `toneLight` / `toneDark`, `toneShift` | ui/theme/BackgroundTone.kt | Settings' 0–10 slider (5 = kit colours) that makes background and surfaces slightly darker or lighter. Light and dark keep their own step. Not called contrast. |
| Settings | `SettingsScreen` | ui/you/SettingsScreen.kt | The page one step under You (gear in its header): the update, Playback, Appearance, Google Drive, Podcasts, Devices. Not the podcast's own settings sheet. |
| Resume when connected | `AutoResume`, `AutoResumeService`, `ResumeDevice` | resume/ | Chosen cars and earbuds (Android companion associations). When one connects, the last book or episode continues once audio goes to Bluetooth, unless it is finished. "Remove a device" forgets one (`AutoResume.remove`). Never called "autoplay". |
| Widget | `NowPlayingWidget`, `WidgetRenderer`, `WidgetInfo` | widget/ | The "Now playing" home-screen widget: cover, title, skip back, play/pause, skip forward, sleep timer. Play/pause goes through Media3's `MediaButtonReceiver`, like a headset. |
| Player request | `PlayerRequest` | AppContainer.kt | A widget tap asking the app to open the player, or its sleep timer sheet. `podcastRequest` does the same for a podcast, from a notification. |
| Pending image | `PendingImage` | data/PendingImage.kt | A cover or podcast image picked or found in an edit sheet, copied to the cache at once and kept until Save. Never a `content://` link, whose read permission ends with the process. |
| Skip icon | `SkipIcon`, `SkipIcons` | player/SkipIcons.kt | Which numbered skip icon (15, 30 …) the notification, lock screen and car show for the listener's skip lengths. |
| Offline note | `OfflineNote`, `online()` | ui/library/LibraryScreen.kt, net/Online.kt | "Can't reach Google Drive" under the Library header while Drive is connected and the phone has no network. |
| Found chapters | `SilenceChapters`, `SilenceScanner`, `LevelMeter` | importer/ | Chapters made at import for a long file without chapter marks, at its long silences (or even parts). Shown as "Finding chapters". |
| Trusted caller | `TrustedCallers` | auto/TrustedCallers.kt | An app allowed to browse the library and read covers: this app, the system, Android Auto and the assistant. |
| Episode bookmark | `EpisodeBookmark`, `EpisodeBookmarkDao`, `Bookmarks` | data/ | A bookmark in a podcast episode. `Bookmarks` serves book and episode bookmarks to the one `BookmarksSheet`. In `library.json` since version 2. |
| Episode order | `Podcast.oldestFirst` | data/Podcast.kt | Per podcast: Newest first (default) or Oldest first on the podcast page. In `library.json`. |
| ID3 chapters | `Id3Chapters` | importer/Id3Chapters.kt | Chapter marks stored in an MP3's ID3v2 tag (`CHAP` frames). Used at import instead of found chapters. |
| Remove played downloads | `PlayedDownloads`, `PlayedDownloadsWorker` | podcast/ | You-tab setting (Never, 1 day, 7 days): a daily job removes the downloads of episodes played that long ago. |
| Install id | `DriveSync.installId()`, `LibrarySnapshot.installId` | drive/ | A random id for this install, written into `library.json`. A backup from another install is merged (`LibraryMerge`), never overwritten. |
| Episode match | `EpisodeMatch` | podcast/EpisodeMatch.kt | How a refresh finds an episode it already has: by guid, then by its normalised audio address. |
| Sleep timer at night | `NightSleep`, `NightSleepRows` | player/NightSleep.kt, ui/player/NightSleepRows.kt | Optional, in the sleep sheet: play inside the night's hours starts the sleep timer with the last length (`lastSleepChoice`). Never while a car is connected. In `library.json`. |
| Favourite | `Episode.favouritedAt`, `FavouritesSheet`, `PendingFavourites` | data/Episode.kt, ui/favourites/ | An episode the listener hearted. UI says Favourite, Favourites, Add to favourites; never "like" or "star". In `library.json` per podcast (ADR 0007). |
| Podcast order | `Podcast.sortOrder`, `GridReorderState` | data/Podcast.kt, ui/components/GridReorder.kt | The listener's order of the Podcasts tab, set by long-press and drag. In `library.json`. |
| Download new episodes | `AutoDownload`, `Podcasts.autoDownload` | podcast/AutoDownload.kt | Per podcast: keeps the next 3 unplayed episodes downloaded over Wi-Fi, removes its own older ones, and leaves alone what the listener removed (`Episode.downloadDeclined`). |
| Notify about new episodes | `NewEpisodesNotification`, `Podcast.notifyNew` | podcast/NewEpisodesNotification.kt | Per podcast: one notification when a refresh finds new episodes. |
| Feed chapters | `FeedChapters` | podcast/FeedChapters.kt | Podcasting 2.0 JSON chapters (`podcast:chapters`) shown as an episode's chapters, with pictures. Fetched and kept by `EpisodeExtras`. |
| Transcript | `Transcript`, `TranscriptSheet` | podcast/Transcript.kt, ui/player/TranscriptSheet.kt | The publisher's transcript (`podcast:transcript`). Timed ones follow the audio. Never made on the phone. |
| Sound | `SoundChoices`, `EqPreset`, `SoundEffects`, `MonoAudioProcessor` | player/ | Voice boost, Mono, Even volume and EQ (Off, Clarity, Less boom) per book and podcast, in their own sheet. |
| Ambience | `Ambience` / `AmbienceChoice` / `AmbiencePlayer` | player/Ambience.kt | Background sound under the narration (ADR 0008). Sounds are made by the app (`AmbienceSynth`); music moods are downloaded (`AmbienceLibrary`). Chosen per book and podcast; "Automatic ambience" picks from the book's genre (`GenreMood`). Never "background music" in code. |
| Genre | `Book.genre` / `GenreFill` | metadata/GenreFill.kt | A book's catalogue genre, editable in Edit. "" means looked up, none found. |
