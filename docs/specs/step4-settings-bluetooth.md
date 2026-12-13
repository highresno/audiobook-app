# Step 4c: Playback settings, theme and Bluetooth auto-resume

## Spec
Prototype: `docs/prototype/index.src.html` (`youScreen`: the "Playback", "Resume when connected" and "Appearance" groups). SPEC.md: "You … settings: skip intervals, smart rewind, auto-resume Bluetooth devices, Wi-Fi only uploads, theme"; "Skip intervals default back 15 s, forward 30 s, configurable"; "Bluetooth auto-resume only for devices Magnus has chosen (CompanionDeviceManager)"; "library.json holds … settings".

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] You tab, group "Playback": Skip back (10 s / 15 s / 30 s) and Skip forward (15 s / 30 s / 60 s) as segmented choices, and a Smart rewind switch with the hint "3 s after a short pause, up to 30 s after a night".
- [x] The player's skip buttons, their TalkBack labels, the lock screen, notification and Bluetooth skips all use the chosen intervals at once.
- [x] With Smart rewind off, Play after a pause continues exactly where it stopped.
- [x] You tab, group "Appearance": Theme with System / Light / Dark. The whole app follows it at once.
- [x] Skip intervals, smart rewind, theme and the Wi-Fi rule go into library.json and come back on a fresh install's first connect.
- [x] You tab, group "Resume when connected" (Android 13+): one switch row per chosen device and "Add device", which opens Android's own device picker (no Bluetooth permission needed). With a device's switch on, connecting it resumes the last book or episode, if nothing is playing.
- [x] Auto-resume only plays once the phone's audio actually goes to a Bluetooth device, so it never starts on the phone speaker when the earbuds are merely nearby.

Out of scope: the widget and Android Auto (next slices of step 4); removing a device (turn its switch off instead); auto-resume on Android 12 and older.

Logic the prototype does not show:
- Devices are phone-specific (an Android pairing), so they are not in library.json.
- A device that connects twice within a minute resumes once.

## Plan
Files to touch:
- `settings/AppSettings.kt`: playback preferences, theme, resume devices.
- `player/PlaybackSettings.kt`, `player/PlaybackEngine.kt` (settings become live; smart rewind switch), `AppContainer.kt` (feeds the engine).
- `resume/AutoResume.kt` (CompanionDeviceManager: add device, observe presence), `resume/AutoResumeService.kt` (CompanionDeviceService: device appeared → wait for Bluetooth audio → play through a MediaController), `resume/ResumeRules.kt` (pure, tested).
- `drive/LibrarySnapshot.kt`, `drive/DriveSync.kt` (settings in library.json, restored on first connect), `AppContainer.kt` backup watcher.
- UI: `ui/you/YouScreen.kt`, new `ui/you/SettingsSections.kt`, `MainActivity.kt` (theme), `ui/player/PlayerScreen.kt` (skip labels from settings), `strings.xml`, `AndroidManifest.xml`.

Reused: `ToggleRow`, `ListRow`, `Segmented`, `AudiobookTheme`, `PlaybackService` session.

Android limits checked:
- Android 12+ forbids starting a foreground service from the background, except for apps with a CompanionDeviceManager association that hold `REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND` and are woken by their `CompanionDeviceService`. That is the path used here, so the media notification (a `mediaPlayback` foreground service) can start when the car or earbuds connect.
- Presence observation by association needs Android 13 (`onDeviceAppeared(AssociationInfo)`); Android 16 uses `ObservingDevicePresenceRequest` and `onDevicePresenceEvent`.
- Adding a device needs Location turned on (Android's own rule for the picker).

Check per step:
1. `ResumeRulesTest`, snapshot settings round trip.
2. CI: ktlint, lint, unit tests, assembleDebug.

Risks:
- Presence for classic Bluetooth depends on the phone maker's Android; it can only be tested on the phone.
