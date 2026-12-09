package no.highres.audiobook.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import no.highres.audiobook.R
import no.highres.audiobook.ui.library.LibraryScreen
import no.highres.audiobook.ui.podcasts.PodcastsScreen
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.you.YouScreen

enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Library(R.string.tab_library, R.drawable.ic_books),
    Podcasts(R.string.tab_podcasts, R.drawable.ic_microphone_2),
    You(R.string.tab_you, R.drawable.ic_user),
}

@Composable
fun AppShell() {
    var tab by rememberSaveable { mutableStateOf(Tab.Library) }
    val c = Theme.colors
    Scaffold(
        containerColor = c.bg,
        bottomBar = {
            NavigationBar(containerColor = c.surface, tonalElevation = Theme.zero) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { tab = t },
                        icon = { Icon(painterResource(t.icon), contentDescription = null) },
                        label = { Text(stringResource(t.label), style = Theme.type.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = c.accent,
                            selectedTextColor = c.accent,
                            unselectedIconColor = c.textMuted,
                            unselectedTextColor = c.textMuted,
                            indicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().background(c.bg).padding(inner)) {
            Column(Modifier.fillMaxSize()) {
                when (tab) {
                    Tab.Library -> LibraryScreen()
                    Tab.Podcasts -> PodcastsScreen()
                    Tab.You -> YouScreen()
                }
            }
        }
    }
}
