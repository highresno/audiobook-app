package no.highres.audiobook.ui.you

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import no.highres.audiobook.R
import no.highres.audiobook.ui.components.Group
import no.highres.audiobook.ui.components.IconAction
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/**
 * Everything that is set once and rarely changed, one step under the You tab, so You itself stays about listening:
 * the app's update first, then Playback, Appearance, Google Drive, Podcasts, Devices, Updates and About.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = Theme.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(R.drawable.ic_chevron_left, stringResource(R.string.back), onBack)
        }
        Text(
            stringResource(R.string.settings),
            style = Theme.type.titleLg,
            color = c.text,
            modifier = Modifier.padding(horizontal = Space.s5).semantics { heading() }
        )
        // The update comes first, so a new version is one tap away from the gear on You.
        UpdateCard()
        PlaybackSection()
        AppearanceSection()
        DriveSettingsSection()
        PodcastsSection()
        ResumeSection()
        UpdatesSection()
        SectionTitle(stringResource(R.string.about))
        Group {
            ListRow(
                title = stringResource(R.string.android_auto),
                subtitle = stringResource(R.string.android_auto_hint),
                icon = R.drawable.ic_car
            )
        }
        Spacer(Modifier.height(Space.s8))
    }
}
