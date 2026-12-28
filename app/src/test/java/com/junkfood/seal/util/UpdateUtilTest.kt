package com.junkfood.seal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateUtilTest {
    private fun apkAsset(name: String) =
        UpdateUtil.AssetsItem(
            name = name,
            browserDownloadUrl = "https://example.com/$name",
        )

    @Test
    fun selectLatestReleaseFiltersDraftsPreReleasesAndMissingApks() {
        val releases =
            listOf(
                UpdateUtil.Release(
                    tagName = "v2.2.0",
                    name = "Harbor v2.2.0",
                    draft = true,
                    preRelease = false,
                    assets = listOf(apkAsset("Harbor-2.2.0-generic-arm64-v8a-release.apk")),
                ),
                UpdateUtil.Release(
                    tagName = "v2.1.4-beta.1",
                    name = "Beta release",
                    draft = false,
                    preRelease = true,
                    assets = listOf(apkAsset("Harbor-2.1.4-beta.1-generic-arm64-v8a-release.apk")),
                ),
                UpdateUtil.Release(
                    tagName = "v2.1.5",
                    name = "Notes only",
                    draft = false,
                    preRelease = false,
                    assets = emptyList(),
                ),
                UpdateUtil.Release(
                    tagName = "v2.1.3",
                    name = "Latest stable",
                    draft = false,
                    preRelease = false,
                    assets = listOf(apkAsset("Harbor-2.1.3-generic-arm64-v8a-release.apk")),
                ),
            )

        val stable = UpdateUtil.selectLatestRelease(releases, stableOnly = true)
        assertEquals("v2.1.3", stable?.tagName)

        val preRelease = UpdateUtil.selectLatestRelease(releases, stableOnly = false)
        assertEquals("v2.1.4-beta.1", preRelease?.tagName)

        assertNull(
            UpdateUtil.selectLatestRelease(
                listOf(UpdateUtil.Release(tagName = "v3.0.0", draft = false, assets = emptyList())),
                stableOnly = true,
            )
        )
    }

    @Test
    fun selectReleaseAssetMatchesExactAbiAndFallsBackToUniversal() {
        val release =
            UpdateUtil.Release(
                tagName = "v2.1.3",
                assets =
                    listOf(
                        apkAsset("Harbor-2.1.3-generic-arm64-v8a-release.apk"),
                        apkAsset("Harbor-2.1.3-generic-x86_64-release.apk"),
                        apkAsset("Harbor-2.1.3-genericRelease.apk"),
                    ),
            )

        assertEquals(
            "Harbor-2.1.3-generic-arm64-v8a-release.apk",
            UpdateUtil.selectReleaseAsset(release, listOf("arm64-v8a"))?.name,
        )
        assertEquals(
            "Harbor-2.1.3-generic-x86_64-release.apk",
            UpdateUtil.selectReleaseAsset(release, listOf("x86_64"))?.name,
        )
        // x86 must NOT match x86_64; it should fall back to universal APK
        assertEquals(
            "Harbor-2.1.3-genericRelease.apk",
            UpdateUtil.selectReleaseAsset(release, listOf("x86"))?.name,
        )
        assertEquals(
            "Harbor-2.1.3-genericRelease.apk",
            UpdateUtil.selectReleaseAsset(release, listOf("armeabi-v7a"))?.name,
        )
    }
}
