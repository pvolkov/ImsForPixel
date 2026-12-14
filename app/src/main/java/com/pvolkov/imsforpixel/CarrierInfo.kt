package com.pvolkov.imsforpixel

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import java.util.concurrent.ConcurrentHashMap

object CarrierInfo {
    private val cachedNames = ConcurrentHashMap<Int, String>()

    fun getCarrierNameForSlot(context: Context, slotIndex: Int): String? {
        liveOperatorName(context, slotIndex)?.let { live ->
            cacheCarrierName(context, slotIndex, live)
            return live
        }
        return readCachedName(context, slotIndex)
    }

    fun subscriptionId(context: Context, slotIndex: Int): Int? {
        return try {
            val subManager = context.getSystemService(SubscriptionManager::class.java) ?: return null
            val info = subManager.getActiveSubscriptionInfoForSimSlotIndex(slotIndex) ?: return null
            info.subscriptionId.takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun openMobileNetworkSettings(context: Context, slotIndex: Int): Boolean {
        val subId = subscriptionId(context, slotIndex)
        val actions = listOf(
            Settings.ACTION_NETWORK_OPERATOR_SETTINGS,
            Settings.ACTION_DATA_ROAMING_SETTINGS,
        )
        for (action in actions) {
            val intent = Intent(action).apply {
                if (subId != null) putExtra(Settings.EXTRA_SUB_ID, subId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun getCarrierLabel(context: Context, slotIndex: Int): String {
        return getCarrierNameForSlot(context, slotIndex)
            ?: context.getString(R.string.sim_slot_fallback, slotIndex + 1)
    }

    fun cacheCarrierName(context: Context, slotIndex: Int, name: String?) {
        val trimmed = sanitizeOperatorName(name?.trim().orEmpty())
        if (trimmed.isEmpty()) return
        if (cachedNames[slotIndex] == trimmed) return
        cachedNames[slotIndex] = trimmed
        SlotStatus.writeTextAtomic(context.filesDir, "carrier_name_$slotIndex.txt", trimmed)
    }

    private fun liveOperatorName(context: Context, slotIndex: Int): String? {
        return try {
            val subManager = context.getSystemService(SubscriptionManager::class.java) ?: return null
            val info = subManager.getActiveSubscriptionInfoForSimSlotIndex(slotIndex) ?: return null
            val display = sanitizeOperatorName(info.displayName?.toString().orEmpty())
            if (display.isNotEmpty()) return display
            val telephony = context.getSystemService(TelephonyManager::class.java)
                ?.createForSubscriptionId(info.subscriptionId)
            sanitizeOperatorName(telephony?.simOperatorName.orEmpty()).ifEmpty { null }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun readCachedName(context: Context, slotIndex: Int): String? {
        cachedNames[slotIndex]?.let { return it }
        return try {
            val name = sanitizeOperatorName(
                java.io.File(context.filesDir, "carrier_name_$slotIndex.txt").readText(),
            )
            name.ifEmpty { null }?.also { cachedNames[slotIndex] = it }
        } catch (_: Exception) {
            null
        }
    }

    internal fun sanitizeOperatorName(name: String): String {
        return name.replace(Regex("""(?i)[\s\-]*Vo\-?Wi\-?Fi"""), "").trim()
    }
}
