# Step 4d: Home-screen widget

## Spec
Prototype: `docs/prototype/index.src.html` (`youScreen`, "Home screen widget": cover, title, author or podcast, a sleep timer button and a round play button on a raised card). SPEC.md build order 4: "widget". Magnus's vision: "a home-screen widget with cover, play, skip and sleep timer".

Acceptance criteria:
_Ticked in round 14 (2026-12-13) where the code does it; nothing here has been tried on a phone yet._

- [x] A resizable home-screen widget, 4 × 2 cells by default, on a raised card in the app's colours (light or dark with the phone).
- [x] It shows the cover, title and author (or podcast name) of the book or episode playing now, or the last one played.
- [x] Buttons: skip back, play/pause (the round filled button), skip forward, and sleep timer. The skip labels follow the chosen skip intervals ("-15", "+30").
- [x] Play works also when the app is closed: it continues the last book or episode, the same way a headset's play button does.
- [x] Sleep timer opens the app on the player with the sleep timer sheet. The moon is the accent colour while a timer runs.
- [x] Tapping the cover or title opens the app on the player.
- [x] With nothing ever played: the app name, "Nothing playing yet", no controls; tapping opens the app.
- [x] The widget follows play/pause, item changes, title or cover edits and the sleep timer, without updating on every position tick.
- [x] Every button has a content description for TalkBack.

Out of scope:
- A progress bar (it would need updates every few seconds).
- Starting a sleep timer straight from the widget without opening the app (the sheet has several choices).

Logic the prototype does not show:
- Play/pause goes through Android's media button path (Media3 `MediaButtonReceiver`), so a closed app starts its playback service and notification like for a Bluetooth headset. Skips go straight to the engine when an item is loaded; when nothing is loaded they do nothing.
- The cover is a small bitmap (at most 256 px) so it stays within the widget's memory limit.

## Plan
Files to touch:
- New `widget/` package: `NowPlayingWidget` (the `AppWidgetProvider`, also receives the skip actions), `WidgetRenderer` (builds the `RemoteViews`, loads the cover), `WidgetInfo` (pure: what to show, tested).
- `AppContainer.kt`: watches the engine's state (only the fields the widget shows) and the skip settings, and redraws the widget.
- `MainActivity.kt` + `ui/AppShell.kt` + `ui/player/PlayerScreen.kt`: an "open player" / "open sleep timer" intent from the widget.
- Resources: `layout/widget_now_playing.xml`, `xml/now_playing_widget_info.xml`, widget drawables and colours (light + night), strings.
- `AndroidManifest.xml`: the widget receiver.

Reused from the app:
- `ListeningStore.lastPlayedId` / `load`, `PlaybackEngine.state`, `skipBack` / `skipForward`, the existing `MediaButtonReceiver` and `onPlaybackResumption`.
- Icons `ic_player_play_filled`, `ic_player_pause_filled`, `ic_moon`; the `skip_back_label` / `skip_forward_label` strings.

Check per step:
1. ktlint on changed files; `WidgetInfoTest` with kotlinc.
2. CI: lint (RemoteViews layouts only use supported views), unit tests, APK.

Risks:
- Starting playback from a widget relies on Android's exemption for widget taps; the media button path is the same one headsets use.
- Launchers cache the last drawn widget; after a phone restart it shows the last state until the app runs again.
