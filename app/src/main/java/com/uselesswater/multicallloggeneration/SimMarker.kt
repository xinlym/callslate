package com.uselesswater.multicallloggeneration

import android.content.ContentResolver
import android.provider.CallLog

/** 仅用于通话记录的可选卡槽字段。卡槽序号不能代替系统电话账户 ID。 */
internal data class SimMarker(val column: String, val value: Int)

internal fun selectSimMarker(
    sim: Int,
    supportsLegacyMarker: Boolean,
    hasColumn: (String) -> Boolean
): SimMarker? {
    if (sim !in 1..2) return null
    return when {
        hasColumn("sim_slot_index") -> SimMarker("sim_slot_index", sim - 1)
        hasColumn("slot_index") -> SimMarker("slot_index", sim - 1)
        supportsLegacyMarker && hasColumn("simid") -> SimMarker("simid", sim)
        else -> null
    }
}

internal fun ContentResolver.simMarker(sim: Int): SimMarker? {
    if (sim == Constants.SIM_UNSPECIFIED) return null
    val legacy = "simid" in DeviceFieldConfig.getCurrentDeviceConfig().supportedSimFields
    return selectSimMarker(sim, legacy) { field ->
        // 仅查询日志表的列名，不取任何行，不查询电话、SIM 或订阅服务。
        try {
            query(CallLog.Calls.CONTENT_URI, arrayOf(field), "1=0", null, null)?.use {
                it.getColumnIndex(field) >= 0
            } == true
        } catch (_: RuntimeException) {
            // 部分系统会拒绝查询扩展字段。必需的通话记录权限和冲突检查由 CallBatch 单独执行。
            false
        }
    }
}
