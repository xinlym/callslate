package com.uselesswater.multicallloggeneration

import android.provider.CallLog.Calls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferenceCallTest {
    private val first = PhoneAccountFields("alpha", "phone/.Service")
    private val second = PhoneAccountFields("beta", "phone/.Service")
    private val filter = ReferenceCallFilter(setOf(first, second), now = 1_000_000L)

    private fun record(
        time: Long,
        phone: PhoneAccountFields = first,
        seconds: Long = 10,
        type: Int = Calls.OUTGOING_TYPE
    ) = filter.add(time, seconds, type, phone.id, phone.component)

    @Test
    fun onlyEndedCallsWithExactCurrentAccountsAreOffered() {
        record(0)
        record(1_001_000L)
        record(999_000L)
        record(1000L, seconds = Long.MAX_VALUE)
        record(2000L, seconds = 0)
        record(3000L, type = Calls.MISSED_TYPE)
        record(4000L, type = Calls.REJECTED_TYPE)
        record(5000L, first.copy(component = "other/.Service"))
        record(6000L, first.copy(id = "old"))
        filter.add(7000L, 10, Calls.INCOMING_TYPE, null, first.component)
        assertTrue(filter.results().isEmpty())
        record(990_000L, second, type = Calls.INCOMING_TYPE)
        assertEquals(listOf(ReferenceCall(990_000L, 10, false, second)), filter.results())
    }

    @Test
    fun sameVisibleTimeDirectionAndDurationMustPointToOneAccount() {
        record(1001L)
        record(1980L, second)
        record(1999L)
        record(2010L, first.copy(id = "old"))
        record(2040L)
        record(1100L, second, type = Calls.INCOMING_TYPE)
        record(1200L, seconds = 15)
        record(1300L, seconds = 15)
        assertEquals(
            listOf(ReferenceCall(1300L, 15, true, first), ReferenceCall(1100L, 10, false, second)),
            filter.results()
        )
    }

    @Test
    fun lessUsedCardRemainsAvailableEvenAfterThirtyMoreRecentCalls() {
        record(1000L, second)
        for (i in 2..42) record(i * 1000L)
        val calls = filter.results()
        assertEquals(30, calls.size)
        assertEquals(ReferenceCall(1000L, 10, true, second), calls.last())
        assertEquals((42 downTo 14).map { it * 1000L }, calls.dropLast(1).map { it.dateMillis })
    }
}
