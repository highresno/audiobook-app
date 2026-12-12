# Auto-update

Magnus asked (2026-12-12) for the app to update itself every time a change is pushed.

## Acceptance
- Every push to `main` or `experimental` that builds green publishes a GitHub release with a signed APK. versionCode is the CI run number.
- The app checks GitHub hourly and when it starts, downloads a newer build of its channel and installs it.
- It never installs while a book is playing or while the app is on screen; a ready update installs when the app goes to the background.
- When Android needs a tap (first update, or the app is not allowed to install silently) a notification opens the app and Android's install dialog.
- The You tab shows the version, the update status, release notes of the waiting update, "Allow app updates" if Android has not allowed it, and an "Experimental builds" switch.
- Downloads respect "Upload on Wi-Fi only". The APK's size and SHA-256 are checked before install.
- An APK Android refuses as broken or incompatible is not retried automatically.

## Out of scope
- Rollback to older builds, a version list. Silent install the first time (Android does not allow it).
