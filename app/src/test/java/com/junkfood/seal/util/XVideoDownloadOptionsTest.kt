package com.junkfood.seal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XVideoDownloadOptionsTest {
    @Test
    fun xVideoLimitsFilenameLengthForHlsFragmentParts() {
        assertEquals(120, DownloadUtil.xVideoFilenameLimit(isXStatusUrl = true))
        assertNull(DownloadUtil.xVideoFilenameLimit(isXStatusUrl = false))
    }

    @Test
    fun xVideoWithoutManualFormatSelectsVideoAndAudio() {
        assertEquals(
            "bv*+ba/b",
            DownloadUtil.xVideoFormatSelector(isXStatusUrl = true, selectedFormat = ""),
        )
    }

    @Test
    fun xVideoPreservesTheManuallySelectedFormat() {
        val selectedFormat = "hls-5615+hls-audio-128000-Audio"

        assertEquals(
            selectedFormat,
            DownloadUtil.xVideoFormatSelector(isXStatusUrl = true, selectedFormat = selectedFormat),
        )
    }

    @Test
    fun nonXVideoKeepsTheExistingFormatSelection() {
        assertNull(DownloadUtil.xVideoFormatSelector(isXStatusUrl = false, selectedFormat = ""))
        assertNull(DownloadUtil.xVideoMergeOutputFormat(isXStatusUrl = false, mergeToMkv = false))
    }

    @Test
    fun xVideoMergesIntoMp4UnlessMkvWasRequested() {
        assertEquals(
            "mp4",
            DownloadUtil.xVideoMergeOutputFormat(isXStatusUrl = true, mergeToMkv = false),
        )
        assertEquals(
            "mkv",
            DownloadUtil.xVideoMergeOutputFormat(isXStatusUrl = true, mergeToMkv = true),
        )
    }

    @Test
    fun xVideoHlsDownloadsAreSerializedWithoutChangingOtherSites() {
        assertEquals(
            1,
            DownloadUtil.xVideoConcurrentFragments(isXStatusUrl = true, configuredFragments = 8),
        )
        assertEquals(
            8,
            DownloadUtil.xVideoConcurrentFragments(isXStatusUrl = false, configuredFragments = 8),
        )
    }
}
