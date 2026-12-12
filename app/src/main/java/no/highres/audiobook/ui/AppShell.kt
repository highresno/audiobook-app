package no.highres.audiobook.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import no.highres.audiobook.PlayerRequest
import no.highres.audiobook.R
import no.highres.audiobook.importer.ImportSource
import no.highres.audiobook.importer.ImportState
import no.highres.audiobook.ui.book.BookScreen
import no.highres.audiobook.ui.book.EditBookSheet
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.library.ImportBanner
import no.highres.audiobook.ui.library.LibraryScreen
import no.highres.audiobook.ui.player.MiniPlayer
import no.highres.audiobook.ui.player.PlayerScreen
import no.highres.audiobook.ui.podcasts.PodcastScreen
import no.highres.audiobook.ui.podcasts.PodcastsScreen
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.you.YouScreen

private const val NOTE_MS = 3_000L

enum class Tab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    Library(R.string.tab_library, R.drawable.ic_books),
    Podcasts(R.string.tab_podcasts, R.drawable.ic_microphone_2),
    You(R.string.tab_you, R.drawable.ic_user)
}

@Composable
fun AppShell() {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val now by container.engine.state.collectAsState()
    val importState by container.imports.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Library) }
    var openBook by rememberSaveable { mutableStateOf<String?>(null) }
    var openPodcast by rememberSaveable { mutableStateOf<String?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var importChooser by rememberSaveable { mutableStateOf(false) }
    var confirmBook by rememberSaveable { mutableStateOf<String?>(null) }
    var alreadyInLibrary by remember { mutableStateOf(false) }
    val c = Theme.colors

    LaunchedEffect(Unit) {
        // Show the last book in the mini player after a restart, without playing.
        container.importer.removeUnfinishedImports(container.imports.isRunning())
        if (container.engine.state.value == null) {
            container.listening.lastPlayableId()?.let { container.engine.load(it, play = false) }
        }
    }

    // A widget tap: open the player (loading the last item if nothing is loaded yet). The player itself opens
    // the sleep timer sheet for a sleep request, and clears it.
    val playerRequest by container.playerRequest.collectAsState()
    LaunchedEffect(playerRequest) {
        val request = playerRequest ?: return@LaunchedEffect
        if (container.engine.state.value == null) {
            val id = container.listening.lastPlayableId()
            if (id == null || !container.engine.load(id, play = false)) {
                container.playerRequest.value = null
                return@LaunchedEffect
            }
        }
        playerOpen = true
        if (request == PlayerRequest.PLAYER) container.playerRequest.value = null
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) container.imports.start(ImportSource.SingleFile(uri))
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) container.imports.start(ImportSource.Folder(uri))
    }

    LaunchedEffect(importState) {
        val s = importState
        if (s is ImportState.Done) {
            if (s.existing) {
                openBook = s.bookId
                alreadyInLibrary = true
            } else {
                confirmBook = s.bookId
            }
            container.imports.clear()
        }
    }

    LaunchedEffect(alreadyInLibrary) {
        if (alreadyInLibrary) {
            delay(NOTE_MS)
            alreadyInLibrary = false
        }
    }

    // The item went away (deleted, freed or unfollowed) while the player was open: the player is closed, so a
    // later Play never pops it open by itself and Back isn't swallowed.
    LaunchedEffect(now == null) {
        if (now == null) playerOpen = false
    }

    fun play(id: String) {
        scope.launch {
            if (now?.item?.id == id) container.engine.togglePlay() else container.engine.load(id, play = true)
        }
    }

    // Back closes what is open, then goes to the Library tab, and only then leaves the app.
    BackHandler(enabled = (playerOpen && now != null) || openBook != null || tab != Tab.Library) {
        when {
            playerOpen && now != null -> playerOpen = false
            openBook != null -> openBook = null
            tab == Tab.Podcasts && openPodcast != null -> openPodcast = null
            else -> tab = Tab.Library
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Scaffold(
            // While the full player covers the screen, TalkBack must not reach what is underneath.
            modifier = if (playerOpen && now != null) Modifier.clearAndSetSemantics {} else Modifier,
            containerColor = c.bg,
            bottomBar = {
                Column {
                    when (val s = importState) {
                        is ImportState.Copying -> ImportBanner(
                            stringResource(
                                if (s.findingChapters) R.string.finding_chapters_pct else R.string.importing_pct,
                                (s.progress * 100).toInt()
                            ),
                            progress = s.progress,
                            action = stringResource(R.string.cancel),
                            onAction = { container.imports.cancel() }
                        )

                        else -> if (alreadyInLibrary) ImportBanner(stringResource(R.string.already_in_library))
                    }
                    now?.let { MiniPlayer(it, onOpen = { playerOpen = true }) }
                    NavigationBar(containerColor = c.surface, tonalElevation = Theme.zero) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                // A book page belongs to the Library, wherever it was opened from.
                                selected = if (openBook != null) t == Tab.Library else t == tab,
                                onClick = {
                                    // Tapping the tab you are on goes back to its top, as on iOS.
                                    if (t == tab) openPodcast = null
                                    tab = t
                                    openBook = null
                                },
                                icon = { Icon(painterResource(t.icon), contentDescription = null) },
                                label = { Text(stringResource(t.label), style = Theme.type.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = c.accent,
                                    selectedTextColor = c.accent,
                                    unselectedIconColor = c.textMuted,
                                    unselectedTextColor = c.textMuted,
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        ) { inner ->
            Box(Modifier.fillMaxSize().padding(inner)) {
                val book = openBook
                when {
                    book != null -> BookScreen(
                        bookId = book,
                        onBack = { openBook = null },
                        onPlay = { id ->
                            // Open the player only on this book, never on whatever else is loaded.
                            scope.launch { if (container.engine.load(id, play = true)) playerOpen = true }
                        },
                        onDeleted = { openBook = null }
                    )

                    tab == Tab.Library -> LibraryScreen(
                        onImport = { importChooser = true },
                        onOpenBook = { openBook = it },
                        onPlay = ::play
                    )

                    tab == Tab.Podcasts && openPodcast != null -> PodcastScreen(
                        podcastId = openPodcast.orEmpty(),
                        onBack = { openPodcast = null },
                        onOpenPlayer = { playerOpen = true }
                    )

                    tab == Tab.Podcasts -> PodcastsScreen(
                        onOpenPodcast = { openPodcast = it },
                        onOpenPlayer = { playerOpen = true }
                    )

                    else -> YouScreen(onOpenPlayer = { playerOpen = true })
                }
            }
        }

        AnimatedVisibility(
            visible = playerOpen && now != null,
            enter = slideInVertically(tween(Motion.SPATIAL)) { it },
            exit = slideOutVertically(tween(Motion.PANEL)) { it }
        ) {
            now?.let { PlayerScreen(it, onClose = { playerOpen = false }) }
        }
    }

    if (importChooser) {
        Sheet(onDismiss = { importChooser = false }, title = stringResource(R.string.import_audiobook)) {
            ListRow(
                stringResource(R.string.import_m4b),
                subtitle = stringResource(R.string.import_m4b_hint),
                icon = R.drawable.ic_file_music,
                onClick = {
                    importChooser = false
                    pickFile.launch(arrayOf("audio/*", "application/octet-stream", "video/mp4"))
                }
            )
            ListRow(
                stringResource(R.string.import_folder),
                subtitle = stringResource(R.string.import_folder_hint),
                icon = R.drawable.ic_folder,
                onClick = {
                    importChooser = false
                    pickFolder.launch(null)
                }
            )
        }
    }

    when (val s = importState) {
        is ImportState.Failed -> Sheet(onDismiss = {
            container.imports.clear()
        }, title = stringResource(R.string.import_failed)) {
            Text(
                stringResource(
                    when (s.reason) {
                        ImportState.Reason.NO_AUDIO -> R.string.import_no_audio
                        ImportState.Reason.NO_SPACE -> R.string.import_no_space
                        ImportState.Reason.ERROR -> R.string.import_error
                    }
                ),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
            ListRow(stringResource(R.string.try_again), onClick = {
                container.imports.clear()
                importChooser = true
            })
        }

        else -> Unit
    }

    confirmBook?.let { id ->
        val book by remember(id) { container.db.books().observe(id) }.collectAsState(initial = null)
        book?.let {
            EditBookSheet(it, onDismiss = {
                confirmBook = null
                openBook = id
            }, title = stringResource(R.string.confirm_details), searchOnOpen = true)
        }
    }
}
