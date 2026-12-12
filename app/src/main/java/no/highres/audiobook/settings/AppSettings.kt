package no.highres.audiobook.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore(name = "settings")

/** Drive state the user sees in the app. */
data class DriveSettings(
    val connected: Boolean = false,
    val skipped: Boolean = false,
    val needsReconnect: Boolean = false,
    val wifiOnly: Boolean = true,
    val rootFolderId: String? = null,
    val lastBackupAt: Long? = null,
    /** library.json was read into this install once. Later connects (a reconnect) never restore again. */
    val libraryRestored: Boolean = false
)

/** How the app updates itself. A null channel means the channel the build came from. */
data class UpdateSettings(
    val channel: String? = null,
    val lastCheckAt: Long? = null,
    /** A version Android refused to install; the hourly check skips it. */
    val skipVersion: Int? = null
)

/** App preferences kept with DataStore. */
class AppSettings(private val context: Context) {
    private object Keys {
        val connected = booleanPreferencesKey("drive_connected")
        val skipped = booleanPreferencesKey("drive_skipped")
        val needsReconnect = booleanPreferencesKey("drive_needs_reconnect")
        val wifiOnly = booleanPreferencesKey("drive_wifi_only")
        val rootFolderId = stringPreferencesKey("drive_root_folder_id")
        val lastBackupAt = stringPreferencesKey("drive_last_backup_at")
        val libraryRestored = booleanPreferencesKey("drive_library_restored")
        val updateChannel = stringPreferencesKey("update_channel")
        val updateCheckedAt = stringPreferencesKey("update_checked_at")
        val updateSkipVersion = stringPreferencesKey("update_skip_version")
    }

    val drive: Flow<DriveSettings> = context.store.data.map { it.toDrive() }

    suspend fun driveNow(): DriveSettings = drive.first()

    val updates: Flow<UpdateSettings> = context.store.data.map {
        UpdateSettings(
            channel = it[Keys.updateChannel],
            lastCheckAt = it[Keys.updateCheckedAt]?.toLongOrNull(),
            skipVersion = it[Keys.updateSkipVersion]?.toIntOrNull()
        )
    }

    suspend fun updatesNow(): UpdateSettings = updates.first()

    suspend fun setUpdateChannel(id: String) = context.store.edit { it[Keys.updateChannel] = id }

    suspend fun setUpdateCheckedAt(at: Long) = context.store.edit { it[Keys.updateCheckedAt] = at.toString() }

    suspend fun setUpdateSkipVersion(code: Int) = context.store.edit { it[Keys.updateSkipVersion] = code.toString() }

    private fun Preferences.toDrive() = DriveSettings(
        connected = this[Keys.connected] ?: false,
        skipped = this[Keys.skipped] ?: false,
        needsReconnect = this[Keys.needsReconnect] ?: false,
        wifiOnly = this[Keys.wifiOnly] ?: true,
        rootFolderId = this[Keys.rootFolderId],
        lastBackupAt = this[Keys.lastBackupAt]?.toLongOrNull(),
        libraryRestored = this[Keys.libraryRestored] ?: false
    )

    suspend fun setConnected(rootFolderId: String) = context.store.edit {
        it[Keys.connected] = true
        it[Keys.libraryRestored] = true
        it[Keys.needsReconnect] = false
        it[Keys.rootFolderId] = rootFolderId
    }

    suspend fun setSkipped() = context.store.edit { it[Keys.skipped] = true }

    suspend fun setNeedsReconnect(value: Boolean) = context.store.edit { it[Keys.needsReconnect] = value }

    suspend fun setWifiOnly(value: Boolean) = context.store.edit { it[Keys.wifiOnly] = value }

    suspend fun setLastBackupAt(at: Long) = context.store.edit { it[Keys.lastBackupAt] = at.toString() }

    suspend fun disconnect() = context.store.edit {
        it[Keys.connected] = false
        it.remove(Keys.rootFolderId)
    }
}
