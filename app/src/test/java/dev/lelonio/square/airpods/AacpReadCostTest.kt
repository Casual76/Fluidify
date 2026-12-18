// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square.airpods

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class AacpReadCostTest {
    private fun head(i: Int) = ByteArray(72).also {
        byteArrayOf(4, 0, 4, 0, 0x17, 0).copyInto(it)
        it[10] = 0x46
        it[51] = i.toByte()
        it[53] = (-i).toByte()
        it[54] = -1
    }

    @Test fun standaloneAndPackedSamplesHaveTheSameOrderSignsAndPayloadBoundaries() {
        val samples = (1..64).map(::head)
        val packed = samples.fold(ByteArray(0), ByteArray::plus)
        val single = samples.flatMap { AacpCodec.decodeSdu(it) }
        val seen = mutableListOf<AacpRxFrame>()
        val original = packed.clone()
        assertEquals(single, AacpCodec.decodeSdu(packed) { seen += it })
        assertArrayEquals(original, packed)
        assertEquals(64, seen.size)
        assertTrue(seen.all { it.byteCount == 72 && it.bytes.isEmpty() })
        assertEquals(single, AacpCodec.decodeSdu(packed))
        single.forEachIndexed { index, event ->
            val sample = (event as AacpEvent.Head).sample
            assertEquals(index + 1, sample.horizontal)
            assertEquals(-index - 1, sample.vertical)
        }
    }

    @Test fun aControlAfterPaddingAndAHeadBeforeATruncatedFrameKeepTheirBoundaries() {
        val ear = byteArrayOf(4, 0, 4, 0, 6, 0, 1, 2)
        val mode = AacpCodec.mode(ListeningMode.ANC)
        val chain = ear + ByteArray(5) + mode + head(5) + mode.copyOf(8)
        val seen = mutableListOf<AacpRxFrame>()
        val result = AacpCodec.decodeSdu(chain) { seen += it }
        assertEquals(listOf(8, 11, 72, 8), seen.map { it.byteCount })
        assertEquals(AacpCodec.decodeSdu(ear).single(), result.first())
        assertEquals(AacpEvent.Mode(ListeningMode.ANC), result[1])
        assertEquals(AacpCodec.decodeSdu(head(5)).single(), result[2])
        assertEquals(AacpEvent.Unknown(9, 8, "Truncated frame"), result.last())
        assertEquals(result, AacpCodec.decodeSdu(chain))
    }

    // HotSpot bytes on this thread, not wall time or a prediction of phone RAM.
    @Test fun allocationPerHeadSampleStaysBoundedWhenFramesArePacked() {
        // Android's compile-time stubs omit the host VM management interfaces.
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val type = runCatching { Class.forName("com.sun.management.ThreadMXBean") }.getOrNull()
        assumeTrue(type != null && type.isInstance(bean) &&
            type.getMethod("isThreadAllocatedMemoryEnabled").invoke(bean) == true)
        val allocated = type!!.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val id = Thread.currentThread().id
        fun measure(count: Int): Long {
            val input = (1..count).fold(ByteArray(0)) { bytes, i -> bytes + head(i) }
            val iterations = 8_192 / count
            repeat(2_048 / count) { AacpCodec.decodeSdu(input) }
            val start = allocated.invoke(bean, id) as Long
            var total = 0
            repeat(iterations) { total += AacpCodec.decodeSdu(input).size }
            val bytes = (allocated.invoke(bean, id) as Long) - start
            assertEquals(8_192, total)
            return bytes / total
        }
        val one = measure(1)
        val packed = measure(32)
        println("AACP bytes/sample single=$one packed32=$packed")
        assertTrue("A packed frame must not copy all following frames (single=$one packed=$packed)",
            packed <= one + 256)
    }
}
