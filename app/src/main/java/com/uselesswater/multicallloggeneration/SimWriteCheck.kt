package com.uselesswater.multicallloggeneration

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.provider.CallLog.Calls

internal data class SimWriteCheck(val matched: Boolean, val details: String)

/** 只读回 insert 返回的这一行，不用号码或时间猜测记录。 */
internal fun ContentResolver.checkWrittenSim(
    rowId: Long,
    phone: PhoneAccountFields,
    markers: List<SimMarker>
): SimWriteCheck = verifyWrittenSim(rowId, phone, markers) { columns, itemUri ->
    if (itemUri) {
        query(ContentUris.withAppendedId(Calls.CONTENT_URI, rowId), columns, null, null, null)
    } else {
        query(Calls.CONTENT_URI, columns, "${Calls._ID}=?", arrayOf(rowId.toString()), null)
    }
}

internal fun verifyWrittenSim(
    rowId: Long,
    phone: PhoneAccountFields,
    markers: List<SimMarker>,
    query: (columns: Array<String>, itemUri: Boolean) -> Cursor?
): SimWriteCheck {
    if (rowId <= 0L) return SimWriteCheck(false, "卡标复核：记录 ID 无效")
    val standard = listOf(Calls._ID, Calls.PHONE_ACCOUNT_ID, Calls.PHONE_ACCOUNT_COMPONENT_NAME)

    fun read(extras: List<SimMarker>): SimWriteCheck {
        val columns = (standard + extras.map { it.column }).distinct().toTypedArray()
        var reason = "系统未返回新记录"
        // 某些系统只接受集合 URI 上的 _id 条件。
        for (itemUri in listOf(true, false)) {
            try {
                val cursor = query(columns, itemUri) ?: continue
                cursor.use {
                    if (!it.moveToFirst()) return@use
                    val index = it.getColumnIndex(Calls._ID)
                    if (index < 0 || it.getString(index)?.toLongOrNull() != rowId) {
                        reason = "系统返回的记录 ID 不匹配"
                        return@use
                    }
                    var matched = true
                    val details = mutableListOf<String>()
                    fun check(column: String, label: String, expected: String) {
                        val position = cursor.getColumnIndex(column)
                        val value = if (position < 0) null else cursor.getString(position)
                        val status = when {
                            position < 0 -> "字段缺失"
                            value.isNullOrBlank() -> "为空"
                            value != expected -> "不一致"
                            else -> "一致"
                        }
                        if (value.isNullOrBlank() || value != expected) matched = false
                        details.add("$label：$status")
                    }
                    check(Calls.PHONE_ACCOUNT_ID, "电话账户", phone.id)
                    check(Calls.PHONE_ACCOUNT_COMPONENT_NAME, "账户组件", phone.component)
                    extras.forEach { marker -> check(marker.column, marker.column, marker.value.toString()) }
                    if (it.moveToNext()) {
                        reason = "系统返回了多条记录"
                        return@use
                    }
                    return SimWriteCheck(matched, details.joinToString("\n"))
                }
            } catch (e: Exception) {
                reason = "查询失败 · ${e.javaClass.simpleName}"
            }
        }
        if (extras.isNotEmpty()) {
            // 只查标准列成功，同样不能把未读回的扩展字段当成一致。
            val base = read(emptyList())
            val names = extras.joinToString("、") { it.column }
            return SimWriteCheck(false, "${base.details}\n$names：$reason")
        }
        return SimWriteCheck(false, "电话账户复核：$reason")
    }
    return read(markers)
}
