# Step 2: Google Drive backup

## Spec
Prototype: `docs/prototype/index.html` (first run, book page storage line, Free up space, Download, You tab Drive row). Decision: `docs/decisions/0003-drive-backup-and-offload.md`.

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] First run offers "Connect Google Drive" or "Not now". Connecting asks for the drive.file permission only.
- [x] The app creates a visible folder "Lydbøker" with one subfolder per book.
- [x] Every imported book uploads in the background (WorkManager), Wi-Fi only by default, survives app close and network loss (resumable upload).
- [x] Tiles and the book page show upload progress; the book page says "On this phone and in Drive", "Uploading 42%", "In Google Drive only" or "On this phone only".
- [x] "Free up space" is only offered when every file's Drive MD5 matches the local MD5, and it re-checks before deleting.
- [x] A freed book shows a dimmed cover and a Download button; downloading resumes after interruption and verifies MD5.
- [x] `library.json` (books, chapters, positions, bookmarks, custom names, cover files) is written to "Lydbøker" at most every few minutes after changes.
- [x] On a fresh install, connecting Drive with an empty library restores books from `library.json` as "In Google Drive only".
- [x] Books imported before Drive was connected upload when it is connected.
- [x] If Google access is lost (revoked or expired), the app says so and offers Reconnect.
- [x] You tab: Drive status, Back up now, Wi-Fi only switch.

Out of scope:
- Podcasts in Drive (never). Multi-device sync. Choosing another folder.

Logic the prototype does not show:
- Uploads run as a foreground worker with a notification so Android does not kill long uploads.
- A book that is loaded in the player is unloaded before its files are freed.

## Plan
Files to touch:
- `drive/DriveAuth.kt` (Identity AuthorizationClient, scope drive.file), `drive/DriveApi.kt` (REST v3 over OkHttp: folders, resumable upload, metadata, ranged download, small JSON file create/update).
- `drive/UploadBookWorker.kt`, `drive/DownloadBookWorker.kt`, `drive/LibraryBackupWorker.kt`, `drive/DriveSync.kt` (enqueue, offload, restore library, connect).
- `drive/LibrarySnapshot.kt` (serializable model, pure, unit tested), `drive/Md5.kt`, `drive/ContentRange.kt` (pure, unit tested).
- `data/`: BookFile gets `uploadSessionUri`; Book gets `coverDriveId`, `coverDrivePath`; Room migration 1→2. `settings/AppSettings.kt` (DataStore: drive connected, skipped, root folder id, Wi-Fi only, needs reconnect).
- UI: first-run screen, storage line and actions on the book page, progress on tiles, Drive section on the You tab.
- Release signing from GitHub secrets (falls back to debug signing when the secrets are missing).

Reused from the app: BookImporter.bookDir, BookEditor, PlaybackEngine.unload, Sheet, ListRow, ProgressLine, PrimaryButton.

Check per step:
1. Pure parts (snapshot round trip, MD5, Content-Range parsing) with unit tests.
2. CI build green after each chunk.
3. On the phone: connect, import, watch upload, free up, download, reinstall and restore.

Risks:
- Google Cloud setup is manual (Magnus). Without the Android OAuth client the sign-in fails with a clear error.
- Signing: the SHA-1 registered in Google Cloud must match the APK. CI must sign with the release key.
