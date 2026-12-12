# Glossary

One row per concept. Code names are generic and stable. UI names can change.

| UI name | Code name | Where defined | Notes / old names |
| --- | --- | --- | --- |
| Book | `Book` | data/Book.kt | An imported audiobook (one M4B or one MP3 folder). Never "audiobook" in code. |
| Book file | `BookFile` | data/BookFile.kt | One audio file inside a book. |
| Chapter | `Chapter` | data/Chapter.kt | From M4B tags, or one per MP3 file, or split by silence. |
| Podcast | `Podcast` | data/Podcast.kt | A subscribed RSS feed. |
| Episode | `Episode` | data/Episode.kt | One podcast item. Streamed unless downloaded. |
| Item | `PlayableItem` | player/PlayableItem.kt | A book or an episode, whatever the player holds. |
| Library | `library` | ui/library/ | Tab with books. |
| Continue | `continueItem` | ui/library/ | The hero card for the last played book. |
| Import audiobook | `importer` | importer/ | Pick M4B or MP3 folder, copy, read tags, confirm metadata. |
| Metadata match | `metadataMatch` | metadata/ | Proposal from Google Books, iTunes or Open Library. |
| Cover | `cover` | | Custom image wins over fetched image. |
| Player | `player` | ui/player/ | Full-screen player. |
| (none) | `sessionPlayer` | player/PlaybackEngine.kt | What lock screen, notification, headphones and car control. Maps previous/next to skip back/forward. |
| Mini player | `miniPlayer` | ui/player/ | Bar above the tabs. |
| Speed | `speed` | | Saved per book and per podcast. |
| Skip silence | `skipSilence` | | Saved per book and per podcast. |
| Voice boost | `voiceBoost` | | Loudness and clarity boost, per book and podcast. |
| Smart rewind | `smartRewind` | player/SmartRewind.kt | Rewind on resume based on pause length. |
| Sleep timer | `sleepTimer` | player/SleepTimer.kt | Minutes or end of chapter, fade out, shake for +10 min. |
| Bookmark | `Bookmark` | data/Bookmark.kt | Position plus optional note. |
| Up next | `queue` / `QueueItem` | data/QueueItem.kt | One queue mixing books and episodes. |
| History | `ListenSession` | data/ListenSession.kt | Also used to undo a mis-seek. |
| Stats | `stats` | ui/you/ | Computed from ListenSession. |
| Google Drive | `drive` | drive/ | Folder "Lydbøker", drive.file scope. |
| Backed up | `StorageState.BACKED_UP` | data/Book.kt | Drive copy verified by MD5. |
| Free up space | `offload` | drive/ | Delete local files, keep Drive copy. State `FREED`. |
| Download | `restore` | drive/ | Fetch a freed book back from Drive. |
| Library backup | `libraryBackup` | drive/LibraryBackup.kt | `library.json` in the Drive folder. |
| Auto-resume | `autoResume` | | Start playback when a chosen Bluetooth device connects. |
| Skip intro / outro | `introSkip` / `outroSkip` | data/Podcast.kt | Seconds, per podcast. |
| Ghost tile | `GhostTile` | ui/components/ | Dashed "add" tile at the end of a grid or list. |
| Update channel | `UpdateChannel` | update/Releases.kt | Stable follows `main`, Experimental follows `experimental`. A build follows the channel it was built from until changed in You. |
| App release | `AppRelease` | update/Releases.kt | One CI build published as a GitHub release. Tag `v0.1.<run>` (stable) or `v0.1.<run>-exp`. |
| Updater | `Updater` | update/Updater.kt | Checks, downloads and installs new app builds. |
