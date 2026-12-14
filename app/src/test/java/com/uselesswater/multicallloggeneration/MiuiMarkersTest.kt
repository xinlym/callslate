package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class MiuiMarkersTest {
    private val entry = SimEntry(0, 37)
    private val phone = PhoneAccountFields("private-account", "phone/.Service")
    private val call = ReferenceCall(1000, 10, true, phone)
    private val trace = mutableListOf<String>()

    private fun evidence(reference: ReferenceCall? = null) =
        MiuiMarkerEvidence(entry, phone, reference, 100_000L)

    @Test
    fun manualSelectionUsesOnlyTheExactReferenceAndPreservesZero() {
        val evidence = evidence(call)
        for (other in listOf(
            call.copy(dateMillis = 1001), call.copy(durationSeconds = 9), call.copy(outgoing = false),
            call.copy(phone = phone.copy(id = "other")), call.copy(phone = phone.copy(component = "voip"))
        )) evidence.add(other) { error("不应读取其他通话的卡标") }
        evidence.add(call) { mapOf("simid" to "0", "sim_slot_index" to "0", "number" to "123")[it] }
        assertEquals(listOf(SimMarker("simid", 0), SimMarker("sim_slot_index", 0)), evidence.result(trace::add))
    }

    @Test
    fun automaticMatchingSkipsWrongAccountsUnansweredAndOngoingCalls() {
        val evidence = evidence()
        for (other in listOf(
            call.copy(dateMillis = 0), call.copy(durationSeconds = 0), call.copy(dateMillis = 99_000),
            call.copy(dateMillis = 101_000), call.copy(durationSeconds = Long.MAX_VALUE),
            call.copy(phone = phone.copy(id = "other")), call.copy(phone = phone.copy(component = "voip"))
        )) evidence.add(other) { error("无效参考通话") }
        assertTrue(evidence.result(trace::add).isEmpty())
    }

    @Test
    fun inconsistentFieldsStayExcludedWhileMissingValuesAreIgnored() {
        val evidence = evidence()
        listOf("3", "5", "3").forEachIndexed { index, sim ->
            val sub = listOf(null, "-1", "37")[index]
            evidence.add(call.copy(dateMillis = 1000L - index)) { mapOf("sim_id" to sim, "sub_id" to sub)[it] }
        }
        assertEquals(listOf(SimMarker("sub_id", 37)), evidence.result(trace::add))
    }

    @Test
    fun wrongExplicitSlotInvalidatesEvenPlausibleVendorMarkers() {
        for (field in listOf("slot_index", "sim_slot_index")) {
            val evidence = evidence(call)
            evidence.add(call) { mapOf("simid" to "7", field to "1")[it] }
            val failure = assertThrows(SimAccessException::class.java) { evidence.result(trace::add) }
            assertEquals(SimLookup.ReferenceChanged, failure.problem)
        }
    }

    @Test
    fun rememberedMarkerWinsOverARecentCallWithAMissingOrDefaultFlag() {
        val expected = listOf(SimMarker("simid", 37))
        val evidence = MiuiMarkerEvidence(entry, phone, null, 100_000L) { it == expected }
        repeat(32) { index -> evidence.add(call.copy(dateMillis = 9000L - index)) { if (it == "simid") "0" else null } }
        assertTrue(evidence.result(trace::add).isEmpty())
        evidence.add(call) { if (it == "simid") "37" else null }
        assertEquals(expected, evidence.result(trace::add))
    }

    @Test
    fun outOfRangeIdentifiersAreNotTruncatedOrLogged() {
        val evidence = evidence()
        evidence.add(call) { mapOf("simid" to "2147483648", "sub_id" to "123456789012345678901", "slot_id" to "31")[it] }
        assertEquals(listOf(SimMarker("slot_id", 31)), evidence.result(trace::add))
        val report = trace.joinToString()
        assertTrue("超出整数范围 2 项" in report)
        for (secret in listOf("2147483648", "123456789012345678901", "31", phone.id, phone.component)) {
            assertFalse(secret in report)
        }
    }
}
