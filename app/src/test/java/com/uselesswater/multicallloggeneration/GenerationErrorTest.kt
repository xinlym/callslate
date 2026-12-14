package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationErrorTest {
    private val batch = CallBatch(
        numbers = listOf("2025550157", "2025550158", "2025550159"),
        startMillis = 0L,
        slots = listOf(CallSlot(30, 45), CallSlot(25, 60), CallSlot(20)),
        sim = 2, type = CallType.OUTGOING, ringSeconds = 0,
        durationLabel = "20 – 30 秒", intervalLabel = "45 – 60 秒"
    )

    @Test
    fun nestedProviderFailureKeepsTypesAndKnownColumnWithoutLeakingValuesOrSql() {
        val failure = IllegalStateException(
            "Account=privateAccountAlpha, ${batch.numbers.first()}",
            IllegalArgumentException(
                "Invalid column SUBSCRIPTION_ID: INSERT INTO calls (number, subscription_id) " +
                    "VALUES ('${batch.numbers[1]}', 'privateAccountBeta')"
            )
        )
        val report = GenerationError.write(1, failure).report(batch, "写入", listOf(failure.systemFeedback()))
        val visible = listOf(report.title, report.details, report.diagnostics).joinToString("\n")
        for (expected in listOf("IllegalStateException", "IllegalArgumentException", "系统不支持该字段", "subscription_id")) {
            assertTrue(expected, expected in visible)
        }
        for (secret in batch.numbers + listOf("privateAccountAlpha", "privateAccountBeta", "INSERT", "VALUES", "Invalid column")) {
            assertFalse(secret, visible.contains(secret, ignoreCase = true))
        }
    }

    @Test
    fun partialWritesReportOnlyConfirmedRowsAndNeverOfferToReplayTheBatch() {
        val failures = listOf(
            null to "WRITE_UNCONFIRMED",
            SecurityException() to "WRITE_ACCESS",
            IllegalArgumentException() to "WRITE_FAILED"
        )
        for ((failure, code) in failures) {
            val report = GenerationError.write(2, failure).report(batch, "写入", emptyList())
            assertTrue("第 3 条" in report.details)
            assertTrue("2/3 条" in report.diagnostics)
            assertTrue(code in report.diagnostics)
            assertEquals(failure is SecurityException, report.showSettings)
            assertNull(report.pending)
        }
    }

    @Test
    fun simProblemsAllowPreviewWithoutSimAndKeepTheOriginalDurationsAndGaps() {
        val problems = listOf(
            SimLookup.Denied to "SIM_ACCESS", SimLookup.Empty to "SIM_EMPTY",
            SimLookup.OtherSlot to "SIM_SLOT", SimLookup.NoAccount to "SIM_ACCOUNT",
            SimLookup.AccountRestricted to "SIM_REVERSE", SimLookup.ReferenceChanged to "SIM_REFERENCE",
            SimLookup.Failed to "SIM_QUERY"
        )
        for ((problem, code) in problems) {
            val report = GenerationError.sim(batch.sim, problem).report(batch, "选卡", emptyList())
            assertTrue(code in report.diagnostics)
            assertTrue("SIM 2" in report.diagnostics)
            assertTrue("0/3 条" in report.diagnostics)
            assertEquals(problem == SimLookup.Denied, report.showSettings)
            assertSame(batch, report.pending)
        }
    }

    @Test
    fun aRestrictedAccountCanBeSelectedWithoutExposingItsIdInTheReport() {
        val phone = PhoneAccountFields("privateCardId", "com.android.phone/com.android.services.telephony.TelephonyConnectionService")
        val trace = mutableListOf<String>()
        val scan = matchAccount(listOf(phone), {
            throw SecurityException("READ_PHONE_STATE ${it.id} ${batch.numbers.first()}")
        }, trace::add) { it }
        val error = org.junit.Assert.assertThrows(SimAccessException::class.java) {
            scan.resolve(SimEntry(1, 23), null)
        }
        val report = GenerationError.sim(2, error.problem)
            .report(batch, "匹配电话账户", trace).copy(choices = error.choices)
        assertEquals(setOf(phone), report.choices?.allowed)
        assertTrue("SIM_REVERSE" in report.diagnostics)
        assertTrue("SecurityException · read_phone_state" in report.diagnostics)
        assertFalse(phone.id in report.diagnostics)
        assertFalse(batch.numbers.first() in report.diagnostics)
        assertFalse(report.showSettings)
    }

    @Test
    fun callLogReadErrorsCannotBeResolvedByDroppingTheSimSelection() {
        val failures = listOf(
            SecurityException() to "LOG_ACCESS", EmptyLogResponse() to "LOG_NULL",
            NumberFormatException() to "LOG_DATA", IllegalStateException() to "LOG_CHECK"
        )
        for ((failure, code) in failures) {
            val report = GenerationError.read(failure).report(batch, "检查冲突", emptyList())
            assertTrue(code in report.diagnostics)
            assertNull(report.pending)
        }
    }
}
