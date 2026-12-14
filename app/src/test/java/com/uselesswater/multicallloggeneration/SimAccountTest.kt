package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SimAccountTest {
    private val primary = PhoneAccountFields("alpha", "com.android.phone/com.android.services.telephony.TelephonyConnectionService")
    private val secondary = primary.copy(id = "beta")

    private fun matchPrimary(vararg accounts: Pair<Int, PhoneAccountFields>) =
        matchAccount(accounts.toList(), { it.first == 17 }) { it.second }.verified.singleOrNull()

    @Test
    fun twoSlotsMappedButReverseLookupDeniedDoesNotAbortTheWholeAccountList() {
        val accounts = listOf(secondary, primary)
        for (sim in 1..2) {
            val entry = SimEntry(sim - 1, if (sim == 1) 17 else 23)
            val lookup = resolveSim(sim, { null }, { entry }) { emptyList() }
            assertEquals(SimLookup.Found(entry), lookup)
            val result = matchAccount(accounts, { throw SecurityException("READ_PHONE_STATE") }) { it }
            assertEquals(emptySet<PhoneAccountFields>(), result.verified)
            assertEquals(accounts.toSet(), result.restricted)
            val selected = if (sim == 1) primary else secondary
            val account = result.resolve(entry, VoiceDefault(entry, selected))
            assertEquals(selected, account.phone)
            assertEquals(true, account.viaDefault)
        }
    }

    @Test
    fun savedMatchOnlyReplacesARestrictedLookupAndNeverOverridesVerifiedData() {
        val entry = SimEntry(0, 17)
        val denied = matchAccount(listOf(secondary, primary), { throw SecurityException() }) { it }
        val reused = denied.resolve(entry, null, remembered = { primary })
        assertEquals(primary, reused.phone)
        assertEquals(true, reused.viaSaved)
        assertEquals(secondary, denied.resolve(entry, VoiceDefault(entry, secondary), remembered = { primary }).phone)
        val verified = matchAccount(listOf(primary, secondary), {
            if (it == primary) throw SecurityException()
            true
        }) { it }
        assertEquals(secondary, verified.resolve(entry, null, remembered = { primary }).phone)
        val failure = assertThrows(SimAccessException::class.java) {
            denied.resolve(entry, VoiceDefault(SimEntry(1, 30), primary), remembered = { primary })
        }
        assertEquals(setOf(secondary), failure.choices?.allowed)
    }

    @Test
    fun oneDeniedAccountMustNotHideAnIndependentlyVerifiedAccount() {
        val result = matchAccount(listOf(secondary, primary), {
            if (it == secondary) throw SecurityException("READ_PHONE_STATE")
            it == primary
        }) { it }
        assertEquals(primary, result.resolve(SimEntry(0, 17), null).phone)
    }

    @Test
    fun aRestrictedVoipAccountIsNeverOfferedOrUsedEvenWhenItIsTheDefault() {
        val entry = SimEntry(0, 17)
        val voip = primary.copy(component = "other.app/other.app.CallService")
        val scan = matchAccount(listOf(voip), { throw SecurityException() }) { it }
        val error = assertThrows(SimAccessException::class.java) {
            scan.resolve(entry, VoiceDefault(entry, voip))
        }
        assertEquals(SimLookup.AccountRestricted, error.problem)
        assertNull(error.choices)
    }

    @Test
    fun aDifferentDefaultOrAnExplicitNegativeNeverIdentifiesTheSelectedCard() {
        val selected = SimEntry(1, 23)
        val other = SimEntry(0, 17)
        val scan = matchAccount(listOf(primary, secondary), {
            if (it == primary) false else throw SecurityException()
        }) { it }
        for (default in listOf(null, VoiceDefault(other, primary), VoiceDefault(selected, primary))) {
            val error = assertThrows(SimAccessException::class.java) { scan.resolve(selected, default) }
            assertEquals(SimLookup.AccountRestricted, error.problem)
            assertEquals(setOf(secondary), error.choices?.allowed)
        }
    }

    @Test
    fun manualMatchRequiresAnUnchangedCardAndACurrentReference() {
        val entry = SimEntry(1, 23)
        val scan = matchAccount(listOf(secondary, primary), { throw SecurityException() }) { it }
        val call = ReferenceCall(1000, 10, true, secondary)
        val choice = ManualChoice(entry, call)
        assertEquals(secondary, scan.resolve(entry, null, choice) { listOf(call) }.phone)
        assertThrows(SimAccessException::class.java) { scan.resolve(entry, null, choice) { emptyList() } }
        assertThrows(SimAccessException::class.java) { scan.resolve(entry.copy(subscriptionId = 45), null, choice) { listOf(call) } }
        assertThrows(SimAccessException::class.java) { scan.resolve(entry, VoiceDefault(entry, primary), choice) { listOf(call) } }
        assertThrows(SimAccessException::class.java) { scan.resolve(entry, VoiceDefault(SimEntry(0, 17), secondary), choice) { listOf(call) } }
    }

    @Test
    fun reversedAccountsPreserveTheSelectedOpaqueIdAndComponent() {
        assertEquals(primary, matchPrimary(23 to secondary, 17 to primary, 17 to primary))
    }

    @Test
    fun ambiguousAbsentAndIncompleteAccountsNeverSelectTheFirstHandle() {
        assertNull(matchPrimary(17 to primary, 17 to secondary))
        assertNull(matchPrimary(23 to secondary))
        assertNull(matchPrimary(17 to primary.copy(component = ""), 17 to primary.copy(id = " ")))
    }

    private fun preview(sim: Int, account: SimAccount?): CallPreview {
        val batch = CallBatch(
            listOf("2025550157"), 0L, listOf(CallSlot(30)), sim,
            CallType.OUTGOING, 0, "30 秒", "0 秒"
        )
        return CallPreview(batch, listOf(PlannedCall(0L, 0L, 30)), account)
    }

    @Test
    fun previewRequiresTheSelectedSlotAndClearsTheAccountWhenUnspecified() {
        val account = SimAccount(SimEntry(0, 17), primary)
        assertEquals(account, preview(1, account).account)
        assertNull(preview(Constants.SIM_UNSPECIFIED, null).account)
        assertThrows(IllegalArgumentException::class.java) { preview(2, account) }
        assertThrows(IllegalArgumentException::class.java) { preview(1, null) }
        assertThrows(IllegalArgumentException::class.java) { preview(Constants.SIM_UNSPECIFIED, account) }
    }

    @Test
    fun evenMatchingSystemSlotIndicesCannotEnableUnsupportedSelections() {
        assertThrows(IllegalArgumentException::class.java) {
            preview(3, SimAccount(SimEntry(2, 17), primary))
        }
    }
}
