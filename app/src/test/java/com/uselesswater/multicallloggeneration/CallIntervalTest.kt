package com.uselesswater.multicallloggeneration

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CallIntervalTest {
    @Test
    fun fixedGapStartsAfterTheCallOrMissedRingEnds() {
        val interval = CallInterval(10, 10)
        val range = TimeRange("30 秒", 30, 30)
        val start = 1_700_000_000_500L
        val types = listOf(
            CallType.OUTGOING,
            CallType.INCOMING,
            CallType.MISSED,
            CallType.REJECTED,
            CallType.OUTGOING_UNANSWERED
        )
        val slots = types.map { type ->
            val seconds = CallTypeUIState(type).calculateFinalDuration(range, ringDuration = 7)
            CallSlot(seconds, interval.sampleSeconds())
        } + CallSlot(1)
        val plan = scheduleCalls(start, slots, emptyList())
        assertEquals(listOf(30, 30, 7, 0, 0, 1), plan.map { it.durationSeconds })
        assertEquals(
            listOf(0L, 40_000L, 80_000L, 97_000L, 107_000L, 117_000L),
            plan.map { it.startMillis - start }
        )
    }

    @Test
    fun randomGapIsResampledForEachRecordAndIncludesBothBounds() {
        val interval = CallInterval(7, 8)
        val random = Random(42)
        val slots = List(33) { CallSlot(20, interval.sampleSeconds(random)) }
        val plan = scheduleCalls(0L, slots, emptyList())
        val steps = plan.zipWithNext { a, b -> b.startMillis - a.startMillis }
        assertEquals(setOf(27_000L, 28_000L), steps.toSet())
    }

    @Test
    fun zeroGapAndOneDayGapAreValid() {
        val slots = listOf(
            CallSlot(12, CallInterval(0, 0).sampleSeconds()),
            CallSlot(0, CallInterval(86_400, 86_400).sampleSeconds()),
            CallSlot(1)
        )
        val plan = scheduleCalls(0L, slots, emptyList())
        assertEquals(listOf(0L, 12_000L, 86_412_000L), plan.map { it.startMillis })
    }

    @Test
    fun invalidGapRangesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { CallInterval(-1, 10) }
        assertThrows(IllegalArgumentException::class.java) { CallInterval(10, 9) }
        assertThrows(IllegalArgumentException::class.java) { CallInterval(0, 86_401) }
    }
}
