package com.uselesswater.multicallloggeneration

internal data class BusyCall(val startMillis: Long, val durationSeconds: Long) {
    val endMillis = occupiedEnd(startMillis, durationSeconds)
}

/** 随机时长和间隔只在创建预览时抽取一次。 */
internal data class CallSlot(val durationSeconds: Int, val gapAfterSeconds: Int = 0)

internal data class PlannedCall(
    val requestedMillis: Long,
    val startMillis: Long,
    val durationSeconds: Int
)

// 零秒事件也占一个时间点；只在排程时保留一秒，写入时仍用原时长。
private fun occupiedEnd(startMillis: Long, seconds: Long): Long {
    require(seconds in 0..Long.MAX_VALUE / Constants.MILLISECONDS_PER_SECOND)
    val offset = maxOf(1L, seconds) * Constants.MILLISECONDS_PER_SECOND
    require(startMillis <= Long.MAX_VALUE - offset)
    return startMillis + offset
}

/** 按 [开始, 结束) 比较整段通话。候选时间只往后移动，已过的记录无需重复检查。 */
internal fun scheduleCalls(
    startMillis: Long,
    slots: List<CallSlot>,
    existing: List<BusyCall>
): List<PlannedCall> {
    val busy = existing.sortedBy { it.startMillis }
    var nextBusy = 0
    var candidate = startMillis
    return slots.mapIndexed { index, slot ->
        require(slot.gapAfterSeconds >= 0)
        val requested = candidate
        val duration = slot.durationSeconds.toLong()
        var end = occupiedEnd(candidate, duration)
        while (nextBusy < busy.size) {
            val call = busy[nextBusy]
            if (end <= call.startMillis) break
            nextBusy++
            if (candidate < call.endMillis) {
                candidate = call.endMillis
                end = occupiedEnd(candidate, duration)
            }
        }
        val planned = PlannedCall(requested, candidate, slot.durationSeconds)
        if (index < slots.lastIndex) {
            candidate = occupiedEnd(candidate, duration + slot.gapAfterSeconds)
        }
        planned
    }
}
