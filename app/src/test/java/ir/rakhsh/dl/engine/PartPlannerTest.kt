package ir.rakhsh.dl.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PartPlannerTest {

    @Test
    fun `ranges cover the file without gaps`() {
        val total = 40L * 1024 * 1024
        val ranges = PartPlanner.plan(total, connections = 8, smartSplit = true, rangesSupported = true)

        assertTrue(ranges.isNotEmpty())
        assertEquals(0L, ranges.first().first)
        assertEquals(total - 1, ranges.last().last)

        ranges.zipWithNext().forEach { (current, next) ->
            assertEquals(current.last + 1, next.first)
        }
        assertEquals(total, ranges.sumOf { it.last - it.first + 1 })
    }

    @Test
    fun `single connection still covers the whole file`() {
        val total = 20L * 1024 * 1024
        val ranges = PartPlanner.plan(total, connections = 1, smartSplit = true, rangesSupported = true)
        assertEquals(0L, ranges.first().first)
        assertEquals(total - 1, ranges.last().last)
        assertEquals(total, ranges.sumOf { it.last - it.first + 1 })
    }

    @Test
    fun `small files are never split`() {
        val total = 500L * 1024
        val ranges = PartPlanner.plan(total, connections = 16, smartSplit = true, rangesSupported = true)
        assertEquals(1, ranges.size)
        assertEquals(0L, ranges.single().first)
        assertEquals(total - 1, ranges.single().last)
    }

    @Test
    fun `exactly one megabyte stays a single complete part`() {
        val total = 1024L * 1024
        val ranges = PartPlanner.plan(total, connections = 16, smartSplit = true, rangesSupported = true)
        assertEquals(1, ranges.size)
        assertEquals(0L, ranges.single().first)
        assertEquals(total - 1, ranges.single().last)
        assertEquals(total, ranges.single().last - ranges.single().first + 1)
    }

    @Test
    fun `servers without range support get a single stream`() {
        val total = 200L * 1024 * 1024
        val ranges = PartPlanner.plan(total, connections = 16, smartSplit = true, rangesSupported = false)
        assertEquals(1, ranges.size)
    }

    @Test
    fun `fixed split uses the requested connection count`() {
        val total = 64L * 1024 * 1024
        val ranges = PartPlanner.plan(total, connections = 4, smartSplit = false, rangesSupported = true)
        assertEquals(4, ranges.size)
    }

    @Test
    fun `smart split stays within the chunk budget`() {
        val total = 2L * 1024 * 1024 * 1024
        val ranges = PartPlanner.plan(total, connections = 8, smartSplit = true, rangesSupported = true)
        assertTrue(ranges.size <= PartPlanner.MAX_CHUNKS)
        assertTrue(ranges.size >= 8)
        assertEquals(total, ranges.sumOf { it.last - it.first + 1 })
    }

    @Test
    fun `smaller part size splits the file into more pieces`() {
        val total = 8L * 1024 * 1024
        val oneMb = PartPlanner.plan(total, connections = 8, smartSplit = true, rangesSupported = true)
        val small = PartPlanner.plan(
            total,
            connections = 8,
            smartSplit = true,
            rangesSupported = true,
            minChunkBytes = 512L * 1024,
        )
        assertTrue(small.size > oneMb.size)
        assertEquals(total, small.sumOf { it.last - it.first + 1 })
    }

    @Test
    fun `part size is clamped to the supported range`() {
        val total = 4L * 1024 * 1024
        val tiny = PartPlanner.plan(
            total,
            connections = 8,
            smartSplit = true,
            rangesSupported = true,
            minChunkBytes = 1,
        )
        assertTrue(tiny.size <= (total / PartPlanner.SMALLEST_CHUNK_BYTES).toInt())
        assertEquals(total, tiny.sumOf { it.last - it.first + 1 })
    }
}
