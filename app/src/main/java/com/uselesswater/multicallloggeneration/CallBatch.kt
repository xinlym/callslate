package com.uselesswater.multicallloggeneration

import android.content.ContentResolver
import android.content.Context
import android.provider.CallLog
import androidx.core.content.PermissionChecker

internal fun Context.canAccessCallLog(trace: (String) -> Unit): Boolean {
    fun status(permission: String): Int? = try {
        PermissionChecker.checkSelfPermission(this, permission)
    } catch (e: RuntimeException) {
        trace("检查权限：${e.javaClass.simpleName}")
        null
    }
    fun label(result: Int?) = when (result) {
        PermissionChecker.PERMISSION_GRANTED -> "允许"
        PermissionChecker.PERMISSION_DENIED_APP_OP -> "系统限制（AppOps）"
        null -> "检查失败"
        else -> "未授权"
    }
    val read = status(Constants.PERMISSION_READ_CALL_LOG)
    val write = status(Constants.PERMISSION_WRITE_CALL_LOG)
    trace("读取通话记录：${label(read)}")
    trace("修改通话记录：${label(write)}")
    return read == PermissionChecker.PERMISSION_GRANTED && write == PermissionChecker.PERMISSION_GRANTED
}

internal class EmptyLogResponse : Exception()
internal class LogPermissionDenied : SecurityException()

/** 一次生成的输入快照。复核始终从用户选择的时间开始，不能从顺延后的时间开始。 */
internal data class CallBatch(
    val numbers: List<String>,
    val startMillis: Long,
    val slots: List<CallSlot>,
    val sim: Int,
    val type: CallType,
    val ringSeconds: Int,
    val durationLabel: String?,
    val intervalLabel: String,
    val manual: ManualChoice? = null
) {
    fun plan(context: Context, resolver: ContentResolver, trace: (String) -> Unit): List<PlannedCall> {
        if (!context.canAccessCallLog(trace)) throw LogPermissionDenied()

        // 早于起始时间的通话可能仍未结束。所有卡槽一起检查，只读取时间和时长。
        val projection = arrayOf(CallLog.Calls.DATE, CallLog.Calls.DURATION)
        val result = resolver.query(CallLog.Calls.CONTENT_URI, projection, null, null, null)
            ?: throw EmptyLogResponse()
        val existing = result.use { cursor ->
            val date = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val duration = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            buildList {
                while (cursor.moveToNext()) {
                    // 缺失或非法的时间不能当作空闲时段。
                    add(BusyCall(cursor.getString(date).toLong(), cursor.getString(duration).toLong()))
                }
            }
        }
        return scheduleCalls(startMillis, slots, existing)
    }
}

internal data class CallPreview(
    val batch: CallBatch,
    val plan: List<PlannedCall>,
    val account: SimAccount?,
    val refreshed: Boolean = false
) {
    init {
        require(batch.sim in 0..2)
        require(
            if (batch.sim == Constants.SIM_UNSPECIFIED) account == null
            else account != null && account.entry.slotIndex == batch.sim - 1
        )
    }
}
