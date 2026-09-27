package com.pvolkov.imsforpixel

object SlotStatusLogic {
    data class ImsReading(
        val state: SlotStatus.ImsState,
        val transport: SlotStatus.ImsTransport,
    )

    fun imsState(
        fileLastModified: Long?,
        content: String?,
        bootTimeMillis: Long,
    ): SlotStatus.ImsState = readIms(fileLastModified, content, bootTimeMillis).state

    fun readIms(
        fileLastModified: Long?,
        content: String?,
        bootTimeMillis: Long,
    ): ImsReading {
        if (fileLastModified == null || fileLastModified < bootTimeMillis) {
            return ImsReading(SlotStatus.ImsState.Unknown, SlotStatus.ImsTransport.Unknown)
        }
        val body = content?.trim()?.lowercase().orEmpty()
        val state = when (body.substringBefore('|')) {
            "true" -> SlotStatus.ImsState.Registered
            "false" -> SlotStatus.ImsState.NotRegistered
            else -> SlotStatus.ImsState.Unknown
        }
        val transport = if (state == SlotStatus.ImsState.Registered) {
            SlotStatus.ImsTransport.fromToken(body.substringAfter('|', ""))
        } else {
            SlotStatus.ImsTransport.Unknown
        }
        return ImsReading(state, transport)
    }

    fun readUserSetting(
        fileLastModified: Long?,
        content: String?,
        bootTimeMillis: Long,
    ): SlotStatus.UserSetting {
        if (fileLastModified == null || fileLastModified < bootTimeMillis) {
            return SlotStatus.UserSetting.Unknown
        }
        return when (content?.trim()?.lowercase()) {
            "true" -> SlotStatus.UserSetting.On
            "false" -> SlotStatus.UserSetting.Off
            else -> SlotStatus.UserSetting.Unknown
        }
    }

    /** Maps `ImsRegistrationImplBase` registration-tech values. */
    fun transportFromTech(tech: Int?): SlotStatus.ImsTransport = when (tech) {
        0 -> SlotStatus.ImsTransport.Lte
        1 -> SlotStatus.ImsTransport.Wifi
        2, 4 -> SlotStatus.ImsTransport.Cellular
        3 -> SlotStatus.ImsTransport.Nr
        else -> SlotStatus.ImsTransport.Unknown
    }

    fun isConfigApplied(
        liveAvailable: Boolean,
        hasSentinelKey: Boolean,
        sentinelValue: Boolean,
        fileApplied: Boolean,
        liveMatchesPrefs: Boolean,
    ): Boolean {
        if (!liveAvailable) return fileApplied
        if (hasSentinelKey) return sentinelValue
        if (!fileApplied) return false
        return liveMatchesPrefs
    }
}
