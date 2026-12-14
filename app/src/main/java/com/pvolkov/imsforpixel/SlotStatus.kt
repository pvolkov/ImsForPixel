package com.pvolkov.imsforpixel

import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.telephony.CarrierConfigManager
import android.telephony.SubscriptionManager

object SlotStatus {
    const val OVERRIDE_SENTINEL_KEY = "imsforpixel_override_applied_bool"

    enum class ImsState {
        Registered,
        NotRegistered,
        Unknown,
    }

    /** SIM user toggle for Wi‑Fi calling, not the carrier-config bool. */
    enum class UserSetting {
        Unknown,
        On,
        Off,
    }

    enum class ImsTransport {
        Unknown,
        Lte,
        Nr,
        Wifi,
        Cellular,
        ;

        fun token(): String = when (this) {
            Unknown -> "unknown"
            Lte -> "lte"
            Nr -> "nr"
            Wifi -> "wifi"
            Cellular -> "cellular"
        }

        companion object {
            fun fromToken(raw: String?): ImsTransport = when (raw?.trim()?.lowercase()) {
                "lte" -> Lte
                "nr" -> Nr
                "wifi" -> Wifi
                "cellular" -> Cellular
                else -> Unknown
            }
        }
    }

    data class CarrierFeatures(
        val readable: Boolean,
        val volte: Boolean,
        val vowifi: Boolean,
        val vonr: Boolean,
    )

    fun bootTimeMillis(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    fun currentBootCount(context: Context): Int? {
        return try {
            val count = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
            count.takeIf { it >= 0 }
        } catch (_: Exception) {
            null
        }
    }

    fun isConfigApplied(context: Context, slotIndex: Int): Boolean {
        val fileApplied = readFlag(context, configFileName(slotIndex))
        val config = carrierConfigForSlot(context, slotIndex)
        if (config == null) {
            return SlotStatusLogic.isConfigApplied(
                liveAvailable = false,
                hasSentinelKey = false,
                sentinelValue = false,
                fileApplied = fileApplied,
                liveMatchesPrefs = false,
            )
        }
        val usable = config.containsKey("carrier_volte_available_bool") ||
            config.containsKey("carrier_wfc_ims_available_bool")
        if (!usable) {
            return SlotStatusLogic.isConfigApplied(
                liveAvailable = false,
                hasSentinelKey = false,
                sentinelValue = false,
                fileApplied = fileApplied,
                liveMatchesPrefs = false,
            )
        }
        val liveMatchesPrefs = config.getBoolean("carrier_volte_available_bool", false) &&
            config.getBoolean("carrier_wfc_ims_available_bool", false) &&
            config.getBoolean("vonr_enabled_bool", false)
        return SlotStatusLogic.isConfigApplied(
            liveAvailable = true,
            hasSentinelKey = config.containsKey(OVERRIDE_SENTINEL_KEY),
            sentinelValue = config.getBoolean(OVERRIDE_SENTINEL_KEY, false),
            fileApplied = fileApplied,
            liveMatchesPrefs = liveMatchesPrefs,
        )
    }

    fun needsReapply(context: Context, slotIndex: Int): Boolean {
        if (!readFlag(context, configFileName(slotIndex))) return false
        return !isConfigApplied(context, slotIndex)
    }

    fun features(context: Context, slotIndex: Int): CarrierFeatures {
        val config = carrierConfigForSlot(context, slotIndex)
            ?: return CarrierFeatures(readable = false, volte = false, vowifi = false, vonr = false)
        val readable = config.containsKey("carrier_volte_available_bool") ||
            config.containsKey("carrier_wfc_ims_available_bool") ||
            config.containsKey("vonr_enabled_bool")
        if (!readable) {
            return CarrierFeatures(readable = false, volte = false, vowifi = false, vonr = false)
        }
        return CarrierFeatures(
            readable = true,
            volte = config.getBoolean("carrier_volte_available_bool", false),
            vowifi = config.getBoolean("carrier_wfc_ims_available_bool", false),
            vonr = config.getBoolean("vonr_enabled_bool", false),
        )
    }

    fun presentSlots(context: Context): List<Int> {
        val detected = mutableListOf<Int>()
        var permissionDenied = false
        for (slot in 0..1) {
            when (hasSimInSlot(context, slot)) {
                true -> detected += slot
                false -> Unit
                null -> permissionDenied = true
            }
        }
        return when {
            detected.isNotEmpty() -> detected
            permissionDenied -> listOf(0, 1)
            else -> emptyList()
        }
    }

    private fun hasSimInSlot(context: Context, slotIndex: Int): Boolean? {
        return try {
            val subManager = context.getSystemService(SubscriptionManager::class.java) ?: return null
            subManager.getActiveSubscriptionInfoForSimSlotIndex(slotIndex) != null
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun imsState(context: Context, slotIndex: Int): ImsState = imsReading(context, slotIndex).state

    fun imsReading(context: Context, slotIndex: Int): SlotStatusLogic.ImsReading {
        val file = java.io.File(context.filesDir, imsFileName(slotIndex))
        val content = try {
            if (file.exists()) file.readText() else null
        } catch (_: Exception) {
            null
        }
        return SlotStatusLogic.readIms(
            fileLastModified = if (file.exists()) file.lastModified() else null,
            content = content,
            bootTimeMillis = bootTimeMillis(),
            currentBootCount = currentBootCount(context),
        )
    }

    fun imsStatusLabel(context: Context, slotIndex: Int): String {
        val reading = imsReading(context, slotIndex)
        return when (reading.state) {
            ImsState.Registered -> when (reading.transport) {
                ImsTransport.Lte -> context.getString(R.string.ims_registered_lte)
                ImsTransport.Nr -> context.getString(R.string.ims_registered_nr)
                ImsTransport.Wifi -> context.getString(R.string.ims_registered_wifi)
                ImsTransport.Cellular -> context.getString(R.string.ims_registered_cellular)
                ImsTransport.Unknown -> context.getString(R.string.ims_registered_short)
            }
            ImsState.NotRegistered -> context.getString(R.string.ims_not_registered_short)
            ImsState.Unknown -> context.getString(R.string.ims_unknown_short)
        }
    }

    fun writeConfigApplied(context: Context, slotIndex: Int, applied: Boolean) {
        writeFlag(context, configFileName(slotIndex), applied)
    }

    fun isConfigPersistent(context: Context, slotIndex: Int): Boolean? {
        return try {
            when (java.io.File(context.filesDir, configPersistentFileName(slotIndex)).readText().trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun writeConfigPersistent(context: Context, slotIndex: Int, persistent: Boolean?) {
        val file = java.io.File(context.filesDir, configPersistentFileName(slotIndex))
        try {
            if (persistent == null) {
                file.delete()
            } else {
                writeTextAtomic(context.filesDir, configPersistentFileName(slotIndex), persistent.toString())
            }
        } catch (_: Exception) {
        }
    }

    fun wfcUserSetting(context: Context, slotIndex: Int): UserSetting {
        val file = java.io.File(context.filesDir, wfcUserFileName(slotIndex))
        val content = try {
            if (file.exists()) file.readText() else null
        } catch (_: Exception) {
            null
        }
        return SlotStatusLogic.readUserSetting(
            fileLastModified = if (file.exists()) file.lastModified() else null,
            content = content,
            bootTimeMillis = bootTimeMillis(),
            currentBootCount = currentBootCount(context),
        )
    }

    fun writeWfcUserSetting(context: Context, slotIndex: Int, enabled: Boolean?) {
        val body = when (enabled) {
            true -> "true"
            false -> "false"
            null -> "unknown"
        }
        val payload = SlotStatusLogic.formatWithBootCount(body, currentBootCount(context))
        writeTextAtomic(context.filesDir, wfcUserFileName(slotIndex), payload)
    }

    fun writeImsStatus(context: Context, slotIndex: Int, registered: Boolean, transport: ImsTransport) {
        val body = if (!registered) {
            "false"
        } else if (transport == ImsTransport.Unknown) {
            "true"
        } else {
            "true|${transport.token()}"
        }
        val payload = SlotStatusLogic.formatWithBootCount(body, currentBootCount(context))
        writeTextAtomic(context.filesDir, imsFileName(slotIndex), payload)
    }

    fun applyError(context: Context, slotIndex: Int): String? {
        return try {
            java.io.File(context.filesDir, applyErrorFileName(slotIndex))
                .readText()
                .trim()
                .ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    fun writeApplyError(context: Context, slotIndex: Int, message: String?) {
        val file = java.io.File(context.filesDir, applyErrorFileName(slotIndex))
        try {
            if (message.isNullOrBlank()) {
                file.delete()
            } else {
                writeTextAtomic(context.filesDir, applyErrorFileName(slotIndex), message.trim().take(400))
            }
        } catch (_: Exception) {
        }
    }

    fun readFlag(context: Context, fileName: String): Boolean {
        return try {
            java.io.File(context.filesDir, fileName).readText().trim().toBoolean()
        } catch (_: Exception) {
            false
        }
    }

    private fun writeFlag(context: Context, fileName: String, value: Boolean) {
        writeTextAtomic(context.filesDir, fileName, value.toString())
    }

    internal fun writeTextAtomic(dir: java.io.File, fileName: String, content: String) {
        val target = java.io.File(dir, fileName)
        val tmp = java.io.File(dir, "$fileName.tmp.${Process.myPid()}.${System.nanoTime()}")
        try {
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
        } catch (_: Exception) {
            runCatching { tmp.delete() }
        }
    }

    private fun configFileName(slotIndex: Int) = "config_applied_$slotIndex.txt"

    private fun configPersistentFileName(slotIndex: Int) = "config_persistent_$slotIndex.txt"

    private fun imsFileName(slotIndex: Int) = "ims_status_$slotIndex.txt"

    private fun wfcUserFileName(slotIndex: Int) = "wfc_user_$slotIndex.txt"

    private fun applyErrorFileName(slotIndex: Int) = "apply_error_$slotIndex.txt"

    private fun carrierConfigForSlot(context: Context, slotIndex: Int): android.os.PersistableBundle? {
        return try {
            val subManager = context.getSystemService(SubscriptionManager::class.java) ?: return null
            val info = subManager.getActiveSubscriptionInfoForSimSlotIndex(slotIndex) ?: return null
            val carrierConfig = context.getSystemService(CarrierConfigManager::class.java) ?: return null
            carrierConfig.getConfigForSubId(info.subscriptionId)
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
