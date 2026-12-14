package com.pvolkov.imsforpixel

import android.os.IBinder
import java.lang.reflect.Method

object ImsRegistration {
    data class Status(
        val registered: Boolean,
        val transport: SlotStatus.ImsTransport,
    )

    private val telephonyClass: Class<*>? by lazy {
        runCatching { Class.forName("com.android.internal.telephony.ITelephony") }.getOrNull()
    }

    private val isImsRegisteredMethod: Method? by lazy {
        findIntMethod("isImsRegistered")
    }

    private val regTechMethod: Method? by lazy {
        findIntMethod("getImsRegTechnologyForMmTel")
    }

    private val wfcSettingMethod: Method? by lazy {
        findIntMethod("isVoWiFiSettingEnabled") ?: findIntMethod("isWifiCallingEnabled")
    }

    private val getServiceMethod: Method? by lazy {
        runCatching {
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
        }.getOrNull()
    }

    private val asInterfaceMethod: Method? by lazy {
        runCatching {
            Class.forName("com.android.internal.telephony.ITelephony\$Stub")
                .getMethod("asInterface", IBinder::class.java)
        }.getOrNull()
    }

    @Volatile
    private var cachedBinder: IBinder? = null

    @Volatile
    private var cachedService: Any? = null

    /** User Wi‑Fi calling toggle for this subscription. Null when the privileged API is unavailable. */
    fun wifiCallingEnabled(subId: Int): Boolean? {
        val telephony = telephonyService() ?: return null
        val method = wfcSettingMethod ?: return null
        return try {
            method.invoke(telephony, subId) as? Boolean
        } catch (_: Exception) {
            null
        }
    }

    fun status(subId: Int): Status {
        val registered = invokeRegistered(subId)
        if (!registered) return Status(false, SlotStatus.ImsTransport.Unknown)
        return Status(true, SlotStatusLogic.transportFromTech(invokeTech(subId)))
    }

    private fun invokeRegistered(subId: Int): Boolean {
        return try {
            val telephony = telephonyService() ?: return false
            val method = isImsRegisteredMethod ?: return false
            method.invoke(telephony, subId) as? Boolean ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun invokeTech(subId: Int): Int? {
        return try {
            val telephony = telephonyService() ?: return null
            val method = regTechMethod ?: return null
            method.invoke(telephony, subId) as? Int
        } catch (_: Exception) {
            null
        }
    }

    private fun findIntMethod(name: String): Method? {
        val clazz = telephonyClass ?: return null
        return runCatching {
            clazz.getMethod(name, Int::class.javaPrimitiveType).apply { isAccessible = true }
        }.getOrNull()
    }

    private fun telephonyService(): Any? {
        val binder = cachedBinder
        val service = cachedService
        if (binder != null && service != null && binder.isBinderAlive) {
            return service
        }
        val freshBinder = runCatching {
            getServiceMethod?.invoke(null, "phone") as? IBinder
        }.getOrNull() ?: return null
        val freshService = runCatching {
            asInterfaceMethod?.invoke(null, freshBinder)
        }.getOrNull() ?: return null
        cachedBinder = freshBinder
        cachedService = freshService
        return freshService
    }
}
