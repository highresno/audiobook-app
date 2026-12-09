# 0003: Google Drive backup and free up space

Date: 2026-12-10
Status: Accepted

## Context
Books are large. Magnus wants them off the phone when not needed, but never lost.

## Decision
- Scope drive.file. Visible folder "Lydbøker" with one subfolder per book.
- Every book uploads right after import (WorkManager, resumable, Wi-Fi only by default).
- "Free up space" is only offered when every file's Drive MD5 matches the local MD5.
- `library.json` with positions, bookmarks, custom names, covers and podcast subscriptions is backed up to the same folder.
- Podcast episodes never go to Drive.
- The OAuth project runs in Production mode.

## Why
drive.file needs no Google security review and only sees files the app made. The checksum rule makes data loss impossible by design. Testing-mode tokens expire after 7 days.
