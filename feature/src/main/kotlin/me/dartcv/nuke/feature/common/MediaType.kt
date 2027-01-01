package me.dartcv.nuke.feature.common

import java.io.File

internal data class MediaType(val mime: String, val extension: String) {
    val isAudio: Boolean get() = mime.startsWith("audio/")
    val isVideo: Boolean get() = mime.startsWith("video/")
}

/** What [file] is by its first bytes, whatever its name says; null when it is no media that other apps open, as WeChat's own formats. */
internal fun mediaTypeOf(file: File, isAudio: Boolean = false): MediaType? = file.inputStream().use { input ->
    // At the start of a file, all bytes asked for are there at once unless the file is shorter.
    val start = ByteArray(16)
    mediaTypeOf(start.copyOf(input.read(start).coerceAtLeast(0)), isAudio)
}

/** [isAudio] tells about MP4 files, which may hold sound only without saying so. */
internal fun mediaTypeOf(start: ByteArray, isAudio: Boolean = false): MediaType? {
    val text = String(start, Charsets.ISO_8859_1)
    fun at(index: Int) = start.getOrElse(index) { 0 }.toInt() and 0xff
    return when {
        text.startsWith("\u0089PNG\r\n\u001a\n") -> MediaType("image/png", "png")
        text.startsWith("\u00ff\u00d8\u00ff") -> MediaType("image/jpeg", "jpg")
        text.startsWith("GIF87a") || text.startsWith("GIF89a") -> MediaType("image/gif", "gif")
        text.startsWith("RIFF") && text.startsWith("WEBP", 8) -> MediaType("image/webp", "webp")
        text.startsWith("RIFF") && text.startsWith("WAVE", 8) -> MediaType("audio/wav", "wav")
        text.startsWith("fLaC") -> MediaType("audio/flac", "flac")
        text.startsWith("OggS") -> MediaType("audio/ogg", "ogg")
        text.startsWith("#!AMR") -> MediaType("audio/amr", "amr")
        text.startsWith("ID3") -> MediaType("audio/mpeg", "mp3")
        text.startsWith("ftyp", 4) -> when (text.drop(8).take(4)) {
            "heic", "heix", "hevc", "hevx" -> MediaType("image/heic", "heic")
            "mif1", "msf1" -> MediaType("image/heif", "heif")
            "avif", "avis" -> MediaType("image/avif", "avif")
            "M4A ", "M4B ", "mp4a" -> MediaType("audio/mp4", "m4a")
            else -> if (isAudio) MediaType("audio/mp4", "m4a") else MediaType("video/mp4", "mp4")
        }
        // Eleven bits that are one start a frame of MPEG audio; the two for the layer are zero in AAC only.
        at(0) == 0xff && at(1) and 0xf6 == 0xf0 -> MediaType("audio/aac", "aac")
        at(0) == 0xff && at(1) and 0xe0 == 0xe0 -> MediaType("audio/mpeg", "mp3")
        else -> null
    }
}
