# 0006: Listening extras beyond the first SPEC

Date: 2026-12-16
Status: Accepted (Magnus, grill round 2026-12-16)

## Context
SPEC.md was frozen on 2026-12-10. A research round on other audiobook, podcast and music apps found features that
fit a one-person player without AI or a server. Magnus picked the ones with the highest gain.

## Decision
- Sleep timer at night: optional, starts by itself between two chosen hours with the last length. Android Auto
  stops a running timer and blocks the night timer.
- Podcasts: optional per-podcast automatic downloads (Wi-Fi, 3 unplayed), optional per-podcast new-episode
  notifications, and played downloads removed after 1 day by default (was never).
- Podcasting 2.0: read `podcast:chapters` and `podcast:transcript` from feeds and show them in the player. No
  transcription on the phone.
- Sound per book and podcast: mono, even volume and three EQ presets, beside skip silence and voice boost.
- Media3 moves to 1.11; all playback stays inside the Media3 `MediaSessionService` (Android 17 background audio).

## Why
Each item is a small, self-contained setting that other apps' users ask for most, and all stay off or quiet by
default, so the player keeps its calm look. Downloads stay off Drive (ADR 0003 is unchanged).
