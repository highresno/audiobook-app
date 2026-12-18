# Ambience: background sound under the narration

Agreed with Magnus on 2026-12-18 (grill round in the thread "Planlegge innebygget ambient-musikk").
Decision record: `docs/decisions/0008-ambience.md` (Proposed until Magnus says go).

## Spec
Prototype: none. Ambience is a new part of the existing speed sheet, built from the sheet's own rows
(`Segmented`-style choice chips and a slider), so it keeps the calm look.

Acceptance criteria:
- [ ] The speed sheet (player, and a podcast's settings) has an **Ambience** part under Sound: a row of choices and
      one **Volume** slider. Default for every book and podcast: **Off**.
- [ ] Two kinds of ambience:
  - **Sounds**, made by the app itself, work at once and offline: Rain, Fireplace, Wind, Space hum.
  - **Music**, real CC0 tracks: Sci-fi, Fantasy, Drama, Thriller, Mystery, Calm, plus Forest (a field recording,
    because a forest can't be made convincingly). Each is downloaded the first time it is chosen and kept on the
    phone. While it downloads the chip shows a small progress ring; the narration is never held up.
- [ ] Books can use every ambience. Podcasts offer the Sounds only (Rain, Fireplace, Wind, Space hum).
- [ ] Choice and volume are remembered per book and per podcast, like speed, and go into `library.json`.
      The downloaded music files never go to Drive.
- [ ] Volume is relative to the narration: 0–100 %, starting at 20 %. Changing it is heard at once.
- [ ] Ambience plays only while the narration plays: it starts, pauses and stops with it (play, pause, end of book,
      Bluetooth and car buttons, lock screen). Seeking, skipping and chapter jumps never touch it; it just loops on.
- [ ] Start and stop fade over about 2 s, so it never cuts in or out hard. Loops are seamless.
- [ ] The sleep timer's fade lowers ambience together with the voice, and both stop together.
- [ ] Switching to another book or episode switches to that item's ambience (or silence) with a short crossfade.
- [ ] Ambience never asks for audio focus of its own and never pauses other apps; it follows the narration's focus.
      (The "mix with other apps" switch from the other thread applies to the whole app unchanged.)
- [ ] Settings gets one row, "Downloaded ambience", showing the space the music takes, with "Remove" (Settings has
      no Storage part today; the row goes with the download settings).
- [ ] No network or a failed download: the chip shows "Couldn't download – Tap to retry"; nothing else changes.

Out of scope:
- Automatic ambience from a book's genre (Magnus chose Off by default; a genre suggestion can come later).
- Ambience per chapter, several layers at once, a custom mixer, the listener's own music files.
- Ambience in the home widget or in Android Auto's browse tree (it still plays in the car, chosen on the phone).
- Pixabay or other "free to use" libraries whose licence forbids sharing the files themselves: the repo is public.

Logic the prototype does not show:
- **Sounds** are synthesised in Kotlin (`AmbienceSynth`, pure and unit-tested): filtered noise for rain and wind,
  brown noise with random crackles for the fireplace, slow detuned sine drones for space hum. Each has slow random
  movement so it never sounds like a short loop. Played through an `AudioTrack` on its own thread.
- **Music** files are OGG Opus (~96 kb/s, 3–5 min, made loopable), ~2–3 MB each, ~20 MB for all seven. They are
  assets on a dedicated GitHub release `ambience-v1` in this repo, with a `ambience.json` manifest (id, file, size,
  MD5, licence, source link). A download is kept only if its MD5 matches. The app updater (`Releases.parse`) already skips
  releases whose tag is not `vX.Y.Z` or that have no APK, so it never sees this one.
- Licences: only CC0 tracks (no credit needed). Their sources are listed in `ambience.json` and in
  `docs/ambience-sources.md`, so they can be checked later.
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
- `player/PlaybackEngine.kt`: follow play/pause/stop and item changes; pass the sleep-fade volume.
- `data/Book.kt`, `data/Podcast.kt`, `data/AppDatabase.kt` (version 10: `ambience TEXT`, `ambienceVolume INTEGER`).
- `drive/LibrarySnapshot.kt`, `drive/DriveSync.kt`: two new defaulted fields per book and podcast.
- `ui/player/PlayerSheets.kt` (Ambience part), `ui/podcasts/PodcastSheets.kt`, `ui/you/SettingsSections.kt` (Downloaded ambience row).
- `res/values/strings.xml`, `GLOSSARY.md` (Ambience row), `SPEC.md` (one line under Player, after Magnus's go).
- Release `ambience-v1` with the seven tracks and `ambience.json`; `docs/ambience-sources.md`.

Reused from the app: the speed sheet's Sound part and `SoundChoices` pattern (remembered per item), `ToggleRow`,
`Segmented`, `SleepTimerLogic.volume`, `Md5`, OkHttp client, the episode download's progress style.

Check per step:
1. `AmbienceTest` (defaults, podcast list, volume × fade), `AmbienceSynthTest` (no clipping, no silence, no DC drift,
   blocks join without clicks).
2. `MigrationTest` from version 9; `LibrarySnapshot` round-trip test with and without the new fields.
3. `AmbienceLibraryTest` (manifest parse, MD5 mismatch rejected, size sum).
4. CI green after each commit; then Magnus listens on the phone.

Risks:
- Generated sounds are made on paper; they will need tuning by ear on the phone (like `SoundProfile`).
- Picking seven good CC0 tracks takes judgement; Magnus should hear them before the release is final.
- A second audio stream costs some battery; small for an AudioTrack, a bit more for Opus decoding.
- Some Bluetooth car units mix two streams oddly; ambience volume is easy to set to 0 per book.
