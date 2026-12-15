# Components

Reusable Compose building blocks. Check here before creating a new one. Add a row when you add a component.

| Component | File | Use for |
| --- | --- | --- |
| CoverImage | ui/components/CoverImage.kt | A book cover, or a generated cover with the title when there is none. `dimmed` for books in Drive only. |
| GhostTile / GhostRow | ui/components/GhostTile.kt | Dashed "add" tile at the end of a grid, and the row version for lists that show one item per row. |
| BookTile | ui/library/BookTile.kt | One book in the Library: cover with title below, or a row with a small cover when Books per row is 1 (`asRow`). |
| ConnectFailedNote | ui/drive/DriveConnector.kt | Why connecting Drive failed: the advice, and Google's own reason in small muted text. |
| ListRow | ui/components/ListRow.kt | Every tappable row: icon, title, subtitle, trailing content. Pass `onClick = null` for a row that can't be tapped. `highlighted` reads as selected; `toggled` makes the row one switch for TalkBack. |
| ToggleRow | ui/components/ToggleRow.kt | A ListRow with a switch; the whole row toggles. |
| ProgressLine | ui/components/ProgressLine.kt | Thin progress bar. Accent only while active. |
| Sheet | ui/components/Sheet.kt | Bottom sheet with optional title, for every choice and confirm. Scrolls its content; pass `scrollable = false` when the content scrolls itself. |
| GrabHandle | ui/components/Sheet.kt | The small bar that says "drag me down", on every sheet and on the full player. |
| LoadingPlaceholder | ui/components/LoadingPlaceholder.kt | Quiet cover-shaped blocks for a list that is still loading; appears only after 200 ms, so instant lists never flash it. |
| PrimaryButton / SecondaryButton | ui/components/Buttons.kt | The one main action on a screen, and its quieter alternative. |
| IconAction | ui/components/Buttons.kt | Icon-only button with a content description, 48 dp touch target. |
| PlayButton / RoundTextButton | ui/components/Buttons.kt | Round play/pause, and round outline skip buttons with text (-15, +30). PlayButton takes `buffering` and then shows a thin turning ring once a stream has kept the listener waiting a moment. |
| rememberSlowBuffering | ui/components/Buffering.kt | True once buffering has lasted 600 ms, so quick seeks never flash a loading sign. Used by PlayButton and the mini player's line. |
| timeLeftMs | ui/format/TimeFormat.kt | The one "time left" rule: remaining audio divided by the listening speed. Every "left" label uses it. |
| MiniPlayer | ui/player/PlayerScreen.kt | Bar above the tabs while something is loaded. |
| ImportBanner | ui/library/ImportBanner.kt | Quiet, non-blocking bar above the mini player for import progress and short notes. |
| RoundAction | ui/components/RoundAction.kt | Round outlined icon with a label below, for the quiet action row on book and podcast pages. |
| Segmented | ui/components/Segmented.kt | A row of equal segments with one chosen (Search / RSS link, skip intro seconds, speed presets, sleep minutes). `nearestChoice` picks the segment closest to a value that isn't one of them. |
| SmallButton | ui/components/Buttons.kt | Compact pill button inside a row (Follow). `primary` fills it. The whole 48 dp height takes the tap. |
| TextAction | ui/components/Buttons.kt | Short accent text action (Retry, See all, Search, Cancel) with a 48 dp touch target. Use it instead of a clickable Text. |
| fieldColors | ui/components/Fields.kt | Colours for every text field. |
| SearchField | ui/components/Fields.kt | The pill search field with a Clear button (Library search, podcast search, cover search). `autoFocus` opens the keyboard; `onSearch` runs on the keyboard's Search key. |
| CoverWebSearch | ui/book/CoverWebSearch.kt | "Search the web" for a cover inside the Edit sheet: query field and covers three to a row. |
| BookmarkAddedSheet | ui/player/PlayerSheets.kt | "Bookmark added": saves the bookmark at once and offers an optional note (Skip / Save note), as in the prototype. |
| AudioSettingsSheet | ui/player/PlayerSheets.kt | Speed, skip silence and voice boost, for the player and a podcast's settings. |
| UpNextSheet | ui/upnext/UpNextSheet.kt | The Up next queue: Play now, Remove, long-press to drag (Move up/down for TalkBack). Opened from the Podcasts tab and the player's More. |
| NotFound | ui/components/NotFound.kt | A page whose book or podcast is gone: one muted line and Back, never a blank screen. |
| StatsSection | ui/you/StatsSection.kt | The You tab's last-7-days number, week bars and four figures. |
| HistoryRows / HistorySheet | ui/you/HistoryList.kt | History lines with Go back: on the You tab (all items) and as the player's History sheet (the item playing). |
| PlaybackSection / AppearanceSection / PodcastsSection / ResumeSection | ui/you/SettingsSections.kt | Settings' Playback, Appearance, Podcasts and Devices (Resume when connected) groups. `SegmentedRow` inside is a label with a few choices on the right. |
| SectionTitle | ui/you/YouScreen.kt | A group heading on the You tab and in Settings, with room above it. |
| DriveStatusSection / DriveSettingsSection | ui/you/DriveSection.kt | Google Drive on You (status, last backup, a problem with Retry) and in Settings (the same plus Back up now, Disconnect, Wi-Fi only). |
| Now playing widget | widget/WidgetRenderer.kt, res/layout/widget_now_playing.xml | The home-screen widget's `RemoteViews`. Colours are `widget_*` in `values` and `values-night`, mirroring the theme tokens, because widgets can't use Compose. |
| Toast / Toaster / ToastHost | ui/components/Toast.kt | The prototype's quiet pill note after an action, with Undo where the action can be taken back. Show one with `container.toasts.show(Toast(...))`. A toast made inside an open sheet sets `inSheet = true` and the sheet places its own `ToastHost(inSheet = true)`, because sheets cover the screen's host. |
| StableOrder | ui/library/StableOrder.kt | Keeps a list's order still while its screen is open (the library grid, sorted by last played). |
| Http / Call.await | net/Http.kt | The one shared OkHttp base (`Http.base.newBuilder()` for own timeouts) and a call that stops when its coroutine is cancelled. |
| ThinSlider | ui/components/ThinSlider.kt | The prototype's thin slider on Material's slider. `SliderLook.SCRUBBER` for the player's position, `SliderLook.CONTROL` for settings such as speed. |
| ConfirmActions | ui/components/ConfirmActions.kt | The foot of a confirm sheet: quiet Cancel and the action as a pill, outlined red when `danger`. |
| CoverSize | ui/theme/Tokens.kt | Every cover size (mini, edit, row, gridMin, podcast, book, playerMax, pick). |
| LineWidth / Mark / Panel | ui/theme/Tokens.kt | Line widths (hairline, control, bold), small marks (grab handle, new dot) and fixed heights in sheets (`Panel.listMax` for every scrolling list in a sheet, `Panel.chart`). |
