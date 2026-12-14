package com.uselesswater.multicallloggeneration

import kotlin.random.Random

/** 从上一条通话结束到下一条开始的间隔，两个端点相同时为固定间隔。 */
internal data class CallInterval(val minSeconds: Int = 40, val maxSeconds: Int = 120) {
    init {
        require(minSeconds in 0..MAX_SECONDS && maxSeconds in minSeconds..MAX_SECONDS)
    }

    val isFixed: Boolean get() = minSeconds == maxSeconds
    val label: String get() = if (isFixed) "$minSeconds 秒" else "$minSeconds – $maxSeconds 秒"

    fun sampleSeconds(random: Random = Random.Default): Int =
        if (isFixed) minSeconds else random.nextInt(minSeconds, maxSeconds + 1)

    companion object {
        const val MAX_SECONDS = 86_400
    }
}
