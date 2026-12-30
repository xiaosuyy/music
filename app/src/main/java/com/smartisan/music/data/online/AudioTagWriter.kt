package com.smartisan.music.data.online

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

internal data class DownloadTags(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val lyrics: String,
    val cover: ByteArray?,
    val coverMime: String,
)

/**
 * 下载文件写标签（无第三方标签库，离线自实现）：
 * MP3 写 ID3v2.4（TIT2/TPE1/TALB/TLEN/USLT/SYLT/APIC），
 * FLAC 写 Vorbis Comment + PICTURE，M4A 写 iTunes ilst
 * （©nam/©ART/©alb/©lyr/covr 并修正 stco/co64 偏移）。
 * 其他格式原样复制，靠 MediaStore 字段 + 同目录 .lrc。
 */
internal object AudioTagWriter {

    fun write(input: File, output: File, extension: String, tags: DownloadTags): Boolean {
        return runCatching {
            val bytes = input.readBytes()
            // 以文件头为准，不信 URL 扩展名：扩展名错位时按错格式写标签
            // 会把 ID3 塞进 m4a/flac 头部，本地/其他应用都识别不出。
            val tagged = when {
                isFlac(bytes) -> writeFlac(bytes, tags)
                isMp4(bytes) -> writeMp4(bytes, tags)
                isMp3(bytes) -> writeMp3(bytes, tags)
                extension == "mp3" -> writeMp3(bytes, tags)
                else -> null
            }
            if (tagged == null) {
                input.copyTo(output, overwrite = true)
                false
            } else {
                output.writeBytes(tagged)
                true
            }
        }.getOrElse {
            runCatching { input.copyTo(output, overwrite = true) }
            false
        }
    }

    private fun isMp3(bytes: ByteArray): Boolean =
        bytes.size > 3 && ((bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
            (bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0))

    private fun isFlac(bytes: ByteArray): Boolean =
        bytes.size > 4 && String(bytes, 0, 4, StandardCharsets.US_ASCII) == "fLaC"

    private fun isMp4(bytes: ByteArray): Boolean =
        bytes.size > 8 && String(bytes, 4, 4, StandardCharsets.US_ASCII) == "ftyp"

    // ---------- MP3 / ID3v2.4 ----------

    private fun writeMp3(bytes: ByteArray, tags: DownloadTags): ByteArray {
        var audioStart = 0
        if (bytes.size > 10 && bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
        ) {
            val size = synchsafe(bytes, 6)
            audioStart = (10 + size).coerceAtMost(bytes.size)
            // v2.4 footer flag
            if ((bytes[5].toInt() and 0x10) != 0) {
                audioStart = (audioStart + 10).coerceAtMost(bytes.size)
            }
        }
        val frames = ByteArrayOutputStream()
        fun textFrame(id: String, value: String) {
            if (value.isBlank()) return
            val payload = byteArrayOf(3) + value.toByteArray(StandardCharsets.UTF_8)
            frames.write(frame(id, payload))
        }
        textFrame("TIT2", tags.title)
        textFrame("TPE1", tags.artist)
        textFrame("TALB", tags.album)
        if (tags.durationMs > 0) textFrame("TLEN", tags.durationMs.toString())
        if (tags.lyrics.isNotBlank()) {
            val uslt = ByteArrayOutputStream().apply {
                write(3)
                write("zho".toByteArray(StandardCharsets.US_ASCII))
                write(0) // empty descriptor, UTF-8 terminator
                write(tags.lyrics.toByteArray(StandardCharsets.UTF_8))
            }.toByteArray()
            frames.write(frame("USLT", uslt))
            buildSylt(tags.lyrics)?.let { frames.write(frame("SYLT", it)) }
        }
        if (tags.cover != null && tags.cover.isNotEmpty()) {
            val apic = ByteArrayOutputStream().apply {
                write(3)
                write(tags.coverMime.toByteArray(StandardCharsets.US_ASCII))
                write(0)
                write(3) // front cover
                write(0) // empty description
                write(tags.cover)
            }.toByteArray()
            frames.write(frame("APIC", apic))
        }
        val frameBytes = frames.toByteArray()
        val header = ByteArrayOutputStream().apply {
            write("ID3".toByteArray(StandardCharsets.US_ASCII))
            write(4); write(0); write(0)
            write(synchsafeBytes(frameBytes.size))
        }.toByteArray()
        return header + frameBytes + bytes.copyOfRange(audioStart, bytes.size)
    }

    private fun frame(id: String, payload: ByteArray): ByteArray =
        id.toByteArray(StandardCharsets.US_ASCII) +
            synchsafeBytes(payload.size) + byteArrayOf(0, 0) + payload

    private fun buildSylt(lyrics: String): ByteArray? {
        val pattern = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
        val lines = mutableListOf<Pair<Long, String>>()
        lyrics.lineSequence().forEach { line ->
            val matches = pattern.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = line.replace(pattern, "").trim()
            if (text.isEmpty()) return@forEach
            matches.forEach { match ->
                val min = match.groupValues[1].toLong()
                val sec = match.groupValues[2].toLong()
                val fracRaw = match.groupValues[3]
                val frac = when (fracRaw.length) {
                    0 -> 0L
                    1 -> fracRaw.toLong() * 100
                    2 -> fracRaw.toLong() * 10
                    else -> fracRaw.take(3).toLong()
                }
                lines += (min * 60_000 + sec * 1000 + frac) to text
            }
        }
        if (lines.isEmpty()) return null
        return ByteArrayOutputStream().apply {
            write(3)
            write("zho".toByteArray(StandardCharsets.US_ASCII))
            write(2) // millisecond timestamps
            write(1) // lyrics content type
            write(0) // empty descriptor
            lines.sortedBy { it.first }.forEach { (time, text) ->
                write(text.toByteArray(StandardCharsets.UTF_8))
                write(0)
                write(int32(time.toInt()))
            }
        }.toByteArray()
    }

    // ---------- FLAC ----------

    private fun writeFlac(bytes: ByteArray, tags: DownloadTags): ByteArray? {
        if (!isFlac(bytes)) return null
        var offset = 4
        data class Block(val type: Int, val data: ByteArray)
        val blocks = mutableListOf<Block>()
        var audioStart = -1
        while (offset + 4 <= bytes.size) {
            val header = bytes[offset].toInt() and 0xFF
            val last = (header and 0x80) != 0
            val type = header and 0x7F
            val length = ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
            val dataStart = offset + 4
            if (dataStart + length > bytes.size) return null
            blocks += Block(type, bytes.copyOfRange(dataStart, dataStart + length))
            offset = dataStart + length
            if (last) {
                audioStart = offset
                break
            }
        }
        if (audioStart < 0 || blocks.isEmpty() || blocks.first().type != 0) return null
        val kept = blocks.filter { it.type != 4 && it.type != 6 && it.type != 1 }
        val comment = buildVorbisComment(tags)
        val picture = tags.cover?.takeIf { it.isNotEmpty() }
            ?.let { buildFlacPicture(it, tags.coverMime) }
        val newBlocks = kept + Block(4, comment) +
            listOfNotNull(picture?.let { Block(6, it) })
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(StandardCharsets.US_ASCII))
        newBlocks.forEachIndexed { index, block ->
            val lastFlag = if (index == newBlocks.lastIndex) 0x80 else 0
            out.write(lastFlag or block.type)
            out.write((block.data.size shr 16) and 0xFF)
            out.write((block.data.size shr 8) and 0xFF)
            out.write(block.data.size and 0xFF)
            out.write(block.data)
        }
        out.write(bytes, audioStart, bytes.size - audioStart)
        return out.toByteArray()
    }

    private fun buildVorbisComment(tags: DownloadTags): ByteArray {
        val comments = mutableListOf<String>()
        if (tags.title.isNotBlank()) comments += "TITLE=" + tags.title
        if (tags.artist.isNotBlank()) comments += "ARTIST=" + tags.artist
        if (tags.album.isNotBlank()) comments += "ALBUM=" + tags.album
        if (tags.durationMs > 0) comments += "LENGTH=" + tags.durationMs
        if (tags.lyrics.isNotBlank()) {
            comments += "LYRICS=" + tags.lyrics
            comments += "UNSYNCEDLYRICS=" + tags.lyrics
        }
        val vendor = "Music".toByteArray(StandardCharsets.UTF_8)
        return ByteArrayOutputStream().apply {
            write(int32Le(vendor.size)); write(vendor)
            write(int32Le(comments.size))
            comments.forEach { comment ->
                val data = comment.toByteArray(StandardCharsets.UTF_8)
                write(int32Le(data.size)); write(data)
            }
            write(1) // framing bit byte
        }.toByteArray()
    }

    private fun buildFlacPicture(cover: ByteArray, mime: String): ByteArray {
        val mimeBytes = mime.toByteArray(StandardCharsets.US_ASCII)
        return ByteArrayOutputStream().apply {
            write(int32(3)) // front cover
            write(int32(mimeBytes.size)); write(mimeBytes)
            write(int32(0)) // description
            val (width, height) = imageSize(cover)
            write(int32(width)); write(int32(height))
            write(int32(24)); write(int32(0))
            write(int32(cover.size)); write(cover)
        }.toByteArray()
    }

    /** JPEG SOF / PNG IHDR 宽高，解析不到回 0（多数播放器可接受）。 */
    private fun imageSize(bytes: ByteArray): Pair<Int, Int> {
        if (bytes.size > 24 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) {
            fun be32(offset: Int): Int =
                ((bytes[offset].toInt() and 0xFF) shl 24) or
                    ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                    (bytes[offset + 3].toInt() and 0xFF)
            return be32(16) to be32(20)
        }
        if (bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            var offset = 2
            while (offset + 9 < bytes.size) {
                if (bytes[offset] != 0xFF.toByte()) break
                val marker = bytes[offset + 1].toInt() and 0xFF
                val length = ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                    (bytes[offset + 3].toInt() and 0xFF)
                if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 &&
                    marker != 0xCC
                ) {
                    val height = ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
                        (bytes[offset + 6].toInt() and 0xFF)
                    val width = ((bytes[offset + 7].toInt() and 0xFF) shl 8) or
                        (bytes[offset + 8].toInt() and 0xFF)
                    return width to height
                }
                if (length < 2) break
                offset += 2 + length
            }
        }
        return 0 to 0
    }

    // ---------- MP4 / M4A ----------

    private data class Mp4Box(
        val type: String,
        val start: Int,
        val headerSize: Int,
        val size: Long,
    ) {
        val end: Int get() = (start + size).toInt()
        fun payload(bytes: ByteArray): ByteArray =
            bytes.copyOfRange(start + headerSize, end)
    }

    private fun parseBoxes(bytes: ByteArray, start: Int, end: Int): List<Mp4Box>? {
        val boxes = mutableListOf<Mp4Box>()
        var offset = start
        while (offset + 8 <= end) {
            var size = uint32(bytes, offset)
            val type = String(bytes, offset + 4, 4, StandardCharsets.ISO_8859_1)
            var headerSize = 8
            if (size == 1L) {
                if (offset + 16 > end) return null
                size = uint64(bytes, offset + 8)
                headerSize = 16
            } else if (size == 0L) {
                size = (end - offset).toLong()
            }
            if (size < headerSize || offset + size > end) return null
            boxes += Mp4Box(type, offset, headerSize, size)
            offset += size.toInt()
        }
        return if (offset == end) boxes else null
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray =
        int32(8 + payload.size) +
            type.toByteArray(StandardCharsets.ISO_8859_1) + payload

    private fun writeMp4(bytes: ByteArray, tags: DownloadTags): ByteArray? {
        if (!isMp4(bytes)) return null
        val top = parseBoxes(bytes, 0, bytes.size) ?: return null
        val moov = top.firstOrNull { it.type == "moov" } ?: return null
        val moovChildren = parseBoxes(bytes, moov.start + moov.headerSize, moov.end)
            ?: return null

        fun dataAtom(typeFlags: Int, payload: ByteArray): ByteArray =
            mp4Box("data", int32(typeFlags) + int32(0) + payload)

        fun textItem(key: String, value: String): ByteArray =
            mp4Box(key, dataAtom(1, value.toByteArray(StandardCharsets.UTF_8)))

        val items = mutableListOf<ByteArray>()
        if (tags.title.isNotBlank()) items += textItem("\u00A9nam", tags.title)
        if (tags.artist.isNotBlank()) {
            items += textItem("\u00A9ART", tags.artist)
            items += textItem("aART", tags.artist)
        }
        if (tags.album.isNotBlank()) items += textItem("\u00A9alb", tags.album)
        if (tags.lyrics.isNotBlank()) items += textItem("\u00A9lyr", tags.lyrics)
        if (tags.cover != null && tags.cover.isNotEmpty()) {
            val flags = if (tags.coverMime.contains("png")) 14 else 13
            items += mp4Box("covr", dataAtom(flags, tags.cover))
        }
        val ilstPayload = ByteArrayOutputStream().apply {
            items.forEach { write(it) }
        }.toByteArray()

        // 现有 udta/meta/ilst 里保留非目标条目。
        val targetKeys = setOf("\u00A9nam", "\u00A9ART", "aART", "\u00A9alb",
            "\u00A9lyr", "covr")
        var preservedIlst = ByteArray(0)
        var preservedMetaChildren = ByteArray(0)
        val udta = moovChildren.firstOrNull { it.type == "udta" }
        if (udta != null) {
            val udtaChildren = parseBoxes(bytes, udta.start + udta.headerSize, udta.end)
            val meta = udtaChildren?.firstOrNull { it.type == "meta" }
            if (meta != null) {
                val metaChildren = parseBoxes(
                    bytes, meta.start + meta.headerSize + 4, meta.end,
                )
                if (metaChildren != null) {
                    val kept = ByteArrayOutputStream()
                    metaChildren.filter { it.type != "ilst" }.forEach { child ->
                        kept.write(bytes, child.start, child.size.toInt())
                    }
                    preservedMetaChildren = kept.toByteArray()
                    val ilst = metaChildren.firstOrNull { it.type == "ilst" }
                    if (ilst != null) {
                        val ilstChildren = parseBoxes(
                            bytes, ilst.start + ilst.headerSize, ilst.end,
                        )
                        val keptItems = ByteArrayOutputStream()
                        ilstChildren?.filter { it.type !in targetKeys }?.forEach { child ->
                            keptItems.write(bytes, child.start, child.size.toInt())
                        }
                        preservedIlst = keptItems.toByteArray()
                    }
                }
            }
        }
        val hdlr = if (preservedMetaChildren.isEmpty()) {
            // meta 必须含 hdlr：version/flags + pre_defined + handler 'mdir' + reserved
            mp4Box(
                "hdlr",
                int32(0) + int32(0) +
                    "mdir".toByteArray(StandardCharsets.ISO_8859_1) +
                    ByteArray(12),
            )
        } else {
            ByteArray(0)
        }
        val meta = mp4Box(
            "meta",
            int32(0) + hdlr + preservedMetaChildren +
                mp4Box("ilst", preservedIlst + ilstPayload),
        )
        val newUdta = mp4Box("udta", meta)

        val moovPayload = ByteArrayOutputStream()
        var udtaWritten = false
        moovChildren.forEach { child ->
            if (child.type == "udta") {
                moovPayload.write(newUdta)
                udtaWritten = true
            } else {
                moovPayload.write(bytes, child.start, child.size.toInt())
            }
        }
        if (!udtaWritten) moovPayload.write(newUdta)
        var newMoov = mp4Box("moov", moovPayload.toByteArray())

        val delta = newMoov.size - moov.size.toInt()
        val mdat = top.firstOrNull { it.type == "mdat" }
        if (delta != 0 && mdat != null && moov.start < mdat.start) {
            newMoov = adjustChunkOffsets(newMoov, delta.toLong())
        }
        val out = ByteArrayOutputStream()
        top.forEach { box ->
            if (box.type == "moov") out.write(newMoov)
            else out.write(bytes, box.start, box.size.toInt())
        }
        return out.toByteArray()
    }

    private fun adjustChunkOffsets(moov: ByteArray, delta: Long): ByteArray {
        val result = moov.copyOf()
        fun walk(start: Int, end: Int) {
            val boxes = parseBoxes(result, start, end) ?: return
            boxes.forEach { box ->
                when (box.type) {
                    "stco" -> {
                        val count = uint32(result, box.start + box.headerSize + 4).toInt()
                        for (i in 0 until count) {
                            val pos = box.start + box.headerSize + 8 + i * 4
                            if (pos + 4 <= box.end) {
                                val value = uint32(result, pos) + delta
                                int32(value.toInt()).copyInto(result, pos)
                            }
                        }
                    }
                    "co64" -> {
                        val count = uint32(result, box.start + box.headerSize + 4).toInt()
                        for (i in 0 until count) {
                            val pos = box.start + box.headerSize + 8 + i * 8
                            if (pos + 8 <= box.end) {
                                val value = uint64(result, pos) + delta
                                int64(value).copyInto(result, pos)
                            }
                        }
                    }
                    "moov", "trak", "mdia", "minf", "stbl", "edts", "dinf" ->
                        walk(box.start + box.headerSize, box.end)
                }
            }
        }
        walk(0, result.size)
        return result
    }

    // ---------- helpers ----------

    private fun synchsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun synchsafeBytes(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun int32(value: Int): ByteArray = byteArrayOf(
        (value shr 24).toByte(), (value shr 16).toByte(),
        (value shr 8).toByte(), value.toByte(),
    )

    private fun int64(value: Long): ByteArray =
        ByteArray(8) { index -> (value shr (56 - index * 8)).toByte() }

    private fun int32Le(value: Int): ByteArray = byteArrayOf(
        value.toByte(), (value shr 8).toByte(),
        (value shr 16).toByte(), (value shr 24).toByte(),
    )

    private fun uint32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)

    private fun uint64(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        }
        return value
    }
}
