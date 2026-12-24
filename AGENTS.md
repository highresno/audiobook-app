# Audiobook

Android app (Kotlin, Jetpack Compose, Media3) for one person: audiobooks and podcasts in one player. UI text in English. Talk to the owner (Magnus) in Norwegian.

## Commands
- Format: `./gradlew ktlintFormat`
- Check (must pass before you finish): `./gradlew ktlintCheck lintDebug testDebugUnitTest`
- Run one test: `./gradlew testDebugUnitTest --tests "<ClassName>"`
- Build APK: `./gradlew assembleDebug`

## Workflow
- Use the `app-workflow` skill. Light lane for small changes, full lane for new features.
- Work on the `experimental` branch. Never commit to `main` unless asked to merge.
- `SPEC.md` and `docs/prototype/` are the frozen spec. Changes to them are deliberate and need Magnus's yes.
- Read `GLOSSARY.md` before naming anything. One concept has one name.
- Search the app for existing code and `COMPONENTS.md` before building anything similar.
- All user-visible strings live in `res/values/strings.xml`. Never hardcode text in composables.
- Colours, spacing, radii and motion come from the theme tokens (`ui/theme/`), which mirror the Refined Futurism kit in `docs/prototype/kit/tokens.css`.
- Commit first lines are plain English sentences a user would understand.

## Gotchas
- Cloud sessions can build: dl.google.com is reachable, so install the command-line tools and `platforms;android-36`. When Maven Central answers 429, use its mirror `https://maven-central.storage-download.googleapis.com/maven2/` in an init script, not in the repo.
- When CI fails, read the job log with `gh api repos/highresno/audiobook-app/actions/jobs/<id>/logs`; the step "Show lint and test problems" prints lint errors and failing tests. Artifacts can't be downloaded from the cloud.
- When a class uses Media3 APIs marked `@UnstableApi`, annotate the class with `@OptIn(UnstableApi::class)`, or lint fails.
- Google Drive: never delete the local copy of a book before the Drive copy's MD5 matches the local file.
- The Google Cloud OAuth project must be in Production, not Testing, or sign-in expires after 7 days.

## Decisions
- See `docs/decisions/`. Accepted decisions are binding. If a task conflicts with one, stop and say so.
