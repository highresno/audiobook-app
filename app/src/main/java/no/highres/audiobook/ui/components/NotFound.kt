package no.highres.audiobook.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** A page whose book or podcast is gone: a calm line of text and a way back, never a blank screen. */
@Composable
fun NotFound(message: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(Space.s2)) {
            IconAction(R.drawable.ic_chevron_left, stringResource(R.string.back), onBack)
        }
        Text(
            message,
            style = Theme.type.body,
            color = Theme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(Space.s8)
        )
    }
}
