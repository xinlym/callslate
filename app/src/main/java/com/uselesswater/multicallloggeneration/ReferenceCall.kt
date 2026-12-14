package com.uselesswater.multicallloggeneration

import android.content.ContentResolver
import android.provider.CallLog.Calls

internal data class ReferenceCall(
    val dateMillis: Long,
    val durationSeconds: Long,
    val outgoing: Boolean,
    val phone: PhoneAccountFields
)

private const val REFERENCE_LIMIT = 30

/** 只比较选卡列表中用户能看到的特征。相同特征对应不同账户时整组排除。 */
internal class ReferenceCallFilter(
    private val allowed: Set<PhoneAccountFields>,
    private val now: Long
) {
    private data class VisibleKey(val second: Long, val duration: Long, val outgoing: Boolean)

    private val candidates = mutableMapOf<VisibleKey, ReferenceCall?>()

    fun add(dateMillis: Long, durationSeconds: Long, type: Int, id: String?, component: String?) {
        if (dateMillis <= 0 || dateMillis > now || durationSeconds <= 0 ||
            durationSeconds > (now - dateMillis) / 1000L
        ) return
        val outgoing = when (type) {
            Calls.INCOMING_TYPE -> false
            Calls.OUTGOING_TYPE -> true
            else -> return
        }
        val key = VisibleKey(dateMillis / 1000L, durationSeconds, outgoing)
        val previous = candidates[key]
        // null 记住有歧义的组，后续遇到相同记录也不重新加入。
        if (previous == null && key in candidates) return
        val phone = PhoneAccountFields(id.orEmpty(), component.orEmpty())
        candidates[key] = when {
            phone.id.isBlank() || phone.component.isBlank() || phone !in allowed -> null
            previous != null && previous.phone != phone -> null
            previous != null && previous.dateMillis >= dateMillis -> previous
            else -> ReferenceCall(dateMillis, durationSeconds, outgoing, phone)
        }
    }

    fun results(): List<ReferenceCall> {
        val newest = candidates.values.filterNotNull().sortedByDescending { it.dateMillis }
        if (newest.size <= REFERENCE_LIMIT) return newest
        // 为每个有记录的账户保留最近的一通，其余位置按时间补足。
        val reserved = newest.distinctBy { it.phone }.take(REFERENCE_LIMIT).toMutableSet()
        for (call in newest) {
            if (reserved.size == REFERENCE_LIMIT) break
            reserved.add(call)
        }
        return newest.filter { it in reserved }
    }
}

/** 仅用于用户主动选取参考通话及随后复核。不读取号码、姓名或联系人。 */
internal fun ContentResolver.referenceCalls(allowed: Set<PhoneAccountFields>): List<ReferenceCall> {
    if (allowed.isEmpty()) return emptyList()
    val filter = ReferenceCallFilter(allowed, System.currentTimeMillis())
    val projection = arrayOf(
        Calls.DATE, Calls.DURATION, Calls.TYPE, Calls.PHONE_ACCOUNT_ID, Calls.PHONE_ACCOUNT_COMPONENT_NAME
    )
    val cursor = query(Calls.CONTENT_URI, projection, null, null, null) ?: throw EmptyLogResponse()
    cursor.use {
        val date = it.getColumnIndexOrThrow(Calls.DATE)
        val duration = it.getColumnIndexOrThrow(Calls.DURATION)
        val type = it.getColumnIndexOrThrow(Calls.TYPE)
        val id = it.getColumnIndexOrThrow(Calls.PHONE_ACCOUNT_ID)
        val component = it.getColumnIndexOrThrow(Calls.PHONE_ACCOUNT_COMPONENT_NAME)
        while (it.moveToNext()) {
            filter.add(
                it.getLong(date), it.getLong(duration), it.getInt(type),
                it.getString(id), it.getString(component)
            )
        }
    }
    return filter.results()
}
