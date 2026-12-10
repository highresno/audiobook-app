package no.highres.audiobook.ui.book

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.data.Book
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.CoverImage
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.library.formatIndex
import no.highres.audiobook.ui.theme.Radius
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** Edit title, author, series and cover. Also shown right after an import so the user can confirm. */
@Composable
fun EditBookSheet(book: Book, onDismiss: () -> Unit, title: String = stringResource(R.string.edit_book)) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.author) }
    var series by rememberSaveable { mutableStateOf(book.series.orEmpty()) }
    var number by rememberSaveable { mutableStateOf(book.seriesIndex?.let { formatIndex(it) }.orEmpty()) }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { container.editor.setCoverFromUri(book.id, uri) }
    }
    val c = Theme.colors
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.accent,
        unfocusedBorderColor = c.borderControl,
        focusedLabelColor = c.accent,
        unfocusedLabelColor = c.textMuted,
        cursorColor = c.accent,
        focusedTextColor = c.text,
        unfocusedTextColor = c.text
    )

    Sheet(onDismiss = onDismiss, title = title) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Space.s5),
            verticalArrangement = Arrangement.spacedBy(Space.s3)
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(Radius.md))
                    .clickable(role = Role.Button) {
                        pickCover.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    .padding(vertical = Space.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s4)
            ) {
                CoverImage(book.coverPath, name, Modifier.size(72.dp))
                Column {
                    Text(stringResource(R.string.change_cover), style = Theme.type.bodyStrong, color = c.accent)
                    Text(stringResource(R.string.change_cover_hint), style = Theme.type.caption, color = c.textMuted)
                }
            }
            OutlinedTextField(
                name,
                { name = it },
                label = { Text(stringResource(R.string.field_title)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                author,
                { author = it },
                label = { Text(stringResource(R.string.field_author)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                OutlinedTextField(
                    series,
                    { series = it },
                    label = { Text(stringResource(R.string.field_series)) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    number,
                    { number = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.field_number)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                    modifier = Modifier.size(width = 96.dp, height = 64.dp)
                )
            }
            PrimaryButton(
                stringResource(R.string.save),
                onClick = {
                    scope.launch {
                        container.editor.saveDetails(book.id, name, author, series, number.toDoubleOrNull())
                        onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = Space.s2)
            )
        }
    }
}
