package no.highres.audiobook.ui.podcasts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import no.highres.audiobook.R
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

@Composable
fun PodcastsScreen() {
    Column(Modifier.fillMaxSize().padding(horizontal = Space.s5, vertical = Space.s4)) {
        Text(stringResource(R.string.tab_podcasts), style = Theme.type.titleLg, color = Theme.colors.text)
        Text(
            stringResource(R.string.coming_later),
            style = Theme.type.body,
            color = Theme.colors.textMuted,
            modifier = Modifier.padding(top = Space.s2),
        )
    }
}
