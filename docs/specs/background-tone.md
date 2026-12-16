# Background tone

## Spec
Prototype: none; decided with Magnus in a grill round on 2026-12-16.

Acceptance criteria:
- [ ] Settings → Appearance has a "Background tone" slider under Theme, steps 0–10, 5 is the kit's own colours.
- [ ] The slider shows and changes the step of the theme on screen; light and dark keep their own step.
- [ ] 0 is always darkest and 10 lightest, in both themes.
- [ ] Steps are clearly visible (changed 2026-12-16, Magnus found the first version too subtle): colours are mixed
      towards black or white, 6 % per step on the side with room, 16 % per step on the side near black/white.
      Light at 0 is a clear grey, dark at 10 a clear charcoal.
- [ ] Background, surfaces and borders move; muted text and control outlines move only when that keeps them
      readable; body text and accents stay.
- [ ] The change shows live while dragging, across the whole app, including the player's cover glow (dark) and
      pastel wash (light).
- [ ] Both steps are backed up in `library.json` and restored on a fresh install.

Out of scope:
- True contrast (text against background) and pure black OLED mode.
- A slider for the theme not on screen.

## Plan
Files to touch:
- `ui/theme/BackgroundTone.kt` (new): step → channel shift, `ColorTokens.withTone`.
- `ui/theme/Tokens.kt`, `Theme.kt`: `toneShift` on the tokens; `AudiobookTheme(tone)`.
- `settings/AppSettings.kt`: `toneLight`, `toneDark` in `PlaybackPrefs`, keys, setter, restore.
- `drive/LibrarySnapshot.kt`, `DriveSync.kt`: backup and restore.
- `MainActivity.kt`: pass the step for the theme in use.
- `ui/you/SettingsSections.kt`: the slider (`PerRowSlider` becomes the shared `StepSlider`).
- `ui/player/PlayerScreen.kt`: glow strength and wash tints follow `toneShift`.

Check per step: `BackgroundToneTest` for the colour maths; CI for lint and build.
