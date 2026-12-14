package com.pvolkov.imsforpixel

import org.junit.Assert.assertEquals
import org.junit.Test

class AdbImsQueryTest {

    @Test
    fun parsePackageClasspathHandlesSingleApk() {
        val output = "package:/data/app/~~abc/com.pvolkov.imsforpixel-1/base.apk\n"
        assertEquals(
            "/data/app/~~abc/com.pvolkov.imsforpixel-1/base.apk",
            AdbImsQuery.parsePackageClasspath(output),
        )
    }

    @Test
    fun parsePackageClasspathJoinsSplitApks() {
        val output = """
            package:/data/app/~~abc/base.apk
            package:/data/app/~~abc/split_config.arm64_v8a.apk
            package:/data/app/~~abc/split_config.ru.apk
        """.trimIndent()
        assertEquals(
            "/data/app/~~abc/base.apk:/data/app/~~abc/split_config.arm64_v8a.apk:/data/app/~~abc/split_config.ru.apk",
            AdbImsQuery.parsePackageClasspath(output),
        )
    }

    @Test
    fun parsePackageClasspathReturnsEmptyForInvalidOutput() {
        assertEquals("", AdbImsQuery.parsePackageClasspath("Error: package not found"))
    }

    @Test
    fun extractSubIdHandlesIntAndIntArray() {
        assertEquals(5, ImsQueryTool.extractSubId(5))
        assertEquals(7, ImsQueryTool.extractSubId(intArrayOf(7, 8)))
        assertEquals(-1, ImsQueryTool.extractSubId(intArrayOf()))
        assertEquals(-1, ImsQueryTool.extractSubId(null))
    }
}
