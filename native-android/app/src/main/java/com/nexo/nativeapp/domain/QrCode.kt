package com.nexo.nativeapp.domain

/**
 * Small QR Code Model 2 encoder (byte mode, error correction level L) used to share a
 * profile link without adding a dependency. Returns a square matrix, true = dark module.
 */
internal object QrCode {
    // Level L, versions 1..40: error-correction codewords per block, and number of blocks.
    private val ECC_PER_BLOCK = intArrayOf(
        7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28,
        28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30,
    )
    private val BLOCKS = intArrayOf(
        1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8,
        8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25,
    )

    fun encode(text: String): Array<BooleanArray> {
        val data = text.toByteArray(Charsets.UTF_8)
        val version = (1..40).firstOrNull { v ->
            4 + countBits(v) + data.size * 8 <= dataCodewords(v) * 8
        } ?: throw IllegalArgumentException("This config is too long for a QR code. Use Copy link instead.")
        return Matrix(version).apply { draw(interleave(codewords(data, version), version)) }.modules
    }

    private fun countBits(version: Int) = if (version <= 9) 8 else 16

    private fun rawModules(version: Int): Int {
        var result = (16 * version + 128) * version + 64
        if (version >= 2) {
            val align = version / 7 + 2
            result -= (25 * align - 10) * align - 55
            if (version >= 7) result -= 36
        }
        return result
    }

    private fun dataCodewords(version: Int) =
        rawModules(version) / 8 - ECC_PER_BLOCK[version - 1] * BLOCKS[version - 1]

    private fun codewords(data: ByteArray, version: Int): ByteArray {
        val capacity = dataCodewords(version) * 8
        val bits = ArrayList<Boolean>(capacity)
        fun append(value: Int, length: Int) {
            for (i in length - 1 downTo 0) bits.add((value ushr i) and 1 != 0)
        }
        append(0b0100, 4)
        append(data.size, countBits(version))
        data.forEach { append(it.toInt() and 0xFF, 8) }
        append(0, minOf(4, capacity - bits.size))
        append(0, (8 - bits.size % 8) % 8)
        var pad = 0xEC
        while (bits.size < capacity) {
            append(pad, 8)
            pad = pad xor (0xEC xor 0x11)
        }
        return ByteArray(capacity / 8) { index ->
            var value = 0
            for (i in 0 until 8) value = (value shl 1) or (if (bits[index * 8 + i]) 1 else 0)
            value.toByte()
        }
    }

    private fun multiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z and 0xFF
    }

    private fun divisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in 0 until degree) {
                result[j] = multiply(result[j], root)
                if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
            }
            root = multiply(root, 2)
        }
        return result
    }

    private fun remainder(data: ByteArray, divisor: IntArray): ByteArray {
        val result = IntArray(divisor.size)
        for (byte in data) {
            val factor = (byte.toInt() and 0xFF) xor result[0]
            result.copyInto(result, 0, 1, result.size)
            result[result.size - 1] = 0
            for (i in result.indices) result[i] = result[i] xor multiply(divisor[i], factor)
        }
        return ByteArray(result.size) { result[it].toByte() }
    }

    private fun interleave(data: ByteArray, version: Int): ByteArray {
        val blocks = BLOCKS[version - 1]
        val eccLength = ECC_PER_BLOCK[version - 1]
        val total = rawModules(version) / 8
        val shortBlocks = blocks - total % blocks
        val shortData = total / blocks - eccLength
        val generator = divisor(eccLength)
        var offset = 0
        val dataBlocks = List(blocks) { index ->
            val length = shortData + if (index < shortBlocks) 0 else 1
            data.copyOfRange(offset, offset + length).also { offset += length }
        }
        val eccBlocks = dataBlocks.map { remainder(it, generator) }
        val result = ArrayList<Byte>(total)
        for (i in 0..shortData) dataBlocks.forEach { if (i < it.size) result.add(it[i]) }
        for (i in 0 until eccLength) eccBlocks.forEach { result.add(it[i]) }
        return result.toByteArray()
    }

    private class Matrix(private val version: Int) {
        private val size = version * 4 + 17
        val modules = Array(size) { BooleanArray(size) }
        private val reserved = Array(size) { BooleanArray(size) }

        private fun set(x: Int, y: Int, dark: Boolean) {
            modules[y][x] = dark
            reserved[y][x] = true
        }

        fun draw(codewords: ByteArray) {
            for (i in 0 until size) {
                set(6, i, i % 2 == 0)
                set(i, 6, i % 2 == 0)
            }
            finder(3, 3)
            finder(size - 4, 3)
            finder(3, size - 4)
            val positions = alignmentPositions()
            val last = positions.size - 1
            for (i in positions.indices) for (j in positions.indices) {
                val overFinder = (i == 0 && j == 0) || (i == 0 && j == last) || (i == last && j == 0)
                if (!overFinder) alignment(positions[i], positions[j])
            }
            format(0) // reserves the format area before data is placed
            versionBits()
            place(codewords)
            var best = 0
            var bestPenalty = Int.MAX_VALUE
            for (mask in 0..7) {
                applyMask(mask)
                format(mask)
                val penalty = penalty()
                if (penalty < bestPenalty) {
                    best = mask
                    bestPenalty = penalty
                }
                applyMask(mask) // XOR again to undo
            }
            applyMask(best)
            format(best)
        }

        private fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                val ring = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                if (x in 0 until size && y in 0 until size) set(x, y, ring != 2 && ring != 4)
            }
        }

        private fun alignment(cx: Int, cy: Int) {
            for (dy in -2..2) for (dx in -2..2) {
                set(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
            }
        }

        private fun alignmentPositions(): IntArray {
            if (version == 1) return IntArray(0)
            val count = version / 7 + 2
            val step = if (version == 32) 26 else (version * 4 + count * 2 + 1) / (count * 2 - 2) * 2
            val result = IntArray(count)
            result[0] = 6
            var position = size - 7
            for (i in count - 1 downTo 1) {
                result[i] = position
                position -= step
            }
            return result
        }

        private fun format(mask: Int) {
            val data = (1 shl 3) or mask // level L is encoded as 01
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = ((data shl 10) or rem) xor 0x5412
            fun bit(i: Int) = (bits ushr i) and 1 != 0
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6))
            set(8, 8, bit(7))
            set(7, 8, bit(8))
            for (i in 9 until 15) set(14 - i, 8, bit(i))
            for (i in 0 until 8) set(size - 1 - i, 8, bit(i))
            for (i in 8 until 15) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true)
        }

        private fun versionBits() {
            if (version < 7) return
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val dark = (bits ushr i) and 1 != 0
                val a = size - 11 + i % 3
                val b = i / 3
                set(a, b, dark)
                set(b, a, dark)
            }
        }

        private fun place(codewords: ByteArray) {
            var index = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vertical in 0 until size) {
                    for (j in 0..1) {
                        val x = right - j
                        val upward = (right + 1) and 2 == 0
                        val y = if (upward) size - 1 - vertical else vertical
                        if (!reserved[y][x] && index < codewords.size * 8) {
                            modules[y][x] = (codewords[index ushr 3].toInt() ushr (7 - (index and 7))) and 1 != 0
                            index++
                        }
                    }
                }
                right -= 2
            }
        }

        private fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                if (reserved[y][x]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                modules[y][x] = modules[y][x] xor invert
            }
        }

        /** Simplified mask score: long runs, 2x2 blocks and dark/light balance. */
        private fun penalty(): Int {
            var result = 0
            for (vertical in listOf(false, true)) {
                for (a in 0 until size) {
                    var run = 0
                    var previous = false
                    for (b in 0 until size) {
                        val dark = if (vertical) modules[b][a] else modules[a][b]
                        if (b > 0 && dark == previous) run++ else run = 1
                        previous = dark
                        if (run == 5) result += 3 else if (run > 5) result++
                    }
                }
            }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = modules[y][x]
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) result += 3
            }
            val dark = modules.sumOf { row -> row.count { it } }
            result += kotlin.math.abs(dark * 20 - size * size * 10) / (size * size) * 10
            return result
        }
    }
}
