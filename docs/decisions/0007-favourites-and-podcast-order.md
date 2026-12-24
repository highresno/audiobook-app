# 0007: Favourite episodes, podcast order and the You tab's gear

Date: 2026-12-16
Status: Accepted (Magnus, grill round 2026-12-16)

## Context
Magnus wanted to keep good podcast episodes, choose the order of the Podcasts tab himself, and reach Settings and
the app update faster. The frozen prototype has no header buttons on You and sorts podcasts A to Z.

## Decision
- **You:** a gear top right opens Settings. The Settings row at the bottom of You is gone (one way in).
- **Settings:** the installed version with its Check / Download / Install row comes first. The channel and
  auto-install switches follow right below it (ADR 0009; they were further down at first).
- **Favourite episodes:** a heart in the episode sheet and in the player's More (`Episode.favouritedAt`). Rows show
  a small heart. Each podcast page gets an All / Favourites filter once it has a favourite. The Podcasts tab gets a
  Favourites row under Up next once there is one, newest favourite first. A favourite is never pruned when it
  leaves the feed.
- **Podcast order:** long-press a podcast and drag it, in the list and in the grid (`Podcast.sortOrder`). New
  podcasts go last. The update keeps today's A to Z order as the starting order.
- **Backup:** each podcast in `library.json` carries `sortOrder` and its `favourites` (guid, audio address, time).
  A restore marks them after the podcast's first feed refresh, matched like a refresh matches episodes.
  `LibrarySnapshotJson.VERSION` stayed 1 here: this was a small part of ADR 0005, accepted later (version 2) for the
  rest of the episode state. An older app would drop the new keys at its next backup, which only matters with two phones on
  different versions.

## Why
Small, calm additions that match how the rest of the app works: hearts in sheets rather than on every row, rows
that only appear once used, and long-press drag as Up next already does.
