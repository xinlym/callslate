package com.uselesswater.multicallloggeneration

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.core.content.PermissionChecker

internal data class SimEntry(val slotIndex: Int, val subscriptionId: Int) {
    // 默认订阅占位值为 Int.MAX_VALUE，不代表实际的 SIM 卡。
    val usable: Boolean get() = slotIndex >= 0 && subscriptionId in 0 until Int.MAX_VALUE
}

internal sealed interface SimLookup {
    data class Found(val entry: SimEntry) : SimLookup
    sealed interface Problem : SimLookup
    data object Empty : Problem
    data object OtherSlot : Problem
    data object Denied : Problem
    data object Failed : Problem
    data object NoAccount : Problem
    data object AccountRestricted : Problem
    data object ReferenceChanged : Problem
}

/** 仅处理手动选择的卡槽；卡槽详情、可见卡列表均不可用时，再核对系统的双向映射。 */
internal fun resolveSim(
    sim: Int,
    bySlot: (Int) -> SimEntry?,
    mapSlot: (Int) -> SimEntry? = { null },
    trace: (String) -> Unit = {},
    listActive: () -> List<SimEntry>?
): SimLookup {
    if (sim !in 1..2) {
        trace("卡槽选择：超出支持范围")
        return SimLookup.Failed
    }
    val slot = sim - 1
    try {
        val direct = bySlot(slot)
        when {
            direct == null -> trace("按卡槽查询：未返回数据")
            !direct.usable -> trace("按卡槽查询：卡信息无效")
            direct.slotIndex != slot -> trace("按卡槽查询：返回了其他卡槽")
            else -> {
                trace("按卡槽查询：已匹配")
                return SimLookup.Found(direct)
            }
        }
    } catch (e: RuntimeException) {
        trace("按卡槽查询：${e.javaClass.simpleName}")
        if (e is SecurityException) return SimLookup.Denied
    }
    var unavailable: SimLookup = SimLookup.Empty
    val active = try {
        listActive()
    } catch (e: RuntimeException) {
        trace("已启用卡列表：${e.javaClass.simpleName}")
        if (e is SecurityException) return SimLookup.Denied
        unavailable = SimLookup.Failed
        null
    }
    if (!active.isNullOrEmpty()) {
        val valid = active.filter { it.usable }
        val matches = valid.filter { it.slotIndex == slot }.distinct()
        val (result, detail) = when {
            matches.size == 1 -> SimLookup.Found(matches.single()) to "已匹配"
            matches.size > 1 -> SimLookup.Failed to "同一卡槽有多个匹配项"
            valid.isEmpty() -> SimLookup.Failed to "卡信息均无效"
            else -> SimLookup.OtherSlot to "只返回了其他卡槽"
        }
        trace("已启用卡列表：$detail")
        return result
    }
    if (unavailable == SimLookup.Empty) {
        trace(if (active == null) "已启用卡列表：未返回数据" else "已启用卡列表：列表为空")
    }
    val mapped = try {
        mapSlot(slot)
    } catch (e: RuntimeException) {
        trace("双向映射：${e.javaClass.simpleName}")
        return if (e is SecurityException) SimLookup.Denied else SimLookup.Failed
    }
    val (result, detail) = when {
        mapped == null -> unavailable to "未返回有效映射"
        !mapped.usable -> SimLookup.Failed to "映射数据无效"
        mapped.slotIndex != slot -> SimLookup.Failed to "反查结果指向其他卡槽"
        else -> SimLookup.Found(mapped) to "已匹配"
    }
    trace("双向映射：$detail")
    return result
}

@Suppress("DEPRECATION") // API 29–33 只提供返回数组的公开接口。
private fun SubscriptionManager.mapSlotToEntry(slot: Int): SimEntry? {
    if (Build.VERSION.SDK_INT < 29) return null
    val id = if (Build.VERSION.SDK_INT >= 34) {
        SubscriptionManager.getSubscriptionId(slot)
    } else {
        getSubscriptionIds(slot)?.singleOrNull() ?: return null
    }
    if (!SubscriptionManager.isUsableSubscriptionId(id)) return null
    // 反查卡槽，避免切卡过程中把另一张卡的订阅 ID 用作所选卡。
    return SimEntry(SubscriptionManager.getSlotIndex(id), id)
}

private fun SubscriptionInfo.toEntry() = SimEntry(simSlotIndex, subscriptionId)

@SuppressLint("MissingPermission") // PermissionChecker 同时检查运行时授权和系统操作限制。
internal fun lookupSim(context: Context, sim: Int, trace: (String) -> Unit = {}): SimLookup {
    val permission = try {
        PermissionChecker.checkSelfPermission(context, Constants.PERMISSION_READ_PHONE_STATE)
    } catch (e: RuntimeException) {
        trace("电话权限检查：${e.javaClass.simpleName}")
        return if (e is SecurityException) SimLookup.Denied else SimLookup.Failed
    }
    if (permission != PermissionChecker.PERMISSION_GRANTED) {
        trace(if (permission == PermissionChecker.PERMISSION_DENIED_APP_OP)
            "电话权限：已授权，但系统限制访问（AppOps）" else "电话权限：未授予")
        return SimLookup.Denied
    }
    trace("电话权限：已允许")
    val manager = try {
        context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
    } catch (e: RuntimeException) {
        trace("获取 SIM 卡服务：${e.javaClass.simpleName}")
        return if (e is SecurityException) SimLookup.Denied else SimLookup.Failed
    }
    if (manager == null) {
        trace("获取 SIM 卡服务：系统未提供该服务")
        return SimLookup.Failed
    }
    return resolveSim(
        sim,
        bySlot = { manager.getActiveSubscriptionInfoForSimSlotIndex(it)?.toEntry() },
        mapSlot = { manager.mapSlotToEntry(it) },
        trace = trace,
        listActive = { manager.activeSubscriptionInfoList?.map { it.toEntry() } }
    )
}
