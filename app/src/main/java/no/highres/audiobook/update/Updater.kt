package no.highres.audiobook.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.Build
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import no.highres.audiobook.BuildConfig
import no.highres.audiobook.net.Http
import no.highres.audiobook.net.await
import no.highres.audiobook.settings.AppSettings
import okhttp3.Request

/**
 * Keeps the app on the newest build of its channel. CI publishes every push to main and
 * experimental as a GitHub release; this checks, downloads and installs it.
 */
class Updater(
    private val context: Context,
    private val settings: AppSettings,
    private val scope: CoroutineScope,
    /** True while something must not be interrupted, such as playback. */
    private val isBusy: suspend () -> Boolean
) {
    private val http = Http.base.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val lock = Mutex()
    private val downloadLock = Mutex()
    private val dir get() = File(context.noBackupFilesDir, "updates").apply { mkdirs() }

    private val _state = MutableStateFlow<UpdateState>(
        if (BuildConfig.UPDATE_CHANNEL.isEmpty()) UpdateState.Off else UpdateState.Idle
    )
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Set by the activity: the app is on screen, so never close it with a silent install. */
    @Volatile var foreground = false

    val enabled get() = BuildConfig.UPDATE_CHANNEL.isNotEmpty()
    val installedVersion: String get() = BuildConfig.VERSION_NAME

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    suspend fun channel(): UpdateChannel? =
        UpdateChannel.of(settings.updatesNow().channel) ?: UpdateChannel.of(BuildConfig.UPDATE_CHANNEL)

    suspend fun setChannel(channel: UpdateChannel) {
        settings.setUpdateChannel(channel.id)
        lock.withLock { _state.value = UpdateState.Idle }
        scope.launch { check(userAsked = true) }
    }

    /** Looks for a newer build. Quietly does nothing if it looked a few minutes ago, unless asked. */
    suspend fun check(userAsked: Boolean): AvailableUpdate? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        lock.withLock {
            val prefs = settings.updatesNow()
            val now = System.currentTimeMillis()
            val current = _state.value
            if (current is UpdateState.Downloading || current is UpdateState.Installing) return@withLock null
            if (!userAsked && now - (prefs.lastCheckAt ?: 0) < MIN_CHECK_GAP_MS) {
                return@withLock (current as? UpdateState.Available)?.update ?: (current as? UpdateState.Ready)?.update
            }
            _state.value = UpdateState.Checking
            try {
                val found = fetch()
                val update = found?.update
                settings.setUpdateCheckedAt(now)
                cleanOldFiles(update)
                _state.value = when {
                    found == null -> UpdateState.UpToDate(now)
                    !found.channelHasReleases -> UpdateState.NoReleaseYet(now)
                    update == null -> UpdateState.UpToDate(now)
                    apkFile(update).exists() -> UpdateState.Ready(update)
                    else -> UpdateState.Available(update)
                }
                update
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No network, or an answer that isn't the release list we expect: never crash the app over it.
                // A build already found stays on offer: one failed check should not hide it.
                _state.value = when (current) {
                    is UpdateState.Ready, is UpdateState.Available -> current
                    else -> UpdateState.Failed(null)
                }
                null
            }
        }
    }

    /** What one look at the release list found. [update] is null when this build is the newest. */
    private class Found(val update: AvailableUpdate?, val channelHasReleases: Boolean)

    private suspend fun fetch(): Found? {
        val channel = channel() ?: return null
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=40")
            .header("Accept", "application/vnd.github+json")
            .build()
        val text = http.newCall(request).await().use { r ->
            if (!r.isSuccessful) throw IOException("GitHub answered ${r.code}")
            r.body.string()
        }
        val releases = Releases.parse(text)
        return Found(
            update = Releases.pick(releases, channel, BuildConfig.VERSION_CODE),
            channelHasReleases = releases.any { it.channel == channel }
        )
    }

    /**
     * Downloads the APK into app storage and checks its size and SHA-256. One at a time: the hourly run and a tap
     * would otherwise write the same file together; the second one finds it ready.
     */
    suspend fun download(update: AvailableUpdate): Boolean = downloadLock.withLock { downloadOnce(update) }

    private suspend fun downloadOnce(update: AvailableUpdate): Boolean = withContext(Dispatchers.IO) {
        val target = apkFile(update)
        if (target.exists()) {
            _state.value = UpdateState.Ready(update)
            return@withContext true
        }
        val part = File(dir, target.name + ".part")
        _state.value = UpdateState.Downloading(update, 0f)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val request = Request.Builder().url(update.release.apkUrl).build()
            http.newCall(request).await().use { r ->
                if (!r.isSuccessful) throw IOException("Download answered ${r.code}")
                val total = update.release.apkSize.takeIf { it > 0 } ?: r.body.contentLength()
                r.body.byteStream().use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(BUFFER)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            done += n
                            if (total > 0) _state.value = UpdateState.Downloading(update, done.toFloat() / total)
                        }
                    }
                }
            }
            val sizeOk = update.release.apkSize <= 0 || part.length() == update.release.apkSize
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            // GitHub gives every release asset a SHA-256. One without it is refused rather than trusted.
            val hashOk = update.release.sha256 != null && update.release.sha256 == hash
            if (!sizeOk || !hashOk || !part.renameTo(target)) throw IOException("The download was damaged")
            _state.value = UpdateState.Ready(update)
            true
        } catch (e: CancellationException) {
            // Stopped part-way (the app is closing): leave nothing half-written and offer the download again.
            part.delete()
            _state.value = UpdateState.Available(update)
            throw e
        } catch (e: Exception) {
            part.delete()
            _state.value = UpdateState.Failed(update)
            false
        }
    }

    /**
     * Starts a download the user asked for. It runs in the app's scope, so leaving the You tab or turning
     * the phone does not stop it half-way.
     */
    fun startDownload(update: AvailableUpdate) {
        if (_state.value is UpdateState.Downloading) return
        scope.launch { download(update) }
    }

    /** Starts an install or a check the user asked for, outliving the screen that asked. */
    fun startInstall() {
        scope.launch { install() }
    }

    fun startCheck() {
        scope.launch { check(userAsked = true) }
    }

    /**
     * The hourly background run: check, download, and install when nothing is playing and the
     * app is not on screen. Returns false when it should try again later.
     */
    suspend fun runAutomatic(): Boolean {
        if (!enabled) return true
        val update = check(userAsked = false) ?: return _state.value !is UpdateState.Failed
        if (update.release.versionCode == settings.updatesNow().skipVersion) return true
        if (!apkFile(update).exists()) {
            // Downloads nobody asked for wait for Wi-Fi; the Drive "Wi-Fi only" switch is about Drive, not this.
            if (isMetered()) return true
            if (!download(update)) return false
        }
        when {
            settings.updatesNow().autoInstall -> if (!foreground && !isBusy()) install()

            // The default: the update waits for one tap on Install. Say once per version that it is ready.
            !foreground && notifiedVersion != update.release.versionCode -> {
                notifiedVersion = update.release.versionCode
                UpdateNotification.showReady(context, update.release.versionName)
            }
        }
        return true
    }

    /** The version the "ready" notification was shown for, so the hourly run doesn't repeat it. */
    @Volatile private var notifiedVersion: Int? = null

    private var backgroundInstall: Job? = null

    /**
     * Called when the app leaves the screen: a waiting update installs once the app has stayed away for a few
     * minutes. A quick switch to another app (to copy a link) never restarts it under the listener's feet.
     */
    fun onBackground() {
        backgroundInstall?.cancel()
        backgroundInstall = scope.launch {
            if (!settings.updatesNow().autoInstall) return@launch
            delay(BACKGROUND_INSTALL_DELAY_MS)
            if (!foreground && _state.value is UpdateState.Ready && !isBusy()) install()
        }
    }

    /** Back on screen: an install waiting for the app to stay away is called off. */
    fun onForeground() {
        backgroundInstall?.cancel()
        backgroundInstall = null
    }

    /** Hands the downloaded APK to Android. Android may ask the user to confirm. */
    suspend fun install() = withContext(Dispatchers.IO) {
        val update = (_state.value as? UpdateState.Ready)?.update ?: return@withContext
        val file = apkFile(update)
        if (!file.exists()) {
            _state.value = UpdateState.Available(update)
            return@withContext
        }
        _state.value = UpdateState.Installing(update)
        try {
            val installer = context.packageManager.packageInstaller
            installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                // With UPDATE_PACKAGES_WITHOUT_USER_ACTION (in the manifest) Android installs an update of an app
                // that installed itself without asking. The very first self-install still asks once. Update
                // ownership is not requested, so installing a build by hand never needs an extra confirm.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(context, UpdateInstallReceiver::class.java)
                    .putExtra(UpdateInstallReceiver.EXTRA_VERSION, update.release.versionCode)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            }
            watchInstall(update)
        } catch (e: CancellationException) {
            _state.value = UpdateState.Ready(update)
            throw e
        } catch (e: Exception) {
            // Android refused to open an install session: keep the download and let the user try again.
            _state.value = UpdateState.Ready(update)
        }
    }

    private var installWatch: Job? = null

    /**
     * Android normally answers within seconds, and a successful install restarts the app. If no answer comes
     * (the result was lost), the Install button comes back instead of saying "Installing" for ever.
     */
    private fun watchInstall(update: AvailableUpdate) {
        installWatch?.cancel()
        installWatch = scope.launch {
            delay(INSTALL_ANSWER_TIMEOUT_MS)
            if ((_state.value as? UpdateState.Installing)?.update == update) _state.value = UpdateState.Ready(update)
        }
    }

    /** Turns installing without a tap on or off (Settings → Updates). */
    fun setAutoInstall(on: Boolean) {
        scope.launch { settings.setUpdateAutoInstall(on) }
    }

    /** Android needs the user to tap Update. Show it now if the app is open, otherwise notify. */
    fun onNeedsConfirmation(confirm: Intent?) {
        val update = currentUpdate()
        update?.let { _state.value = UpdateState.Ready(it) }
        if (confirm != null && foreground) {
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (update != null) {
            UpdateNotification.showReady(context, update.release.versionName)
        }
    }

    /** The user closed Android's dialog without updating. Keep the download for later. */
    fun onCancelled() {
        currentUpdate()?.let { _state.value = UpdateState.Ready(it) }
    }

    /** Android refused the APK. Do not retry that version automatically. */
    fun onFailed(versionCode: Int, broken: Boolean) {
        val update = currentUpdate()
        if (broken) {
            update?.let { apkFile(it).delete() }
            scope.launch { settings.setUpdateSkipVersion(versionCode) }
        }
        _state.value = UpdateState.Failed(update)
    }

    private fun currentUpdate(): AvailableUpdate? = when (val s = _state.value) {
        is UpdateState.Ready -> s.update
        is UpdateState.Installing -> s.update
        is UpdateState.Available -> s.update
        is UpdateState.Failed -> s.update
        else -> null
    }

    private fun apkFile(update: AvailableUpdate) = File(dir, "audiobook-${update.release.versionCode}.apk")

    /** Removes downloads that are installed already or replaced by a newer build. */
    private fun cleanOldFiles(keep: AvailableUpdate?) {
        val keepName = keep?.let { apkFile(it).name }
        dir.listFiles()?.filter { it.name != keepName }?.forEach { it.delete() }
    }

    private fun isMetered(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    private companion object {
        /** How long the app must stay off screen before a waiting update installs. */
        const val BACKGROUND_INSTALL_DELAY_MS = 5 * 60_000L

        /** How long to wait for Android's answer to an install before offering Install again. */
        const val INSTALL_ANSWER_TIMEOUT_MS = 3 * 60_000L

        const val MIN_CHECK_GAP_MS = 10 * 60 * 1000L
        const val BUFFER = 64 * 1024
    }
}
