package no.highres.audiobook.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import no.highres.audiobook.PlayerRequest
import no.highres.audiobook.R
import no.highres.audiobook.importer.ImportResult
import no.highres.audiobook.importer.ImportSource
import no.highres.audiobook.importer.ImportState
import no.highres.audiobook.player.NowPlaying
import no.highres.audiobook.player.PlayableItem
import no.highres.audiobook.ui.book.BookScreen
import no.highres.audiobook.ui.book.EditBookSheet
import no.highres.audiobook.ui.components.ListRow
import no.highres.audiobook.ui.components.Sheet
import no.highres.audiobook.ui.components.ToastHost
import no.highres.audiobook.ui.library.ImportBanner
import no.highres.audiobook.ui.library.LibraryScreen
import no.highres.audiobook.ui.player.BookmarkNoteSheet
import no.highres.audiobook.ui.player.MiniPlayer
import no.highres.audiobook.ui.player.PlayerScreen
import no.highres.audiobook.ui.podcasts.PodcastScreen
import no.highres.audiobook.ui.podcasts.PodcastsScreen
import no.highres.audiobook.ui.theme.Motion
import no.highres.audiobook.ui.theme.Space
import no.highres.audiobook.ui.theme.Theme
import no.highres.audiobook.ui.you.SettingsScreen
import no.highres.audiobook.ui.you.YouScreen
import no.highres.audiobook.update.UpdateState

private const val NOTE_MS = 3_000L

/** Where toasts sit over the full player: just below its top bar. */
private val TOAST_UNDER_PLAYER_BAR = 56.dp

enum class Tab(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    Library(R.string.tab_library, R.drawable.ic_books),
    Podcasts(R.string.tab_podcasts, R.drawable.ic_microphone_2),
    You(R.string.tab_you, R.drawable.ic_user)
}

@Composable
fun AppShell() {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    // The shell only needs to know whether something is loaded. The engine ticks twice a second; only the mini
    // player and the full player read its whole state, so the rest of the app does not redraw on every tick.
    val nowState = container.engine.state.collectAsState()
    val hasItem by remember { derivedStateOf { nowState.value != null } }
    val importState by container.imports.state.collectAsState()
    val importResults by container.imports.results.collectAsState()
    val updateState by container.updater.state.collectAsState()
    // A new version waiting gets a dot on the You tab, where the update row lives.
    val updateWaiting = updateState is UpdateState.Available || updateState is UpdateState.Ready
    var tab by rememberSaveable { mutableStateOf(Tab.Library) }
    var openBook by rememberSaveable { mutableStateOf<String?>(null) }
    var openPodcast by rememberSaveable { mutableStateOf<String?>(null) }
    var openSettings by rememberSaveable { mutableStateOf(false) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var bottomBarPx by remember { mutableIntStateOf(0) }
    var importChooser by rememberSaveable { mutableStateOf(false) }
    var confirmBook by rememberSaveable { mutableStateOf<String?>(null) }
    var alreadyInLibrary by remember { mutableStateOf(false) }
    val saveableScreens = rememberSaveableStateHolder()
    // Tapping the tab you are on, at its first page, scrolls it to the top.
    val toTop = remember { MutableSharedFlow<Tab>(extraBufferCapacity = 1) }
    val c = Theme.colors

    /** A book's page belongs to the Library, wherever it was opened from. */
    fun showBook(id: String) {
        tab = Tab.Library
        openBook = id
    }

    /** The page of what plays: its book, or its podcast. */
    fun showItem(item: PlayableItem) {
        playerOpen = false
        val podcast = item.podcastId
        if (podcast == null) {
            showBook(item.id)
        } else {
            tab = Tab.Podcasts
            openPodcast = podcast
        }
    }

    LaunchedEffect(Unit) {
        // Show the last book in the mini player after a restart, without playing.
        container.importer.removeUnfinishedImports(container.imports.isRunning())
        if (container.engine.state.value == null) {
            container.listening.lastPlayableId()?.let { container.engine.load(it, play = false) }
        }
        // The player was open when Android closed the app: it opens again on the reloaded item, or stays shut
        // when there is nothing to show.
        if (container.engine.state.value == null) playerOpen = false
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

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) container.imports.start(ImportSource.Files(uris))
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) container.imports.start(ImportSource.Folder(uri))
    }

    // Each finished import is shown in turn: the next one waits until this one's details are confirmed.
    val importResult = importResults.firstOrNull()
    LaunchedEffect(importResult, confirmBook) {
        val r = importResult as? ImportResult.Done ?: return@LaunchedEffect
        if (confirmBook != null) return@LaunchedEffect
        if (r.existing) {
            // With more on the way, only the note: the listener stays where they are.
            if (importResults.size == 1 && !container.imports.isRunning()) showBook(r.bookId)
            alreadyInLibrary = true
        } else {
            confirmBook = r.bookId
        }
        container.imports.shown(r)
    }

    // The "new episodes" notification opens its podcast.
    val podcastRequest by container.podcastRequest.collectAsState()
    LaunchedEffect(podcastRequest) {
        val id = podcastRequest ?: return@LaunchedEffect
        playerOpen = false
        tab = Tab.Podcasts
        openPodcast = id
        container.podcastRequest.value = null
    }

    LaunchedEffect(alreadyInLibrary) {
        if (alreadyInLibrary) {
            delay(NOTE_MS)
            alreadyInLibrary = false
        }
    }

    // The item went away (deleted, freed or unfollowed) while the player was open: the player is closed, so a
    // later Play never pops it open by itself and Back isn't swallowed. Only a loaded item that goes away closes
    // it: right after a restart nothing is loaded yet, and the player the listener had open must survive that.
    var hadItem by remember { mutableStateOf(false) }
    LaunchedEffect(hasItem) {
        if (hasItem) {
            hadItem = true
        } else if (hadItem) {
            hadItem = false
            playerOpen = false
        }
    }

    // Back closes what is open, then goes to the Library tab, and only then leaves the app.
    BackHandler(enabled = (playerOpen && hasItem) || openBook != null || tab != Tab.Library) {
        when {
            playerOpen && hasItem -> playerOpen = false
            tab == Tab.Library -> openBook = null
            tab == Tab.Podcasts && openPodcast != null -> openPodcast = null
            tab == Tab.You && openSettings -> openSettings = false
            else -> tab = Tab.Library
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Scaffold(
            // While the full player covers the screen, TalkBack must not reach what is underneath.
            modifier = if (playerOpen && hasItem) Modifier.clearAndSetSemantics {} else Modifier,
            containerColor = c.bg,
            bottomBar = {
                Column(Modifier.onGloballyPositioned { bottomBarPx = it.size.height }) {
                    when (val s = importState) {
                        is ImportState.Copying -> ImportBanner(
                            importText(s),
                            progress = s.progress,
                            action = stringResource(R.string.cancel),
                            onAction = { container.imports.cancel() }
                        )

                        else -> if (alreadyInLibrary) ImportBanner(stringResource(R.string.already_in_library))
                    }
                    LiveMiniPlayer(nowState, onOpen = { playerOpen = true })
                    NavigationBar(containerColor = c.surface, tonalElevation = Theme.zero) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = t == tab,
                                onClick = {
                                    // Another tab comes back as it was left. Tapping the one you are on goes to its
                                    // first page, and from there to the top, as on iOS.
                                    if (t == tab) {
                                        val atRoot = when (t) {
                                            Tab.Library -> openBook == null
                                            Tab.Podcasts -> openPodcast == null
                                            Tab.You -> !openSettings
                                        }
                                        when (t) {
                                            Tab.Library -> openBook = null
                                            Tab.Podcasts -> openPodcast = null
                                            Tab.You -> openSettings = false
                                        }
                                        if (atRoot) toTop.tryEmit(t)
                                    }
                                    tab = t
                                },
                                icon = {
                                    if (t == Tab.You && updateWaiting) {
                                        BadgedBox(badge = { Badge(containerColor = c.accent) }) {
                                            Icon(
                                                painterResource(t.icon),
                                                contentDescription = stringResource(R.string.update_badge)
                                            )
                                        }
                                    } else {
                                        Icon(painterResource(t.icon), contentDescription = null)
                                    }
                                },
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
            val screen: Screen = when {
                tab == Tab.Library && openBook != null -> Screen.BookPage(openBook.orEmpty())
                tab == Tab.Podcasts && openPodcast != null -> Screen.PodcastPage(openPodcast.orEmpty())
                tab == Tab.You && openSettings -> Screen.SettingsPage
                else -> Screen.TabRoot(tab)
            }
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.fillMaxSize().padding(inner),
                // No size animation (see screenTransition).
                transitionSpec = { screenTransition(initialState, targetState) using null },
                label = "screen"
            ) { shown ->
                // Each screen keeps its own saved state (scroll position, filters) while another is shown, so
                // Back from a book lands on the same row of the grid, and a tab comes back as it was left.
                saveableScreens.SaveableStateProvider(shown.key) {
                    when (shown) {
                        is Screen.BookPage -> BookScreen(
                            bookId = shown.id,
                            onBack = { openBook = null },
                            onPlay = { id, fromStart ->
                                // Open the player only on this book, never on whatever else is loaded.
                                scope.launch {
                                    val engine = container.engine
                                    val started = if (fromStart) engine.playFromStart(id) else engine.load(id, true)
                                    if (started) playerOpen = true
                                }
                            },
                            onDeleted = { openBook = null }
                        )

                        is Screen.PodcastPage -> PodcastScreen(
                            podcastId = shown.id,
                            onBack = { openPodcast = null },
                            onOpenPlayer = { playerOpen = true }
                        )

                        Screen.SettingsPage -> SettingsScreen(onBack = { openSettings = false })

                        is Screen.TabRoot -> when (shown.tab) {
                            Tab.Library -> LibraryScreen(
                                toTop = toTop.filter { it == Tab.Library },
                                onImport = { importChooser = true },
                                onOpenBook = { openBook = it },
                                onPlay = { id ->
                                    // Like Play on the book page and in the prototype: starting opens the player,
                                    // pausing the book that plays stays on the Library.
                                    val now = container.engine.state.value
                                    if (now?.item?.id == id && now?.isPlaying == true) {
                                        container.engine.togglePlay()
                                    } else {
                                        scope.launch {
                                            val loaded = now?.item?.id == id || container.engine.load(id, play = true)
                                            if (loaded) {
                                                if (now?.item?.id == id) container.engine.togglePlay()
                                                playerOpen = true
                                            }
                                        }
                                    }
                                }
                            )

                            Tab.Podcasts -> PodcastsScreen(
                                toTop = toTop.filter { it == Tab.Podcasts },
                                onOpenPodcast = { openPodcast = it },
                                onOpenPlayer = { playerOpen = true }
                            )

                            else -> YouScreen(
                                toTop = toTop.filter { it == Tab.You },
                                onOpenPlayer = { playerOpen = true },
                                onOpenSettings = { openSettings = true }
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = playerOpen && hasItem,
            enter = slideInVertically(tween(Motion.SPATIAL)) { it },
            exit = slideOutVertically(tween(Motion.PANEL)) { it }
        ) {
            // Opening again while the close animation still runs: the player must come back whole, not shifted.
            val opening = playerOpen && hasItem
            nowState.value?.let {
                PlayerScreen(it, onClose = { playerOpen = false }, onOpenItem = ::showItem, opening = opening)
            }
        }
        // Just above the import banner, mini player and tabs, as in the prototype, however tall they are now.
        // Over the full player they sit at the top, where they cover none of its controls.
        val density = LocalDensity.current
        ToastHost(
            container.toasts,
            if (playerOpen && hasItem) {
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = TOAST_UNDER_PLAYER_BAR)
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { bottomBarPx.toDp() } + Space.s2)
            }.padding(horizontal = Space.s4)
        )
    }

    // "Add note" on a new bookmark's toast, over the player or wherever the listener went meanwhile.
    val bookmarkNote by container.bookmarkNote.collectAsState()
    bookmarkNote?.let { BookmarkNoteSheet(it, onDismiss = { container.bookmarkNote.value = null }) }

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

    when (val s = importResult) {
        is ImportResult.Failed -> Sheet(onDismiss = {
            container.imports.shown(s)
        }, title = stringResource(R.string.import_failed)) {
            Text(
                stringResource(
                    when (s.reason) {
                        ImportResult.Reason.NO_AUDIO -> R.string.import_no_audio
                        ImportResult.Reason.NO_SPACE -> R.string.import_no_space
                        ImportResult.Reason.ERROR -> R.string.import_error
                    }
                ),
                style = Theme.type.body,
                color = c.textMuted,
                modifier = Modifier.padding(horizontal = Space.s5, vertical = Space.s2)
            )
            ListRow(stringResource(R.string.try_again), onClick = {
                container.imports.shown(s)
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
                // The last (or only) book opens its page; before that, the next one's details come up.
                if (importResults.isEmpty() && !container.imports.isRunning()) showBook(id)
            }, title = stringResource(R.string.confirm_details), searchOnOpen = true)
        }
    }
}

/** What fills the screen above the tab bar; a page is one step deeper than its tab. */
private sealed interface Screen {
    val depth: Int

    /** Names this screen's saved state; the same book or tab always gets back the same state. */
    val key: String

    data class TabRoot(val tab: Tab) : Screen {
        override val depth = 0
        override val key get() = "tab:${tab.name}"
    }

    data class BookPage(val id: String) : Screen {
        override val depth = 1
        override val key get() = "book:$id"
    }

    data class PodcastPage(val id: String) : Screen {
        override val depth = 1
        override val key get() = "podcast:$id"
    }

    data object SettingsPage : Screen {
        override val depth = 1
        override val key get() = "settings"
    }
}

/**
 * A page opening slides in a little from the side and fades in; going back does the reverse. Switching tabs fades
 * the new tab in while it rises a little from below, never from a corner.
 *
 * Every transition keeps the screen's full size (no size animation): a tab that is still loading measures smaller
 * for a moment, and animating that size made the new screen grow out of the top-left corner.
 */
private fun screenTransition(from: Screen, to: Screen): ContentTransform {
    val nudge = { width: Int -> width / PAGE_NUDGE_DIVISOR }
    val rise = { height: Int -> height / TAB_RISE_DIVISOR }
    return when {
        to.depth > from.depth ->
            (slideInHorizontally(tween(Motion.PANEL), nudge) + fadeIn(tween(Motion.PANEL))) togetherWith
                fadeOut(tween(Motion.MICRO))

        to.depth < from.depth ->
            fadeIn(tween(Motion.PANEL)) togetherWith
                (slideOutHorizontally(tween(Motion.PANEL), nudge) + fadeOut(tween(Motion.STANDARD)))

        else -> (slideInVertically(tween(Motion.PANEL), rise) + fadeIn(tween(Motion.STANDARD))) togetherWith
            fadeOut(tween(Motion.MICRO))
    }
}

/** A page slides in from a quarter of the screen's width: a hint of movement, not a full swipe. */
private const val PAGE_NUDGE_DIVISOR = 4

/** A tab rises from 1/24 of the screen's height below: just enough to read as moving up, not as a slide. */
private const val TAB_RISE_DIVISOR = 24

/** "Importing audiobook · 40%", or "Importing 1 of 3 · 40%" when more are waiting. */
@Composable
private fun importText(s: ImportState.Copying): String {
    val percent = (s.progress * 100).toInt()
    return when {
        s.findingChapters -> stringResource(R.string.finding_chapters_pct, percent)
        s.total > 1 -> stringResource(R.string.importing_n_of_pct, s.number, s.total, percent)
        else -> stringResource(R.string.importing_pct, percent)
    }
}

/** Reads the ticking player state in its own scope, so only the mini player redraws while something plays. */
@Composable
private fun LiveMiniPlayer(state: State<NowPlaying?>, onOpen: () -> Unit) {
    state.value?.let { MiniPlayer(it, onOpen = onOpen) }
}
