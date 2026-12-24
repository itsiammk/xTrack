package com.example.rewards

import java.nio.charset.StandardCharsets

data class QrMatrix(
    val size: Int,
    val modules: BooleanArray
) {
    operator fun get(x: Int, y: Int): Boolean = modules[y * size + x]
}

/**
 * Pure-Kotlin ISO 18004 QR Code generator (Byte mode, Error Correction Level L, Versions 1..20).
 * Encodes UTF-8 payloads (up to ~858 bytes) into scannable QR matrices with zero external libraries.
 */
object QrCodeGenerator {

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x >= 256) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    // Standard EC Level L parameters for Versions 1..20:
    // (totalCodewords, ecCodewordsPerBlock, group1Blocks, group1DataCw, group2Blocks, group2DataCw)
    private data class VersionSpec(
        val version: Int,
        val totalCw: Int,
        val ecPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int = 0,
        val g2Data: Int = 0
    ) {
        val totalDataCw: Int get() = g1Blocks * g1Data + g2Blocks * g2Data
        val dataCapacityBytes: Int
            get() {
                val countBits = if (version <= 9) 8 else 16
                return (totalDataCw * 8 - 4 - countBits) / 8
            }
    }

    private val VERSION_SPECS_L = listOf(
        VersionSpec(1, 26, 7, 1, 19),
        VersionSpec(2, 44, 10, 1, 34),
        VersionSpec(3, 70, 15, 1, 55),
        VersionSpec(4, 100, 20, 1, 80),
        VersionSpec(5, 134, 26, 1, 108),
        VersionSpec(6, 172, 18, 2, 68),
        VersionSpec(7, 196, 20, 2, 78),
        VersionSpec(8, 242, 24, 2, 97),
        VersionSpec(9, 292, 30, 2, 116),
        VersionSpec(10, 346, 18, 2, 68, 2, 69),
        VersionSpec(11, 404, 20, 4, 81),
        VersionSpec(12, 466, 24, 2, 92, 2, 93),
        VersionSpec(13, 532, 26, 4, 107),
        VersionSpec(14, 581, 30, 3, 115, 1, 116),
        VersionSpec(15, 655, 22, 5, 87, 1, 88),
        VersionSpec(16, 733, 24, 5, 98, 1, 99),
        VersionSpec(17, 815, 28, 1, 107, 5, 108),
        VersionSpec(18, 901, 30, 5, 120, 1, 121),
        VersionSpec(19, 991, 28, 3, 113, 4, 114),
        VersionSpec(20, 1085, 28, 3, 107, 5, 108)
    )

    private val ALIGNMENT_POSITIONS = arrayOf(
        intArrayOf(), // v0 unused
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50),
        intArrayOf(6, 30, 54),
        intArrayOf(6, 32, 58),
        intArrayOf(6, 34, 62),
        intArrayOf(6, 26, 46, 66),
        intArrayOf(6, 26, 48, 70),
        intArrayOf(6, 26, 50, 74),
        intArrayOf(6, 30, 54, 78),
        intArrayOf(6, 30, 56, 82),
        intArrayOf(6, 30, 58, 86),
        intArrayOf(6, 34, 62, 90)
    )

    fun encode(text: String): QrMatrix? {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (bytes.isEmpty()) return null
        val spec = VERSION_SPECS_L.firstOrNull { bytes.size <= it.dataCapacityBytes } ?: return null

        val dataCodewords = encodeDataCodewords(bytes, spec)
        val finalCodewords = interleaveWithEc(dataCodewords, spec)
        val size = spec.version * 4 + 17

        val baseModules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        drawFunctionPatterns(spec.version, size, baseModules, isFunction)

        // Place data bits in zigzag bottom-to-top right-to-left
        val bitStream = BooleanArray(finalCodewords.size * 8)
        for (i in finalCodewords.indices) {
            val cw = finalCodewords[i]
            for (b in 0 until 8) {
                bitStream[i * 8 + b] = ((cw ushr (7 - b)) and 1) != 0
            }
        }
        placeDataBits(size, bitStream, baseModules, isFunction)

        // Try masks 0..7 and select lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules = BooleanArray(0)
        for (mask in 0 until 8) {
            val candidate = baseModules.copyOf()
            applyMask(size, mask, candidate, isFunction)
            drawFormatBits(size, mask, candidate)
            val penalty = computePenalty(size, candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = candidate
            }
        }
        drawFormatBits(size, bestMask, bestModules)
        return QrMatrix(size = size, modules = bestModules)
    }

    private fun encodeDataCodewords(bytes: ByteArray, spec: VersionSpec): IntArray {
        val bits = ArrayList<Int>(spec.totalDataCw * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }
        // Byte mode = 0100
        appendBits(0b0100, 4)
        appendBits(bytes.size, if (spec.version <= 9) 8 else 16)
        for (b in bytes) appendBits(b.toInt() and 0xFF, 8)

        val totalDataBits = spec.totalDataCw * 8
        val terminator = minOf(4, totalDataBits - bits.size)
        repeat(terminator) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val result = IntArray(spec.totalDataCw)
        var idx = 0
        var bIdx = 0
        while (bIdx < bits.size && idx < result.size) {
            var v = 0
            for (k in 0 until 8) {
                v = (v shl 1) or bits[bIdx++]
            }
            result[idx++] = v
        }
        var padAlt = true
        while (idx < result.size) {
            result[idx++] = if (padAlt) 0xEC else 0x11
            padAlt = !padAlt
        }
        return result
    }

    private fun interleaveWithEc(dataCw: IntArray, spec: VersionSpec): IntArray {
        val totalBlocks = spec.g1Blocks + spec.g2Blocks
        val dataBlocks = ArrayList<IntArray>(totalBlocks)
        val ecBlocks = ArrayList<IntArray>(totalBlocks)
        val gen = rsGeneratorPoly(spec.ecPerBlock)

        var offset = 0
        for (b in 0 until totalBlocks) {
            val len = if (b < spec.g1Blocks) spec.g1Data else spec.g2Data
            val block = dataCw.copyOfRange(offset, offset + len)
            offset += len
            dataBlocks.add(block)
            ecBlocks.add(rsRemainder(block, gen))
        }

        val out = IntArray(spec.totalCw)
        var outIdx = 0
        val maxDataLen = maxOf(spec.g1Data, spec.g2Data)
        for (i in 0 until maxDataLen) {
            for (block in dataBlocks) {
                if (i < block.size) out[outIdx++] = block[i]
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (ec in ecBlocks) {
                out[outIdx++] = ec[i]
            }
        }
        return out
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = IntArray(degree)
        poly[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            val next = IntArray(degree)
            for (j in 0 until degree) {
                val prev = if (j + 1 < degree) poly[j + 1] else 0
                next[j] = gfMul(poly[j], root) xor prev
            }
            poly = next
            root = gfMul(root, 0x02)
        }
        return poly
    }

    private fun rsRemainder(data: IntArray, divisor: IntArray): IntArray {
        val res = IntArray(divisor.size)
        for (b in data) {
            val factor = b xor res[0]
            System.arraycopy(res, 1, res, 0, res.size - 1)
            res[res.size - 1] = 0
            for (j in divisor.indices) {
                res[j] = res[j] xor gfMul(divisor[j], factor)
            }
        }
        return res
    }

    private fun setFunc(size: Int, x: Int, y: Int, dark: Boolean, modules: BooleanArray, isFunc: BooleanArray) {
        val idx = y * size + x
        modules[idx] = dark
        isFunc[idx] = true
    }

    private fun drawFinderPattern(size: Int, cx: Int, cy: Int, modules: BooleanArray, isFunc: BooleanArray) {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                if (x in 0 until size && y in 0 until size) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunc(size, x, y, dist != 2 && dist != 4, modules, isFunc)
                }
            }
        }
    }

    private fun drawAlignmentPattern(size: Int, cx: Int, cy: Int, modules: BooleanArray, isFunc: BooleanArray) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                setFunc(size, cx + dx, cy + dy, dist != 1, modules, isFunc)
            }
        }
    }

    private fun drawFunctionPatterns(version: Int, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
        // Timing patterns
        for (i in 0 until size) {
            setFunc(size, 6, i, i % 2 == 0, modules, isFunc)
            setFunc(size, i, 6, i % 2 == 0, modules, isFunc)
        }
        // 3 Finder patterns + separators
        drawFinderPattern(size, 3, 3, modules, isFunc)
        drawFinderPattern(size, size - 4, 3, modules, isFunc)
        drawFinderPattern(size, 3, size - 4, modules, isFunc)

        // Alignment patterns
        val pos = ALIGNMENT_POSITIONS[version]
        for (i in pos.indices) {
            for (j in pos.indices) {
                val isCornerFinder = (i == 0 && j == 0) ||
                    (i == 0 && j == pos.lastIndex) ||
                    (i == pos.lastIndex && j == 0)
                if (!isCornerFinder) {
                    drawAlignmentPattern(size, pos[i], pos[j], modules, isFunc)
                }
            }
        }

        // Reserve format info cells & dark module
        for (i in 0..8) {
            if (i != 6) {
                isFunc[8 * size + i] = true
                isFunc[i * size + 8] = true
            }
        }
        for (i in 0 until 8) {
            isFunc[8 * size + (size - 1 - i)] = true
        }
        for (i in 0 until 7) {
            isFunc[(size - 1 - i) * size + 8] = true
        }
        setFunc(size, 8, size - 8, true, modules, isFunc)

        // Version info blocks for version >= 7
        if (version >= 7) {
            var rem = version
            for (i in 0 until 12) rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                val a = size - 11 + i % 3
                val b = i / 3
                setFunc(size, a, b, dark, modules, isFunc)
                setFunc(size, b, a, dark, modules, isFunc)
            }
        }
    }

    private fun drawFormatBits(size: Int, mask: Int, modules: BooleanArray) {
        // EC Level L = 01
        val data = (0b01 shl 3) or mask
        var rem = data
        for (i in 0 until 10) rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) modules[8 * size + i] = ((bits ushr i) and 1) != 0
        modules[8 * size + 7] = ((bits ushr 6) and 1) != 0
        modules[8 * size + 8] = ((bits ushr 7) and 1) != 0
        modules[7 * size + 8] = ((bits ushr 8) and 1) != 0
        for (i in 9 until 15) modules[(14 - i) * size + 8] = ((bits ushr i) and 1) != 0

        for (i in 0 until 8) modules[8 * size + (size - 1 - i)] = ((bits ushr i) and 1) != 0
        for (i in 8 until 15) modules[(size - 15 + i) * size + 8] = ((bits ushr i) and 1) != 0
    }

    private fun placeDataBits(size: Int, dataBits: BooleanArray, modules: BooleanArray, isFunc: BooleanArray) {
        var bitIdx = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                for (j in 0 until 2) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    val idx = y * size + x
                    if (!isFunc[idx] && bitIdx < dataBits.size) {
                        modules[idx] = dataBits[bitIdx++]
                    }
                }
            }
            right -= 2
        }
    }

    private fun applyMask(size: Int, mask: Int, modules: BooleanArray, isFunc: BooleanArray) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunc[idx]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (y / 2 + x / 3) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                    else -> false
                }
                if (invert) modules[idx] = !modules[idx]
            }
        }
    }

    private fun computePenalty(size: Int, m: BooleanArray): Int {
        var penalty = 0
        // N1: adjacent same-color runs >= 5
        for (y in 0 until size) {
            var runColor = false
            var runLen = 0
            for (x in 0 until size) {
                val c = m[y * size + x]
                if (x == 0 || c != runColor) {
                    runColor = c
                    runLen = 1
                } else {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty++
                }
            }
        }
        for (x in 0 until size) {
            var runColor = false
            var runLen = 0
            for (y in 0 until size) {
                val c = m[y * size + x]
                if (y == 0 || c != runColor) {
                    runColor = c
                    runLen = 1
                } else {
                    runLen++
                    if (runLen == 5) penalty += 3 else if (runLen > 5) penalty++
                }
            }
        }
        // N2: 2x2 blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = m[y * size + x]
                if (m[y * size + x + 1] == c && m[(y + 1) * size + x] == c && m[(y + 1) * size + x + 1] == c) {
                    penalty += 3
                }
            }
        }
        // N4: dark ratio balance
        var darkCount = 0
        for (b in m) if (b) darkCount++
        val pct = (darkCount * 100) / (size * size)
        penalty += kotlin.math.abs(pct - 50) / 5 * 10
        return penalty
    }
}
