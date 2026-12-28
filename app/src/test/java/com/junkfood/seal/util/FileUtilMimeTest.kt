package com.junkfood.seal.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FileUtilMimeTest {
    @Test
    fun resolvesExpectedMimeTypesCaseInsensitively() {
        assertEquals("image/jpeg", FileUtil.resolveMimeTypeForPath("/sdcard/a/photo.jpg"))
        assertEquals("image/jpeg", FileUtil.resolveMimeTypeForPath("/sdcard/a/photo.JPG"))
        assertEquals("image/gif", FileUtil.resolveMimeTypeForPath("/sdcard/a/anim.gif"))
        assertEquals("image/webp", FileUtil.resolveMimeTypeForPath("/sdcard/a/pic.webp"))
        assertEquals("image/avif", FileUtil.resolveMimeTypeForPath("/sdcard/a/pic.avif"))
        assertEquals("video/mp4", FileUtil.resolveMimeTypeForPath("/sdcard/a/clip.mp4"))
        assertEquals("video/x-matroska", FileUtil.resolveMimeTypeForPath("/sdcard/a/clip.mkv"))
        assertEquals("audio/ogg", FileUtil.resolveMimeTypeForPath("/sdcard/a/track.opus"))
        assertEquals("audio/flac", FileUtil.resolveMimeTypeForPath("/sdcard/a/track.flac"))
        assertEquals("*/*", FileUtil.resolveMimeTypeForPath("/sdcard/a/file.unknownext"))
        assertEquals(
            "*/*",
            FileUtil.resolveMimeTypeForPath("/sdcard/a/file.bin", "application/octet-stream"),
        )
        assertEquals(
            "image/png",
            FileUtil.resolveMimeTypeForPath("/sdcard/a/noext", "image/png"),
        )
    }

    @Test
    fun classifiesMediaPathsConsistently() {
        assertEquals(FileUtil.MediaCategory.IMAGE, FileUtil.classifyMediaPath("foo/bar.JPG"))
        assertEquals(FileUtil.MediaCategory.IMAGE, FileUtil.classifyMediaPath("foo/bar.webp"))
        assertEquals(FileUtil.MediaCategory.IMAGE, FileUtil.classifyMediaPath("foo/bar.avif"))
        assertEquals(FileUtil.MediaCategory.GIF, FileUtil.classifyMediaPath("foo/anim.GIF"))
        assertEquals(FileUtil.MediaCategory.AUDIO, FileUtil.classifyMediaPath("foo/song.flac"))
        assertEquals(FileUtil.MediaCategory.AUDIO, FileUtil.classifyMediaPath("foo/song.WAV"))
        assertEquals(FileUtil.MediaCategory.AUDIO, FileUtil.classifyMediaPath("foo/song.opus"))
        assertEquals(FileUtil.MediaCategory.VIDEO, FileUtil.classifyMediaPath("foo/video.mp4"))
        assertEquals(FileUtil.MediaCategory.VIDEO, FileUtil.classifyMediaPath("foo/video.mkv"))
    }
}
