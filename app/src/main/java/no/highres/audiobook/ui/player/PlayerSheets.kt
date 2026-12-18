package no.highres.audiobook.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.data.DownloadState
import no.highres.audiobook.player.AmbienceChoice
import no.highres.audiobook.player.EqPreset
import no.highres.audiobook.player.NightSleep
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.player.ResolvedAmbience
import no.highres.audiobook.player.SleepTimerMode
import no.highres.audiobook.player.SoundChoices
import no.highres.audiobook.player.chapterAt
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.SecondaryButton
import no.highres.audiobook.ui.components.Segmented
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.SliderLook
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.components.ThinSlider
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.components.ToggleRow
import no.highres.audiobook.ui.components.fieldColors
import no.highres.audiobook.ui.favourites.FavouriteRow
import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.speedLabel
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Panel
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** The prototype's presets, with 0.8× for dense non-fiction. The slider still goes from 0.5× to 3×. */
private val SPEED_PRESETS = listOf(0.8f, 1f, 1.2f, 1.5f, 1.75f, 2f)
private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60)

/** 0.5× to 3× in steps of 0.05×: 51 values, so 49 steps between the ends. */
private const val SPEED_STEPS = 49

@Composable
fun SpeedSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val engine = LocalContainer.current.engine
    AudioSettingsSheet(
        speed = now.speed,
        skipSilence = now.skipSilence,
        voiceBoost = now.voiceBoost,
        sound = now.sound,
        footer = stringResource(
            if (now.item.isEpisode) R.string.saved_for_this_podcast else R.string.saved_for_this_book
        ),
        onSpeed = engine::setSpeed,
        onSkipSilence = engine::setSkipSilence,
        onVoiceBoost = engine::setVoiceBoost,
        onSound = engine::setSound,
        onDismiss = onDismiss,
        ambience = AmbienceSheetPart(
            now.item.ambience,
            now.ambience,
            now.item.isEpisode,
            engine::setAmbience,
            engine::previewAmbienceVolume
        )
    )
}

/** What the speed sheet needs for its Ambience part. */
class AmbienceSheetPart(
    val choice: AmbienceChoice,
    val resolved: ResolvedAmbience,
    val isEpisode: Boolean,
    val onChoice: (AmbienceChoice) -> Unit,
    val onPreviewVolume: (Int) -> Unit = {}
)

/**
 * Speed, then Sound: skip silence, voice boost, mono, even volume and EQ, then Ambience when [ambience] is given. Used by the player, and by a podcast's
 * settings when nothing of it plays.
 */
@Composable
fun AudioSettingsSheet(
    speed: Float,
    skipSilence: Boolean,
    voiceBoost: Boolean,
    sound: SoundChoices,
    footer: String,
    onSpeed: (Float) -> Unit,
    onSkipSilence: (Boolean) -> Unit,
    onVoiceBoost: (Boolean) -> Unit,
    onSound: (SoundChoices) -> Unit,
    onDismiss: () -> Unit,
    ambience: AmbienceSheetPart? = null
) {
    val c = Theme.colors
    // Keyed on the values, so a change from the car or the notification while the sheet is open shows here too.
    var shown by remember(speed) { mutableFloatStateOf(speed) }
    var silence by remember(skipSilence) { mutableStateOf(skipSilence) }
    var boost by remember(voiceBoost) { mutableStateOf(voiceBoost) }
    var choices by remember(sound) { mutableStateOf(sound) }
    fun pick(next: SoundChoices) {
        choices = next
        onSound(next)
    }
    val shownLabel = speedLabel(shown)
    Sheet(onDismiss, title = stringResource(R.string.speed_title, shownLabel)) {
        ThinSlider(
            value = shown,
            onValueChange = { shown = (Math.round(it * 20) / 20f) },
            look = SliderLook.CONTROL,
            onValueChangeFinished = { onSpeed(shown) },
            valueRange = 0.5f..3f,
            // Steps of 0.05×, so TalkBack's volume-key steps land on real speeds; the custom track draws no ticks.
            steps = SPEED_STEPS,
            // TalkBack reads "1.25×", not a raw number.
            modifier = Modifier.padding(horizontal = Space.s5).semantics { stateDescription = shownLabel }
        )
        // The chosen preset is shown by a filled segment and read as selected, not by colour alone.
        Segmented(
            options = SPEED_PRESETS.map { speedLabel(it) },
            selected = SPEED_PRESETS.indexOf(shown),
            onSelect = { i ->
                shown = SPEED_PRESETS[i]
                onSpeed(SPEED_PRESETS[i])
            },
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
        Text(
            stringResource(R.string.sound),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s4, bottom = Space.s1)
        )
        ToggleRow(stringResource(R.string.skip_silence), stringResource(R.string.skip_silence_hint), silence) {
            silence = it
            onSkipSilence(it)
        }
        ToggleRow(stringResource(R.string.voice_boost), stringResource(R.string.voice_boost_hint), boost) {
            boost = it
            onVoiceBoost(it)
        }
        ToggleRow(stringResource(R.string.mono), stringResource(R.string.mono_hint), choices.mono) {
            pick(choices.copy(mono = it))
        }
        ToggleRow(stringResource(R.string.even_volume), stringResource(R.string.even_volume_hint), choices.evenVolume) {
            pick(choices.copy(evenVolume = it))
        }
        Text(
            stringResource(R.string.eq),
            style = Theme.type.body,
            color = c.text,
            modifier = Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s3)
        )
        val presets = EqPreset.entries
        Segmented(
            options = presets.map { stringResource(eqLabel(it)) },
            selected = presets.indexOf(choices.eq),
            onSelect = { i -> pick(choices.copy(eq = presets[i])) },
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
        ambience?.let { AmbienceSection(it.choice, it.resolved, it.isEpisode, it.onChoice, it.onPreviewVolume) }
        Text(
            footer,
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
}

private fun eqLabel(preset: EqPreset): Int = when (preset) {
    EqPreset.OFF -> R.string.off
    EqPreset.CLARITY -> R.string.eq_clarity
    EqPreset.LESS_BOOM -> R.string.eq_less_boom
}

@Composable
fun SleepSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val engine = container.engine
    val c = Theme.colors
    Sheet(onDismiss, title = stringResource(R.string.sleep_timer)) {
        if (now.sleepMode != SleepTimerMode.Off) {
            ListRow(
                stringResource(R.string.sleep_off),
                subtitle = now.sleepRemainingMs?.let { stringResource(R.string.time_left, clock(it)) },
                icon = R.drawable.ic_x,
                onClick = {
                    engine.turnOffSleep()
                    onDismiss()
                }
            )
        }
        if (now.sleepMode is SleepTimerMode.Minutes) {
            // Shaking does the same, but awake in bed with the phone in hand a plain button is easier.
            ListRow(stringResource(R.string.sleep_ten_more), icon = R.drawable.ic_plus, onClick = {
                engine.extendSleep()
                onDismiss()
            })
        }
        // The minutes as one row of choices instead of six rows: half the height, quicker in the dark.
        Text(
            stringResource(R.string.sleep_minutes_label),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s3)
        )
        val spokenMinutes = SLEEP_MINUTES.map { pluralStringResource(R.plurals.minutes_spoken, it, it) }
        Segmented(
            options = SLEEP_MINUTES.map { it.toString() },
            selected = SLEEP_MINUTES.indexOf(now.sleepChoiceMinutes),
            onSelect = { i ->
                engine.setSleepMinutes(SLEEP_MINUTES[i])
                container.appScope.launch { container.settings.setLastSleepChoice(SLEEP_MINUTES[i]) }
                onDismiss()
            },
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2),
            spoken = spokenMinutes
        )
        ListRow(
            stringResource(
                if (now.item.isEpisode && now.chapters.isEmpty()) {
                    R.string.sleep_end_of_episode
                } else {
                    R.string.sleep_end_of_chapter
                }
            ),
            highlighted = now.sleepMode is SleepTimerMode.EndOfChapter,
            onClick = {
                engine.setSleepEndOfChapter()
                container.appScope.launch { container.settings.setLastSleepChoice(NightSleep.END_OF_CHAPTER) }
                onDismiss()
            }
        )
        // As in the prototype: the two sleep habits as switches, so a jog or a bumpy bus can't keep a book going.
        // Set apart below the timer choices, so the sheet reads "pick a timer" first and settings second.
        Text(
            stringResource(R.string.sleep_options_label),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(start = Space.s5, end = Space.s5, top = Space.s6, bottom = Space.s1)
        )
        val prefs by container.playbackPrefs.collectAsState()
        ToggleRow(
            stringResource(R.string.sleep_shake),
            stringResource(R.string.sleep_shake_hint),
            checked = prefs.shakeToExtend,
            icon = R.drawable.ic_device_mobile_vibration
        ) { on -> container.appScope.launch { container.settings.setShakeToExtend(on) } }
        ToggleRow(
            stringResource(R.string.sleep_fade),
            stringResource(R.string.sleep_fade_hint),
            checked = prefs.fadeOut,
            icon = R.drawable.ic_volume
        ) { on -> container.appScope.launch { container.settings.setFadeOut(on) } }
    }
}

/**
 * The chapter list. With [onRename], a Rename action in the header switches to renaming: then tapping a chapter
 * edits its name instead of jumping to it.
 */
@Composable
fun ChaptersSheet(
    chapters: List<Chapter>,
    current: Int,
    images: List<String?> = emptyList(),
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    onRename: ((index: Int, title: String) -> Unit)? = null
) {
    val c = Theme.colors
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    var renameMode by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    // The list scrolls itself; a second scroll around it would fight it.
    Sheet(onDismiss, scrollable = false) {
        Row(
            Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.chapters),
                style = Theme.type.titleSm,
                color = c.text,
                modifier = Modifier.weight(1f).padding(vertical = Space.s2)
            )
            if (onRename != null) {
                TextAction(stringResource(if (renameMode) R.string.done else R.string.rename), {
                    renameMode = !renameMode
                    editing = null
                })
            }
        }
        val edited = editing
        if (onRename != null && edited != null) {
            Column(Modifier.imePadding()) {
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text(stringResource(R.string.chapter_name)) },
                    singleLine = true,
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5)
                )
                PrimaryButton(
                    stringResource(R.string.save),
                    onClick = {
                        if (name.isNotBlank()) onRename(edited, name.trim())
                        editing = null
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3)
                )
            }
        }
        LazyColumn(state = listState, modifier = Modifier.heightIn(max = Panel.listMax)) {
            itemsIndexed(chapters, key = { _, ch -> ch.index }) { i, ch ->
                val image = images.getOrNull(i)
                ListRow(
                    title = ch.title,
                    highlighted = if (renameMode) ch.index == editing else i == current,
                    leading = if (images.any { it != null }) {
                        { CoverImage(image, ch.title, Modifier.size(CoverSize.mini), corner = Radius.sm) }
                    } else {
                        null
                    },
                    onClick = {
                        if (renameMode) {
                            editing = ch.index
                            name = ch.title
                        } else {
                            onPick(i)
                        }
                    }
                ) {
                    if (renameMode) {
                        Icon(
                            painterResource(R.drawable.ic_pencil),
                            null,
                            tint = c.textMuted,
                            modifier = Modifier.size(IconSize.md)
                        )
                    } else {
                        Text(clock(ch.endMs - ch.startMs), style = Theme.type.mono, color = c.textMuted)
                    }
                }
            }
        }
    }
}

@Composable
fun MoreSheet(
    now: NowPlaying,
    onChapters: () -> Unit,
    onTranscript: () -> Unit,
    onBookmarks: () -> Unit,
    onAddBookmark: (Long) -> Unit,
    onUpNext: () -> Unit,
    onHistory: () -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (now.item.isEpisode) {
        EpisodeMoreSheet(
            now,
            onChapters,
            onTranscript,
            onBookmarks,
            onAddBookmark,
            onUpNext,
            onHistory,
            onEdit,
            onDismiss
        )
        return
    }
    Sheet(onDismiss) {
        AddBookmarkRow(onAddBookmark)
        if (now.chapters.isNotEmpty()) {
            ListRow(
                stringResource(R.string.chapters),
                icon = R.drawable.ic_list,
                onClick = onChapters
            ) {
                Text(
                    stringResource(R.string.chapter_of, now.chapterIndex + 1, now.chapters.size),
                    style = Theme.type.caption,
                    color = Theme.colors.textMuted
                )
            }
        }
        ListRow(stringResource(R.string.bookmarks), icon = R.drawable.ic_bookmarks, onClick = onBookmarks)
        UpNextRow(onUpNext)
        ListRow(stringResource(R.string.history), icon = R.drawable.ic_history, onClick = onHistory)
        ListRow(stringResource(R.string.edit_title_and_cover), icon = R.drawable.ic_pencil, onClick = onEdit)
    }
}

/** Marks where the book or episode is now; the "Bookmark added" sheet then offers a note. */
@Composable
private fun AddBookmarkRow(onAddBookmark: (Long) -> Unit) {
    val container = LocalContainer.current
    ListRow(stringResource(R.string.add_bookmark), icon = R.drawable.ic_bookmark, onClick = {
        onAddBookmark(container.engine.position())
    })
}

/**
 * "Bookmark added": the bookmark is saved at once at [atMs]; a note is optional. Skip keeps it without one.
 * Saved in the app's scope, so closing the sheet never loses the bookmark.
 */
@Composable
fun BookmarkAddedSheet(now: NowPlaying, atMs: Long, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val c = Theme.colors
    var bookmarkId by rememberSaveable(atMs) { mutableStateOf<Long?>(null) }
    var note by rememberSaveable(atMs) { mutableStateOf("") }
    val pending = remember(atMs) { mutableStateOf<Deferred<Long>?>(null) }
    // One token per sheet, kept across a turn of the phone: the same sheet never adds twice, a new one always adds.
    val token = rememberSaveable(atMs) { UUID.randomUUID().toString() }
    LaunchedEffect(atMs) {
        if (bookmarkId != null) return@LaunchedEffect
        val adding = container.bookmarks.addOnce(container.appScope, token, now.item.id, now.item.isEpisode, atMs)
        pending.value = adding
        // The item can vanish while the sheet is open (an unsubscribe, a feed refresh): say so instead of crashing.
        val id = try {
            adding.await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (id == null) {
            container.toasts.show(Toast(R.string.toast_bookmark_failed, icon = R.drawable.ic_alert_triangle))
            onDismiss()
        } else {
            bookmarkId = id
        }
    }
    val chapter = now.chapters.getOrNull(chapterAt(now.chapters.map { it.startMs }, atMs))
    Sheet(onDismiss, title = stringResource(R.string.bookmark_added)) {
        Text(
            listOfNotNull(chapter?.title ?: now.item.title, clock(atMs)).joinToString(" · "),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5)
        )
        OutlinedTextField(
            note,
            { note = it },
            label = { Text(stringResource(R.string.note_optional)) },
            placeholder = { Text(stringResource(R.string.note_placeholder)) },
            minLines = 3,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3).imePadding()
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s2),
            horizontalArrangement = Arrangement.spacedBy(Space.s3, Alignment.End)
        ) {
            SecondaryButton(stringResource(R.string.skip), onClick = onDismiss)
            PrimaryButton(
                stringResource(R.string.save_note),
                enabled = note.isNotBlank(),
                onClick = {
                    val text = note.trim()
                    val known = bookmarkId
                    val adding = pending.value
                    container.appScope.launch {
                        val id = known ?: adding?.await() ?: return@launch
                        container.bookmarks.setNote(id, now.item.isEpisode, text)
                    }
                    onDismiss()
                }
            )
        }
    }
}

/** Opens Up next, with how many items wait there. */
@Composable
private fun UpNextRow(onClick: () -> Unit) {
    val container = LocalContainer.current
    val queued by remember { container.upNext.ids }.collectAsState(initial = emptyList())
    ListRow(stringResource(R.string.up_next), icon = R.drawable.ic_playlist, onClick = onClick) {
        if (queued.isNotEmpty()) {
            Text(queued.size.toString(), style = Theme.type.caption, color = Theme.colors.textMuted)
        }
    }
}

/** An episode: played state, the download, favourite, and its feed chapters and transcript when it has them. */
@Composable
private fun EpisodeMoreSheet(
    now: NowPlaying,
    onChapters: () -> Unit,
    onTranscript: () -> Unit,
    onBookmarks: () -> Unit,
    onAddBookmark: (Long) -> Unit,
    onUpNext: () -> Unit,
    onHistory: () -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    val container = LocalContainer.current
    val episode by remember(now.item.id) { container.db.podcasts().observeEpisode(now.item.id) }
        .collectAsState(initial = null)
    val e = episode
    Sheet(onDismiss) {
        AddBookmarkRow(onAddBookmark)
        ListRow(
            stringResource(if (now.item.finished) R.string.mark_unplayed else R.string.mark_played),
            icon = R.drawable.ic_circle_check,
            onClick = {
                val played = now.item.finished
                container.appScope.launch { container.engine.setFinished(now.item.id, !played) }
                container.toasts.show(
                    Toast(
                        if (played) R.string.toast_marked_unplayed else R.string.toast_marked_played,
                        text = now.item.title,
                        undo = {
                            // After Up next moved on, the episode is no longer loaded: set it in the database instead.
                            if (!container.engine.setFinished(now.item.id, played)) {
                                container.podcasts.setPlayed(now.item.id, played)
                            }
                        }
                    )
                )
                onDismiss()
            }
        )
        if (e != null) {
            when (e.download) {
                DownloadState.NONE -> ListRow(
                    stringResource(R.string.download_episode),
                    icon = R.drawable.ic_download,
                    onClick = {
                        container.podcasts.download(e.id)
                        onDismiss()
                    }
                )

                DownloadState.QUEUED, DownloadState.DOWNLOADING -> ListRow(
                    stringResource(R.string.cancel_download),
                    icon = R.drawable.ic_x,
                    onClick = {
                        container.appScope.launch { container.podcasts.removeDownload(e.id) }
                        onDismiss()
                    }
                )

                // While it plays the file stays; paused, removing it keeps the place and streams from there.
                DownloadState.DONE -> if (now.isPlaying) {
                    ListRow(
                        stringResource(R.string.downloaded),
                        icon = R.drawable.ic_circle_check,
                        onClick = null
                    )
                } else {
                    ListRow(
                        stringResource(R.string.remove_download),
                        icon = R.drawable.ic_trash,
                        onClick = {
                            container.appScope.launch { container.removeEpisodeDownload(e.id) }
                            onDismiss()
                        }
                    )
                }
            }
        }
        if (e != null) FavouriteRow(e.id, e.title, e.favouritedAt, onDone = onDismiss)
        if (now.chapters.isNotEmpty()) {
            ListRow(stringResource(R.string.chapters), icon = R.drawable.ic_list, onClick = onChapters) {
                Text(
                    stringResource(R.string.chapter_of, now.chapterIndex + 1, now.chapters.size),
                    style = Theme.type.caption,
                    color = Theme.colors.textMuted
                )
            }
        }
        if (e?.transcriptUrl != null) {
            ListRow(stringResource(R.string.transcript), icon = R.drawable.ic_file_text, onClick = onTranscript)
        }
        ListRow(stringResource(R.string.bookmarks), icon = R.drawable.ic_bookmarks, onClick = onBookmarks)
        UpNextRow(onUpNext)
        ListRow(stringResource(R.string.history), icon = R.drawable.ic_history, onClick = onHistory)
        ListRow(stringResource(R.string.edit_name_and_image), icon = R.drawable.ic_pencil, onClick = onEdit)
    }
}

@Composable
fun BookmarksSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val bookmarks = container.bookmarks
    val episode = now.item.isEpisode
    val marks by remember(now.item.id) { bookmarks.observe(now.item.id, episode) }
        .collectAsState(initial = emptyList())
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val c = Theme.colors
    Sheet(onDismiss, title = stringResource(R.string.bookmarks), scrollable = false) {
        // Editing a note shows that bookmark alone, so the field sits right under the title, never below a long
        // list or behind the keyboard.
        val edited = marks.firstOrNull { it.id == editing }
        if (edited != null) {
            val ch = now.chapters.getOrNull(chapterAt(now.chapters.map { it.startMs }, edited.positionMs))
            Text(
                listOfNotNull(ch?.title, clock(edited.positionMs)).joinToString(" · "),
                style = Theme.type.caption,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5)
            )
        }
        if (editing == null && marks.isEmpty()) {
            Text(
                stringResource(R.string.bookmarks_empty),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s4)
            )
        }
        if (editing == null) {
            LazyColumn(Modifier.heightIn(max = Panel.listMax)) {
                itemsIndexed(marks, key = { _, m -> m.id }) { _, m ->
                    val ch = now.chapters.getOrNull(chapterAt(now.chapters.map { it.startMs }, m.positionMs))
                    ListRow(
                        title = m.note.ifBlank { stringResource(R.string.no_note) },
                        titleColor = if (m.note.isBlank()) c.textMuted else c.text,
                        subtitle = listOfNotNull(ch?.title, clock(m.positionMs)).joinToString(" · "),
                        icon = R.drawable.ic_bookmark,
                        onClick = {
                            container.engine.seekTo(m.positionMs)
                            onDismiss()
                        }
                    ) {
                        IconAction(
                            R.drawable.ic_pencil,
                            stringResource(R.string.edit_note),
                            {
                                editing = m.id
                                note = m.note
                            },
                            size = IconSize.md,
                            tint = c.textMuted
                        )
                    }
                }
            }
        } else {
            OutlinedTextField(
                note,
                { note = it },
                label = { Text(stringResource(R.string.note)) },
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5).imePadding()
            )
            PrimaryButton(
                stringResource(R.string.save),
                onClick = {
                    val id = editing ?: return@PrimaryButton
                    container.appScope.launch { bookmarks.setNote(id, episode, note.trim()) }
                    editing = null
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3)
            )
            ListRow(
                stringResource(R.string.delete_bookmark),
                icon = R.drawable.ic_trash,
                titleColor = c.danger,
                onClick = {
                    val gone = edited
                    editing?.let { id -> container.appScope.launch { bookmarks.delete(id, episode) } }
                    editing = null
                    if (gone != null) {
                        container.toasts.show(
                            Toast(
                                R.string.toast_bookmark_deleted,
                                icon = R.drawable.ic_bookmark,
                                undo = {
                                    val id = bookmarks.add(now.item.id, episode, gone.positionMs)
                                    if (gone.note.isNotBlank()) bookmarks.setNote(id, episode, gone.note)
                                },
                                inSheet = true
                            )
                        )
                    }
                }
            )
        }
        // A deleted bookmark's Undo shows here; the sheet would cover the screen's own toast.
        ToastHost(
            container.toasts,
            Modifier.align(Alignment.CenterHorizontally).padding(top = Space.s2),
            inSheet = true
        )
    }
}
