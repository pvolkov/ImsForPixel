package com.pvolkov.imsforpixel

import android.os.IBinder

object ImsQueryTool {
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val serviceManagerClass = Class.forName("android.os.ServiceManager")
            val getServiceMethod = serviceManagerClass.getMethod("getService", String::class.java)

            val isubBinder = getServiceMethod.invoke(null, "isub") as? IBinder ?: return
            val isubStubClass = Class.forName("com.android.internal.telephony.ISub\$Stub")
            val isubAsInterface = isubStubClass.getMethod("asInterface", IBinder::class.java)
            val isubService = isubAsInterface.invoke(null, isubBinder)

            val iSubClass = Class.forName("com.android.internal.telephony.ISub")
            val getSubIdMethod = iSubClass.getMethod("getSubId", Int::class.javaPrimitiveType)
            getSubIdMethod.isAccessible = true

            for (slot in 0..1) {
                val subId = extractSubId(getSubIdMethod.invoke(isubService, slot))
                if (subId != -1) {
                    val status = ImsRegistration.status(subId)
                    val wfc = when (ImsRegistration.wifiCallingEnabled(subId)) {
                        true -> "true"
                        false -> "false"
                        null -> "unknown"
                    }
                    println("RESULT:$slot:${status.registered}:${status.transport.token()}:$wfc")
                } else {
                    println("RESULT:$slot:false:unknown:unknown")
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    internal fun extractSubId(raw: Any?): Int = when (raw) {
        is Int -> raw
        is IntArray -> raw.firstOrNull() ?: -1
        else -> -1
    }
}
