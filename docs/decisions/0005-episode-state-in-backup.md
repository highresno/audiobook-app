# 0005: Keep listening state for podcast episodes in the library backup

Date: 2026-12-13
Status: Proposed (needs Magnus's yes; not built)

## Context
`library.json` holds followed podcasts but nothing about their episodes. After a restore on a new phone every
episode of every podcast shows as unplayed, half-heard episodes start from 0, and episode bookmarks (a feature most
podcast apps lack) are gone. ADR 0003 says "podcast episodes never go to Drive". That rule was about the audio
files; it does not say whether the small listening state may be backed up, so this needs a decision.
Found by the round 15 audit (B7).

## Decision (proposed)
- Never upload episode audio. ADR 0003 stays as it is for files.
- Add an optional `episodes` list to each `SnapshotPodcast` in `library.json`, only for episodes that were started,
  finished or bookmarked:
  `{ "guid": "...", "audioUrl": "...", "positionMs": 0, "played": true, "playedAt": 0, "bookmarks": [{ "positionMs": 0, "note": "...", "createdAt": 0 }] }`
- The field is additive. `LibrarySnapshotJson.VERSION` stays 1: older app versions ignore unknown keys, so a phone
  that has not updated yet can still read the backup.
- Restore matches an episode by guid, then by audio address without tracking parameters (the same rule the feed
  refresh uses), after the podcast's first feed refresh. Episodes the feed no longer lists are skipped.
- Size stays small: a few hundred bytes per started episode. Never-played episodes are left out.

## Why
A new phone should feel like the old one, for podcasts as much as for books. Backing up state, not audio, keeps
the "no episodes in Drive" promise for storage and cost while losing nothing the listener did. Keeping the format
additive avoids a version bump that would make older installs refuse the whole backup.
