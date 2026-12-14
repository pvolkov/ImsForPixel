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
        currentBootCount: Int? = null,
    ): SlotStatus.ImsState = readIms(fileLastModified, content, bootTimeMillis, currentBootCount).state

    fun readIms(
        fileLastModified: Long?,
        content: String?,
        bootTimeMillis: Long,
        currentBootCount: Int? = null,
    ): ImsReading {
        val rawBody = extractFreshBody(fileLastModified, content, bootTimeMillis, currentBootCount)
            ?: return ImsReading(SlotStatus.ImsState.Unknown, SlotStatus.ImsTransport.Unknown)
        val body = rawBody.trim().lowercase()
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
        currentBootCount: Int? = null,
    ): SlotStatus.UserSetting {
        val rawBody = extractFreshBody(fileLastModified, content, bootTimeMillis, currentBootCount)
            ?: return SlotStatus.UserSetting.Unknown
        return when (rawBody.trim().lowercase()) {
            "true" -> SlotStatus.UserSetting.On
            "false" -> SlotStatus.UserSetting.Off
            else -> SlotStatus.UserSetting.Unknown
        }
    }

    fun formatWithBootCount(body: String, bootCount: Int?): String {
        return if (bootCount != null) "$BOOT_PREFIX$bootCount\n$body" else body
    }

    private fun extractFreshBody(
        fileLastModified: Long?,
        content: String?,
        bootTimeMillis: Long,
        currentBootCount: Int?,
    ): String? {
        if (content == null) return null
        val trimmed = content.trimStart()
        if (trimmed.startsWith(BOOT_PREFIX)) {
            val firstLine = trimmed.substringBefore('\n').trim()
            val savedBoot = firstLine.removePrefix(BOOT_PREFIX).toIntOrNull()
            val payload = trimmed.substringAfter('\n', "")
            if (savedBoot != null && currentBootCount != null) {
                return if (savedBoot == currentBootCount) payload else null
            }
            if (fileLastModified == null || fileLastModified < bootTimeMillis) return null
            return payload
        }
        if (fileLastModified == null || fileLastModified < bootTimeMillis) return null
        return content
    }

    private const val BOOT_PREFIX = "boot="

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
