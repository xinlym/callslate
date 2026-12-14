package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24])
class SimBindingStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val store get() = SimBindingStore(context)
    private val file get() = File(context.noBackupFilesDir, "sim-bindings-v1")
    private val first = SimEntry(0, 12345678)
    private val second = SimEntry(1, 87654321)
    private val a = PhoneAccountFields("private-card-alpha", "com.android.phone/com.android.services.telephony.TelephonyConnectionService")
    private val b = a.copy(id = "private-card-beta")
    private val available = setOf(b, a)

    @Test
    fun onlyMatchingMarkersForTheSameCardSurviveRestart() {
        val markers = listOf(SimMarker("simid", 730412), SimMarker("slot_index", 0))
        assertTrue(store.save(first, a, markers))
        assertEquals(a, store.match(first, available))
        val matcher = requireNotNull(store.markerMatcher(first, a))
        assertTrue(matcher(markers.reversed()))
        assertFalse(matcher(listOf(SimMarker("simid", 0))))
        assertNull(store.markerMatcher(first, b))
        assertFalse(file.readText().contains("730412"))
    }

    @Test
    fun bothSlotsSurviveRecreationAndCanBeForgottenIndividually() {
        assertTrue(store.save(first, a))
        assertTrue(store.save(second, b))
        assertEquals(a, store.match(first, available))
        assertEquals(b, store.match(second, available.reversed().toSet()))
        val persisted = file.readText()
        for (value in listOf(a.id, b.id, first.subscriptionId.toString(), second.subscriptionId.toString())) {
            assertFalse(persisted.contains(value))
        }
        assertTrue(store.forget(first.slotIndex))
        assertNull(store.match(first, available))
        assertEquals(b, store.match(second, available))
    }

    @Test
    fun changedSubscriptionOrMissingAccountInvalidatesTheBindingPermanently() {
        assertTrue(store.save(first, a))
        assertNull(store.match(first.copy(subscriptionId = 31), available))
        assertNull(store.match(first, available))
        assertTrue(store.save(first, a))
        assertNull(store.match(first, setOf(b)))
        assertNull(store.match(first, available))
    }

    @Test
    fun onlyAnExplicitValidReassignmentCanMoveAnAccountBetweenSlots() {
        assertTrue(store.save(first, a))
        assertFalse(store.save(second, a.copy(component = "other.app/.CallService")))
        assertFalse(store.save(second, a.copy(id = " ")))
        assertFalse(store.save(SimEntry(2, 42), a))
        assertEquals(a, store.match(first, available))
        assertTrue(store.save(second, a))
        assertNull(store.match(first, available))
        assertEquals(a, store.match(second, available))
    }

    @Test
    fun duplicateOrDamagedBindingsNeverIdentifyACardAndCanBeReplaced() {
        assertTrue(store.save(first, a))
        val row = file.readLines().first()
        file.writeText("$row\n$row")
        assertNull(store.match(first, available))
        file.writeText("truncated")
        assertNull(store.match(first, available))
        assertTrue(store.save(first, b))
        assertEquals(b, store.match(first, available))
    }
}
