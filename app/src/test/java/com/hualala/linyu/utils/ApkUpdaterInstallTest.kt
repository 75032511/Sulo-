package com.hualala.linyu.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ApkUpdaterInstallTest {

    @Test
    fun updateCacheSubdirMatchesHostFileProviderRoot() {
        assertEquals("name", ApkUpdater.UPDATE_CACHE_SUBDIR)
    }

    @Test
    fun normalizeSha256ValidatesHexDigest() {
        val hex = "F16E4F4402AF3A49F34D09D76AFE4CD02C1AE571FBE153DF235A93EEC4079E5C"
        assertEquals(hex.lowercase(), ApkUpdater.normalizeSha256(hex))
        assertEquals(hex.lowercase(), ApkUpdater.normalizeSha256("sha256:$hex"))
        assertEquals(hex.lowercase(), ApkUpdater.normalizeSha256("  ${hex.lowercase()}  "))
        assertNull(ApkUpdater.normalizeSha256(null))
        assertNull(ApkUpdater.normalizeSha256(""))
        assertNull(ApkUpdater.normalizeSha256("1234"))
        assertNull(ApkUpdater.normalizeSha256("z".repeat(64)))
    }

    @Test
    fun resolveInstallUriWithFallbackReturnsPrimaryWhenAllowed() {
        val tempRoot = createTempDirectory("apk_uri_primary_").toFile()
        try {
            val source = File(tempRoot, "solu-5.0.0.apk").apply { writeText("apk") }
            val fallback = File(tempRoot, "name")
            val result = ApkUpdater.resolveInstallUriWithFallback(source, listOf(fallback)) { f ->
                "content://ok/${f.name}"
            }
            assertEquals("content://ok/solu-5.0.0.apk", result)
            assertTrue(!fallback.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun resolveInstallUriWithFallbackCopiesWhenPrimaryRootRejected() {
        val tempRoot = createTempDirectory("apk_uri_fallback_").toFile()
        try {
            val source = File(tempRoot, "updates/solu-5.0.0.apk").apply {
                parentFile?.mkdirs()
                writeText("apk-payload")
            }
            val cacheNameDir = File(tempRoot, "name")
            val filesUpdatesDir = File(tempRoot, "files_updates")

            val result = ApkUpdater.resolveInstallUriWithFallback(
                source,
                listOf(cacheNameDir, filesUpdatesDir),
            ) { f ->
                if (f.parentFile?.name != "name") {
                    throw IllegalArgumentException("Failed to find configured root for ${f.absolutePath}")
                }
                "content://com.google.android.apps.maps.fileprovider/path/${f.name}"
            }

            assertEquals("content://com.google.android.apps.maps.fileprovider/path/solu-5.0.0.apk", result)
            val copied = File(cacheNameDir, "solu-5.0.0.apk")
            assertTrue(copied.exists())
            assertEquals("apk-payload", copied.readText())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun resolveInstallUriWithFallbackThrowsWhenAllRootsRejected() {
        val tempRoot = createTempDirectory("apk_uri_fail_").toFile()
        try {
            val source = File(tempRoot, "solu-5.0.0.apk").apply { writeText("apk") }
            val fallback = File(tempRoot, "name")
            ApkUpdater.resolveInstallUriWithFallback(source, listOf(fallback)) {
                throw IllegalArgumentException("no root")
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
