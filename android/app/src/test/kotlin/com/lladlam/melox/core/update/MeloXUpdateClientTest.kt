package com.lladlam.melox.core.update

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXUpdateClientTest {
    private val client = MeloXUpdateClient()

    @Test
    fun androidTagPrefixIsIgnored() {
        assertTrue(client.isNewer("android-v0.4.2-Dev", "0.4.1-Beta"))
    }

    @Test
    fun equalAndroidTagIsNotNewer() {
        assertFalse(client.isNewer("android-v0.4.2-Dev", "0.4.2-Dev"))
    }

    @Test
    fun regularVersionPrefixStillWorks() {
        assertTrue(client.isNewer("v0.5.0", "0.4.2-Dev"))
    }

    @Test
    fun supportedReleaseTagFormatsAreDetected() {
        listOf(
            "android-0.5.0-Beta",
            "0.5.0-Beta",
            "0.5.0",
            "android-0.5.0",
        ).forEach { latest ->
            assertTrue("Expected $latest to be detected as newer", client.isNewer(latest, "0.4.4-Beta"))
        }
    }

    @Test
    fun supportedFormatsCompareAsTheSameVersion() {
        listOf(
            "android-0.4.4-Beta",
            "0.4.4-Beta",
            "0.4.4",
            "android-0.4.4",
        ).forEach { latest ->
            assertFalse("Expected $latest to match the installed version", client.isNewer(latest, "0.4.4-Beta"))
        }
    }

    @Test
    fun malformedVersionsAreNotTreatedAsUpdates() {
        assertFalse(client.isNewer("android-latest", "0.4.4-Beta"))
        assertFalse(client.isNewer("0.5", "0.4.4-Beta"))
        assertFalse(client.isNewer("0.5.0", "unknown"))
    }

    @Test
    fun releasesSelectHighestSupportedAndroidVersion() {
        val release = client.parseReleases(
            """[
                {"tag_name":"unrelated","draft":false,"html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/unrelated"},
                {"tag_name":"android-0.5.0-Beta","name":"Beta","body":"notes","draft":false,"prerelease":true,"published_at":"2026-08-26T00:00:00Z","html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/android-0.5.0-Beta","assets":[{"name":"MeloX.apk","browser_download_url":"https://github.com/MeloX-Third/MeloX-Android/releases/download/android-0.5.0-Beta/MeloX.apk"}]},
                {"tag_name":"0.4.9","draft":false,"published_at":"2026-08-27T00:00:00Z","html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.4.9","assets":[]},
                {"tag_name":"android-9.0.0","draft":true,"html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/android-9.0.0"}
            ]""".trimIndent(),
        )

        requireNotNull(release)
        assertEquals("android-0.5.0-Beta", release.version)
        assertEquals("MeloX.apk", release.apkName)
    }

    @Test
    fun releasesAcceptEverySupportedTagShape() {
        listOf("android-0.5.0-Beta", "0.5.0-Beta", "0.5.0", "android-0.5.0").forEach { tag ->
            val release = client.parseReleases(
                """[{"tag_name":"$tag","draft":false,"html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/$tag","assets":[]}]""",
            )
            assertEquals(tag, release?.version)
        }
    }


    @Test
    fun securitySuffixIsParsedByBaseVersionAndCanBeDetected() {
        // The suffix is accepted by VERSION_PATTERN and stripped for comparison.
        assertTrue(client.isNewer("0.7.4-security", "0.7.3"))
        // A security rebuild of the same version is not a new version.
        assertFalse(client.isNewer("0.7.3-security", "0.7.3"))
        // The installed security build (0.7.4) must not update in a loop.
        assertFalse(client.isNewer("0.7.4-security", "0.7.4"))
    }

    @Test
    fun releasesSelectTheSecurityTagAsARelease() {
        val release = client.parseReleases(
            """[{"tag_name":"0.7.4-security","draft":false,"html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.7.4-security","assets":[{"name":"MeloX-Android-0.7.4-security-arm64-v8a.apk","browser_download_url":"https://github.com/MeloX-Third/MeloX-Android/releases/download/0.7.4-security/MeloX-Android-0.7.4-security-arm64-v8a.apk"}]}]""",
            supportedAbis = listOf("arm64-v8a"),
        )
        requireNotNull(release)
        assertEquals("0.7.4-security", release.version)
        assertEquals("MeloX-Android-0.7.4-security-arm64-v8a.apk", release.apkName)
        assertTrue(release.securityCritical)
    }

    @Test
    fun staticManifestReplacesRateLimitedGitHubApi() {
        val release = client.parseManifest(
            """{
                "version":"0.5.0",
                "name":"MeloX 0.5.0",
                "notes":"notes",
                "pageUrl":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.5.0",
                "apkUrl":"https://github.com/MeloX-Third/MeloX-Android/releases/download/0.5.0/MeloX.apk",
                "apkName":"MeloX.apk",
                "publishedAt":"2026-08-25T00:00:00Z"
            }""".trimIndent(),
        )

        assertEquals("0.5.0", release.version)
        assertEquals("MeloX.apk", release.apkName)
    }

    @Test
    fun releaseRevisionDoesNotRepeatOrDowngrade() {
        assertFalse(client.isNewer("0.8.0-v1", "0.8.0"))
        assertTrue(client.isNewer("0.8.0-v2", "0.8.0-v1"))
        assertFalse(client.isNewer("0.8.0-v3", "0.8.0-v3"))
        assertFalse(client.isNewer("0.8.0-v2", "0.8.0-v3"))
        assertTrue(client.isNewer("0.8.1", "0.8.0-v3"))
    }

    @Test
    fun githubSelectsDeviceAbiAndOrdersRevisionsBeforeDates() {
        val body = """[
            {"tag_name":"0.8.0-v2","html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.8.0-v2","published_at":"2026-12-16T00:00:00Z"},
            {"tag_name":"0.8.0-v3","html_url":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.8.0-v3","published_at":"2026-12-14T00:00:00Z","assets":[
                {"name":"MeloX-arm64-v8a.apk","browser_download_url":"https://github.com/MeloX-Third/MeloX-Android/releases/download/0.8.0-v3/MeloX-arm64-v8a.apk"},
                {"name":"MeloX-armeabi-v7a.apk","browser_download_url":"https://github.com/MeloX-Third/MeloX-Android/releases/download/0.8.0-v3/MeloX-armeabi-v7a.apk"}
            ]}
        ]""".trimIndent()
        val arm32 = requireNotNull(client.parseReleases(body, listOf("armeabi-v7a")))
        assertEquals("0.8.0-v3", arm32.version)
        assertEquals("MeloX-armeabi-v7a.apk", arm32.apkName)
        assertEquals("MeloX-arm64-v8a.apk", client.parseReleases(body, listOf("arm64-v8a", "armeabi-v7a"))?.apkName)
        val x86 = requireNotNull(client.parseReleases(body, listOf("x86_64")))
        assertEquals(null, x86.apkUrl)
        assertTrue(x86.pageUrl.endsWith("/0.8.0-v3"))
    }

    @Test
    fun incompatibleMirrorDefaultDoesNotOverrideMissingAbi() {
        val body = """{
            "version":"0.8.0",
            "pageUrl":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.8.0",
            "apkUrl":"https://mdl.lladlam.top/app/0.8.0/MeloX-arm64-v8a.apk",
            "apkName":"MeloX-arm64-v8a.apk",
            "assets":[{"abi":"arm64-v8a","name":"MeloX-arm64-v8a.apk","url":"https://mdl.lladlam.top/app/0.8.0/MeloX-arm64-v8a.apk"}]
        }""".trimIndent()
        assertEquals(null, client.parseManifest(body, listOf("armeabi-v7a")).apkUrl)
        assertEquals("MeloX-arm64-v8a.apk", client.parseManifest(body, listOf("arm64-v8a")).apkName)
    }

    @Test
    fun installedBuildRevisionPreventsRepeatedOrOlderUpdates() {
        assertTrue(client.isNewer("0.8.0-v3", "0.8.0", currentRevision = 2))
        assertFalse(client.isNewer("0.8.0-v3", "0.8.0", currentRevision = 3))
        assertFalse(client.isNewer("0.8.0-v2", "0.8.0", currentRevision = 3))
        assertFalse(client.isNewer("0.8.0-v1", "0.8.0"))
        assertTrue(client.isNewer("0.8.0-v3-security", "0.8.0-v2"))
        assertTrue(client.isNewer("0.8.1", "0.8.0", currentRevision = 20))
    }

    @Test
    fun misleadingHttp200FallsBackToMdl() = runBlocking {
        val seen = mutableListOf<Request>()
        val client = mirrorClient(seen, byteArrayOf(0x28, 0xb5.toByte(), 0x2f, 0xfd.toByte()), "0.8.0-v3")
        assertEquals("0.8.0-v3", client.latestStableRelease().version)
        assertEquals(listOf("mdl-cdn.lladlam.top", "mdl.lladlam.top"), seen.map { it.url.host })
        assertEquals("identity", seen.first().header("Accept-Encoding"))
        assertEquals("identity", seen.first().url.queryParameter("format"))
    }

    @Test
    fun manualCheckRevalidatesAndDoesNotStopAtOlderCdnRevision() = runBlocking {
        val seen = mutableListOf<Request>()
        val client = mirrorClient(seen, manifest("0.8.0-v3"), "0.8.0-v4")
        assertEquals("0.8.0-v4", client.latestStableRelease(forceSourceBenchmark = true).version)
        assertEquals(2, seen.size)
        assertTrue(seen.all { it.cacheControl.noCache })
    }

    @Test
    fun mirrorDoesNotApplyArm64DigestToV7aApk() {
        val prefix = "https://mdl.lladlam.top/app/0.8.0-v3"
        val json = """{"version":"0.8.0-v3","pageUrl":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/0.8.0-v3",
            "apkUrl":"$prefix/MeloX-arm64-v8a.apk","apkSha256":"primary-digest","apkBytes":123,
            "assets":[{"abi":"armeabi-v7a","name":"MeloX-armeabi-v7a.apk","url":"$prefix/MeloX-armeabi-v7a.apk"}]}""".trimIndent()
        val release = client.parseManifest(json, listOf("armeabi-v7a"))
        assertEquals("MeloX-armeabi-v7a.apk", release.apkName)
        assertEquals(null, release.apkSha256)
        assertEquals(0L, release.apkBytes)
    }

    private fun mirrorClient(seen: MutableList<Request>, cdnBody: ByteArray, mdlVersion: String) =
        MeloXUpdateClient(httpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            seen += request
            Response.Builder()
                .request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((if (request.url.host == "mdl-cdn.lladlam.top") cdnBody else manifest(mdlVersion))
                    .toResponseBody("application/json".toMediaType()))
                .build()
        }.build())

    private fun manifest(version: String) =
        """{"version":"$version","pageUrl":"https://github.com/MeloX-Third/MeloX-Android/releases/tag/$version","apkUrl":"https://mdl.lladlam.top/app/$version/MeloX.apk"}"""
            .toByteArray(Charsets.UTF_8)

}
