package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CallScheduleTest {
    private fun time(hour: Int, minute: Int, second: Int = 0) =
        ((hour * 60 + minute) * 60 + second) * 1000L

    @Test
    fun noonCallDefersTheBatchWithoutResamplingDurationsOrGaps() {
        val existing = listOf(BusyCall(time(12, 0), 1800))
        val slots = listOf(CallSlot(180, 45), CallSlot(22, 10), CallSlot(55))
        val plan = scheduleCalls(time(12, 5), slots, existing)

        assertEquals(listOf(time(12, 30), time(12, 33, 45), time(12, 34, 17)), plan.map { it.startMillis })
        assertEquals(listOf(time(12, 5), time(12, 33, 45), time(12, 34, 17)), plan.map { it.requestedMillis })
        assertEquals(listOf(180, 22, 55), plan.map { it.durationSeconds })
    }

    @Test
    fun exactFitIsAllowedButOneExtraSecondRequiresMovingTheWholeCall() {
        val existing = listOf(BusyCall(time(12, 0), 1800))
        val start = time(11, 59)
        assertEquals(start, scheduleCalls(start, listOf(CallSlot(60)), existing).single().startMillis)
        assertEquals(time(12, 30), scheduleCalls(start, listOf(CallSlot(61)), existing).single().startMillis)
    }

    @Test
    fun unsortedOverlapsAndShortGapsAreSkippedAcrossMidnight() {
        val existing = listOf(
            BusyCall(time(24, 3), 60),
            BusyCall(time(23, 56), 360),
            BusyCall(time(23, 55), 120)
        )
        // 00:02 至 00:03 的空档不足以容纳 90 秒通话。
        val plan = scheduleCalls(time(23, 54), listOf(CallSlot(90)), existing)
        assertEquals(time(24, 4), plan.single().startMillis)
    }

    @Test
    fun zeroDurationReservesOneSecondWithoutAddingItToPositiveGaps() {
        val slots = listOf(CallSlot(0), CallSlot(0, 5), CallSlot(10))
        val existing = listOf(BusyCall(0L, 0L), BusyCall(8_000L, 0L))
        val plan = scheduleCalls(0L, slots, existing)
        assertEquals(7_000L, plan.last().requestedMillis)
        assertEquals(listOf(1_000L, 2_000L, 9_000L), plan.map { it.startMillis })
        assertEquals(listOf(0, 0, 10), plan.map { it.durationSeconds })
    }

    @Test
    fun invalidHistoryIsRejectedInsteadOfLeavingAnApparentGap() {
        assertThrows(IllegalArgumentException::class.java) { BusyCall(0L, -1L) }
        assertThrows(IllegalArgumentException::class.java) { BusyCall(0L, Long.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { BusyCall(Long.MAX_VALUE, 0L) }
    }

    @Test
    fun endAndGapOverflowAreRejectedEvenWhenTheOriginalCallFits() {
        val start = Long.MAX_VALUE - 1_000L
        assertThrows(IllegalArgumentException::class.java) {
            scheduleCalls(start, listOf(CallSlot(1)), listOf(BusyCall(start, 1)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            scheduleCalls(start, listOf(CallSlot(1, 1), CallSlot(1)), emptyList())
        }
    }
}
