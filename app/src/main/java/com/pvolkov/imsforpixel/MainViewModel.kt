package com.pvolkov.imsforpixel

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.flyfishxu.kadb.Kadb
import com.pvolkov.imsforpixel.ui.SlotCard
import com.pvolkov.imsforpixel.ui.loadSlotCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var selectedSimSlot by mutableStateOf(0)
    var visibleSlots by mutableStateOf<List<Int>>(emptyList())
        private set
    var slotCards by mutableStateOf<Map<Int, SlotCard>>(emptyMap())
        private set
    var slotsLoaded by mutableStateOf(false)
        private set
    var portInput by mutableStateOf(VolteSettings.getLastAdbPort(application)?.toString() ?: "")
        private set
    var portLiveThisSession by mutableStateOf(false)
        private set
    private var portEnteredManually = false
    private var reloadJob: Job? = null

    var isApplying by mutableStateOf(false)
        private set
    var applyingAll by mutableStateOf(false)
        private set
    var isRefreshingIms by mutableStateOf(false)
        private set
    var isAuthorized by mutableStateOf(VolteSettings.isAdbPaired(application))
        private set

    var showWirelessDebugSheet by mutableStateOf(false)
    var showDiagnosticsSheet by mutableStateOf(false)

    val recheckSignal: MutableState<Long> = mutableStateOf(System.currentTimeMillis())

    val isBusy: Boolean
        get() = isApplying || isRefreshingIms

    init {
        reloadSlotState()
    }

    fun triggerRecheck() {
        recheckSignal.value = System.currentTimeMillis()
        reloadSlotState()
    }

    private fun reloadSlotState() {
        reloadJob?.cancel()
        val app = getApplication<Application>()
        reloadJob = scope.launch {
            val (slots, cards) = withContext(Dispatchers.IO) {
                val present = SlotStatus.presentSlots(app)
                val loaded = present.associateWith { slot -> loadSlotCard(app, slot) }
                present to loaded
            }
            visibleSlots = slots
            slotCards = cards
            slotsLoaded = true
            if (slots.isNotEmpty() && selectedSimSlot !in slots) {
                selectedSimSlot = slots.first()
            }
        }
    }

    fun refreshAuthStatus() {
        isAuthorized = VolteSettings.isAdbPaired(getApplication())
        triggerRecheck()
    }

    fun onPortDiscovered(port: Int) {
        portInput = port.toString()
        portLiveThisSession = true
        portEnteredManually = false
    }

    fun onPortLost() {
        if (!portEnteredManually) {
            portLiveThisSession = false
        }
    }

    fun onManualPortInput(value: String) {
        portInput = value
        portEnteredManually = true
        portLiveThisSession = value.toIntOrNull()?.let { it in 1..65535 } == true
    }

    fun onAutoApplyOnBootChanged(enabled: Boolean) {
        val app = getApplication<Application>()
        if (!enabled) {
            BootAutoApplyJobService.cancel(app)
            triggerRecheck()
            return
        }
        val port = portInput.toIntOrNull()
        if (port == null || port !in 1..65535 || !portLiveThisSession || !isAuthorized || isBusy) {
            triggerRecheck()
            return
        }
        if (BootAutoApplyJobService.hasWriteSecureSettings(app)) {
            triggerRecheck()
            return
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    Kadb.create("127.0.0.1", port, 8000, 8000).use { kadb ->
                        grantWriteSecureSettings(kadb)
                    }
                }
            }
            triggerRecheck()
        }
    }

    fun startInstrument(clear: Boolean, slot: Int?) {
        val app = getApplication<Application>()
        val port = portInput.toIntOrNull()
        if (port == null || port !in 1..65535) {
            Toast.makeText(app, app.getString(R.string.enable_wireless_debugging_first), Toast.LENGTH_SHORT).show()
            return
        }
        if (isBusy) return

        isApplying = true
        applyingAll = slot == null
        scope.launch {
            val result = runInstrument(app, port, clear, slot)
            isApplying = false
            applyingAll = false
            result.fold(
                onSuccess = {
                    isAuthorized = true
                    triggerRecheck()
                },
                onFailure = { error ->
                    val msgRes = if (clear) R.string.restore_failed else R.string.activate_failed
                    Toast.makeText(app, app.getString(msgRes, error.message ?: ""), Toast.LENGTH_LONG).show()
                },
            )
        }
    }

    fun refreshImsStatus() {
        val app = getApplication<Application>()
        val port = portInput.toIntOrNull()
        if (port == null || port !in 1..65535) {
            Toast.makeText(app, app.getString(R.string.enable_wireless_debugging_first), Toast.LENGTH_SHORT).show()
            return
        }
        if (isBusy) return

        isRefreshingIms = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { AdbImsQuery.query(app, port) }
            isRefreshingIms = false
            result.fold(
                onSuccess = {
                    isAuthorized = true
                    triggerRecheck()
                },
                onFailure = { error ->
                    Toast.makeText(
                        app,
                        app.getString(R.string.refresh_ims_failed, error.message ?: ""),
                        Toast.LENGTH_LONG,
                    ).show()
                },
            )
        }
    }

    private suspend fun runInstrument(
        context: Context,
        port: Int,
        clear: Boolean,
        slot: Int?,
    ): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                Kadb.create("127.0.0.1", port, 120000, 120000).use { kadb ->
                    if (VolteSettings.autoApplyOnBoot(context) &&
                        !BootAutoApplyJobService.hasWriteSecureSettings(context)
                    ) {
                        grantWriteSecureSettings(kadb)
                    }
                    val cmd = InstrumentationHelper.instrumentCommand(clear = clear, slot = slot)
                    val response = kadb.shell(cmd)
                    if (response.exitCode == 0) {
                        VolteSettings.setLastAdbPort(context, port)
                        VolteSettings.setAdbPaired(context, true)
                        Result.success(Unit)
                    } else {
                        Result.failure(Exception("Exit code ${response.exitCode}: ${response.output}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun grantWriteSecureSettings(kadb: Kadb) {
        runCatching {
            kadb.shell("pm grant ${BuildConfig.APPLICATION_ID} android.permission.WRITE_SECURE_SETTINGS")
        }
    }

    override fun onCleared() {
        super.onCleared()
        scope.cancel()
    }
}
