package com.uselesswater.multicallloggeneration

import android.content.ContentResolver
import android.provider.CallLog.Calls

private val markerColumns = listOf("simid", "sim_id", "sim_slot_index", "slot_index", "slot_id", "sim_slot", "sub_id")
private const val RECENT_CALLS = 30

/** 输入按时间倒序。只沿用选定通话或同账户最近通话中一致的值，不从卡槽推算厂商字段。 */
internal class MiuiMarkerEvidence(
    private val entry: SimEntry,
    private val phone: PhoneAccountFields,
    private val reference: ReferenceCall?,
    private val now: Long,
    private val matchesSaved: ((List<SimMarker>) -> Boolean)? = null
) {
    private val values = mutableMapOf<String, Int?>()
    private var slotConflict = false
    private var oversized = 0
    private var count = 0
    private var confirmed: List<SimMarker>? = null
    val complete get() = confirmed != null || (matchesSaved == null && reference == null && count >= RECENT_CALLS)

    fun add(call: ReferenceCall, read: (String) -> String?) {
        if (complete || call.phone != phone || (reference != null && reference != call) ||
            call.dateMillis <= 0 || call.dateMillis > now || call.durationSeconds <= 0 ||
            call.durationSeconds > (now - call.dateMillis) / 1000L
        ) return
        count++
        val current = mutableListOf<SimMarker>()
        var conflict = false
        for (field in markerColumns) {
            val raw = read(field)?.trim() ?: continue
            if (raw.isEmpty() || raw.any { it !in '0'..'9' }) continue
            val value = raw.toIntOrNull()
            if (value == null) {
                oversized++
                values[field] = null
                continue
            }
            if (field.endsWith("slot_index") && value != entry.slotIndex) conflict = true
            current.add(SimMarker(field, value))
            // null 保留冲突状态，之后再遇到相同的值也不恢复。
            if (field !in values) values[field] = value
            else if (values[field] != value) values[field] = null
        }
        if (conflict) slotConflict = true
        else if (matchesSaved?.invoke(current) == true) confirmed = current
    }

    fun result(trace: (String) -> Unit): List<SimMarker> {
        if (matchesSaved != null) {
            trace(if (confirmed == null) "卡标复核：未匹配上次确认的字段" else "卡标复核：与上次确认的字段一致")
            return confirmed.orEmpty()
        }
        if (oversized > 0) trace("卡标字段：超出整数范围 $oversized 项")
        if (slotConflict) {
            trace("卡标字段：参考卡槽与所选卡槽不一致")
            if (reference != null) throw SimAccessException(SimLookup.ReferenceChanged)
            return emptyList()
        }
        val markers = markerColumns.mapNotNull { field -> values[field]?.let { SimMarker(field, it) } }
        trace("可沿用的卡标字段：" + markers.joinToString { it.column }.ifEmpty { "无" })
        return markers
    }
}

/** 只读探测；可选扩展列缺失或被系统限制时保留标准账户。 */
internal fun ContentResolver.miuiMarkers(
    entry: SimEntry,
    phone: PhoneAccountFields,
    reference: ReferenceCall?,
    matchesSaved: ((List<SimMarker>) -> Boolean)?,
    trace: (String) -> Unit
): List<SimMarker> {
    if (!entry.usable || phone.id.isBlank() || phone.component.isBlank() ||
        (reference != null && reference.phone != phone)
    ) return emptyList()
    val failures = mutableSetOf<String>()
    val columns = markerColumns.filter { field ->
        try {
            query(Calls.CONTENT_URI, arrayOf(field), "1=0", null, null)?.use {
                it.getColumnIndex(field) >= 0
            } == true
        } catch (e: RuntimeException) {
            failures.add(e.javaClass.simpleName)
            false
        }
    }
    trace("小米卡标字段：" + columns.joinToString().ifEmpty { "未提供" })
    if (failures.isNotEmpty()) trace("部分字段不支持：${failures.joinToString()}")
    if (columns.isEmpty()) return emptyList()

    val projection = arrayOf(Calls.DATE, Calls.DURATION, Calls.TYPE, Calls.PHONE_ACCOUNT_ID,
        Calls.PHONE_ACCOUNT_COMPONENT_NAME) + columns
    val args = mutableListOf(phone.id, phone.component)
    var selection = "${Calls.PHONE_ACCOUNT_ID} = ? AND ${Calls.PHONE_ACCOUNT_COMPONENT_NAME} = ?"
    if (reference != null) {
        selection += " AND ${Calls.DATE} = ? AND ${Calls.DURATION} = ? AND ${Calls.TYPE} = ?"
        args.add(reference.dateMillis.toString())
        args.add(reference.durationSeconds.toString())
        args.add((if (reference.outgoing) Calls.OUTGOING_TYPE else Calls.INCOMING_TYPE).toString())
    }
    val evidence = MiuiMarkerEvidence(entry, phone, reference, System.currentTimeMillis(), matchesSaved)
    try {
        val cursor = query(Calls.CONTENT_URI, projection, selection, args.toTypedArray(), "${Calls.DATE} DESC")
        if (cursor == null) {
            trace("卡标查询：系统未返回数据")
            return emptyList()
        }
        cursor.use {
            val date = it.getColumnIndexOrThrow(Calls.DATE)
            val duration = it.getColumnIndexOrThrow(Calls.DURATION)
            val type = it.getColumnIndexOrThrow(Calls.TYPE)
            val id = it.getColumnIndexOrThrow(Calls.PHONE_ACCOUNT_ID)
            val component = it.getColumnIndexOrThrow(Calls.PHONE_ACCOUNT_COMPONENT_NAME)
            val indices = columns.associateWith(it::getColumnIndexOrThrow)
            while (!evidence.complete && it.moveToNext()) {
                val outgoing = when (it.getInt(type)) {
                    Calls.OUTGOING_TYPE -> true
                    Calls.INCOMING_TYPE -> false
                    else -> continue
                }
                val account = PhoneAccountFields(it.getString(id).orEmpty(), it.getString(component).orEmpty())
                val call = ReferenceCall(it.getLong(date), it.getLong(duration), outgoing, account)
                evidence.add(call) { field -> indices[field]?.let(it::getString) }
            }
        }
    } catch (e: RuntimeException) {
        trace("卡标查询：${e.javaClass.simpleName}")
        return emptyList()
    }
    return evidence.result(trace)
}
