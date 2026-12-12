package no.highres.audiobook.ui.drive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import no.highres.audiobook.R
import no.highres.audiobook.drive.ConnectState
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.components.PrimaryButton
import no.highres.audiobook.ui.components.SecondaryButton
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme

/** First run: connect Google Drive so every import gets a backup, or skip for now. */
@Composable
fun WelcomeScreen() {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val connector = rememberDriveConnector()
    val c = Theme.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = Space.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.welcome_title), style = Theme.type.titleLg, color = c.text)
        Text(
            stringResource(R.string.welcome_body),
            style = Theme.type.body,
            color = c.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp).padding(top = Space.s2, bottom = Space.s6)
        )
        PrimaryButton(
            stringResource(
                if (connector.state is ConnectState.Working) R.string.connecting else R.string.connect_drive
            ),
            onClick = connector.connect,
            icon = R.drawable.ic_brand_google_drive,
            enabled = connector.state !is ConnectState.Working,
            modifier = Modifier.widthIn(min = 260.dp)
        )
        SecondaryButton(
            stringResource(R.string.not_now),
            onClick = { scope.launch { container.settings.setSkipped() } },
            modifier = Modifier.widthIn(min = 260.dp).padding(top = Space.s2)
        )
        (connector.state as? ConnectState.Failed)?.let {
            Text(
                stringResource(connectFailedText(it.reason)),
                style = Theme.type.caption,
                // A failed connect can simply be tried again: a calm note, not an alarm.
                color = c.warning,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp).padding(top = Space.s4)
            )
        }
        Text(
            stringResource(R.string.drive_scope_hint),
            style = Theme.type.caption,
            color = c.textMuted,
            modifier = Modifier.padding(top = Space.s4)
        )
    }
}
