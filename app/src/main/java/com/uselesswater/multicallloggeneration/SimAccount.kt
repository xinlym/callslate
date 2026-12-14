package com.uselesswater.multicallloggeneration

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Process
import android.provider.CallLog
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.PermissionChecker

internal class SimAccessException(
    val problem: SimLookup.Problem,
    cause: Throwable? = null,
    val choices: AccountChoices? = null
) : Exception(cause)

internal data class AccountChoices(val entry: SimEntry, val allowed: Set<PhoneAccountFields>)
internal data class ManualChoice(val entry: SimEntry, val call: ReferenceCall)
internal data class VoiceDefault(val entry: SimEntry, val phone: PhoneAccountFields)

/** 账户 ID 是系统返回的字符串，不能用卡槽编号或订阅 ID 替换。 */
internal data class PhoneAccountFields(val id: String, val component: String) {
    val standardTelephony get() = component == "com.android.phone/com.android.services.telephony.TelephonyConnectionService"
}

@RequiresApi(23)
private fun PhoneAccountHandle.fields() = PhoneAccountFields(id, componentName.flattenToString())

internal data class SimAccount(
    val entry: SimEntry,
    val phone: PhoneAccountFields? = null,
    val legacy: SimMarker? = null,
    val viaDefault: Boolean = false,
    val viaSaved: Boolean = false,
    val markers: List<SimMarker> = emptyList()
) {
    init {
        require(entry.usable && (phone != null) != (legacy != null))
    }

    fun putInto(values: ContentValues) {
        phone?.let {
            values.put(CallLog.Calls.PHONE_ACCOUNT_ID, it.id)
            values.put(CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME, it.component)
        }
        legacy?.let { values.put(it.column, it.value) }
        markers.forEach { values.put(it.column, it.value) }
    }
}

/** 反查按账户处理。明确属于其他订阅的账户永不进入备选集合。 */
internal fun <T> matchAccount(
    handles: List<T>,
    matches: (T) -> Boolean,
    trace: (String) -> Unit = {},
    fields: (T) -> PhoneAccountFields
): AccountScan {
    val verified = mutableSetOf<PhoneAccountFields>()
    val restricted = mutableSetOf<PhoneAccountFields>()
    var denied = 0
    for (handle in handles.distinct()) {
        val phone = fields(handle)
        if (phone.id.isBlank() || phone.component.isBlank()) continue
        try {
            if (matches(handle)) verified.add(phone)
        } catch (e: SecurityException) {
            if (denied++ == 0) trace("电话账户反查：${e.systemFeedback()}")
            if (phone.standardTelephony) restricted.add(phone)
        }
    }
    if (denied > 0) trace("反查受限：$denied/${handles.size} 个账户")
    return AccountScan(verified, restricted, denied > 0)
}

internal data class AccountScan(
    val verified: Set<PhoneAccountFields>,
    val restricted: Set<PhoneAccountFields>,
    val hadDenial: Boolean
) {
    fun resolve(
        entry: SimEntry,
        default: VoiceDefault?,
        manual: ManualChoice? = null,
        remembered: (Set<PhoneAccountFields>) -> PhoneAccountFields? = { null },
        references: (Set<PhoneAccountFields>) -> List<ReferenceCall> = { emptyList() }
    ): SimAccount {
        if (verified.size > 1) throw SimAccessException(SimLookup.NoAccount)
        val direct = verified.singleOrNull()
        val matchingDefault = default?.takeIf { it.entry == entry && it.phone in restricted }?.phone
        val otherDefault = default?.takeIf { it.entry != entry }?.phone
        val allowed = restricted.filterTo(mutableSetOf()) { it != otherDefault }
        if (manual != null) {
            val phone = manual.call.phone
            val verifiedPhone = direct ?: matchingDefault
            if (manual.entry != entry || (verifiedPhone != null && phone != verifiedPhone) ||
                (phone != direct && phone !in allowed) || manual.call !in references(setOf(phone))
            ) throw SimAccessException(SimLookup.ReferenceChanged)
            return SimAccount(entry, phone = phone)
        }
        if (direct != null) return SimAccount(entry, phone = direct)
        if (matchingDefault != null) return SimAccount(entry, phone = matchingDefault, viaDefault = true)
        if (hadDenial) {
            val saved = remembered(allowed)
            if (saved != null && saved in allowed) return SimAccount(entry, phone = saved, viaSaved = true)
            val choices = if (allowed.isEmpty()) null else AccountChoices(entry, allowed)
            throw SimAccessException(SimLookup.AccountRestricted, choices = choices)
        }
        throw SimAccessException(SimLookup.NoAccount)
    }
}

/** 使用普通电话应用可查询的 tel 出站账户。仅在账户、默认语音订阅与卡槽都稳定时使用。 */
@SuppressLint("MissingPermission")
private fun voiceDefault(telecom: TelecomManager, trace: (String) -> Unit): VoiceDefault? {
    if (Build.VERSION.SDK_INT < 29) return null
    return try {
        val id = SubscriptionManager.getDefaultVoiceSubscriptionId()
        fun outgoing() = telecom.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        val chosen = outgoing()
        if (chosen == null || !SubscriptionManager.isUsableSubscriptionId(id)) {
            trace("默认拨号卡：未指定或系统未返回")
            return null
        }
        val entry = SimEntry(SubscriptionManager.getSlotIndex(id), id)
        if (!entry.usable || chosen.userHandle != Process.myUserHandle() || !chosen.fields().standardTelephony ||
            chosen != outgoing() || id != SubscriptionManager.getDefaultVoiceSubscriptionId() ||
            entry.slotIndex != SubscriptionManager.getSlotIndex(id)
        ) {
            trace("默认拨号卡：信息不一致")
            return null
        }
        trace("默认拨号卡：SIM ${entry.slotIndex + 1}")
        VoiceDefault(entry, chosen.fields())
    } catch (e: RuntimeException) {
        trace("默认拨号卡：${e.systemFeedback()}")
        null
    }
}

@SuppressLint("MissingPermission") // lookupSim 先检查 READ_PHONE_STATE，查询过程中授权也可能变化。
internal fun lookupSimAccount(
    context: Context, sim: Int, trace: (String) -> Unit,
    manual: ManualChoice? = null, reselect: Boolean = false
): SimAccount? {
    if (sim == Constants.SIM_UNSPECIFIED) return null
    try {
        val entry = when (val lookup = lookupSim(context, sim, trace)) {
            is SimLookup.Found -> lookup.entry
            is SimLookup.Problem -> throw SimAccessException(lookup)
        }
        if (Build.VERSION.SDK_INT < 26) {
            // 旧版 Android 缺少公开的账户反查接口，只在日志表支持卡槽标记时使用它。
            val marker = context.contentResolver.simMarker(sim) ?: run {
                trace("旧版卡槽字段：未找到支持的字段")
                throw SimAccessException(SimLookup.NoAccount)
            }
            return SimAccount(entry, legacy = marker)
        }
        val telecom = context.getSystemService(TelecomManager::class.java)
            ?: run {
                trace("电话账户查询：系统未提供 TelecomManager")
                throw SimAccessException(SimLookup.Failed)
            }
        val telephony = context.getSystemService(TelephonyManager::class.java)
            ?: run {
                trace("账户反查：系统未提供 TelephonyManager")
                throw SimAccessException(SimLookup.Failed)
            }
        val handles = telecom.callCapablePhoneAccounts.filter { it.userHandle == Process.myUserHandle() }
        trace("可用电话账户：${handles.size} 个")
        val target = if (Build.VERSION.SDK_INT < 30) {
            telephony.createForSubscriptionId(entry.subscriptionId).networkSpecifier
                ?.takeIf { it.isNotBlank() } ?: throw SimAccessException(SimLookup.NoAccount)
        } else null
        val scan = matchAccount(handles, matches = { handle ->
            if (Build.VERSION.SDK_INT >= 30) {
                telephony.getSubscriptionId(handle) == entry.subscriptionId
            } else {
                telephony.createForPhoneAccountHandle(handle)?.networkSpecifier == target
            }
        }, trace = trace) { it.fields() }
        if (scan.hadDenial && PermissionChecker.checkSelfPermission(context, Constants.PERMISSION_READ_PHONE_STATE)
            != PermissionChecker.PERMISSION_GRANTED
        ) {
            trace("电话权限复核：访问受限")
            throw SimAccessException(SimLookup.Denied)
        }
        val default = if (scan.verified.isEmpty() && scan.restricted.isNotEmpty()) voiceDefault(telecom, trace) else null
        val account = scan.resolve(entry, default, manual, remembered = { candidates ->
            if (reselect) null else SimBindingStore(context).match(entry, candidates)
        }) { allowed ->
            try {
                context.contentResolver.referenceCalls(allowed)
            } catch (e: Exception) {
                throw SimAccessException(SimLookup.ReferenceChanged, e)
            }
        }
        trace(when {
            manual != null -> "电话账户：已核对参考通话"
            account.viaDefault -> "电话账户：与默认拨号卡一致"
            account.viaSaved -> "电话账户：与上次确认的账户一致"
            else -> "电话账户：已匹配"
        })
        val xiaomi = listOf(Build.MANUFACTURER, Build.BRAND).any {
            it.lowercase() in setOf("xiaomi", "redmi", "poco")
        }
        if (xiaomi && account.phone != null) {
            val savedMarkers = if (manual == null) SimBindingStore(context).markerMatcher(entry, account.phone) else null
            val markers = context.contentResolver.miuiMarkers(entry, account.phone, manual?.call, savedMarkers, trace)
            if (savedMarkers != null && markers.isEmpty()) {
                trace("卡标复核：请重新选择参考通话")
                throw SimAccessException(SimLookup.ReferenceChanged, choices = AccountChoices(entry, setOf(account.phone)))
            }
            return account.copy(markers = markers)
        }
        return account
    } catch (e: SecurityException) {
        throw SimAccessException(SimLookup.Denied, e)
    } catch (e: RuntimeException) {
        throw SimAccessException(SimLookup.Failed, e)
    }
}
