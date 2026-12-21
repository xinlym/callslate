package com.uselesswater.multicallloggeneration

import android.os.Build

/** 只收集步骤、状态和计数。系统异常原文可能含整行记录或电话账户 ID。 */
internal data class GenerationError(
    val code: String,
    val title: String,
    val details: String,
    val showSettings: Boolean = false,
    val allowUnspecified: Boolean = false,
    val written: Int = 0
) {
    fun report(batch: CallBatch, stage: String, trace: List<String>): ErrorReport {
        val card = if (batch.sim == Constants.SIM_UNSPECIFIED) "不指定" else "SIM ${batch.sim}"
        val diagnostics = buildString {
            appendLine(if (code == "SIM_VERIFIED") "复核结果：$code" else "错误码：$code")
            appendLine("步骤：$stage")
            appendLine("选择：$card · ${batch.type.displayName}")
            appendLine("已确认写入：$written/${batch.numbers.size} 条")
            trace.forEach { appendLine(it) }
            val device = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
                .filterNot { it.isBlank() || it.equals("unknown", ignoreCase = true) }
            if (device.isNotEmpty()) appendLine("设备：${device.joinToString(" ")}")
            append("Android ${Build.VERSION.RELEASE} · ${BuildConfig.APP_NAME} ${BuildConfig.VERSION_NAME}")
        }
        return ErrorReport(title, details, diagnostics, showSettings, if (allowUnspecified) batch else null,
            verified = code == "SIM_VERIFIED")
    }

    companion object {
        fun simWritten(written: Int, matched: Boolean) = if (matched) {
            GenerationError("SIM_VERIFIED", "已核对写入的账户",
                "已写入 $written 条。新记录的电话账户与预览一致。卡标是否显示，请在系统电话的通话详情中查看。",
                written = written)
        } else {
            GenerationError("SIM_WRITE_CHECK", "已写入，卡标待核对",
                "已写入 $written 条，第 $written 条的账户或卡标未通过复核，已停止。请先查看系统电话，避免重复生成。",
                written = written)
        }

        val callLog = GenerationError(
            "LOG_ACCESS", "通话记录访问受限",
            "请检查「读取通话记录」和「修改通话记录」。两项都允许后才能检查冲突并保存记录。",
            showSettings = true
        )

        fun sim(sim: Int, problem: SimLookup.Problem): GenerationError {
            val (code, title, reason) = when (problem) {
                SimLookup.Denied -> Triple("SIM_ACCESS", "读取 SIM 卡受限", "系统拒绝了读取请求。请检查「电话」或「获取手机信息」权限。")
                SimLookup.Empty -> Triple("SIM_EMPTY", "未读到可用的 SIM 卡", "系统没有返回已启用的卡。请在双卡设置里确认 SIM $sim 已启用。")
                SimLookup.OtherSlot -> Triple("SIM_SLOT", "未找到 SIM $sim", "系统只返回了其他卡槽的信息。你可以返回重新选卡。")
                SimLookup.NoAccount -> Triple("SIM_ACCOUNT", "未匹配到电话账户", "已识别 SIM $sim，但系统未提供唯一对应的电话账户。")
                SimLookup.AccountRestricted -> Triple("SIM_REVERSE", "已识别 SIM $sim", "系统限制了电话账户反查。可将 SIM $sim 设为默认拨号卡后重试。")
                SimLookup.ReferenceChanged -> Triple("SIM_REFERENCE", "请重新核对账户", "参考通话的卡槽不符，或账户信息已变化。本批尚未写入，请重新选择标有 SIM $sim 的通话。")
                SimLookup.Failed -> Triple("SIM_QUERY", "SIM 卡查询失败", "系统返回的信息异常，暂时无法确认 SIM $sim。请稍后重试。")
            }
            return GenerationError(code, title, "$reason\n也可以不指定 SIM 卡，重新预览后再确认。",
                showSettings = problem == SimLookup.Denied, allowUnspecified = true)
        }

        fun read(error: Exception) = when (error) {
            is SecurityException -> callLog
            is EmptyLogResponse -> GenerationError("LOG_NULL", "读取通话记录失败", "系统未返回查询结果，已停止生成。请检查读取权限后重试。", true)
            is NumberFormatException, is NullPointerException -> GenerationError("LOG_DATA", "检查通话时间失败", "读取已有通话的时间或时长时出现异常，未写入记录。")
            else -> GenerationError("LOG_CHECK", "通话时间检查失败", "未能完成冲突检查，本次未写入。请查看下方详情。")
        }

        fun write(written: Int, error: Exception? = null): GenerationError {
            val (code, title) = when (error) {
                null -> "WRITE_UNCONFIRMED" to "系统未确认写入"
                is SecurityException -> "WRITE_ACCESS" to "系统拒绝修改通话记录"
                else -> "WRITE_FAILED" to "写入通话记录失败"
            }
            return GenerationError(code, title,
                "已在第 ${written + 1} 条停止。请先核对系统通话记录，只重试尚未保存的号码。",
                showSettings = error is SecurityException, written = written)
        }
    }
}

internal data class ErrorReport(
    val title: String,
    val details: String,
    val diagnostics: String,
    val showSettings: Boolean,
    val pending: CallBatch?,
    val choices: AccountChoices? = null,
    val verified: Boolean = false
)

/** 从系统报错中提取已知的错误类型和字段名，排除原始 SQL、行数据与标识符。 */
internal fun Throwable.systemFeedback(): String {
    val causes = generateSequence(this) { it.cause }.take(3).toList()
    val types = causes.joinToString(" → ") { it.javaClass.simpleName }
    val text = causes.joinToString(" ") { it.message.orEmpty() }.lowercase()
    val reason = when {
        "no such column" in text || "has no column" in text || "invalid column" in text ->
            "系统不支持该字段"
        "not null constraint" in text -> "必填字段为空"
        "database is locked" in text -> "数据库正忙"
        "database or disk is full" in text -> "存储空间不足"
        "permission denial" in text || "permission denied" in text -> "系统拒绝访问"
        else -> ""
    }
    val field = Regex("""\b(subscription_component_name|subscription_id|simid|sim_id|sim_slot_index|slot_index|slot_id|sim_slot|sub_id|last_modified|missed_reason|duration|date|number|type|read_call_log|write_call_log|read_phone_state)\b""")
        .find(text)?.value
    return listOfNotNull(types, reason.ifBlank { null }, field).joinToString(" · ")
}
