package no.highres.audiobook.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import no.highres.audiobook.R
import no.highres.audiobook.ui.components.GhostTile
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

@Composable
fun LibraryScreen() {
    Column(Modifier.fillMaxSize().padding(horizontal = Space.s5, vertical = Space.s4)) {
        Text(
            stringResource(R.string.tab_library),
            style = Theme.type.titleLg,
            color = Theme.colors.text,
            modifier = Modifier.fillMaxWidth().padding(bottom = Space.s5),
        )
        GhostTile(
            title = stringResource(R.string.import_audiobook),
            hint = stringResource(R.string.import_hint),
            onClick = { },
            modifier = Modifier.width(150.dp),
        )
    }
}
