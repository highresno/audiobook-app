package no.highres.audiobook.settings

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import no.highres.audiobook.drive.DriveProblem
import no.highres.audiobook.player.NightSleep
import no.highres.audiobook.podcast.PlayedDownloads

// A damaged settings file starts over empty instead of crashing every start; the library itself is in Room and
// library.json, so only preferences are lost.
private val Context.store by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/** Drive state the user sees in the app. */
data class DriveSettings(
    val connected: Boolean = false,
    val skipped: Boolean = false,
    val needsReconnect: Boolean = false,
    val wifiOnly: Boolean = true,
    val rootFolderId: String? = null,
    val lastBackupAt: Long? = null,
    /** library.json was read into this install once. Later connects (a reconnect) never restore again. */
    val libraryRestored: Boolean = false,
    /** Uploads stopped because of something waiting won't fix, such as a full Drive. Cleared by Retry. */
    val problem: DriveProblem? = null
)

/** How the app updates itself. A null channel means the channel the build came from. */
data class UpdateSettings(
    val channel: String? = null,
    val lastCheckAt: Long? = null,
    /** A version Android refused to install; the hourly check skips it. */
    val skipVersion: Int? = null,
    /** Install a downloaded update without a tap. Off by default: an update waits for one tap on Install. */
    val autoInstall: Boolean = false
)

/** How the app looks: follow the phone, or always light or dark. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The You tab's Playback and Appearance choices. They go into library.json. */
data class PlaybackPrefs(
    val skipBackSec: Int = 15,
    val skipForwardSec: Int = 30,
    val smartRewind: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Background tone (0–10, 5 is the kit's colours) for the light and the dark theme. */
    val toneLight: Int = TONE_DEFAULT,
    val toneDark: Int = TONE_DEFAULT,
    /** Shaking the phone while a sleep timer runs adds ten minutes. */
    val shakeToExtend: Boolean = true,
    /** The sleep timer lowers the volume over its last 10 seconds instead of stopping abruptly. */
    val fadeOut: Boolean = true,
    /** Covers side by side in the Library. 1 shows a list with small covers. */
    val booksPerRow: Int = 2,
    /** Covers side by side in Podcasts. 1 shows a list with small covers. */
    val podcastsPerRow: Int = 1,
    /** "Sleep timer at night": pressing play between the two hours starts the timer with the last length. */
    val nightSleep: Boolean = false,
    val nightStartHour: Int = NightSleep.DEFAULT_START_HOUR,
    val nightEndHour: Int = NightSleep.DEFAULT_END_HOUR,
    /** The last length picked in the sleep sheet: minutes, [NightSleep.END_OF_CHAPTER], or 0 for none yet. */
    val lastSleepChoice: Int = 0,
    /** Books the listener never chose ambience for get one from their genre (ADR 0008). Off by default. */
    val automaticAmbience: Boolean = false,
    /** "Mix with other apps": play alongside another app's audio. Stays on this phone, not in library.json. */
    val mixWithOthers: Boolean = false
) {
    /** Skip lengths moved to the nearest choice Settings offers (a hand-edited backup can hold anything). */
    fun withinChoices(): PlaybackPrefs = copy(
        skipBackSec = SKIP_BACK_CHOICES.minBy { kotlin.math.abs(it - skipBackSec) },
        skipForwardSec = SKIP_FORWARD_CHOICES.minBy { kotlin.math.abs(it - skipForwardSec) },
        booksPerRow = booksPerRow.coerceIn(PER_ROW),
        podcastsPerRow = podcastsPerRow.coerceIn(PER_ROW),
        toneLight = toneLight.coerceIn(TONE),
        toneDark = toneDark.coerceIn(TONE)
    )

    companion object {
        val SKIP_BACK_CHOICES = listOf(10, 15, 30)
        val SKIP_FORWARD_CHOICES = listOf(15, 30, 60)

        /** How many covers a row in the Library or Podcasts can hold. */
        val PER_ROW = 1..4

        /** Background tone's steps: 0 darkest, 10 lightest, 5 the kit's own colours. */
        val TONE = 0..10
        const val TONE_DEFAULT = 5
    }
}

/** A car or earbuds chosen in "Resume when connected": an Android companion association on this phone. */
@Serializable
data class ResumeDevice(val associationId: Int, val address: String, val name: String, val enabled: Boolean = true)

/** App preferences kept with DataStore. */
class AppSettings(private val context: Context) {
    private object Keys {
        val connected = booleanPreferencesKey("drive_connected")
        val skipped = booleanPreferencesKey("drive_skipped")
        val needsReconnect = booleanPreferencesKey("drive_needs_reconnect")
        val wifiOnly = booleanPreferencesKey("drive_wifi_only")
        val rootFolderId = stringPreferencesKey("drive_root_folder_id")
        val lastBackupAt = stringPreferencesKey("drive_last_backup_at")
        val lastCopyCheckAt = stringPreferencesKey("drive_last_copy_check_at")
        val libraryRestored = booleanPreferencesKey("drive_library_restored")
        val driveProblem = stringPreferencesKey("drive_problem")
        val updateChannel = stringPreferencesKey("update_channel")
        val updateCheckedAt = stringPreferencesKey("update_checked_at")
        val updateSkipVersion = stringPreferencesKey("update_skip_version")
        val updateAutoInstall = booleanPreferencesKey("update_auto_install")
        val skipBackSec = intPreferencesKey("skip_back_sec")
        val skipForwardSec = intPreferencesKey("skip_forward_sec")
        val smartRewind = booleanPreferencesKey("smart_rewind")
        val shakeToExtend = booleanPreferencesKey("sleep_shake")
        val fadeOut = booleanPreferencesKey("sleep_fade")
        val theme = stringPreferencesKey("theme")
        val toneLight = intPreferencesKey("tone_light")
        val toneDark = intPreferencesKey("tone_dark")
        val booksPerRow = intPreferencesKey("books_per_row")
        val podcastsPerRow = intPreferencesKey("podcasts_per_row")
        val resumeDevices = stringPreferencesKey("resume_devices")
        val removePlayedAfterDays = intPreferencesKey("remove_played_downloads_days")
        val nightSleep = booleanPreferencesKey("sleep_night")
        val nightStartHour = intPreferencesKey("sleep_night_start")
        val nightEndHour = intPreferencesKey("sleep_night_end")
        val lastSleepChoice = intPreferencesKey("sleep_last_choice")
        val automaticAmbience = booleanPreferencesKey("ambience_automatic")
        val mixWithOthers = booleanPreferencesKey("mix_with_others")
    }

    /** The stored preferences. A read error (a full or failing disk) gives the defaults instead of a crash. */
    private val data: Flow<Preferences> = context.store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val drive: Flow<DriveSettings> = data.map { it.toDrive() }

    val playback: Flow<PlaybackPrefs> = data.map {
        PlaybackPrefs(
            skipBackSec = it[Keys.skipBackSec] ?: 15,
            skipForwardSec = it[Keys.skipForwardSec] ?: 30,
            smartRewind = it[Keys.smartRewind] ?: true,
            theme = it[Keys.theme]?.let { t -> runCatching { ThemeMode.valueOf(t) }.getOrNull() } ?: ThemeMode.SYSTEM,
            toneLight = (it[Keys.toneLight] ?: PlaybackPrefs.TONE_DEFAULT).coerceIn(PlaybackPrefs.TONE),
            toneDark = (it[Keys.toneDark] ?: PlaybackPrefs.TONE_DEFAULT).coerceIn(PlaybackPrefs.TONE),
            shakeToExtend = it[Keys.shakeToExtend] ?: true,
            fadeOut = it[Keys.fadeOut] ?: true,
            booksPerRow = (it[Keys.booksPerRow] ?: 2).coerceIn(PlaybackPrefs.PER_ROW),
            podcastsPerRow = (it[Keys.podcastsPerRow] ?: 1).coerceIn(PlaybackPrefs.PER_ROW),
            nightSleep = it[Keys.nightSleep] ?: false,
            nightStartHour = it[Keys.nightStartHour]?.takeIf { h -> h in NightSleep.START_HOURS }
                ?: NightSleep.DEFAULT_START_HOUR,
            nightEndHour = it[Keys.nightEndHour]?.takeIf { h -> h in NightSleep.END_HOURS }
                ?: NightSleep.DEFAULT_END_HOUR,
            lastSleepChoice = it[Keys.lastSleepChoice] ?: 0,
            automaticAmbience = it[Keys.automaticAmbience] ?: false,
            mixWithOthers = it[Keys.mixWithOthers] ?: false
        )
    }.distinctUntilChanged()

    suspend fun playbackNow(): PlaybackPrefs = playback.first()

    suspend fun setSkipBack(sec: Int) = context.store.edit { it[Keys.skipBackSec] = sec }

    suspend fun setSkipForward(sec: Int) = context.store.edit { it[Keys.skipForwardSec] = sec }

    suspend fun setSmartRewind(on: Boolean) = context.store.edit { it[Keys.smartRewind] = on }

    suspend fun setShakeToExtend(on: Boolean) = context.store.edit { it[Keys.shakeToExtend] = on }

    suspend fun setFadeOut(on: Boolean) = context.store.edit { it[Keys.fadeOut] = on }

    suspend fun setMixWithOthers(on: Boolean) = context.store.edit { it[Keys.mixWithOthers] = on }

    suspend fun setNightSleep(on: Boolean) = context.store.edit { it[Keys.nightSleep] = on }

    suspend fun setNightHours(startHour: Int, endHour: Int) = context.store.edit {
        it[Keys.nightStartHour] = startHour
        it[Keys.nightEndHour] = endHour
    }

    /** Minutes, or [NightSleep.END_OF_CHAPTER]. The night timer uses it. */
    suspend fun setLastSleepChoice(choice: Int) = context.store.edit { it[Keys.lastSleepChoice] = choice }

    suspend fun setAutomaticAmbience(on: Boolean) = context.store.edit { it[Keys.automaticAmbience] = on }

    suspend fun setTheme(mode: ThemeMode) = context.store.edit { it[Keys.theme] = mode.name }

    /** The background tone of the dark or the light theme. */
    suspend fun setBackgroundTone(dark: Boolean, step: Int) = context.store.edit {
        it[if (dark) Keys.toneDark else Keys.toneLight] = step.coerceIn(PlaybackPrefs.TONE)
    }

    suspend fun setBooksPerRow(n: Int) = context.store.edit { it[Keys.booksPerRow] = n.coerceIn(PlaybackPrefs.PER_ROW) }

    suspend fun setPodcastsPerRow(n: Int) =
        context.store.edit { it[Keys.podcastsPerRow] = n.coerceIn(PlaybackPrefs.PER_ROW) }

    /**
     * Days after which a played episode's download is removed; 0 keeps downloads until removed by hand. One day
     * unless chosen otherwise (ADR 0006).
     */
    val removePlayedAfterDays: Flow<Int> =
        data.map { it[Keys.removePlayedAfterDays] ?: DEFAULT_REMOVE_PLAYED_DAYS }.distinctUntilChanged()

    suspend fun setRemovePlayedAfterDays(days: Int) = context.store.edit { it[Keys.removePlayedAfterDays] = days }

    /** Puts back what library.json held, on a fresh install's first connect. */
    suspend fun restorePlayback(
        restored: PlaybackPrefs,
        wifiOnly: Boolean,
        removePlayedAfterDays: Int = DEFAULT_REMOVE_PLAYED_DAYS
    ) =
        context.store.edit {
            val prefs = restored.withinChoices()
            it[Keys.skipBackSec] = prefs.skipBackSec
            it[Keys.skipForwardSec] = prefs.skipForwardSec
            it[Keys.smartRewind] = prefs.smartRewind
            it[Keys.theme] = prefs.theme.name
            it[Keys.toneLight] = prefs.toneLight
            it[Keys.toneDark] = prefs.toneDark
            it[Keys.shakeToExtend] = prefs.shakeToExtend
            it[Keys.fadeOut] = prefs.fadeOut
            it[Keys.booksPerRow] = prefs.booksPerRow
            it[Keys.podcastsPerRow] = prefs.podcastsPerRow
            it[Keys.automaticAmbience] = prefs.automaticAmbience
            it[Keys.nightSleep] = prefs.nightSleep
            it[Keys.nightStartHour] = prefs.nightStartHour
            it[Keys.nightEndHour] = prefs.nightEndHour
            it[Keys.lastSleepChoice] = prefs.lastSleepChoice
            it[Keys.wifiOnly] = wifiOnly
            // Only the choices Settings offers; anything else in a hand-edited backup means never.
            it[Keys.removePlayedAfterDays] =
                removePlayedAfterDays.takeIf { d -> d in PlayedDownloads.CHOICES_DAYS } ?: DEFAULT_REMOVE_PLAYED_DAYS
        }

    val resumeDevices: Flow<List<ResumeDevice>> = data.map { decodeDevices(it[Keys.resumeDevices]) }
        .distinctUntilChanged()

    suspend fun resumeDevicesNow(): List<ResumeDevice> = resumeDevices.first()

    /** Adds the device, or turns it on again if it is already in the list. */
    suspend fun addResumeDevice(device: ResumeDevice) = context.store.edit {
        val list = decodeDevices(it[Keys.resumeDevices]).filter { d -> d.associationId != device.associationId }
        it[Keys.resumeDevices] = devicesJson.encodeToString(DEVICE_LIST, list + device)
    }

    suspend fun setResumeDeviceEnabled(associationId: Int, enabled: Boolean) = context.store.edit {
        val list = decodeDevices(it[Keys.resumeDevices]).map { d ->
            if (d.associationId == associationId) d.copy(enabled = enabled) else d
        }
        it[Keys.resumeDevices] = devicesJson.encodeToString(DEVICE_LIST, list)
    }

    suspend fun removeResumeDevice(associationId: Int) = context.store.edit {
        val list = decodeDevices(it[Keys.resumeDevices]).filter { d -> d.associationId != associationId }
        it[Keys.resumeDevices] = devicesJson.encodeToString(DEVICE_LIST, list)
    }

    private fun decodeDevices(text: String?): List<ResumeDevice> =
        text?.let { runCatching { devicesJson.decodeFromString(DEVICE_LIST, it) }.getOrNull() } ?: emptyList()

    suspend fun driveNow(): DriveSettings = drive.first()

    val updates: Flow<UpdateSettings> = data.map {
        UpdateSettings(
            channel = it[Keys.updateChannel],
            lastCheckAt = it[Keys.updateCheckedAt]?.toLongOrNull(),
            skipVersion = it[Keys.updateSkipVersion]?.toIntOrNull(),
            autoInstall = it[Keys.updateAutoInstall] ?: false
        )
    }.distinctUntilChanged()

    suspend fun updatesNow(): UpdateSettings = updates.first()

    suspend fun setUpdateChannel(id: String) = context.store.edit { it[Keys.updateChannel] = id }

    suspend fun setUpdateCheckedAt(at: Long) = context.store.edit { it[Keys.updateCheckedAt] = at.toString() }

    suspend fun setUpdateAutoInstall(on: Boolean) = context.store.edit { it[Keys.updateAutoInstall] = on }

    suspend fun setUpdateSkipVersion(code: Int) = context.store.edit { it[Keys.updateSkipVersion] = code.toString() }

    private fun Preferences.toDrive() = DriveSettings(
        connected = this[Keys.connected] ?: false,
        skipped = this[Keys.skipped] ?: false,
        needsReconnect = this[Keys.needsReconnect] ?: false,
        wifiOnly = this[Keys.wifiOnly] ?: true,
        rootFolderId = this[Keys.rootFolderId],
        lastBackupAt = this[Keys.lastBackupAt]?.toLongOrNull(),
        libraryRestored = this[Keys.libraryRestored] ?: false,
        problem = DriveProblem.parse(this[Keys.driveProblem])
    )

    suspend fun setConnected(rootFolderId: String) = context.store.edit {
        it[Keys.connected] = true
        it[Keys.libraryRestored] = true
        it[Keys.needsReconnect] = false
        it[Keys.rootFolderId] = rootFolderId
    }

    /**
     * Records a recreated Lydbøker folder from a background upload or backup. Atomic with the check, so a
     * worker that was already running when the user pressed Disconnect never connects Drive again.
     */
    suspend fun replaceRootFolderIfConnected(rootFolderId: String) = context.store.edit {
        if (it[Keys.connected] == true) it[Keys.rootFolderId] = rootFolderId
    }

    suspend fun setDriveProblem(problem: DriveProblem?) = context.store.edit {
        if (problem == null) it.remove(Keys.driveProblem) else it[Keys.driveProblem] = problem.name
    }

    suspend fun setSkipped() = context.store.edit { it[Keys.skipped] = true }

    suspend fun setNeedsReconnect(value: Boolean) = context.store.edit { it[Keys.needsReconnect] = value }

    suspend fun setWifiOnly(value: Boolean) = context.store.edit { it[Keys.wifiOnly] = value }

    suspend fun setLastBackupAt(at: Long) = context.store.edit { it[Keys.lastBackupAt] = at.toString() }

    /** When the backup last checked that every backed-up book's files are still in Drive. */
    suspend fun lastCopyCheckAt(): Long? = data.first()[Keys.lastCopyCheckAt]?.toLongOrNull()

    suspend fun setLastCopyCheckAt(at: Long) = context.store.edit { it[Keys.lastCopyCheckAt] = at.toString() }

    /** Keeps [Keys.libraryRestored], so connecting again never restores books deleted meanwhile. */
    suspend fun disconnect() = context.store.edit {
        it[Keys.connected] = false
        it[Keys.needsReconnect] = false
        it.remove(Keys.rootFolderId)
        it.remove(Keys.driveProblem)
    }
}

private val devicesJson = Json { ignoreUnknownKeys = true }

/** "Remove played downloads" when never chosen. */
const val DEFAULT_REMOVE_PLAYED_DAYS = 1
private val DEVICE_LIST = ListSerializer(ResumeDevice.serializer())
