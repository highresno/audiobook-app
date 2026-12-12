# MP3 auto-chapters

## Spec
Prototype: none (an import detail). SPEC.md: "MP3 auto-chapters" — MP3 books without chapters are split into chapters automatically, and the chapters can be renamed.

Acceptance criteria:
- [x] A book in one long audio file without chapter marks (at least 40 minutes, typically an MP3 book in one file) gets chapters at its long silences when it is imported. A folder of several files keeps one chapter per file, named after its files, as SPEC says (round 9).
- [x] A pause must last at least 2 seconds to count; the pauses between sentences never do.
- [x] No chapter is shorter than 5 minutes, and no break is within 5 minutes of the file's start or end. Where two pauses compete, the longer one wins.
- [x] A chapter starts 0.3 s before the voice comes back, so its first word is never cut.
- [x] The silence level follows the recording: the file's quietest 5 % plus 8 dB, kept between -60 and -35 dBFS, so both studio-quiet and noisy recordings work.
- [x] If the file can't be decoded, or has no usable pauses, it is cut into even parts of about 30 minutes instead.
- [x] Chapters are named "Chapter 1", "Chapter 2"… and can be renamed in the player's Chapters sheet.
- [x] The import banner shows "Finding chapters · N%" while the file is read; Cancel stops it, and the import notification keeps the app alive meanwhile.
- [x] Files with embedded chapters (M4B), and folders of short MP3s (one chapter per file), are not changed.

Out of scope:
- ID3 CHAP frames in MP3 files (embedded MP3 chapters). Rare in practice; a later round can read them into the same chapter marks.
- Re-running the split on a book that is already imported.

Logic the prototype does not show:
- The whole file is decoded once with Android's own decoders (MediaExtractor + MediaCodec) and measured every 100 ms. A 10-hour MP3 takes roughly a minute or two on a phone.

## Plan
Files to touch:
- `importer/SilenceChapters.kt` (new, pure: threshold, silences, picking breaks, even parts, marks, `LevelMeter`).
- `importer/SilenceScanner.kt` (new, Android: decode to PCM and feed `LevelMeter`).
- `importer/BookImporter.kt` (`withFoundChapters` after reading durations and marks).
- `importer/ImportController.kt` (`ImportState.Copying.findingChapters`), `ui/AppShell.kt` (banner text), `strings.xml`.

Reused from the app:
- `ChapterPlan.build` turns the found marks into book chapters, as it does for M4B marks.
- `ImportService` keeps the app in the foreground while the file is read.
- The Chapters sheet's Rename.

Check per step:
1. `SilenceChaptersTest`: synthetic loudness with long and short pauses, minimum chapter length, start/end margins, noisy recordings, even parts, names, and `LevelMeter` on a sine and on silence.
2. CI: compile, lint, unit tests.

Risks:
- Some decoders give float PCM instead of 16-bit: both are handled from the output format.
- A narrator who pauses 2+ s inside chapters gives extra breaks; the 5-minute minimum and longest-pause-first keep this in check, and chapters can be renamed.
