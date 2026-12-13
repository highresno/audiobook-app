# Step 4b: Listening stats and History

## Spec
Prototype: `docs/prototype/index.src.html` (`youScreen`: "Last 7 days", the week bars, the four figures, the History list with Go back). SPEC.md "You" (listening stats: this week, streak, totals; history), "Player" (History sheet: undo a mis-seek) and the data model's `ListenSession` (itemId, startedAt, endedAt, fromMs, toMs).

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] Every unbroken stretch of playing is saved as a `ListenSession`: from play (or a seek) to the next pause, seek, sleep timer stop, end of item or switch to another item. Taps shorter than 2 s are not saved.
- [x] You tab, at the top: "Last 7 days" with the total, seven bars (today in accent, the rest quiet), and four figures: books finished this year, listening streak, podcasts this week, time saved by speed and silence. Before anything is played: one calm line instead of empty charts.
- [x] History lists big moves (60 s or more, played or paused) and sleep timer stops, newest first, with the item, day and time, and Go back.
- [x] Go back loads the item if needed and returns to where the listener was. On the You tab it opens the player.
- [x] The player's More sheet has History for the item playing now (books and episodes).
- [x] Sessions older than two years are deleted at start.

Logic the prototype does not show:
- A jump is found by comparing where a stretch begins with where the previous stretch of the same item ended. That catches seeks made while paused too, and never counts switching between items.
- Skips (15/30 s) and smart rewind are under 60 s, so they are not listed. Starting over after finishing is not a jump.
- Sleep timer stop: Go back returns to where that stretch of listening began.
- Streak: days in a row with at least a minute, ending today, or yesterday when nothing was played yet today.
- Time saved: item time heard minus real time, capped at what 3x speed allows, so a missed seek can't count.
- Books finished counts books whose session ended at the end this year (only from this version on).
- Stats stay on the phone; they are not part of library.json.

## Plan
Files:
- `data/ListenSession.kt` (entity, `SessionEnd`, `SessionRow`, `ListenSessionDao`), `data/AppDatabase.kt` (version 5, migration 4→5, covered by `MigrationTest`).
- `player/SessionRecorder.kt` (opens and closes sessions), `player/PlaybackEngine.kt` (calls it on play, stop, seek; `goBack`).
- `stats/ListeningStats.kt` (`Stats.compute`) and `stats/History.kt` (`History.events`), both pure and unit-tested.
- UI: `ui/you/StatsSection.kt`, `ui/you/HistoryList.kt` (`HistoryRows`, `HistorySheet`), `ui/you/YouScreen.kt`, `ui/player/PlayerSheets.kt` + `PlayerScreen.kt` (History row and sheet), `ui/theme/Type.kt` (`display`), `strings.xml`.

Checks: `StatsTest`, `HistoryTest`, `SessionRecorderTest`, `MigrationTest` (1→5), then CI.

Risks:
- A seek while streaming briefly stops playing (buffering). The recorder closes the stretch at the seek first, so the buffering pause only leaves a stretch under 2 s, which is dropped.
