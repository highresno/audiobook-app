# Ambience: background sound under the narration

Agreed with Magnus on 2026-12-18 (two grill rounds in the thread "Planlegge innebygget ambient-musikk").
Decision record: `docs/decisions/0008-ambience.md` (Accepted).

## Spec
Prototype: none. Ambience is a new part of the existing speed sheet, built from the sheet's own rows
(`Segmented`-style choice chips and a slider), so it keeps the calm look.

Acceptance criteria:
- [ ] The speed sheet (player, and a podcast's settings) has an **Ambience** part under Sound: a row of choices and
      one **Volume** slider. Default for every book and podcast: **Off**.
- [ ] The Speed button shows a small wave icon while the item has ambience on. Nothing else in the player changes.
- [ ] Two kinds of ambience:
  - **Sounds**, made by the app itself, work at once and offline: Rain, Fireplace, Wind, Space hum.
  - **Music**: Sci-fi, Fantasy, Drama, Thriller, Mystery, Calm, plus Forest (birds, leaves and a stream).
    Original tracks made by the repo's own generator (`tools/ambience/compose.py`), so they are CC0 and need no
    credit; the moods' sources can be swapped for recorded CC0 tracks later by changing the release files. Each mood has **3 tracks**, played one after another in a
    shuffled order; each track fades in and out softly, so the change is a gentle dip, and a 10-hour book doesn't
    repeat the same 4 minutes. A mood (~10 MB) is
    downloaded the first time it is chosen, on Wi-Fi or mobile data, and kept on the phone. While it downloads the
    chip shows a small progress ring; the narration is never held up.
- [ ] Books can use every ambience. Podcasts offer the Sounds only (Rain, Fireplace, Wind, Space hum).
- [ ] Choice and volume are remembered per book and per podcast, like speed, and go into `library.json`.
      The downloaded music files never go to Drive.
- [ ] Settings → Playback has **Automatic ambience** (off by default). When on, a book whose ambience the listener
      has never chosen gets the mood that fits its genre (table below), shown in the sheet with a small "Auto" tag.
      A genre that fits no mood, or no genre, means Off. Choosing anything by hand (Off included) ends Auto for that
      book for good. Podcasts never get automatic ambience.
- [ ] Each book stores its genre (Google Books `categories`, iTunes `primaryGenreName`, Open Library `subjects`),
      fetched at import and once in the background for books already in the library. The genre can be seen and
      changed in Edit. Genre goes into `library.json`.
- [ ] Volume is relative to the narration: 0–100 %, starting at 20 %. Changing it is heard at once.
- [ ] **Even level across books:** the app measures how loud each book's narration is and scales the ambience so 20 %
      sounds the same in a quiet and a loud book. No ducking: the ambience level does not move while someone speaks.
- [ ] Ambience plays only while the narration plays: it starts, pauses and stops with it (play, pause, end of book,
      Bluetooth and car buttons, lock screen). Seeking, skipping and chapter jumps never touch it; it just loops on.
- [ ] Start and stop fade over about 2 s, so it never cuts in or out hard. Loops are seamless.
- [ ] The sleep timer's fade lowers ambience together with the voice, and both stop together.
- [ ] Switching to another book or episode switches to that item's ambience (or silence) with a short crossfade.
- [ ] Ambience never asks for audio focus of its own and never pauses other apps; it follows the narration's focus.
      (The "mix with other apps" switch from the other thread applies to the whole app unchanged.)
- [ ] Settings → Playback, under Automatic ambience: a "Downloaded ambience" row with the space the music takes,
      and "Remove". Shown only when something is downloaded.
- [ ] No network or a failed download: the chip shows "Couldn't download – Tap to retry"; nothing else changes.

Out of scope:
- Ducking (lowering ambience while the narrator speaks): Magnus chose even level only. Ambience also doesn't
  duck for a navigation prompt (the narration does); it is quiet already.
- Automatic ambience for podcasts.
- Ambience per chapter, several layers at once, a custom mixer, the listener's own music files.
- Ambience in the home widget or in Android Auto's browse tree (it still plays in the car, chosen on the phone).
- Pixabay or other "free to use" libraries whose licence forbids sharing the files themselves: the repo is public.

Logic the prototype does not show:
- Genre to mood (case-insensitive word match on the stored genre; first match wins, in this order):
  | Words in genre | Mood |
  | --- | --- |
  | science fiction, sci-fi, space, cyberpunk, dystopia | Sci-fi |
  | fantasy, magic, dragons, epic | Fantasy |
  | horror, thriller, suspense, crime | Thriller |
  | mystery, detective, noir, whodunit | Mystery |
  | nature, outdoors, wilderness | Forest |
  | romance, feel-good, humor, humour, cozy | Calm |
  | drama, literary, historical fiction, family saga, fiction / war | Drama |
  | anything else (non-fiction, biography, self-help, business…) | Off |
- Loudness: on first play the app decodes three 20 s pieces spread over the book (MediaExtractor + MediaCodec, off
  the main thread), takes their RMS level and stores it as `Book.loudnessDb`. Ambience gain = slider × a factor that
  puts it the same number of dB under the narration in every book. Until measured, the factor is 1. Music tracks are
  levelled to the same target when the release is made; generated sounds are levelled in code.
- **Sounds** are synthesised in Kotlin (`AmbienceSynth`, pure and unit-tested): filtered noise for rain and wind,
  brown noise with random crackles for the fireplace, slow detuned sine drones for space hum. Each has slow random
  movement so it never sounds like a short loop. Played through an `AudioTrack` on its own thread.
- **Music** files are OGG Opus (96 kb/s, 4 min, soft 4 s ends), ~3.5 MB each, ~10 MB per mood, ~72 MB for all
  seven. The "Ambience music" workflow renders them from `tools/ambience/compose.py` and publishes them as assets on
  the GitHub release `ambience-v1`, with an `ambience.json` manifest (mood, file, size, MD5, licence, source). A download is kept only if its MD5 matches. The app updater (`Releases.parse`) already skips
  releases whose tag is not `vX.Y.Z` or that have no APK, so it never sees this one.
- Licences: CC0 only (no credit needed). The source of each track is in `ambience.json` and
  `docs/ambience-sources.md`.
- Music plays through a second, small ExoPlayer with `REPEAT_MODE_ONE`, `handleAudioFocus = false`, usage MEDIA,
  content type MUSIC. Its volume = ambience volume × the voice's sleep-fade volume.
- Ambience volume is applied after the voice's own Sound effects, so voice boost, EQ and even volume shape only the
  voice.

## Plan
Files to touch:
- `player/Ambience.kt` (new, pure): the list of ambiences (id, kind Sound/Music, books-only flag), defaults, volume math.
- `player/AmbienceSynth.kt` (new, pure): the four generated sounds as PCM blocks.
- `player/AmbiencePlayer.kt` (new): AudioTrack for Sounds, ExoPlayer for Music, fades and crossfades.
- `player/AmbienceLibrary.kt` (new): manifest, download with MD5 check, storage size, remove all.
- `player/GenreMood.kt` (new, pure): genre to mood table. `player/Loudness.kt` (new): measure a book's level.
- `metadata/`: keep the genre from each source; a one-time background fill for existing books.
- `settings/AppSettings.kt` (Automatic ambience), `ui/library/` Edit (genre field), `ui/player/PlayerScreen.kt` (icon).
- `player/PlaybackEngine.kt`: follow play/pause/stop and item changes; pass the sleep-fade volume.
- `data/Book.kt`, `data/Podcast.kt`, `data/AppDatabase.kt` (version 10: `ambience TEXT` (null = never chosen, so
  Auto may apply), `ambienceVolume INTEGER`; Book also `genre TEXT`, `loudnessDb REAL`).
- `drive/LibrarySnapshot.kt`, `drive/DriveSync.kt`: two new defaulted fields per book and podcast.
- `ui/player/PlayerSheets.kt` (Ambience part), `ui/podcasts/PodcastSheets.kt`, `ui/you/SettingsSections.kt` (Downloaded ambience row).
- `res/values/strings.xml`, `GLOSSARY.md` (Ambience row), `SPEC.md` (one line under Player, after Magnus's go).
- `tools/ambience/compose.py` and `.github/workflows/ambience.yml` (renders the 21 tracks and publishes release
  `ambience-v1` with `ambience.json`); `docs/ambience-sources.md`.

Reused from the app: the speed sheet's Sound part and `SoundChoices` pattern (remembered per item), `ToggleRow`,
`Segmented`, `SleepTimerLogic.volume`, `Md5`, OkHttp client, the episode download's progress style.

Check per step:
1. `GenreMoodTest` (every row, order, Off), `AmbienceTest` (defaults, Auto vs own choice, podcast list,
   volume × fade × loudness factor), `AmbienceSynthTest` (no clipping, no silence, no DC drift,
   blocks join without clicks).
2. `MigrationTest` from version 9; `LibrarySnapshot` round-trip test with and without the new fields.
3. `AmbienceLibraryTest` (manifest parse, MD5 mismatch rejected, size sum).
4. CI green after each commit; then Magnus listens on the phone.

Risks:
- Generated sounds are made on paper; they will need tuning by ear on the phone (like `SoundProfile`).
- Genre data from the catalogues is uneven ("Fiction" alone is common), so many books will land on Off; the
  genre is editable for that reason.
- The music is generated, not played by people; Magnus should hear it, and any mood can be replaced later.
- A second audio stream costs some battery; small for an AudioTrack, a bit more for Opus decoding.
- Some Bluetooth car units mix two streams oddly; ambience volume is easy to set to 0 per book.
