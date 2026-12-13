package no.highres.audiobook.ui.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.StorageState
import no.highres.audiobook.drive.DriveProblem
import no.highres.audiobook.drive.FreeUpResult
import no.highres.audiobook.drive.TransferState
import no.highres.audiobook.player.chapterAt
import no.highres.audiobook.settings.DriveSettings
import no.highres.audiobook.ui.LIVE_STEP_MS
import no.highres.audiobook.ui.LiveBook
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.NotFound
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.RoundAction
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.TextAction
import no.highres.audiobook.ui.components.Toast
import no.highres.audiobook.ui.format.clock
import no.highres.audiobook.ui.format.fileSize
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.timeLeftMs
import no.highres.audiobook.ui.library.formatIndex
import no.highres.audiobook.ui.player.ChaptersSheet
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

@Composable
fun BookScreen(bookId: String, onBack: () -> Unit, onPlay: (String, Boolean) -> Unit, onDeleted: () -> Unit) {
    val container = LocalContainer.current
    val dao = container.db.books()
    // Null while loading; BookLookup(null) when the book is gone.
    val lookup by remember(bookId) { dao.observe(bookId).map { BookLookup(it) } }.collectAsState(initial = null)
    val chapters by remember(bookId) { dao.observeChapters(bookId) }.collectAsState(initial = emptyList())
    val bookmarks by remember(bookId) { container.db.bookmarks().observe(bookId) }.collectAsState(initial = emptyList())
    // Only what this page shows of the player: the engine ticks twice a second, and reading its whole state
    // here would redraw the page (and every chapter row) each time.
    val nowState = container.engine.state.collectAsState()
    val live by remember(bookId) {
        derivedStateOf {
            nowState.value?.takeIf { it.item.id == bookId }?.let { n ->
                LiveBook(
                    playing = n.isPlaying,
                    // "Resume · 3h left" only shows while paused; while playing a coarse place is enough.
                    positionMs = if (n.isPlaying) n.positionMs / LIVE_STEP_MS * LIVE_STEP_MS else n.positionMs,
                    chapterIndex = chapterAt(chapters.map { it.startMs }, n.positionMs)
                )
            }
        }
    }
    val queued by remember { container.upNext.ids }.collectAsState(initial = emptyList())
    val inUpNext = bookId in queued
    val scope = rememberCoroutineScope()
    var showEdit by rememberSaveable { mutableStateOf(false) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var showChapters by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmFreeUp by rememberSaveable { mutableStateOf(false) }
    var freeUpMessage by rememberSaveable { mutableStateOf<Int?>(null) }
    var checkingDrive by remember { mutableStateOf(false) }
    val drive by container.settings.drive.collectAsState(initial = DriveSettings())
    val upload by remember(bookId) {
        container.drive.transferState(bookId)
    }.collectAsState(initial = TransferState.None)
    val download by remember(bookId) {
        container.drive.downloadState(bookId)
    }.collectAsState(initial = TransferState.None)
    val downloadFailed by remember(bookId) { container.drive.downloadFailed(bookId) }.collectAsState(initial = false)
    val sizeBytes by produceState(0L, bookId, lookup?.book?.storage) {
        value = dao.files(bookId).sumOf { it.sizeBytes }
    }

    val found = lookup ?: return
    val b = found.book
    if (b == null) {
        NotFound(stringResource(R.string.book_not_found), onBack)
        return
    }
    val c = Theme.colors
    val l = live
    val loaded = l != null
    val position = l?.positionMs ?: b.positionMs
    val current = l?.chapterIndex ?: chapterAt(chapters.map { it.startMs }, position)
    val started = b.status == BookStatus.IN_PROGRESS
    val playingThis = l?.playing == true
    // Downloads follow the Wi-Fi rule; say so instead of a bare "Waiting".
    val waitingForWifi = b.storage == StorageState.DOWNLOADING && download !is TransferState.Running && drive.wifiOnly

    val hasAudio = b.storage.hasAudio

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

                            else -> stringResource(
                                if (waitingForWifi) R.string.waiting_for_wifi else R.string.waiting_to_download
                            )
                        }

                        freed -> stringResource(R.string.download_size, fileSize(sizeBytes))

                        playingThis -> stringResource(R.string.pause)

                        b.status == BookStatus.FINISHED -> stringResource(R.string.listen_again)

                        started -> stringResource(
                            R.string.resume_left,
                            hoursMinutes(timeLeftMs(b.durationMs - position, b.speed))
                        )

                        else -> stringResource(R.string.play)
                    },
                    icon = when {
                        freed || downloading -> R.drawable.ic_download
                        playingThis -> R.drawable.ic_player_pause_filled
                        else -> R.drawable.ic_player_play_filled
                    },
                    enabled = !downloading,
                    onClick = {
                        when {
                            freed && (!drive.connected || drive.needsReconnect) ->
                                freeUpMessage = R.string.drive_needs_reconnect

                            freed -> container.appScope.launch { container.drive.enqueueDownload(b.id) }

                            // Pause in place: the button says Pause, so it never opens the player or plays on.
                            playingThis -> container.engine.togglePlay()

                            // Same as Play: from the start, and the player opens.
                            b.status == BookStatus.FINISHED -> onPlay(b.id, true)

                            else -> onPlay(b.id, false)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = Space.s5)
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = Space.s4),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RoundAction(
                        if (inUpNext) R.drawable.ic_playlist else R.drawable.ic_playlist_add,
                        stringResource(if (inUpNext) R.string.in_up_next else R.string.up_next)
                    ) { container.appScope.launch { container.upNext.toggle(b.id) } }
                    RoundAction(R.drawable.ic_pencil, stringResource(R.string.edit)) { showEdit = true }
                    if (b.storage == StorageState.BACKED_UP) {
                        RoundAction(
                            R.drawable.ic_device_mobile,
                            stringResource(R.string.free_up_size, fileSize(sizeBytes))
                        ) { confirmFreeUp = true }
                    }
                }
            }
        }
        item {
            StorageLine(
                b.storage,
                upload,
                download,
                drive.connected,
                drive.wifiOnly,
                drive.problem,
                onRetry = { container.appScope.launch { container.drive.retryUpload(b.id) } },
                onUseMobileData = { container.appScope.launch { container.drive.downloadOnMobileData(b.id) } }
            )
            if (b.storage == StorageState.FREED && downloadFailed && freeUpMessage == null) {
                Text(
                    stringResource(R.string.download_failed),
                    style = Theme.type.caption,
                    // Calm: nothing is lost, the copy is still in Drive. Red is kept for what destroys something.
                    color = c.warning,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s6, vertical = Space.s1)
                )
            }
            if (checkingDrive) {
                Text(
                    stringResource(R.string.checking_drive),
                    style = Theme.type.caption,
                    color = c.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.s6, vertical = Space.s1)
                )
            }
            freeUpMessage?.let {
                Text(
                    stringResource(it),
                    style = Theme.type.caption,
                    // Why the book was kept is information, not an error: the book is safe on the phone.
                    color = c.textMuted,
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
        ChaptersSheet(
            chapters,
            current,
            onPick = {
                showChapters = false
                if (hasAudio) playAt(chapters[it].startMs)
            },
            onDismiss = { showChapters = false },
            onRename = { index, title -> container.engine.renameChapter(bookId, index, title) }
        )
    }
    if (showEdit) {
        EditBookSheet(b, onDismiss = { showEdit = false })
    }
    if (showMore) {
        Sheet(onDismiss = { showMore = false }) {
            ListRow(
                stringResource(
                    if (b.status == BookStatus.FINISHED) R.string.mark_unfinished else R.string.mark_finished
                ),
                icon = R.drawable.ic_circle_check,
                onClick = {
                    showMore = false
                    val finished = b.status != BookStatus.FINISHED

                    // Through the player when this book is loaded; otherwise straight to the database. Either way
                    // the stats follow, so Undo also takes the book back out of "finished this year".
                    suspend fun markFinished(target: Boolean) {
                        if (!container.engine.setFinished(b.id, target)) {
                            container.editor.setFinished(b.id, target)
                            if (target) {
                                container.engine.recordFinishedByHand(b.id, b.positionMs)
                            } else {
                                container.engine.recordUnfinishedByHand(b.id)
                            }
                        }
                    }
                    container.appScope.launch { markFinished(finished) }
                    container.toasts.show(
                        Toast(
                            if (finished) R.string.toast_marked_finished else R.string.toast_marked_unfinished,
                            text = b.title,
                            undo = { markFinished(!finished) }
                        )
                    )
                }
            )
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
                checkingDrive = true
                freeUpMessage = null
                container.appScope.launch {
                    val result = container.drive.freeUp(b.id) {
                        container.engine.unloadIf { it.id == b.id }
                    }
                    freeUpMessage = when (result) {
                        FreeUpResult.FREED -> null
                        FreeUpResult.NOT_BACKED_UP -> R.string.free_up_not_backed_up
                        FreeUpResult.CHANGED_ON_PHONE -> R.string.free_up_changed_on_phone
                        FreeUpResult.CHANGED_IN_DRIVE -> R.string.free_up_changed
                        FreeUpResult.NEEDS_RECONNECT -> R.string.drive_needs_reconnect
                        FreeUpResult.OFFLINE -> R.string.free_up_offline
                        FreeUpResult.DRIVE_ERROR -> R.string.free_up_drive_error
                    }
                    checkingDrive = false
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
                // Leave the page first: wherever the listener goes next, the delete never pulls them back.
                onDeleted()
                container.appScope.launch {
                    container.engine.unloadIf { it.id == b.id }
                    container.drive.cancelTransfers(b.id)
                    container.editor.delete(b.id)
                    container.upNext.removeGone()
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
    wifiOnly: Boolean,
    problem: DriveProblem?,
    onRetry: () -> Unit,
    onUseMobileData: () -> Unit
) {
    val c = Theme.colors
    if (storage == StorageState.DOWNLOADING && download !is TransferState.Running && wifiOnly) {
        Row(
            Modifier.fillMaxWidth().padding(top = Space.s4),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_wifi), null, tint = c.textMuted, modifier = Modifier.size(IconSize.sm))
            Text(
                stringResource(R.string.waiting_for_wifi),
                style = Theme.type.caption,
                color = c.textMuted,
                modifier = Modifier.padding(start = Space.s2)
            )
            TextAction(stringResource(R.string.use_mobile_data), onUseMobileData, Modifier.padding(start = Space.s1))
        }
        return
    }
    if (storage == StorageState.UPLOAD_FAILED && driveConnected) {
        Row(
            Modifier.fillMaxWidth().padding(top = Space.s4),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_alert_triangle),
                null,
                tint = c.warning,
                modifier = Modifier.size(IconSize.sm)
            )
            Text(
                stringResource(
                    when (problem) {
                        DriveProblem.FULL -> R.string.drive_full
                        DriveProblem.NO_PERMISSION -> R.string.drive_no_access
                        null -> R.string.upload_failed
                    }
                ),
                style = Theme.type.caption,
                color = c.text,
                modifier = Modifier.padding(start = Space.s2)
            )
            TextAction(stringResource(R.string.retry), onRetry, Modifier.padding(start = Space.s1))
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

            upload is TransferState.Waiting -> R.drawable.ic_cloud_upload to stringResource(
                if (wifiOnly) R.string.waiting_for_wifi_upload else R.string.waiting_to_upload
            )

            else -> R.drawable.ic_device_mobile to stringResource(R.string.storage_phone_only)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = Space.s5),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, tint = c.textMuted, modifier = Modifier.size(IconSize.sm))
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
            TextAction(action, onAction)
        }
    }
}

/** Wraps the observed row so "still loading" (null) and "not found" (book == null) differ. */
private class BookLookup(val book: Book?)
