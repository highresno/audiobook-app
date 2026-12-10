package no.highres.audiobook.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Bookmark
import no.highres.audiobook.data.Chapter
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.player.SleepTimerMode
import no.highres.audiobook.player.chapterAt
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.speedLabel
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

private val SPEED_PRESETS = listOf(0.8f, 1f, 1.2f, 1.5f, 2f)
private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60)

@Composable
fun SpeedSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val engine = LocalContainer.current.engine
    val c = Theme.colors
    var speed by remember { mutableFloatStateOf(now.speed) }
    Sheet(onDismiss, title = stringResource(R.string.speed_title, speedLabel(speed))) {
        Slider(
            value = speed,
            onValueChange = { speed = (Math.round(it * 20) / 20f) },
            onValueChangeFinished = { engine.setSpeed(speed) },
            valueRange = 0.5f..3f,
            colors = SliderDefaults.colors(
                thumbColor = c.accent,
                activeTrackColor = c.accent,
                inactiveTrackColor = c.border
            ),
            modifier = Modifier.padding(horizontal = Space.s5)
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.s3),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SPEED_PRESETS.forEach { p ->
                Text(
                    speedLabel(p),
                    style = Theme.type.bodyStrong,
                    color = if (p == speed) c.accent else c.textMuted,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clickable(role = Role.Button) {
                            speed = p
                            engine.setSpeed(p)
                        }
                        .padding(Space.s3)
                )
            }
        }
        ToggleRow(stringResource(R.string.skip_silence), stringResource(R.string.skip_silence_hint), now.skipSilence) {
            engine.setSkipSilence(it)
        }
        ToggleRow(stringResource(R.string.voice_boost), stringResource(R.string.voice_boost_hint), now.voiceBoost) {
            engine.setVoiceBoost(it)
        }
        Text(
            stringResource(R.string.saved_for_this_book),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
        )
    }
}

@Composable
private fun ToggleRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Theme.colors
    ListRow(title = title, subtitle = hint, onClick = { onChange(!checked) }) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = c.accent,
                checkedThumbColor = c.onAccent,
                uncheckedTrackColor = c.surface,
                uncheckedBorderColor = c.borderControl,
                uncheckedThumbColor = c.borderControl
            )
        )
    }
}

@Composable
fun SleepSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val engine = LocalContainer.current.engine
    val c = Theme.colors
    Sheet(onDismiss, title = stringResource(R.string.sleep_timer)) {
        if (now.sleepMode != SleepTimerMode.Off) {
            ListRow(
                stringResource(R.string.sleep_off),
                icon = R.drawable.ic_x,
                onClick = {
                    engine.setSleep(SleepTimerMode.Off)
                    onDismiss()
                }
            )
        }
        SLEEP_MINUTES.forEach { m ->
            ListRow(stringResource(R.string.minutes, m), onClick = {
                engine.setSleepMinutes(m)
                onDismiss()
            })
        }
        ListRow(
            stringResource(R.string.sleep_end_of_chapter),
            highlighted = now.sleepMode is SleepTimerMode.EndOfChapter,
            onClick = {
                engine.setSleepEndOfChapter()
                onDismiss()
            }
        )
        Row(
            Modifier.padding(horizontal = Space.s5, vertical = Space.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s2)
        ) {
            Icon(
                painterResource(R.drawable.ic_device_mobile_vibration),
                null,
                tint = c.textMuted,
                modifier = Modifier.heightIn(max = 18.dp)
            )
            Text(stringResource(R.string.sleep_hint), style = Theme.type.caption, color = c.textMuted)
        }
    }
}

@Composable
fun ChaptersSheet(chapters: List<Chapter>, current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val c = Theme.colors
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    Sheet(onDismiss, title = stringResource(R.string.chapters)) {
        LazyColumn(state = listState, modifier = Modifier.heightIn(max = 520.dp)) {
            itemsIndexed(chapters, key = { _, ch -> ch.index }) { i, ch ->
                ListRow(
                    title = ch.title,
                    highlighted = i == current,
                    onClick = { onPick(i) }
                ) {
                    Text(clock(ch.endMs - ch.startMs), style = Theme.type.mono, color = c.textMuted)
                }
            }
        }
    }
}

@Composable
fun MoreSheet(now: NowPlaying, onChapters: () -> Unit, onBookmarks: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    Sheet(onDismiss) {
        ListRow(stringResource(R.string.add_bookmark), icon = R.drawable.ic_bookmark, onClick = {
            val at = container.engine.position()
            scope.launch {
                container.db.bookmarks().insert(Bookmark(bookId = now.book.id, positionMs = at))
            }
            onBookmarks()
        })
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
        ListRow(stringResource(R.string.bookmarks), icon = R.drawable.ic_bookmarks, onClick = onBookmarks)
    }
}

@Composable
fun BookmarksSheet(now: NowPlaying, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val dao = container.db.bookmarks()
    val marks by remember(now.book.id) { dao.observe(now.book.id) }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val c = Theme.colors
    Sheet(onDismiss, title = stringResource(R.string.bookmarks)) {
        if (marks.isEmpty()) {
            Text(
                stringResource(R.string.bookmarks_empty),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s4)
            )
        }
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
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
                        size = 18.dp,
                        tint = c.textMuted
                    )
                }
            }
        }
        if (editing != null) {
            OutlinedTextField(
                note,
                { note = it },
                label = { Text(stringResource(R.string.note)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.accent,
                    unfocusedBorderColor = c.borderControl,
                    cursorColor = c.accent,
                    focusedTextColor = c.text,
                    unfocusedTextColor = c.text
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5)
            )
            PrimaryButton(
                stringResource(R.string.save),
                onClick = {
                    val id = editing ?: return@PrimaryButton
                    scope.launch { dao.setNote(id, note.trim()) }
                    editing = null
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s3)
            )
            ListRow(
                stringResource(R.string.delete_bookmark),
                icon = R.drawable.ic_trash,
                titleColor = c.danger,
                onClick = {
                    editing?.let { id -> scope.launch { dao.delete(id) } }
                    editing = null
                }
            )
        }
    }
}
