# Listening extras: night sleep timer, automatic downloads, new-episode alerts, feed chapters and transcripts, sound

Agreed with Magnus on 2026-12-16 (research doc "Funksjoner fra andre lyd-apper vi kan låne", then a grill round).
Decision record: `docs/decisions/0006-listening-extras.md`.

## Spec
Prototype: none. Each part is a setting or a sheet row in the style of the existing sheets.

Acceptance criteria:
- [ ] Media3 is 1.11. Playback still only runs through `PlaybackService` (a `MediaSessionService`), which keeps the
      app inside Android 17's rules for background audio.
- [ ] Settings → Playback has "Sleep timer at night" (off by default). When on, pressing play between its start
      (21:00, 22:00, 23:00 or 00:00; default 22:00) and end (05:00, 06:00, 07:00 or 08:00; default 06:00) with no
      timer running starts the sleep timer with the last length chosen in the sleep sheet (minutes or end of
      chapter; 30 minutes if none was ever chosen).
- [ ] When Android Auto connects, a running sleep timer stops, and the night timer never starts while it is connected.
- [ ] Each podcast's settings have "Download new episodes" (off by default). When on, the newest 3 unplayed
      episodes (or the next 3 for an oldest-first podcast) are kept downloaded, over Wi-Fi only. It runs when
      turned on and after every refresh.
- [ ] "Remove played downloads" now defaults to 1 day, for every download.
- [ ] Each podcast's settings have "Notify about new episodes" (off by default). A refresh that finds new episodes of
      such a podcast posts one notification per podcast; tapping it opens the app.
- [ ] Feeds' `podcast:chapters` (JSON chapters) and `podcast:transcript` links are kept per episode.
- [ ] An episode with feed chapters shows them in the player like a book's: chapter list (with each chapter's image),
      chapter name, end-of-chapter sleep. Chapters are fetched when the episode loads and cached on the phone.
- [ ] An episode with a transcript has "Transcript" in More. The sheet shows the text; for timed formats (WebVTT,
      SRT, Podcast Index JSON) the current line is highlighted and follows the audio, and tapping a line jumps
      there. HTML and plain text are shown as plain text.
- [ ] The speed sheet (player and podcast settings) has a Sound part: Skip silence, Voice boost, Mono, Even volume
      and EQ (Off, Clarity, Less boom). All are remembered per book and per podcast and go into `library.json`.

Out of scope:
- A free equalizer, balance, wake-up timer, Podcasting 2.0 tags other than chapters and transcript.
- Transcripts made on the phone (that would be AI).
- Auto-download on mobile data.

Logic the prototype does not show:
- The night timer starts only when playing starts from a pause, so turning the timer off keeps it off until the next play.
- Feed chapters without an end get the next chapter's start, the last one the episode's length once known.
  Chapters with `toc: false` are left out. Chapters that can't be fetched leave the episode without chapters.
- Mono mixes left and right into both ears for 16-bit stereo audio, at once, without a pause.
- Even volume and EQ use Android's `DynamicsProcessing` on the player's audio session (one compressor band plus a
  limiter; a few fixed EQ bands), so they work the same on every phone.

## Plan
Files to touch:
- `gradle/libs.versions.toml` (Media3 1.11.1).
- `settings/AppSettings.kt`, `player/NightSleep.kt` (new, pure), `player/PlaybackEngine.kt`, `player/PlaybackService.kt`,
  `ui/you/SettingsSections.kt`.
- `data/Podcast.kt`, `data/Episode.kt`, `data/Book.kt`, `data/AppDatabase.kt` (version 7), `data/PodcastDao.kt`,
  `data/BookDao.kt`.
- `podcast/AutoDownload.kt` (new, pure), `podcast/Podcasts.kt`, `podcast/NewEpisodesNotification.kt` (new).
- `podcast/FeedParser.kt`, `podcast/FeedChapters.kt` (new, pure), `podcast/Transcript.kt` (new, pure),
  `podcast/EpisodeExtras.kt` (new: fetch and cache).
- `player/SoundProfile.kt` (new, pure), `player/SoundEffects.kt` (new), `player/MonoAudioProcessor.kt` (new).
- `ui/player/PlayerSheets.kt`, `ui/player/TranscriptSheet.kt` (new), `ui/podcasts/PodcastSheets.kt`.
- `drive/LibrarySnapshot.kt`, `drive/DriveSync.kt` (new fields, defaulted, so older backups read fine).
- `res/values/strings.xml`.

Reused from the app: `SleepTimerLogic`, `Podcasts.download`, `PlayedDownloadsWorker`, `TransferNotification`'s
channel style, `ChaptersSheet`, `ToggleRow`, `Segmented`, `Sheet`.

Check per step: `NightSleepTest`, `AutoDownloadTest`, `FeedParserTest` (new tags), `FeedChaptersTest`,
`TranscriptTest`, `SoundProfileTest`, `MigrationTest` from version 6; CI green after each commit.

Risks:
- `DynamicsProcessing` values are chosen by ear on paper; they may need tuning on the phone.
- Feed chapter images are often large; they are shown small through Coil, which caches them.
