# 0005: Keep listening state for podcast episodes in the library backup

Date: 2026-12-13
Status: Accepted 2026-12-24 with option 1 (Magnus's yes to everything in the four-agent review, which listed this); built the same day

## Context
`library.json` holds followed podcasts but nothing about their episodes. After a restore on a new phone every
episode of every podcast shows as unplayed, half-heard episodes start from 0, and episode bookmarks (a feature most
podcast apps lack) are gone. ADR 0003 says "podcast episodes never go to Drive". That rule was about the audio
files; it does not say whether the small listening state may be backed up, so this needs a decision.
Found by the round 15 audit (B7).

## Decision
- Never upload episode audio. ADR 0003 stays as it is for files.
- Add an optional `episodes` list to each `SnapshotPodcast` in `library.json`, only for episodes that were started,
  finished or bookmarked:
  `{ "guid": "...", "audioUrl": "...", "positionMs": 0, "played": true, "playedAt": 0, "bookmarks": [{ "positionMs": 0, "note": "...", "createdAt": 0 }] }`
- Older app versions must not quietly erase the new list. An older app reads `library.json` with unknown keys
  ignored and, at its next backup, writes the file again without them: the episode state would be lost the moment
  a phone that hasn't updated yet backs up. Two ways to close that hole (option 1 was chosen):
  1. **Bump `LibrarySnapshotJson.VERSION` to 2.** Older apps already refuse to overwrite a newer `library.json`
     (`isNewer`), so they stop backing up instead of stripping it. Simple and safe; the cost is that an old phone
     can't restore from a version 2 file until it updates (it offers the update anyway).
  2. **Keep unknown keys.** The writer reads the existing file first and copies back any top-level or per-podcast
     key it doesn't know. Old and new apps then share one file, but every older version must already do this, so it
     only protects versions released after the change.
  Option 1 was chosen. Only one phone is involved, and the in-app updater keeps it current.
- Restore matches an episode by guid, then by audio address without scheme, query or case (`EpisodeMatch`, the
  rule the feed refresh uses since round 17), after the podcast's first feed refresh. Episodes the feed no longer
  lists are skipped. The refresh also prunes episodes that left the feed only when nothing depends on them (never
  started, not played, not downloaded, not queued, no bookmark), so every episode this backup would hold survives.
- Size stays small: a few hundred bytes per started episode. Never-played episodes are left out.

## Why
A new phone should feel like the old one, for podcasts as much as for books. Backing up state, not audio, keeps
the "no episodes in Drive" promise for storage and cost while losing nothing the listener did. A version bump means an
older install refuses (rather than damages) the new file, which is the safe failure for a backup.

## History
- Round 16 audit: the first draft kept VERSION 1 and relied on older apps ignoring unknown keys. They do ignore
  them when reading, but then drop them when writing, so the draft was changed to the options above.
