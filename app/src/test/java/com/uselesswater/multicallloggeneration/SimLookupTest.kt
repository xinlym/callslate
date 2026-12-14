package com.uselesswater.multicallloggeneration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SimLookupTest {
    private val first = SimEntry(slotIndex = 0, subscriptionId = 17)
    private val second = SimEntry(slotIndex = 1, subscriptionId = 23)

    @Test
    fun directLookupUsesZeroBasedSlotEvenWhenTheListIsUnavailable() {
        val result = resolveSim(2, { slot ->
            assertEquals(1, slot)
            second
        }) { throw AssertionError("按槽查询成功后无需读取列表") }
        assertEquals(SimLookup.Found(second), result)
    }

    @Test
    fun fallbackMatchesTheSlotRegardlessOfListOrderOrSubscriptionId() {
        val result = resolveSim(1, { slot ->
            assertEquals(0, slot)
            null
        }) { listOf(second, first) }
        assertEquals(SimLookup.Found(first), result)
    }

    @Test
    fun unsupportedDirectQueryFallsBackToTheMatchingActiveSim() {
        val result = resolveSim(2, { throw UnsupportedOperationException() }) { listOf(first, second) }
        assertEquals(SimLookup.Found(second), result)
    }

    @Test
    fun aSingleCardInSlotTwoIsNeverUsedAsSimOne() {
        assertEquals(SimLookup.OtherSlot, resolveSim(1, { null }) { listOf(second) })
        assertEquals(SimLookup.OtherSlot, resolveSim(1, { second }) { listOf(second) })
        assertEquals(SimLookup.Found(second), resolveSim(2, { null }) { listOf(second) })
    }

    @Test
    fun noActiveCardsIsDistinctFromPermissionAndSystemFailures() {
        assertEquals(SimLookup.Empty, resolveSim(1, { null }) { emptyList() })
        assertEquals(SimLookup.Denied, resolveSim(1, { null }) { throw SecurityException() })
        assertEquals(SimLookup.Failed, resolveSim(1, { null }) { throw IllegalStateException() })
    }

    @Test
    fun accessDeniedForTheSlotStopsLookupEvenIfTheListWouldSucceed() {
        val result = resolveSim(1, { throw SecurityException() }) {
            throw AssertionError("权限被拒后应停止查询")
        }
        assertEquals(SimLookup.Denied, result)
    }

    @Test
    fun invalidSubscriptionIdsCannotBeUsedForWriting() {
        for (id in listOf(-1, Int.MAX_VALUE)) {
            val invalid = SimEntry(slotIndex = 0, subscriptionId = id)
            assertFalse(resolveSim(1, { invalid }) { listOf(invalid) } is SimLookup.Found)
            assertFalse(resolveSim(1, { null }) { listOf(invalid, second) } is SimLookup.Found)
            assertFalse(resolveSim(1, { null }, mapSlot = { invalid }) { emptyList() } is SimLookup.Found)
        }
    }

    @Test
    fun slotMappingCanConfirmTheCardWhenSubscriptionDetailsAreUnavailable() {
        val mapSecond = { slot: Int ->
            assertEquals(1, slot)
            second
        }
        assertEquals(SimLookup.Found(second), resolveSim(2, { null }, mapSecond) { emptyList() })
        assertEquals(SimLookup.Found(second), resolveSim(2, { null }, mapSecond) { null })
        assertEquals(SimLookup.Found(second), resolveSim(2, { null }, mapSecond) {
            throw IllegalStateException()
        })
    }

    @Test
    fun invalidOrConflictingSlotMappingsNeverChooseAnotherCard() {
        assertFalse(resolveSim(1, { null }, { second }) { emptyList() } is SimLookup.Found)
        assertEquals(SimLookup.OtherSlot, resolveSim(1, { null }, {
            throw AssertionError("有明确卡槽信息时不使用补充映射")
        }) { listOf(second) })
        for (sim in listOf(0, 3)) {
            assertEquals(SimLookup.Failed, resolveSim(sim, { SimEntry(it, 17) }) { emptyList() })
        }
    }

    @Test
    fun securityFailuresStopAllRemainingLookups() {
        val unexpected = { _: Int -> throw AssertionError("权限被拒后应停止查询") }
        assertEquals(SimLookup.Denied, resolveSim(1, { throw SecurityException() }, unexpected) { null })
        assertEquals(SimLookup.Denied, resolveSim(1, { null }, unexpected) { throw SecurityException() })
        assertEquals(SimLookup.Denied, resolveSim(1, { null }, { throw SecurityException() }) { null })
        assertEquals(SimLookup.Failed, resolveSim(1, { null }, { throw IllegalStateException() }) { null })
    }

    @Test
    fun traceDistinguishesMissingEmptyAndAmbiguousLists() {
        fun diagnose(cards: List<SimEntry>?): List<String> {
            val trace = mutableListOf<String>()
            resolveSim(1, { null }, trace = { trace.add(it) }) { cards }
            return trace
        }
        assertEquals(listOf("按卡槽查询：未返回数据", "已启用卡列表：未返回数据", "双向映射：未返回有效映射"),
            diagnose(null))
        assertEquals("已启用卡列表：列表为空", diagnose(emptyList())[1])
        assertEquals("已启用卡列表：只返回了其他卡槽", diagnose(listOf(second)).last())
        assertEquals("已启用卡列表：同一卡槽有多个匹配项",
            diagnose(listOf(first, first.copy(subscriptionId = 41))).last())
    }

    @Test
    fun traceReportsOnlyExceptionTypesAndStopsOnDenial() {
        val trace = mutableListOf<String>()
        val result = resolveSim(
            sim = 2,
            bySlot = { throw UnsupportedOperationException("sensitive detail") },
            mapSlot = { throw AssertionError("权限被拒不应继续查询") },
            trace = { trace.add(it) }
        ) { throw SecurityException("sensitive detail") }
        assertEquals(SimLookup.Denied, result)
        assertEquals(listOf("按卡槽查询：UnsupportedOperationException", "已启用卡列表：SecurityException"), trace)
    }

    @Test
    fun traceReportsIncorrectReverseMappingWithoutExposingIdentifiers() {
        val trace = mutableListOf<String>()
        val result = resolveSim(1, { second }, { second }, trace = { trace.add(it) }) {
            throw IllegalStateException("sensitive detail")
        }
        assertEquals(SimLookup.Failed, result)
        assertEquals(listOf("按卡槽查询：返回了其他卡槽", "已启用卡列表：IllegalStateException",
            "双向映射：反查结果指向其他卡槽"), trace)
    }
}
