package no.highres.audiobook.resume

import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import no.highres.audiobook.settings.AppSettings
import no.highres.audiobook.settings.ResumeDevice

/**
 * "Resume when connected": cars and earbuds the listener picks in Android's own device picker. Android then wakes
 * [AutoResumeService] when one connects, which is what lets the app start playing from the background on
 * Android 12 and later. Needs Android 13 for presence by association.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class AutoResume(private val context: Context, private val settings: AppSettings) {
    private val cdm: CompanionDeviceManager
        get() = context.getSystemService(CompanionDeviceManager::class.java)

    /**
     * Opens Android's device picker. [onPending] gets the picker to launch; [onAdded] runs once a device was chosen
     * (Android reports it here, and in the picker's result); [onFailed] when there is nothing to pick from (Bluetooth
     * or Location off) or Android refused.
     */
    fun pick(onPending: (IntentSender) -> Unit, onAdded: (AssociationInfo) -> Unit, onFailed: () -> Unit) {
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().build())
            .setSingleDevice(false)
            .build()
        cdm.associate(
            request,
            context.mainExecutor,
            object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) = onPending(intentSender)

                override fun onAssociationCreated(associationInfo: AssociationInfo) = onAdded(associationInfo)

                override fun onFailure(error: CharSequence?) = onFailed()
            }
        )
    }

    /** Saves a picked device, switched on, and starts listening for it. */
    suspend fun added(info: AssociationInfo, fallbackName: String) = addLock.withLock {
        val address = info.deviceMacAddress?.toString()?.uppercase()
        if (address == null) {
            // Nothing to listen for without an address: undo the pairing instead of leaving it behind unused.
            runCatching { cdm.disassociate(info.id) }
            return@withLock
        }
        // Android reports a new pairing both to the picker's result and to its callback: handle it once.
        if (settings.resumeDevicesNow().any { it.associationId == info.id && it.enabled }) return@withLock
        val name = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: fallbackName
        settings.addResumeDevice(ResumeDevice(info.id, address, name, enabled = true))
        observe(info.id, address, true)
    }

    private val addLock = Mutex()

    /** The switch in "Resume when connected". */
    suspend fun setEnabled(device: ResumeDevice, enabled: Boolean) {
        settings.setResumeDeviceEnabled(device.associationId, enabled)
        observe(device.associationId, device.address, enabled)
    }

    /** Forgets a device: stops listening for it and ends Android's pairing with the app. */
    suspend fun remove(device: ResumeDevice) {
        observe(device.associationId, device.address, false)
        runCatching { cdm.disassociate(device.associationId) }
        settings.removeResumeDevice(device.associationId)
    }

    /** Asks Android to wake [AutoResumeService] when the device connects (or to stop). */
    private fun observe(associationId: Int, address: String, on: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val request = ObservingDevicePresenceRequest.Builder().setAssociationId(associationId).build()
                if (on) cdm.startObservingDevicePresence(request) else cdm.stopObservingDevicePresence(request)
            } else {
                @Suppress("DEPRECATION")
                if (on) cdm.startObservingDevicePresence(address) else cdm.stopObservingDevicePresence(address)
            }
        }
    }
}
