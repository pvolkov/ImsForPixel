package com.pvolkov.imsforpixel

import android.os.IBinder

object ImsRegistration {
    data class Status(
        val registered: Boolean,
        val transport: SlotStatus.ImsTransport,
    )

    fun isRegistered(subId: Int): Boolean = status(subId).registered

    /** User Wi‑Fi calling toggle for this subscription. Null when the privileged API is unavailable. */
    fun wifiCallingEnabled(subId: Int): Boolean? {
        val telephony = telephonyService() ?: return null
        val clazz = Class.forName("com.android.internal.telephony.ITelephony")
        for (name in listOf("isVoWiFiSettingEnabled", "isWifiCallingEnabled")) {
            try {
                val method = clazz.getMethod(name, Int::class.javaPrimitiveType)
                method.isAccessible = true
                return method.invoke(telephony, subId) as Boolean
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun status(subId: Int): Status {
        val registered = invokeRegistered(subId)
        if (!registered) return Status(false, SlotStatus.ImsTransport.Unknown)
        return Status(true, SlotStatusLogic.transportFromTech(invokeTech(subId)))
    }

    private fun invokeRegistered(subId: Int): Boolean {
        return try {
            val telephony = telephonyService() ?: return false
            val method = Class.forName("com.android.internal.telephony.ITelephony")
                .getMethod("isImsRegistered", Int::class.javaPrimitiveType)
            method.isAccessible = true
            method.invoke(telephony, subId) as Boolean
        } catch (_: Exception) {
            false
        }
    }

    private fun invokeTech(subId: Int): Int? {
        return try {
            val telephony = telephonyService() ?: return null
            val method = Class.forName("com.android.internal.telephony.ITelephony")
                .getMethod("getImsRegTechnologyForMmTel", Int::class.javaPrimitiveType)
            method.isAccessible = true
            method.invoke(telephony, subId) as Int
        } catch (_: Exception) {
            null
        }
    }

    private fun telephonyService(): Any? {
        val serviceManagerClass = Class.forName("android.os.ServiceManager")
        val getServiceMethod = serviceManagerClass.getMethod("getService", String::class.java)
        val binder = getServiceMethod.invoke(null, "phone") as? IBinder ?: return null
        val stubClass = Class.forName("com.android.internal.telephony.ITelephony\$Stub")
        val asInterfaceMethod = stubClass.getMethod("asInterface", IBinder::class.java)
        return asInterfaceMethod.invoke(null, binder)
    }
}
