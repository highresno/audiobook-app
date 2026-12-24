# 0009: Fewer taps and quieter screens

Date: 2026-12-24
Status: Accepted (Magnus, 2026-12-24, after the review by four independent agents)

## Context
The review found an app that has everything and works, but where common things took more taps than needed (a
bookmark, a note, moving a file to a chapter), the same thing was offered in several places, and new episodes were
spread over every podcast's own page. Magnus wanted it more efficient and said yes to all of it.

## Decision
- **Player:** Speed, Bookmark, Sleep below the controls; audio output moves to More. A bookmark is one tap, with
  "Add note" in its toast. Big jumps can be undone. The title opens the item's page.
- **Speed sheet:** only speed and skip silence. Sound and Ambience are rows with their own sheets, so ADR 0008's
  "in the speed sheet" now means one tap further in, with what is on shown in the row.
- **One place per thing:** Continue is hidden while the mini player has the item; the dashed tiles show only in an
  empty list; Drive shows on You only when it needs attention; the night timer lives in the sleep sheet; the
  update choices sit with the update (changes ADR 0007).
- **Podcasts:** new episodes of every podcast come first. New means not played and not looked at, not "since the
  podcast was last opened". Download moves from the row to the episode's sheet.
- **Automatic downloads** are the app's to remove, and the listener's no is remembered
  (`Episode.autoDownloaded`, `downloadDeclined`). Changes ADR 0006.
- **`ListenSession.awakeMs`:** where the listener last touched the sleep timer, so Go back lands there.

## Why
Each change either removes a tap from something done daily or removes a second copy of something. Nothing the app
could do is gone.
