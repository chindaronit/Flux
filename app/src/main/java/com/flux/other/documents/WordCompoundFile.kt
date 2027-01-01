package com.flux.other.documents

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** Reads just the top-level streams of a Word compound file (MS-CFB). */
internal class WordCompoundFile(file: File) {
    companion object {
        private val SIGNATURE = 0xe11ab1a1e011cfd0UL.toLong() // D0 CF 11 E0 A1 B1 1A E1
        fun hasSignature(header: ByteArray): Boolean =
            header.size >= 8 && ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).long == SIGNATURE
    }

    private val data = file.inputStream().channel.use { channel ->
        if (channel.size() < 512) throw UnsupportedDocument()
        channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size()).order(ByteOrder.LITTLE_ENDIAN)
    }
    private val sectorSize: Int
    private val sectorCount: Int
    private val fat: IntArray
    private val directory: Stream
    private val miniStream by lazy { readMiniStream() }
    private val miniFat by lazy { readMiniFat() }

    private fun readMiniStream() = regularStream(directory.int(116), sizeOf(0))

    private fun readMiniFat(): Stream {
        val count = data.getInt(64)
        if (count !in 1..sectorCount) throw UnsupportedDocument()
        return regularStream(data.getInt(60), count * sectorSize)
    }

    init {
        if (data.getLong(0) != SIGNATURE ||
            data.getShort(28).toInt() != -2 || data.getShort(32).toInt() != 6
        ) throw UnsupportedDocument()
        sectorSize = when (data.getShort(30).toInt()) {
            9 -> 512
            12 -> 4096
            else -> throw UnsupportedDocument()
        }
        sectorCount = data.limit() / sectorSize - 1
        if (sectorCount < 1) throw UnsupportedDocument()
        fat = readFat()
        val offsets = chain(data.getInt(48), sectorCount, requireEnd = true)
        directory = Stream(offsets, sectorSize, offsets.size * sectorSize)
        if (directory.byte(66) != 5) throw UnsupportedDocument()
    }

    private fun sector(id: Int): Int {
        if (id !in 0 until sectorCount) throw UnsupportedDocument()
        return (id + 1) * sectorSize
    }

    // The header lists the first 109 FAT sectors. Larger files continue in DIFAT sectors.
    private fun readFat(): IntArray {
        val result = IntArray(sectorCount)
        val entries = sectorSize / 4
        val required = (sectorCount + entries - 1) / entries
        if (data.getInt(44) < required) throw UnsupportedDocument()
        var difat = 0
        for (i in 0 until required) {
            val pointer = if (i < 109) {
                76 + 4 * i
            } else {
                val index = (i - 109) % (entries - 1)
                if (index == 0) {
                    difat = sector(data.getInt(if (i == 109) 68 else difat + sectorSize - 4))
                }
                difat + index * 4
            }
            val start = sector(data.getInt(pointer))
            val base = i * entries
            for (j in 0 until minOf(entries, sectorCount - base)) {
                result[base + j] = data.getInt(start + j * 4)
            }
        }
        return result
    }

    private fun chain(first: Int, count: Int, requireEnd: Boolean = false): IntArray {
        val offsets = IntArray(count)
        val seen = BooleanArray(sectorCount)
        var id = first
        for (i in offsets.indices) {
            if (requireEnd && id == -2) return offsets.copyOf(i)
            offsets[i] = sector(id)
            if (seen[id]) throw UnsupportedDocument()
            seen[id] = true
            id = fat[id]
        }
        if (requireEnd && id != -2) throw UnsupportedDocument()
        return offsets
    }

    private fun sizeOf(entry: Int): Int {
        val size = directory.int(entry + 120)
        if (size !in 0..(sectorCount * sectorSize)) throw UnsupportedDocument()
        return size
    }

    private fun regularStream(first: Int, size: Int): Stream =
        Stream(chain(first, (size + sectorSize - 1) / sectorSize), sectorSize, size)

    fun stream(name: String): Stream {
        // Follow the root's sibling tree only. Embedded objects have their own child trees.
        val pending = ArrayDeque<Int>()
        val seen = BooleanArray(directory.size / 128)
        pending.add(directory.int(76))
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            if (id == -1) continue
            if (id !in seen.indices || seen[id]) throw UnsupportedDocument()
            seen[id] = true
            val entry = id * 128
            pending.add(directory.int(entry + 68))
            pending.add(directory.int(entry + 72))
            if (directory.byte(entry + 66) != 2) continue
            val length = directory.short(entry + 64)
            if (length !in 2..64) throw UnsupportedDocument()
            val label = String(directory.bytes(entry, length - 2), Charsets.UTF_16LE)
            if (!label.equals(name, ignoreCase = true)) continue
            val first = directory.int(entry + 116)
            val size = sizeOf(entry)
            if (size >= 4096) return regularStream(first, size)

            var mini = first
            val offsets = IntArray((size + 63) / 64) {
                if (mini !in 0 until miniStream.size / 64) throw UnsupportedDocument()
                val offset = miniStream.offset(mini * 64)
                mini = miniFat.int(mini * 4)
                offset
            }
            return Stream(offsets, 64, size)
        }
        throw UnsupportedDocument()
    }

    inner class Stream(private val offsets: IntArray, private val block: Int, val size: Int) {
        fun offset(pos: Int): Int {
            if (pos !in 0 until size) throw UnsupportedDocument()
            return offsets[pos / block] + pos % block
        }

        fun byte(pos: Int) = data.get(offset(pos)).toInt() and 255
        fun short(pos: Int) = byte(pos) or (byte(pos + 1) shl 8)
        fun int(pos: Int) = short(pos) or (short(pos + 2) shl 16)

        fun bytes(pos: Int, length: Int): ByteArray {
            if (length < 0 || pos !in 0..(size - length)) throw UnsupportedDocument()
            val result = ByteArray(length)
            var copied = 0
            while (copied < length) {
                val chunk = minOf(block - (pos + copied) % block, length - copied)
                data.position(offset(pos + copied))
                data.get(result, copied, chunk)
                copied += chunk
            }
            return result
        }
    }
}
