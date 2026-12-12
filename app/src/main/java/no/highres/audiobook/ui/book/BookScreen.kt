package no.highres.audiobook.ui.book

import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.StorageState
import no.highres.audiobook.drive.FreeUpResult
import no.highres.audiobook.drive.TransferState
import no.highres.audiobook.player.chapterAt
import no.highres.audiobook.settings.DriveSettings
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.fileSize
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.library.formatIndex
import no.highres.audiobook.ui.player.ChaptersSheet
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.theme.TouchTarget

@Composable
fun BookScreen(bookId: String, onBack: () -> Unit, onPlay: (String) -> Unit, onDeleted: () -> Unit) {
    val container = LocalContainer.current
    val dao = container.db.books()
    // Null while loading; BookLookup(null) when the book is gone.
    val lookup by remember(bookId) { dao.observe(bookId).map { BookLookup(it) } }.collectAsState(initial = null)
    val chapters by remember(bookId) { dao.observeChapters(bookId) }.collectAsState(initial = emptyList())
    val bookmarks by remember(bookId) { container.db.bookmarks().observe(bookId) }.collectAsState(initial = emptyList())
    val now by container.engine.state.collectAsState()
    val scope = rememberCoroutineScope()
    var showEdit by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmFreeUp by rememberSaveable { mutableStateOf(false) }
    var freeUpMessage by rememberSaveable { mutableStateOf<Int?>(null) }
    val drive by container.settings.drive.collectAsState(initial = DriveSettings())
    val upload by remember(bookId) {
        container.drive.transferState(bookId)
    }.collectAsState(initial = TransferState.None)
    val download by remember(bookId) {
        container.drive.downloadState(bookId)
    }.collectAsState(initial = TransferState.None)
    val sizeBytes by produceState(0L, bookId, lookup?.book?.storage) {
        value = dao.files(bookId).sumOf { it.sizeBytes }
    }

    val found = lookup ?: return
    val b = found.book
    if (b == null) {
        BookNotFound(onBack)
        return
    }
    val c = Theme.colors
    val loaded = now?.book?.id == b.id
    val position = if (loaded) now!!.positionMs else b.positionMs
    val current = chapterAt(chapters.map { it.startMs }, position)
    val started = b.status == BookStatus.IN_PROGRESS

    val hasAudio = b.storage != StorageState.FREED && b.storage != StorageState.DOWNLOADING

    /** Plays this book from [ms]. Never touches another loaded book when this one has no audio on the phone. */
    fun playAt(ms: Long) {
        scope.launch {
            if (container.engine.load(b.id, play = true)) container.engine.seekTo(ms)
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s2),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconAction(R.drawable.ic_chevron_left, stringResource(R.string.back), onBack)
                Spacer(Modifier.weight(1f))
                IconAction(R.drawable.ic_dots, stringResource(R.string.more), { showMore = true })
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Space.s6),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CoverImage(
                    b.coverPath,
                    b.title,
                    Modifier.size(200.dp),
                    corner = Radius.lg,
                    dimmed = b.storage == StorageState.FREED
                )
                Text(
                    b.title,
                    style = Theme.type.titleMd,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Space.s5)
                )
                if (b.author.isNotBlank()) Text(b.author, style = Theme.type.body, color = c.textMuted)
                Text(
                    listOfNotNull(
                        b.series?.let { s ->
                            b.seriesIndex?.let { stringResource(R.string.series_book, s, formatIndex(it)) } ?: s
                        },
                        hoursMinutes(b.durationMs)
                    ).joinToString(" · "),
                    style = Theme.type.caption,
                    color = c.textMuted,
                    modifier = Modifier.padding(top = Space.s1)
                )
                val freed = b.storage == StorageState.FREED
                val downloading = b.storage == StorageState.DOWNLOADING
                PrimaryButton(
                    text = when {
                        downloading -> when (val t = download) {
                            is TransferState.Running -> stringResource(
                                R.string.downloading_pct,
                                (t.fraction * 100).toInt()
                            )

                            else -> stringResource(R.string.waiting_to_download)
                        }

                        freed -> stringResource(R.string.download_size, fileSize(sizeBytes))

                        b.status == BookStatus.FINISHED -> stringResource(R.string.listen_again)

                        started -> stringResource(R.string.resume_left, hoursMinutes(b.durationMs - position))

                        else -> stringResource(R.string.play)
                    },
                    icon = if (freed || downloading) R.drawable.ic_download else R.drawable.ic_player_play_filled,
                    enabled = !downloading,
                    onClick = {
                        when {
                            freed && (!drive.connected || drive.needsReconnect) ->
                                freeUpMessage = R.string.drive_needs_reconnect

                            freed -> scope.launch { container.drive.enqueueDownload(b.id) }

                            b.status == BookStatus.FINISHED -> playAt(0)

                            else -> onPlay(b.id)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = Space.s5)
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = Space.s4),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RoundAction(R.drawable.ic_pencil, stringResource(R.string.edit)) { showEdit = true }
                    if (b.storage == StorageState.BACKED_UP) {
                        RoundAction(
                            R.drawable.ic_device_mobile,
                            stringResource(R.string.free_up_size, fileSize(sizeBytes))
                        ) { confirmFreeUp = true }
                    }
                    RoundAction(
                        R.drawable.ic_circle_check,
                        stringResource(
                            if (b.status == BookStatus.FINISHED) R.string.mark_unfinished else R.string.mark_finished
                        )
                    ) {
                        scope.launch { container.editor.setFinished(b.id, b.status != BookStatus.FINISHED) }
                    }
                }
            }
        }
        item {
            StorageLine(b.storage, upload, download, drive.connected, onRetry = {
                scope.launch { container.drive.retryUpload(b.id) }
            })
            freeUpMessage?.let {
                Text(
                    stringResource(it),
                    style = Theme.type.caption,
                    color = c.danger,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s6, vertical = Space.s1)
                )
            }
        }
        if (chapters.isNotEmpty()) {
            item {
                SectionHead(
                    stringResource(R.string.chapters),
                    action = stringResource(R.string.see_all, chapters.size),
                    onAction = { showChapters = true }
                )
            }
            val from = (current - 1).coerceAtLeast(0)
            val visible = chapters.drop(from).take(5)
            itemsIndexed(visible, key = { _, ch -> "ch${ch.index}" }) { _, ch ->
                val isCurrent = ch.index == current && started
                ListRow(
                    title = ch.title,
                    subtitle = if (isCurrent) stringResource(R.string.now_playing) else null,
                    highlighted = isCurrent,
                    onClick = if (hasAudio) ({ playAt(ch.startMs) }) else null
                ) {
                    Text(clock(ch.endMs - ch.startMs), style = Theme.type.mono, color = c.textMuted)
                }
            }
        }
        if (bookmarks.isNotEmpty()) {
            item { SectionHead(stringResource(R.string.bookmarks)) }
            itemsIndexed(bookmarks, key = { _, m -> "bm${m.id}" }) { _, m ->
                val ch = chapters.getOrNull(chapterAt(chapters.map { it.startMs }, m.positionMs))
                ListRow(
                    title = m.note.ifBlank { stringResource(R.string.no_note) },
                    titleColor = if (m.note.isBlank()) c.textMuted else c.text,
                    subtitle = listOfNotNull(ch?.title, clock(m.positionMs)).joinToString(" · "),
                    icon = R.drawable.ic_bookmark,
                    onClick = if (hasAudio) ({ playAt(m.positionMs) }) else null
                )
            }
        }
        item { Spacer(Modifier.size(Space.s8)) }
    }

    if (showChapters) {
        ChaptersSheet(chapters, current, onPick = {
            showChapters = false
            if (hasAudio) playAt(chapters[it].startMs)
        }, onDismiss = { showChapters = false })
    }
    if (showEdit) {
        EditBookSheet(b, onDismiss = { showEdit = false })
    }
    if (showMore) {
        Sheet(onDismiss = { showMore = false }) {
            ListRow(stringResource(R.string.delete_book), icon = R.drawable.ic_trash, titleColor = c.danger, onClick = {
                showMore = false
                confirmDelete = true
            })
        }
    }
    if (confirmFreeUp) {
        Sheet(onDismiss = { confirmFreeUp = false }, title = stringResource(R.string.free_up_title)) {
            Text(
                stringResource(R.string.free_up_body, fileSize(sizeBytes)),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
            ListRow(stringResource(R.string.free_up_confirm), icon = R.drawable.ic_device_mobile, onClick = {
                confirmFreeUp = false
                scope.launch {
                    val result = container.drive.freeUp(b.id) {
                        if (container.engine.state.value?.book?.id == b.id) container.engine.unload()
                    }
                    freeUpMessage = when (result) {
                        FreeUpResult.FREED -> null
                        FreeUpResult.NOT_BACKED_UP -> R.string.free_up_not_backed_up
                        FreeUpResult.CHANGED_IN_DRIVE -> R.string.free_up_changed
                        FreeUpResult.NEEDS_RECONNECT -> R.string.drive_needs_reconnect
                        FreeUpResult.OFFLINE -> R.string.free_up_offline
                    }
                }
            })
            ListRow(stringResource(R.string.cancel), onClick = { confirmFreeUp = false })
        }
    }
    if (confirmDelete) {
        Sheet(onDismiss = { confirmDelete = false }, title = stringResource(R.string.delete_title, b.title)) {
            Text(
                stringResource(R.string.delete_body),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
            ListRow(stringResource(R.string.delete_book), icon = R.drawable.ic_trash, titleColor = c.danger, onClick = {
                confirmDelete = false
                scope.launch {
                    if (container.engine.state.value?.book?.id == b.id) container.engine.unload()
                    container.drive.cancelTransfers(b.id)
                    container.editor.delete(b.id)
                    onDeleted()
                }
            })
            ListRow(stringResource(R.string.cancel), onClick = { confirmDelete = false })
        }
    }
}

@Composable
private fun StorageLine(
    storage: StorageState,
    upload: TransferState,
    download: TransferState,
    driveConnected: Boolean,
    onRetry: () -> Unit
) {
    val c = Theme.colors
    if (storage == StorageState.UPLOAD_FAILED && driveConnected) {
        Row(
            Modifier.fillMaxWidth().padding(top = Space.s4),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_alert_triangle), null, tint = c.warning, modifier = Modifier.size(16.dp))
            Text(
                stringResource(R.string.upload_failed),
                style = Theme.type.caption,
                color = c.text,
                modifier = Modifier.padding(start = Space.s2)
            )
            Text(
                stringResource(R.string.retry),
                style = Theme.type.bodyStrong,
                color = c.accent,
                modifier = Modifier
                    .padding(start = Space.s1)
                    .clip(RoundedCornerShape(Radius.sm))
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(Space.s2)
            )
        }
        return
    }
    val (icon, text) = when (storage) {
        StorageState.BACKED_UP -> R.drawable.ic_cloud_check to stringResource(R.string.storage_both)

        StorageState.FREED -> R.drawable.ic_brand_google_drive to stringResource(R.string.storage_drive_only)

        StorageState.DOWNLOADING -> R.drawable.ic_cloud_download to when (download) {
            is TransferState.Running -> stringResource(R.string.downloading_pct, (download.fraction * 100).toInt())
            else -> stringResource(R.string.waiting_to_download)
        }

        StorageState.UPLOADING, StorageState.LOCAL, StorageState.UPLOAD_FAILED -> when {
            !driveConnected -> R.drawable.ic_device_mobile to stringResource(R.string.storage_phone_only)

            upload is TransferState.Running ->
                R.drawable.ic_cloud_upload to stringResource(R.string.uploading_pct, (upload.fraction * 100).toInt())

            upload is TransferState.Waiting -> R.drawable.ic_cloud_upload to stringResource(R.string.waiting_to_upload)

            else -> R.drawable.ic_device_mobile to stringResource(R.string.storage_phone_only)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = Space.s5),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, tint = c.textMuted, modifier = Modifier.size(16.dp))
        Text(text, style = Theme.type.caption, color = c.textMuted, modifier = Modifier.padding(start = Space.s2))
    }
}

@Composable
private fun SectionHead(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.s5, end = Space.s3, top = Space.s6, bottom = Space.s1),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = Theme.type.titleSm, color = Theme.colors.text, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action,
                style = Theme.type.bodyStrong,
                color = Theme.colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.sm))
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(Space.s2)
            )
        }
    }
}

@Composable
private fun RoundAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    val c = Theme.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(Space.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s1)
    ) {
        Box(
            Modifier
                .size(TouchTarget)
                .border(1.dp, c.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), null, tint = c.text, modifier = Modifier.size(20.dp))
        }
        Text(label, style = Theme.type.caption, color = c.textMuted)
    }
}

/** Wraps the observed row so "still loading" (null) and "not found" (book == null) differ. */
private class BookLookup(val book: Book?)

@Composable
private fun BookNotFound(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(Space.s2)) {
            IconAction(R.drawable.ic_chevron_left, stringResource(R.string.back), onBack)
        }
        Text(
            stringResource(R.string.book_not_found),
            style = Theme.type.body,
            color = Theme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(Space.s8)
        )
    }
}
