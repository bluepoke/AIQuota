package eu.schicht8.aiquota.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidReleasesTest {
    @Test
    fun `picks the Android release with its APK and checksum, skipping Windows releases`() {
        val selected = select(
            windowsRelease("v2.1.1"),
            androidRelease("android-v1.0.0"),
            windowsRelease("v2.1.0"),
        )

        assertEquals(
            AndroidRelease(
                version = AppVersion(1, 0, 0),
                releaseUrl = "https://github.com/bluepoke/AIQuota/releases/tag/android-v1.0.0",
                apkUrl = "https://github.com/bluepoke/AIQuota/releases/download/android-v1.0.0/AIQuota-Android-1.0.0.apk",
                apkSize = 9_172_323,
                checksumUrl = "https://github.com/bluepoke/AIQuota/releases/download/android-v1.0.0/AIQuota-Android-1.0.0.apk.sha256",
            ),
            selected,
        )
    }

    @Test
    fun `compares versions as numbers, not by position or as text`() {
        val selected = select(androidRelease("android-v1.0.9"), androidRelease("android-v1.0.10"), androidRelease("android-v1.0.2"))

        assertEquals(AppVersion(1, 0, 10), selected?.version)
    }

    @Test
    fun `ignores a Windows release even with a higher version number`() {
        val selected = select(windowsRelease("v9.0.0"), androidRelease("android-v1.0.0"))

        assertEquals(AppVersion(1, 0, 0), selected?.version)
    }

    @Test
    fun `skips drafts and pre-releases`() {
        val selected = select(
            androidRelease("android-v1.2.0", draft = true),
            androidRelease("android-v1.1.0", prerelease = true),
            androidRelease("android-v1.0.0"),
        )

        assertEquals(AppVersion(1, 0, 0), selected?.version)
    }

    @Test
    fun `skips a release missing its APK or its checksum`() {
        val selected = select(
            androidRelease("android-v1.2.0", assets = listOf("AIQuota-Android-1.2.0.apk")),
            androidRelease("android-v1.1.0", assets = listOf("AIQuota-Android-1.1.0.apk.sha256")),
            androidRelease("android-v1.0.0"),
        )

        assertEquals(AppVersion(1, 0, 0), selected?.version)
    }

    @Test
    fun `ignores other assets and other tag shapes`() {
        val selected = select(
            androidRelease("android-v1.0.0", assets = listOf("notes.txt", "AIQuota-Android-1.0.0.apk", "AIQuota-Android-1.0.0.apk.sha256", "AIQuota-Android-0.9.0.apk")),
            androidRelease("android-v2.0"),
            androidRelease("android-v2.0.0-beta"),
            androidRelease("android-2.0.0"),
        )

        assertEquals(AppVersion(1, 0, 0), selected?.version)
        assertEquals("$DOWNLOADS/android-v1.0.0/AIQuota-Android-1.0.0.apk", selected?.apkUrl)
    }

    @Test
    fun `skips a release whose files aren't downloaded from this repository`() {
        val selected = select(
            release("android-v1.1.0", listOf("AIQuota-Android-1.1.0.apk", "AIQuota-Android-1.1.0.apk.sha256"), downloadBase = "https://example.com/releases/download"),
            release("android-v1.2.0", listOf("AIQuota-Android-1.2.0.apk", "AIQuota-Android-1.2.0.apk.sha256"), downloadBase = "http://github.com/bluepoke/AIQuota/releases/download"),
            androidRelease("android-v1.0.0"),
        )

        assertEquals(AppVersion(1, 0, 0), selected?.version)
    }

    @Test
    fun `finds nothing without an Android release`() {
        assertEquals(null, select(windowsRelease("v2.1.1"), windowsRelease("v2.1.0")))
        assertEquals(null, AndroidReleases.selectNewest(Json.parseToJsonElement("""{ "message": "Not Found" }""")))
    }

    private fun select(vararg releases: String) = AndroidReleases.selectNewest(Json.parseToJsonElement(releases.joinToString(",", "[", "]")))

    private fun androidRelease(
        tag: String,
        assets: List<String> = tag.removePrefix("android-v").let { listOf("AIQuota-Android-$it.apk", "AIQuota-Android-$it.apk.sha256") },
        draft: Boolean = false,
        prerelease: Boolean = false,
    ) = release(tag, assets, draft, prerelease)

    private fun windowsRelease(tag: String) = tag.removePrefix("v").let {
        release(tag, listOf("AIQuota-$it-streamdock-plugin.zip", "AIQuota-$it-win-x64.zip", "AIQuota-$it-win-x64-framework-dependent.zip"))
    }

    private fun release(tag: String, assets: List<String>, draft: Boolean = false, prerelease: Boolean = false, downloadBase: String = DOWNLOADS) = """
        {
          "tag_name": "$tag", "draft": $draft, "prerelease": $prerelease,
          "html_url": "https://github.com/bluepoke/AIQuota/releases/tag/$tag",
          "assets": [${assets.joinToString(",") { asset(it, "$downloadBase/$tag/$it") }}]
        }
    """

    private fun asset(name: String, url: String) =
        """{ "name": "$name", "size": ${if (name.endsWith(".apk")) 9_172_323 else 91}, "browser_download_url": "$url" }"""

    private companion object {
        const val DOWNLOADS = "https://github.com/bluepoke/AIQuota/releases/download"
    }
}
