package com.ounben.amaradio.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Minimal pure-Kotlin ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level L, Versions 1..10).
 * Keeps zero external dependencies while generating scannable QR matrices for TV URL handoff.
 */
internal class TvQrMatrix(
    val size: Int,
    val modules: BooleanArray
) {
    fun get(row: Int, col: Int): Boolean = modules[row * size + col]
}

internal object TvQrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val group1Blocks: Int,
        val group1DataCodewords: Int,
        val group2Blocks: Int,
        val group2DataCodewords: Int,
        val alignmentCenters: IntArray
    ) {
        val totalDataCodewords: Int
            get() = group1Blocks * group1DataCodewords + group2Blocks * group2DataCodewords

        val charCountBits: Int
            get() = if (version <= 9) 8 else 16

        val maxBytePayload: Int
            get() = (totalDataCodewords * 8 - 4 - charCountBits) / 8
    }

    // ISO/IEC 18004 Table 9 (Error Correction Level L) & Annex E alignment coordinates
    private val VERSION_SPECS = arrayOf(
        VersionSpec(1, 26, 7, 1, 19, 0, 0, intArrayOf()),
        VersionSpec(2, 44, 10, 1, 34, 0, 0, intArrayOf(6, 18)),
        VersionSpec(3, 70, 15, 1, 55, 0, 0, intArrayOf(6, 22)),
        VersionSpec(4, 100, 20, 1, 80, 0, 0, intArrayOf(6, 26)),
        VersionSpec(5, 134, 26, 1, 108, 0, 0, intArrayOf(6, 30)),
        VersionSpec(6, 172, 18, 2, 68, 0, 0, intArrayOf(6, 34)),
        VersionSpec(7, 196, 20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 242, 24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
        VersionSpec(9, 292, 30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
        VersionSpec(10, 346, 18, 2, 68, 2, 69, intArrayOf(6, 28, 50))
    )

    private const val ECC_L_FORMAT_BITS = 0b01

    fun encode(text: String): TvQrMatrix? {
        val rawBytes = text.toByteArray(Charsets.UTF_8)
        if (rawBytes.isEmpty()) return null

        val maxPayload = VERSION_SPECS.last().maxBytePayload
        val payload = if (rawBytes.size <= maxPayload) {
            rawBytes
        } else {
            truncateUtf8(text, maxPayload)
        }
        val spec = VERSION_SPECS.firstOrNull { payload.size <= it.maxBytePayload } ?: return null
        val dataCodewords = encodeByteSegment(payload, spec)
        val allCodewords = addEccAndInterleave(dataCodewords, spec)

        val size = 17 + 4 * spec.version
        val isFunction = BooleanArray(size * size)
        val baseModules = BooleanArray(size * size)

        drawFunctionPatterns(spec, size, baseModules, isFunction)
        drawCodewords(allCodewords, size, baseModules, isFunction)

        var bestPenalty = Int.MAX_VALUE
        var bestModules = baseModules

        for (mask in 0 until 8) {
            val candidate = baseModules.copyOf()
            applyMask(mask, size, candidate, isFunction)
            drawFormatBits(mask, size, candidate, isFunction)
            val penalty = computePenaltyScore(size, candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestModules = candidate
            }
        }
        return TvQrMatrix(size = size, modules = bestModules)
    }

    private fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        val out = StringBuilder()
        var byteCount = 0
        for (ch in text) {
            val chBytes = ch.toString().toByteArray(Charsets.UTF_8).size
            if (byteCount + chBytes > maxBytes) break
            out.append(ch)
            byteCount += chBytes
        }
        return out.toString().toByteArray(Charsets.UTF_8)
    }

    private fun encodeByteSegment(payload: ByteArray, spec: VersionSpec): ByteArray {
        val totalBits = spec.totalDataCodewords * 8
        val bits = BooleanArray(totalBits)
        var pos = 0

        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                if (pos < totalBits) {
                    bits[pos++] = ((value ushr i) and 1) != 0
                }
            }
        }

        // Mode indicator: Byte mode = 0100
        appendBits(0b0100, 4)
        // Character count indicator
        appendBits(payload.size, spec.charCountBits)
        // Payload bytes
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }
        // Terminator (up to 4 zero bits)
        val terminatorBits = minOf(4, totalBits - pos)
        appendBits(0, terminatorBits)
        // Pad to byte boundary
        val alignBits = (8 - (pos % 8)) % 8
        appendBits(0, alignBits)

        // Pack into bytes and append alternating pad bytes 0xEC, 0x11
        val result = ByteArray(spec.totalDataCodewords)
        val writtenBytes = pos / 8
        for (i in 0 until writtenBytes) {
            var byteVal = 0
            for (bit in 0 until 8) {
                byteVal = (byteVal shl 1) or if (bits[i * 8 + bit]) 1 else 0
            }
            result[i] = byteVal.toByte()
        }
        var padIndex = 0
        for (i in writtenBytes until result.size) {
            result[i] = if (padIndex % 2 == 0) 0xEC.toByte() else 0x11.toByte()
            padIndex++
        }
        return result
    }

    internal fun rsComputeDivisor(degree: Int): ByteArray {
        val result = ByteArray(degree)
        result[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in 0 until degree) {
                result[j] = gfMul(result[j].toInt() and 0xFF, root).toByte()
                if (j + 1 < degree) {
                    result[j] = (result[j].toInt() xor result[j + 1].toInt()).toByte()
                }
            }
            root = gfMul(root, 0x02)
        }
        return result
    }

    internal fun rsComputeRemainder(data: ByteArray, divisor: ByteArray): ByteArray {
        val result = ByteArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() xor result[0].toInt()) and 0xFF
            System.arraycopy(result, 1, result, 0, result.size - 1)
            result[result.size - 1] = 0
            for (i in divisor.indices) {
                result[i] = (result[i].toInt() xor gfMul(divisor[i].toInt() and 0xFF, factor)).toByte()
            }
        }
        return result
    }

    private fun gfMul(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private fun addEccAndInterleave(data: ByteArray, spec: VersionSpec): ByteArray {
        val numBlocks = spec.group1Blocks + spec.group2Blocks
        val divisor = rsComputeDivisor(spec.ecCodewordsPerBlock)
        val dataBlocks = ArrayList<ByteArray>(numBlocks)
        val eccBlocks = ArrayList<ByteArray>(numBlocks)

        var offset = 0
        repeat(spec.group1Blocks) {
            val block = data.copyOfRange(offset, offset + spec.group1DataCodewords)
            offset += spec.group1DataCodewords
            dataBlocks.add(block)
            eccBlocks.add(rsComputeRemainder(block, divisor))
        }
        repeat(spec.group2Blocks) {
            val block = data.copyOfRange(offset, offset + spec.group2DataCodewords)
            offset += spec.group2DataCodewords
            dataBlocks.add(block)
            eccBlocks.add(rsComputeRemainder(block, divisor))
        }

        val maxDataLen = maxOf(spec.group1DataCodewords, spec.group2DataCodewords)
        val result = ByteArray(spec.totalCodewords)
        var outPos = 0
        for (i in 0 until maxDataLen) {
            for (block in dataBlocks) {
                if (i < block.size) {
                    result[outPos++] = block[i]
                }
            }
        }
        for (i in 0 until spec.ecCodewordsPerBlock) {
            for (ecc in eccBlocks) {
                result[outPos++] = ecc[i]
            }
        }
        return result
    }

    private fun setFunction(
        row: Int,
        col: Int,
        isDark: Boolean,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        val idx = row * size + col
        modules[idx] = isDark
        isFunction[idx] = true
    }

    private fun drawFunctionPatterns(
        spec: VersionSpec,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        // Timing patterns
        for (i in 0 until size) {
            val dark = (i % 2 == 0)
            setFunction(6, i, dark, size, modules, isFunction)
            setFunction(i, 6, dark, size, modules, isFunction)
        }

        // Three finder patterns + white separators
        drawFinderPattern(3, 3, size, modules, isFunction)
        drawFinderPattern(3, size - 4, size, modules, isFunction)
        drawFinderPattern(size - 4, 3, size, modules, isFunction)

        // Alignment patterns
        val centers = spec.alignmentCenters
        for (i in centers.indices) {
            for (j in centers.indices) {
                val isFinderCorner = (i == 0 && j == 0) ||
                    (i == 0 && j == centers.lastIndex) ||
                    (i == centers.lastIndex && j == 0)
                if (!isFinderCorner) {
                    drawAlignmentPattern(centers[i], centers[j], size, modules, isFunction)
                }
            }
        }

        // Reserve format info modules (overwritten with actual bits after masking)
        drawFormatBits(0, size, modules, isFunction)

        // Version info (versions 7..10)
        if (spec.version >= 7) {
            drawVersionBits(spec.version, size, modules, isFunction)
        }
    }

    private fun drawFinderPattern(
        centerRow: Int,
        centerCol: Int,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val r = centerRow + dy
                val c = centerCol + dx
                if (r in 0 until size && c in 0 until size) {
                    val dist = maxOf(abs(dx), abs(dy))
                    val dark = dist != 2 && dist != 4
                    setFunction(r, c, dark, size, modules, isFunction)
                }
            }
        }
    }

    private fun drawAlignmentPattern(
        centerRow: Int,
        centerCol: Int,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dist = maxOf(abs(dx), abs(dy))
                setFunction(centerRow + dy, centerCol + dx, dist != 1, size, modules, isFunction)
            }
        }
    }

    internal fun computeFormatBits(mask: Int): Int {
        val data = (ECC_L_FORMAT_BITS shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    internal fun computeVersionBits(version: Int): Int {
        var rem = version
        repeat(12) {
            rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
        }
        return (version shl 12) or rem
    }

    private fun drawFormatBits(
        mask: Int,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        val bits = computeFormatBits(mask)
        fun bit(i: Int): Boolean = ((bits ushr i) and 1) != 0

        // First copy around top-left finder
        for (i in 0..5) {
            setFunction(i, 8, bit(i), size, modules, isFunction)
        }
        setFunction(7, 8, bit(6), size, modules, isFunction)
        setFunction(8, 8, bit(7), size, modules, isFunction)
        setFunction(8, 7, bit(8), size, modules, isFunction)
        for (i in 9 until 15) {
            setFunction(8, 14 - i, bit(i), size, modules, isFunction)
        }

        // Second copy (top-right + bottom-left) + fixed dark module
        for (i in 0 until 8) {
            setFunction(8, size - 1 - i, bit(i), size, modules, isFunction)
        }
        for (i in 8 until 15) {
            setFunction(size - 15 + i, 8, bit(i), size, modules, isFunction)
        }
        setFunction(size - 8, 8, true, size, modules, isFunction)
    }

    private fun drawVersionBits(
        version: Int,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        val bits = computeVersionBits(version)
        for (i in 0 until 18) {
            val dark = ((bits ushr i) and 1) != 0
            val a = size - 11 + i % 3
            val b = i / 3
            setFunction(b, a, dark, size, modules, isFunction)
            setFunction(a, b, dark, size, modules, isFunction)
        }
    }

    private fun drawCodewords(
        codewords: ByteArray,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        var bitIndex = 0
        val totalBits = codewords.size * 8
        var right = size - 1
        var upward = true

        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                val row = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val col = right - j
                    val idx = row * size + col
                    if (!isFunction[idx] && bitIndex < totalBits) {
                        val byteVal = codewords[bitIndex ushr 3].toInt() and 0xFF
                        modules[idx] = ((byteVal ushr (7 - (bitIndex and 7))) and 1) != 0
                        bitIndex++
                    }
                }
            }
            upward = !upward
            right -= 2
        }
    }

    private fun applyMask(
        mask: Int,
        size: Int,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        for (row in 0 until size) {
            for (col in 0 until size) {
                val idx = row * size + col
                if (isFunction[idx]) continue
                val invert = when (mask) {
                    0 -> (row + col) % 2 == 0
                    1 -> row % 2 == 0
                    2 -> col % 3 == 0
                    3 -> (row + col) % 3 == 0
                    4 -> (row / 2 + col / 3) % 2 == 0
                    5 -> (row * col) % 2 + (row * col) % 3 == 0
                    6 -> ((row * col) % 2 + (row * col) % 3) % 2 == 0
                    7 -> ((row + col) % 2 + (row * col) % 3) % 2 == 0
                    else -> false
                }
                if (invert) {
                    modules[idx] = !modules[idx]
                }
            }
        }
    }

    private fun computePenaltyScore(size: Int, modules: BooleanArray): Int {
        var penalty = 0

        // Rule 1: Adjacent modules in row/column with same color
        for (row in 0 until size) {
            var runColor = modules[row * size]
            var runLen = 1
            for (col in 1 until size) {
                val c = modules[row * size + col]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (col in 0 until size) {
            var runColor = modules[col]
            var runLen = 1
            for (row in 1 until size) {
                val c = modules[row * size + col]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // Rule 2: 2x2 blocks of same color
        for (row in 0 until size - 1) {
            for (col in 0 until size - 1) {
                val c = modules[row * size + col]
                if (c == modules[row * size + col + 1] &&
                    c == modules[(row + 1) * size + col] &&
                    c == modules[(row + 1) * size + col + 1]
                ) {
                    penalty += 3
                }
            }
        }

        // Rule 3: Finder-like 1:1:3:1:1 patterns with 4 light modules on either side
        for (row in 0 until size) {
            for (col in 0 until size - 6) {
                val base = row * size + col
                if (modules[base] && !modules[base + 1] && modules[base + 2] &&
                    modules[base + 3] && modules[base + 4] && !modules[base + 5] && modules[base + 6]
                ) {
                    val lightBefore = col >= 4 && !modules[base - 1] && !modules[base - 2] &&
                        !modules[base - 3] && !modules[base - 4]
                    val lightAfter = col + 10 < size && !modules[base + 7] && !modules[base + 8] &&
                        !modules[base + 9] && !modules[base + 10]
                    if (lightBefore || lightAfter) penalty += 40
                }
            }
        }
        for (col in 0 until size) {
            for (row in 0 until size - 6) {
                if (modules[row * size + col] && !modules[(row + 1) * size + col] &&
                    modules[(row + 2) * size + col] && modules[(row + 3) * size + col] &&
                    modules[(row + 4) * size + col] && !modules[(row + 5) * size + col] &&
                    modules[(row + 6) * size + col]
                ) {
                    val lightBefore = row >= 4 && !modules[(row - 1) * size + col] &&
                        !modules[(row - 2) * size + col] && !modules[(row - 3) * size + col] &&
                        !modules[(row - 4) * size + col]
                    val lightAfter = row + 10 < size && !modules[(row + 7) * size + col] &&
                        !modules[(row + 8) * size + col] && !modules[(row + 9) * size + col] &&
                        !modules[(row + 10) * size + col]
                    if (lightBefore || lightAfter) penalty += 40
                }
            }
        }

        // Rule 4: Balance of dark and light modules
        var darkCount = 0
        for (m in modules) {
            if (m) darkCount++
        }
        val total = size * size
        val k = (abs(darkCount * 20 - total * 10) + total - 1) / total - 1
        if (k > 0) penalty += k * 10

        return penalty
    }
}

/**
 * Renders a high-contrast QR Code with a standard 4-module white quiet zone so smartphone cameras
 * scan it reliably from a 10-foot living-room distance in both dark and light themes.
 */
@Composable
fun TvQrCodeImage(
    content: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(content) { TvQrCodeGenerator.encode(content) }
    val shape = RoundedCornerShape(4.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Solid white background + 4-module quiet zone required by QR scanners
            drawRect(color = Color.White, size = size)
            if (matrix == null) return@Canvas

            val quietZone = 4
            val totalModules = matrix.size + quietZone * 2
            val cellSize = minOf(size.width, size.height) / totalModules
            val offsetX = (size.width - cellSize * totalModules) / 2f
            val offsetY = (size.height - cellSize * totalModules) / 2f

            for (row in 0 until matrix.size) {
                for (col in 0 until matrix.size) {
                    if (matrix.get(row, col)) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(
                                x = offsetX + (col + quietZone) * cellSize,
                                y = offsetY + (row + quietZone) * cellSize
                            ),
                            // Tiny 0.5px overlap prevents subpixel anti-alias hairlines between modules
                            size = Size(cellSize + 0.5f, cellSize + 0.5f)
                        )
                    }
                }
            }
        }
    }
}
