package no.highres.audiobook.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.data.BookStatus
import no.highres.audiobook.data.StorageState
import no.highres.audiobook.drive.TransferState
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.ProgressLine
import no.highres.audiobook.ui.format.hoursMinutes
import no.highres.audiobook.ui.format.timeLeftMs
import no.highres.audiobook.ui.theme.CoverSize
import no.highres.audiobook.ui.theme.IconSize
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * One book in the Library: a cover with the title below when several sit side by side, or a row with a small cover
 * when the Library shows one per row ([asRow]).
 */
@Composable
fun BookTile(
    book: Book,
    active: Boolean,
    seriesNumber: String? = null,
    asRow: Boolean = false,
    onClick: () -> Unit
) {
    val container = LocalContainer.current
    val transfer by remember(book.id, book.storage) {
        if (book.storage == StorageState.DOWNLOADING) {
            container.drive.downloadState(book.id)
        } else {
            container.drive.transferState(book.id)
        }
    }.collectAsState(initial = TransferState.None)
    val cover = @Composable { modifier: Modifier ->
        CoverImage(book.coverPath, book.title, modifier, dimmed = book.storage == StorageState.FREED)
    }
    if (asRow) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = CoverSize.list + Space.s5)
                .clip(RoundedCornerShape(Radius.md))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s4)
        ) {
            cover(Modifier.size(CoverSize.list))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                Title(book, seriesNumber)
                Meta(book, transfer)
                Progress(book, active, transfer)
            }
        }
    } else {
        Column(
            Modifier
                .clip(RoundedCornerShape(Radius.md))
                .clickable(role = Role.Button, onClick = onClick),
            verticalArrangement = Arrangement.spacedBy(Space.s1)
        ) {
            cover(Modifier.fillMaxWidth())
            Progress(book, active, transfer)
            Title(book, seriesNumber)
            Meta(book, transfer)
        }
    }
}

/** Upload or download progress while one runs, otherwise listening progress for a book under way. */
@Composable
private fun Progress(book: Book, active: Boolean, transfer: TransferState) {
    when {
        transfer is TransferState.Running && book.storage != StorageState.BACKED_UP -> ProgressLine(
            transfer.fraction,
            active = true,
            modifier = Modifier.padding(top = Space.s1)
        )

        book.status == BookStatus.IN_PROGRESS ->
            ProgressLine(book.progress, active = active, modifier = Modifier.padding(top = Space.s1))
    }
    if (book.storage == StorageState.UPLOAD_FAILED) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s1)
        ) {
            Icon(
                painterResource(R.drawable.ic_alert_triangle),
                null,
                tint = Theme.colors.warning,
                modifier = Modifier.size(IconSize.xs)
            )
            Text(stringResource(R.string.upload_failed), style = Theme.type.caption, color = Theme.colors.textMuted)
        }
    }
}

@Composable
private fun Title(book: Book, seriesNumber: String?) {
    val c = Theme.colors
    Text(
        buildAnnotatedString {
            // In the series view the book's number leads, quietly, as in the prototype.
            if (seriesNumber != null) {
                withStyle(SpanStyle(color = c.textMuted)) { append(seriesNumber) }
                append("  ")
            }
            append(book.title)
        },
        style = Theme.type.bodyStrong,
        color = c.text,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Meta(book: Book, transfer: TransferState) {
    val c = Theme.colors
    val running = transfer as? TransferState.Running
    // Where the audio is comes first, as in the prototype: a freed book says "In Drive" next to the Drive mark,
    // so it is plain to see (and to TalkBack) why it needs a download before it plays.
    val (metaIcon, meta) = when {
        book.storage == StorageState.DOWNLOADING && running != null ->
            R.drawable.ic_download to stringResource(R.string.downloading_pct, (running.fraction * 100).toInt())

        book.storage == StorageState.DOWNLOADING ->
            R.drawable.ic_download to stringResource(R.string.waiting_to_download)

        book.storage == StorageState.FREED -> R.drawable.ic_brand_google_drive to stringResource(R.string.in_drive)

        running != null && book.storage != StorageState.BACKED_UP ->
            R.drawable.ic_cloud_upload to stringResource(R.string.uploading_short, (running.fraction * 100).toInt())

        else -> null to when (book.status) {
            BookStatus.FINISHED -> stringResource(R.string.status_finished)

            BookStatus.IN_PROGRESS -> stringResource(
                R.string.time_left,
                hoursMinutes(timeLeftMs(book.durationMs - book.positionMs, book.speed))
            )

            BookStatus.NOT_STARTED -> listOf(book.author, hoursMinutes(book.durationMs))
                .filter { it.isNotBlank() }.joinToString(" · ")
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
        if (metaIcon != null) {
            Icon(painterResource(metaIcon), null, tint = c.textMuted, modifier = Modifier.size(IconSize.xs))
        }
        Text(
            meta,
            style = Theme.type.caption,
            color = c.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
