package com.uselesswater.multicallloggeneration

import android.database.MatrixCursor
import android.provider.CallLog.Calls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24])
class SimWriteCheckTest {
    private val phone = PhoneAccountFields("private-account", "phone/.Service")
    private val marker = SimMarker("sim_slot_index", 0)
    private val standard = arrayOf(Calls._ID, Calls.PHONE_ACCOUNT_ID, Calls.PHONE_ACCOUNT_COMPONENT_NAME)

    @Test
    fun providerThatRequiresIdSelectionCanReturnConfirmedFieldsInAnyOrder() {
        val result = verifyWrittenSim(203L, phone, listOf(marker)) { columns, itemUri ->
            assertEquals((standard + marker.column).toList(), columns.toList())
            if (itemUri) throw IllegalArgumentException("unsupported item")
            MatrixCursor(columns.reversedArray()).apply {
                addRow(arrayOf(0, phone.component, phone.id, 203L))
            }
        }
        assertTrue(result.matched)
        assertTrue("sim_slot_index：一致" in result.details)
        assertFalse(phone.id in result.details)
        assertFalse(phone.component in result.details)
    }

    @Test
    fun nullZeroAndMissingSlotAreDistinctAndWrongAccountValuesAreRedacted() {
        for (value in listOf(null, 1, "unavailable")) {
            val result = verifyWrittenSim(203L, phone, listOf(marker)) { columns, _ ->
                if (value == "unavailable") {
                    MatrixCursor(standard).apply { addRow(arrayOf(203L, phone.id, phone.component)) }
                } else {
                    MatrixCursor(columns).apply { addRow(arrayOf(203L, phone.id, phone.component, value)) }
                }
            }
            assertFalse(result.matched)
            assertTrue("sim_slot_index" in result.details)
        }
        val changed = verifyWrittenSim(203L, phone, emptyList()) { columns, _ ->
            MatrixCursor(columns).apply { addRow(arrayOf(203L, "other-private", null)) }
        }
        assertFalse(changed.matched)
        assertTrue("电话账户：不一致" in changed.details)
        assertTrue("账户组件：为空" in changed.details)
        assertFalse("other-private" in changed.details)
    }

    @Test
    fun restrictedColumnsStillShowStandardAccountResultWithoutRawException() {
        val result = verifyWrittenSim(203L, phone, listOf(marker)) { columns, _ ->
            if (marker.column in columns) throw SecurityException("private-value 2025550158")
            MatrixCursor(columns).apply { addRow(arrayOf(203L, phone.id, phone.component)) }
        }
        assertFalse(result.matched)
        assertTrue("电话账户：一致" in result.details)
        assertTrue("SecurityException" in result.details)
        assertFalse("private-value" in result.details)
        assertFalse("2025550158" in result.details)
    }

    @Test
    fun wrongRowOrAmbiguousResultsNeverConfirmAnInsert() {
        for (ids in listOf(emptyList(), listOf(204L), listOf(203L, 204L))) {
            val result = verifyWrittenSim(203L, phone, emptyList()) { columns, _ ->
                MatrixCursor(columns).apply {
                    ids.forEach { id -> addRow(arrayOf(id, phone.id, phone.component)) }
                }
            }
            assertFalse(result.matched)
            assertFalse("204" in result.details)
        }
    }
}
