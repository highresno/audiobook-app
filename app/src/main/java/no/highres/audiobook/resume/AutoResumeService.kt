package no.highres.audiobook.resume

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.content.ComponentName
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import no.highres.audiobook.AudiobookApp
import no.highres.audiobook.player.PlaybackService

/**
 * Woken by Android when a car or earbuds chosen in "Resume when connected" connects. Once the phone's audio really
 * goes to Bluetooth, it continues the last book or episode through the media session, so the playback
 * notification starts as usual.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class AutoResumeService : CompanionDeviceService() {
    @Deprecated("Android 16 sends onDevicePresenceEvent instead")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        resume(associationInfo.id)
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (event.event == DevicePresenceEvent.EVENT_BT_CONNECTED) resume(event.associationId)
    }

    private fun resume(associationId: Int) {
        // Android 16 can send both the old and the new presence call for one connect. Claimed here, before any
        // waiting, so only one of them resumes.
        if (!inFlight.add(associationId)) return
        val container = (application as AudiobookApp).container
        container.appScope.launch {
            try {
                resumeNow(associationId)
            } finally {
                inFlight.remove(associationId)
            }
        }
    }

    private suspend fun resumeNow(associationId: Int) {
        val container = (application as AudiobookApp).container
        val device = container.settings.resumeDevicesNow().firstOrNull { it.associationId == associationId }
        val engine = container.engine
        val now = System.currentTimeMillis()
        val lastId = engine.loadedId() ?: container.listening.lastPlayableId()
        val lastFinished = engine.state.value?.item?.finished
            ?: lastId?.let { container.listening.load(it)?.item?.finished }
            ?: false
        val go = ResumeRules.shouldResume(
            deviceEnabled = device?.enabled == true,
            // Another app (music, a call, navigation) already playing counts too: never take over its sound.
            alreadyPlaying = engine.state.value?.isPlaying == true || otherAudioPlaying(),
            hasLastItem = lastId != null,
            lastResumeAtMs = lastResumeAt[associationId],
            nowMs = now,
            lastItemFinished = lastFinished
        )
        if (!go) return
        lastResumeAt[associationId] = now
        // Never start on the phone speaker: wait until the car or earbuds are the audio output.
        if (!waitForBluetoothAudio(device?.address.orEmpty())) return
        // The car or another app may have started its own audio while the route came up.
        if (otherAudioPlaying()) return
        if (engine.loadedId() == null) {
            val id = container.listening.lastPlayableId() ?: return
            if (!engine.load(id, play = false)) return
        }
        runCatching {
            val token =
                SessionToken(
                    this@AutoResumeService,
                    ComponentName(this@AutoResumeService, PlaybackService::class.java)
                )
            val controller = MediaController.Builder(this@AutoResumeService, token).buildAsync().await()
            controller.play()
            // The session keeps playing on its own; the notification is up by now.
            delay(CONTROLLER_HOLD_MS)
            controller.release()
        }.onFailure { Log.w(TAG, "Couldn't resume on connect", it) }
    }

    /** Sound from any app, or a call, is playing now. Our own playback is checked separately. */
    private fun otherAudioPlaying(): Boolean {
        val audio = getSystemService(AudioManager::class.java) ?: return false
        return audio.isMusicActive || audio.mode != AudioManager.MODE_NORMAL
    }

    /** Waits until the chosen device (not just any earbuds already connected) is an audio output. */
    private suspend fun waitForBluetoothAudio(address: String): Boolean {
        val audio = getSystemService(AudioManager::class.java) ?: return false
        repeat(WAIT_STEPS) {
            val bluetooth = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in BLUETOOTH_OUTPUTS }
            if (ResumeRules.isChosenOutput(bluetooth.map { it.address }, address)) return true
            delay(WAIT_STEP_MS)
        }
        return false
    }

    private companion object {
        const val TAG = "AutoResume"
        const val WAIT_STEPS = 30
        const val WAIT_STEP_MS = 500L
        const val CONTROLLER_HOLD_MS = 5_000L
        val BLUETOOTH_OUTPUTS = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER
        )

        /** Devices whose connect is being handled right now (touched on the main thread only). */
        val inFlight = mutableSetOf<Int>()

        /** Per device, when it last resumed; Bluetooth often connects twice in a row. */
        val lastResumeAt = mutableMapOf<Int, Long>()
    }
}
