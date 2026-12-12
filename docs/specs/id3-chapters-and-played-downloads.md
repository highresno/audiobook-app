# MP3 chapter marks and removing played downloads

## Spec
Prototype: none (an import detail and one You-tab setting). SPEC.md: "MP3 auto-chapters" and "downloads only when the user chooses". Round 13 audit §4.1 and §4.3.

Acceptance criteria:
- [x] An MP3 whose ID3v2 tag (version 2.3 or 2.4) has chapter frames (`CHAP`, from the ID3v2 Chapter Frame Addendum) keeps those chapters and their titles (`TIT2`) at import. Such a file is not searched for silences.
- [x] Chapter titles in ISO-8859-1, UTF-16 with a byte order mark, UTF-16BE and UTF-8 are read. A chapter without a title is named "Chapter N".
- [x] A file with no tag, a broken tag, or a tag over 32 MB gives no marks and is treated as before (one chapter per file, or found chapters for one long file).
- [x] The You tab has a Podcasts group with "Remove played downloads": Never (default), 1 day or 7 days.
- [x] Once a day, while the setting is on, played episodes whose last listening (or, if never listened to, whose download) is at least that long ago lose their download. They can still be streamed.
- [x] The episode in the player (the last one played) never loses its file this way.

Out of scope:
- Podcast chapters (`podcast:chapters` JSON, or CHAP frames in streamed episodes).
- A storage overview, or "remove all played downloads now".
- Putting the setting in `library.json`.

Logic the prototype does not show:
- `CTOC` frames are not needed: chapters are put in time order, which is what every player does in practice.

## Plan
Files to touch:
- `importer/Id3Chapters.kt` (new, pure: ID3v2 header, frames, unsynchronisation, CHAP and TIT2).
- `importer/BookImporter.kt` (MP3 files read their marks before the silence search).
- `podcast/PlayedDownloads.kt` (new, pure rule), `podcast/PlayedDownloadsWorker.kt` (new, daily WorkManager job).
- `data/PodcastDao.kt` (`downloaded()`), `settings/AppSettings.kt` (`removePlayedAfterDays`), `AudiobookApp.kt` (schedules or cancels the job as the setting changes).
- `ui/you/SettingsSections.kt` (`PodcastsSection`), `ui/you/YouScreen.kt`, `strings.xml`.

Tests:
- `Id3ChaptersTest`: version 2.3 and 2.4 tags built in the test, UTF-16 titles, untitled chapters, no tag and a cut-off tag.
- `PlayedDownloadsTest`: off removes nothing, the time limit, never-listened episodes, unplayed ones, and the item in the player.
