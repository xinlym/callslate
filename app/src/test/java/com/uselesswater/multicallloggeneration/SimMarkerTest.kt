package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SimMarkerTest {
    @Test
    fun unspecifiedNeedsNoSimDataOrColumnCheck() {
        assertNull(selectSimMarker(Constants.SIM_UNSPECIFIED, true) {
            error("不指定时不应查询卡槽字段")
        })
    }

    @Test
    fun directSlotIndexIsZeroBasedAndPreferredOverManufacturerField() {
        for (sim in 1..2) {
            assertEquals(SimMarker("sim_slot_index", sim - 1), selectSimMarker(sim, true) { true })
        }
    }

    @Test
    fun legacyMarkerIsOnlyUsedWhenSupportedByBothDeviceAndCallLog() {
        for (sim in 1..2) {
            assertEquals(SimMarker("simid", sim), selectSimMarker(sim, true) { it == "simid" })
            assertNull(selectSimMarker(sim, false) { it == "simid" })
            assertNull(selectSimMarker(sim, true) { false })
        }
    }

    @Test
    fun accountIdIsNotASlotNumber() {
        assertNull(selectSimMarker(2, true) { it == "subscription_id" || it == "subscription_component_name" })
    }
}
