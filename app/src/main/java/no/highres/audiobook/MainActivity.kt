package no.highres.audiobook

import android.Manifest
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import no.highres.audiobook.auto.CarLibrary
import no.highres.audiobook.auto.TrustedCallers
import no.highres.audiobook.importer.ImportState
import no.highres.audiobook.player.PlaybackService
import no.highres.audiobook.settings.PlaybackPrefs
import no.highres.audiobook.settings.ThemeMode
import no.highres.audiobook.ui.AppShell
import no.highres.audiobook.ui.LocalContainer
import no.highres.audiobook.ui.theme.AudiobookTheme
import no.highres.audiobook.ui.theme.BackgroundTone
import no.highres.audiobook.update.UpdateNotification
import no.highres.audiobook.update.UpdateState

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AudiobookApp).container
        // Asked when it starts to matter (the first playback or import), not on the very first screen, and only
        // once per launch however often the screen turns.
        if (!notificationsAsked) {
            lifecycleScope.launch {
                merge(
                    container.engine.state.map { it?.isPlaying == true },
                    container.imports.state.map { it is ImportState.Copying }
                ).first { it }
                if (!notificationsAsked) {
                    notificationsAsked = true
                    askForNotifications()
                }
            }
        }
        // A screen turn recreates the activity with the same intent: act on it only the first time.
        if (savedInstanceState == null) handleIntent(intent)
        // The settings are read before the first frame, so a Light or Dark choice that differs from the phone's
        // doesn't flash the phone's theme first. The main thread isn't held: the window's own background shows until
        // then, and the wait is capped in case storage is slow.
        // Starts reading the kept copy the screens use, alongside the read below.
        container.playbackPrefs
        lifecycleScope.launch {
            val startPrefs = withTimeoutOrNull(START_PREFS_WAIT_MS) { container.settings.playbackNow() }
            showContent(container, startPrefs)
        }
    }

    private fun showContent(container: AppContainer, startPrefs: PlaybackPrefs?) {
        setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                val prefs by container.settings.playback.collectAsState(initial = startPrefs)
                val system = isSystemInDarkTheme()
                val dark = when (prefs?.theme) {
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                    else -> system
                }
                // Status and navigation bar icons follow the app's theme, also when it differs from the phone's.
                DisposableEffect(dark) {
                    val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose {}
                }
                val tone = (if (dark) prefs?.toneDark else prefs?.toneLight) ?: BackgroundTone.DEFAULT
                AudiobookTheme(dark = dark, tone = tone) {
                    AppShell()
                }
            }
        }
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Playback and upload progress show as notifications; Android 13+ asks once. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /**
     * The widget and the playback notification open the player (or its sleep timer), and the "new episodes"
     * notification its podcast. The "Update ready" notification opens the app and shows
     * Android's install dialog. Voice search on the phone ("play Dune on Audiobook") plays the best match.
     */
    private fun handleIntent(intent: Intent?) {
        val container = (application as AudiobookApp).container
        when (intent?.action) {
            ACTION_OPEN_PLAYER -> container.playerRequest.value = PlayerRequest.PLAYER

            ACTION_OPEN_PODCAST -> container.podcastRequest.value = intent.getStringExtra(EXTRA_PODCAST_ID)

            ACTION_OPEN_SLEEP -> container.playerRequest.value = PlayerRequest.SLEEP_TIMER

            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ->
                playFromSearch(intent.getStringExtra(SearchManager.QUERY), play = fromAssistant(intent))
        }
        if (!UpdateNotification.isOwnInstallIntent(this, intent)) return
        val updater = (application as AudiobookApp).container.updater
        updater.foreground = true
        UpdateNotification.clear(this)
        lifecycleScope.launch {
            if (updater.state.value !is UpdateState.Ready) updater.check(userAsked = true)
            updater.install()
        }
    }

    /**
     * Whether the voice search came from the assistant or the system. Any app can send this request; only those
     * start sound on their own, anyone else just opens the player with the match ready to play.
     */
    private fun fromAssistant(intent: Intent): Boolean {
        // Android 14+ can name the sender for certain, when the sender shares who it is.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            launchedFromPackage?.let { return it == packageName || it in TrustedCallers.KNOWN }
        }
        // A referrer the sender put in the intent itself can say anything, so it never counts. Without one,
        // Android fills in the real sender.
        if (intent.hasExtra(Intent.EXTRA_REFERRER) || intent.hasExtra(Intent.EXTRA_REFERRER_NAME)) return false
        val from = referrer?.takeIf { it.scheme == "android-app" }?.host ?: return false
        return from == packageName || from in TrustedCallers.KNOWN
    }

    /**
     * Finds what voice search asked for, or the last item when it named nothing, and opens the player. Starts it
     * when [play] (the assistant asked).
     */
    private fun playFromSearch(query: String?, play: Boolean) {
        val container = (application as AudiobookApp).container
        container.appScope.launch {
            val library = CarLibrary(applicationContext, container.db, container.upNext)
            val id = query?.takeIf { it.isNotBlank() }?.let { library.bestMatch(it) }
                ?: container.engine.loadedId()
                ?: container.listening.lastPlayableId()
                ?: return@launch
            if (container.engine.load(id, play = play)) container.playerRequest.value = PlayerRequest.PLAYER
        }
    }

    override fun onStart() {
        super.onStart()
        (application as AudiobookApp).container.updater.apply {
            foreground = true
            onForeground()
        }
        // Binding a controller keeps the playback service (and its notification) alive while we play.
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controller = MediaController.Builder(this, token).buildAsync()
    }

    override fun onStop() {
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        val updater = (application as AudiobookApp).container.updater
        updater.foreground = false
        if (!isChangingConfigurations) updater.onBackground()
        super.onStop()
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "no.highres.audiobook.OPEN_PLAYER"
        const val ACTION_OPEN_SLEEP = "no.highres.audiobook.OPEN_SLEEP"
        const val ACTION_OPEN_PODCAST = "no.highres.audiobook.OPEN_PODCAST"
        const val EXTRA_PODCAST_ID = "podcastId"
        private const val START_PREFS_WAIT_MS = 300L

        /** Once per process: a screen turn makes a new activity, which must not ask again. */
        private var notificationsAsked = false
    }
}
