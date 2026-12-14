package com.pvolkov.imsforpixel

import android.content.Context
import android.content.SharedPreferences

object VolteSettings {
    const val PREFS_NAME = "volte_settings"

    const val KEY_SHOW_LTE_PLUS = "show_lte_plus"
    const val KEY_SHOW_VOWIFI_SPN = "show_vowifi_spn"
    const val KEY_AUTO_APPLY_ON_BOOT = "auto_apply_on_boot"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun migrateDisplaySettings(prefs: SharedPreferences) {
        if (prefs.getBoolean("initialized_defaults_v6", false)) return
        val editor = prefs.edit()
        if (!prefs.contains(KEY_SHOW_LTE_PLUS)) {
            editor.putBoolean(KEY_SHOW_LTE_PLUS, prefs.getBoolean("show_lte_plus_slot_0", true))
        }
        if (!prefs.contains(KEY_SHOW_VOWIFI_SPN)) {
            editor.putBoolean(KEY_SHOW_VOWIFI_SPN, prefs.getBoolean("show_vowifi_spn_slot_0", true))
        }
        editor.putBoolean("initialized_defaults_v6", true)
        editor.commit()
    }

    fun showLtePlus(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_SHOW_LTE_PLUS, true)

    fun showVowifiSpn(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_SHOW_VOWIFI_SPN, true)

    fun autoApplyOnBoot(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_AUTO_APPLY_ON_BOOT, false)

    fun autoApplyOnBoot(context: Context): Boolean =
        autoApplyOnBoot(prefs(context))

    fun carrierNameOverrideKey(slotIndex: Int): String = "carrier_name_override_slot_$slotIndex"

    fun carrierNameOverride(prefs: SharedPreferences, slotIndex: Int): String =
        prefs.getString(carrierNameOverrideKey(slotIndex), "").orEmpty().trim()

    fun carrierNameOverrideRaw(prefs: SharedPreferences, slotIndex: Int): String =
        prefs.getString(carrierNameOverrideKey(slotIndex), "").orEmpty()

    fun setCarrierNameOverride(prefs: SharedPreferences, slotIndex: Int, value: String) {
        val editor = prefs.edit()
        if (value.isBlank()) {
            editor.remove(carrierNameOverrideKey(slotIndex))
        } else {
            editor.putString(carrierNameOverrideKey(slotIndex), value)
        }
        editor.apply()
    }

    fun setLastAdbPort(context: Context, port: Int) {
        prefs(context).edit().putInt("last_adb_port", port).apply()
    }

    fun getLastAdbPort(context: Context): Int? {
        val port = prefs(context).getInt("last_adb_port", -1)
        return port.takeIf { it in 1..65535 }
    }

    fun isAdbPaired(context: Context): Boolean {
        val prefs = prefs(context)
        if (prefs.contains("adb_paired")) return prefs.getBoolean("adb_paired", false)
        return getLastAdbPort(context) != null
    }

    fun setAdbPaired(context: Context, paired: Boolean) {
        prefs(context).edit().putBoolean("adb_paired", paired).apply()
    }
}
