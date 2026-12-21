package com.uselesswater.multicallloggeneration

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.uselesswater.multicallloggeneration.ui.theme.CallSlateTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var permissionCallback: ((Boolean) -> Unit)? = null

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.isNotEmpty() && permissions.values.all { it }
        val callback = permissionCallback
        permissionCallback = null
        callback?.invoke(allGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Log.i(TAG, "onCreate: Activity created")

        // 启动时清理遗留的测试记录
        try {
            RuntimeFieldDetector.cleanupOnAppStart(this)
        } catch (e: Exception) {
            Log.w(TAG, "启动时清理测试记录失败: ${e.message}")
        }

        setContent {
            CallSlateTheme {
                CallLogGeneratorApp(contentResolver, this::checkAndRequestPermissions)
            }
        }
    }

    private fun checkAndRequestPermissions(sim: Int, callback: (Boolean) -> Unit) {
        val permissionsNotGranted = buildList {
            add(Constants.PERMISSION_READ_CALL_LOG)
            add(Constants.PERMISSION_WRITE_CALL_LOG)
            if (sim != Constants.SIM_UNSPECIFIED) add(Constants.PERMISSION_READ_PHONE_STATE)
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (permissionsNotGranted.isEmpty()) {
            callback(true)
        } else {
            permissionCallback = callback
            requestPermissionLauncher.launch(permissionsNotGranted.toTypedArray())
        }
    }

    companion object {
        private const val TAG = Constants.TAG_MAIN_ACTIVITY
    }
}

/**
 * 验证电话号码格式是否有效
 * 防御性编程：支持多种常见的电话号码格式
 */
private fun isValidPhoneNumber(phoneNumber: String): Boolean {
    if (phoneNumber.isBlank()) return false

    // 移除所有空格、连字符、括号等格式字符
    val cleanNumber = phoneNumber.replace("[\\s\\-()+]".toRegex(), "")

    // 检查是否只包含数字
    if (!cleanNumber.matches("\\d+".toRegex())) return false

    // 检查长度：支持7-15位数字（国际标准）
    return cleanNumber.length in 7..15
}

// 定义时间范围数据类
data class TimeRange(val name: String, val minSeconds: Int, val maxSeconds: Int)

private val callSettingsSaver = listSaver<CallTypeUIState, Any>(
    save = { listOf(it.selectedCallType.name, it.selectedTimeRangeIndex, it.customMinDuration, it.customMaxDuration) },
    restore = {
        val type = when (val name = it[0] as String) {
            "VIVO_OUTGOING_UNANSWERED" -> CallType.OUTGOING_UNANSWERED
            else -> CallType.entries.find { entry -> entry.name == name } ?: return@listSaver null
        }
        CallTypeUIState(type, it[1] as Int, it[2] as Int, it[3] as Int)
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallLogGeneratorApp(contentResolver: ContentResolver, checkPermission: (Int, (Boolean) -> Unit) -> Unit) {
    var phoneNumbersText by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<CallPreview?>(null) }
    var report by remember { mutableStateOf<ErrorReport?>(null) }
    var lastSimDetails by remember { mutableStateOf<ErrorReport?>(null) }
    var referenceList by remember { mutableStateOf<List<ReferenceCall>?>(null) }
    var inputError by rememberSaveable { mutableStateOf("") }

    // 起始时间状态
    var startTimeMillis by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    // 定义四个时间范围选项（包括自定义）
    val timeRanges = remember {
        listOf(
            TimeRange(Constants.TIME_RANGE_SHORT_NAME, Constants.TIME_RANGE_SHORT_MIN, Constants.TIME_RANGE_SHORT_MAX),
            TimeRange(Constants.TIME_RANGE_MEDIUM_NAME, Constants.TIME_RANGE_MEDIUM_MIN, Constants.TIME_RANGE_MEDIUM_MAX),
            TimeRange(Constants.TIME_RANGE_LONG_NAME, Constants.TIME_RANGE_LONG_MIN, Constants.TIME_RANGE_LONG_MAX),
            TimeRange(Constants.TIME_RANGE_CUSTOM_NAME, Constants.TIME_RANGE_CUSTOM_MIN, Constants.TIME_RANGE_CUSTOM_MAX)
        )
    }


    // SIM卡选择状态
    var selectedSim by rememberSaveable { mutableIntStateOf(Constants.SIM_UNSPECIFIED) }
    val context = LocalContext.current
    var callTypeUIState by rememberSaveable(stateSaver = callSettingsSaver) { mutableStateOf(CallTypeUIState()) }
    var ringDuration by rememberSaveable { mutableIntStateOf(Constants.DEFAULT_RING_DURATION) }
    var showDuration by rememberSaveable { mutableStateOf(false) }
    val preferences = remember(context) { context.getSharedPreferences("time_settings", Context.MODE_PRIVATE) }
    var interval by remember(preferences) {
        val defaults = CallInterval()
        val min = preferences.getInt("interval_min_seconds", defaults.minSeconds)
        val max = preferences.getInt("interval_max_seconds", defaults.maxSeconds)
        mutableStateOf(CallInterval(min, max))
    }
    var showInterval by rememberSaveable { mutableStateOf(false) }
    val phoneNumbers = remember(phoneNumbersText) {
        phoneNumbersText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }
    val zone = ZoneId.systemDefault()
    val localStart = Instant.ofEpochMilli(startTimeMillis).atZone(zone)
    val displayTime = localStart.format(remember { DateTimeFormatter.ofPattern(Constants.DATE_TIME_PATTERN) })
    val selectedRange = timeRanges[callTypeUIState.selectedTimeRangeIndex]
    val durationLabel = when {
        callTypeUIState.selectedCallType == CallType.MISSED -> "$ringDuration 秒"
        !callTypeUIState.shouldShowDurationSettings -> null
        callTypeUIState.shouldShowCustomDurationSettings ->
            "${callTypeUIState.customMinDuration} – ${callTypeUIState.customMaxDuration} 秒"
        else -> "${selectedRange.minSeconds} – ${selectedRange.maxSeconds} 秒"
    }

    fun checkBatch(batch: CallBatch, confirmed: CallPreview? = null, reselect: Boolean = false) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            val trace = mutableListOf<String>()
            val phase = if (confirmed == null) "生成预览" else "写入前复核"
            try {
                val result = withContext(Dispatchers.IO) {
                    val plan = batch.plan(context, contentResolver, trace::add)
                    val account = lookupSimAccount(context, batch.sim, trace::add, batch.manual, reselect)
                    CallPreview(batch, plan, account, refreshed = confirmed != null)
                }
                if (confirmed == null || result.plan != confirmed.plan || result.account != confirmed.account) {
                    preview = result
                } else {
                    val outcome = withContext(Dispatchers.IO) { insertCalls(context, contentResolver, confirmed, trace) }
                    lastSimDetails = outcome?.takeIf { it.verified }
                    report = outcome?.takeUnless { it.verified }
                    if (report == null) message = String.format(Locale.getDefault(), Constants.SUCCESS_GENERATION, confirmed.plan.size)
                    preview = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                preview = null
                report = if (e is SimAccessException) {
                    e.cause?.let { trace.add("系统异常：${it.systemFeedback()}") }
                    val stage = when (e.problem) {
                        SimLookup.AccountRestricted, SimLookup.NoAccount -> "匹配电话账户"
                        SimLookup.ReferenceChanged -> "核对参考通话"
                        else -> "识别 SIM 卡"
                    }
                    val problem = GenerationError.sim(batch.sim, e.problem)
                    val error = if (e.choices != null) problem.copy(
                        title = "确认 SIM ${batch.sim} 的账户",
                        details = "请选一通在系统电话里标有 SIM ${batch.sim} 的已接通记录。写入并核对成功后，下次会自动匹配。"
                    ) else problem
                    error.report(batch, "$phase / $stage", trace).copy(choices = e.choices)
                } else if (e is LogPermissionDenied) {
                    GenerationError.callLog.report(batch, "$phase / 检查通话记录权限", trace)
                } else {
                    trace.add(if (e is EmptyLogResponse) "通话记录查询：返回 null" else "系统异常：${e.systemFeedback()}")
                    GenerationError.read(e).report(batch, "$phase / 检查通话时间", trace)
                }
            } finally {
                busy = false
            }
        }
    }

    fun loadReferences(batch: CallBatch, choices: AccountChoices) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val calls = withContext(Dispatchers.IO) { contentResolver.referenceCalls(choices.allowed) }
                if (calls.isNotEmpty()) {
                    referenceList = calls
                } else {
                    report = GenerationError(
                        "SIM_HISTORY_EMPTY", "没有可供核对的通话",
                        "未找到关联当前账户的已接通记录。可将 SIM ${batch.sim} 设为默认拨号卡后重试，或不指定 SIM 卡。",
                        allowUnspecified = true
                    ).report(batch, "查找参考通话", listOf("可用参考通话：0 条"))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = if (e is SecurityException) GenerationError.callLog else GenerationError(
                    "SIM_HISTORY_READ", "读取参考通话失败", "系统未返回完整的通话账户信息。可将 SIM ${batch.sim} 设为默认拨号卡后重试。",
                    allowUnspecified = true
                )
                report = error.report(batch, "查找参考通话", listOf("系统异常：${e.systemFeedback()}"))
            } finally {
                busy = false
            }
        }
    }

    JournalScreen(
        numbers = phoneNumbersText,
        count = phoneNumbers.size,
        onNumbers = { phoneNumbersText = it; message = ""; inputError = "" },
        callType = callTypeUIState.selectedCallType,
        onCallType = { callTypeUIState = callTypeUIState.updateCallType(it); inputError = "" },
        sim = selectedSim,
        onSim = {
            if (selectedSim != it) lastSimDetails = null
            selectedSim = it
        },
        date = displayTime.substringBefore(' '),
        time = displayTime.substringAfter(' '),
        onDate = { showDatePicker = true },
        onTime = { showTimePicker = true },
        duration = durationLabel,
        onDuration = { showDuration = true },
        interval = interval.label,
        onInterval = { showInterval = true },
        ringSeconds = ringDuration,
        onRing = { ringDuration = it },
        inputError = inputError,
        message = message,
        onMessage = { message = it },
        onSimDetails = lastSimDetails?.let { details -> { report = details } },
        onGenerate = {
            val validation = callTypeUIState.validateCurrentState()
            val invalid = phoneNumbers.indexOfFirst { !isValidPhoneNumber(it) }
            when {
                busy || preview != null -> Unit
                phoneNumbers.isEmpty() -> inputError = Constants.ERROR_NO_PHONE_NUMBERS
                phoneNumbers.size > Constants.MAX_RECORDS -> inputError = "一次最多生成 ${Constants.MAX_RECORDS} 条通话记录"
                invalid >= 0 -> inputError = "第 ${invalid + 1} 个号码格式有误，请输入 7 至 15 位数字"
                !validation.isValid -> inputError = validation.errorMessage
                else -> {
                    inputError = ""
                    val slots = phoneNumbers.indices.map { index ->
                        CallSlot(
                            callTypeUIState.calculateFinalDuration(selectedRange, ringDuration),
                            if (index < phoneNumbers.lastIndex) interval.sampleSeconds() else 0
                        )
                    }
                    val batch = CallBatch(
                        phoneNumbers, startTimeMillis, slots, selectedSim,
                        callTypeUIState.selectedCallType, ringDuration, durationLabel, interval.label
                    )
                    checkPermission(batch.sim) { granted ->
                        if (granted) {
                            checkBatch(batch)
                        } else {
                            val trace = mutableListOf<String>()
                            val error = if (context.canAccessCallLog(trace::add) && batch.sim != Constants.SIM_UNSPECIFIED) {
                                trace.add("电话权限：授权请求未通过")
                                GenerationError.sim(batch.sim, SimLookup.Denied)
                            } else GenerationError.callLog
                            report = error.report(batch, "申请权限", trace)
                        }
                    }
                }
            }
        }
    )

    report?.let { issue ->
        val choices = issue.choices
        val pending = issue.pending
        val calls = referenceList
        if (calls != null && choices != null && pending != null) {
            JournalAccountPicker(
                sim = pending.sim,
                calls = calls,
                onDismiss = { referenceList = null },
                onSelect = { call ->
                    referenceList = null
                    report = null
                    checkBatch(pending.copy(manual = ManualChoice(choices.entry, call)))
                }
            )
        } else if (!busy) JournalErrorDialog(
            title = issue.title,
            details = issue.details,
            diagnostics = issue.diagnostics,
            verified = issue.verified,
            onDismiss = { report = null },
            onChooseCall = if (choices != null && pending != null) ({ loadReferences(pending, choices) }) else null,
            onUnspecified = pending?.let {
                {
                    report = null
                    lastSimDetails = null
                    selectedSim = Constants.SIM_UNSPECIFIED
                    checkBatch(pending.copy(sim = Constants.SIM_UNSPECIFIED, manual = null))
                }
            },
            onSettings = if (!issue.showSettings) null else ({
                report = null
                try {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)))
                } catch (_: RuntimeException) {
                    message = "请长按「${context.getString(R.string.app_name)}」图标，进入「应用信息」检查权限"
                }
            })
        )
    }

    if (showDuration) {
        JournalDuration(callTypeUIState, timeRanges, onDismiss = { showDuration = false }) {
            callTypeUIState = it
            showDuration = false
        }
    }

    if (showInterval) {
        JournalInterval(interval, onDismiss = { showInterval = false }) { updated ->
            preferences.edit()
                .putInt("interval_min_seconds", updated.minSeconds)
                .putInt("interval_max_seconds", updated.maxSeconds)
                .apply()
            interval = updated
            showInterval = false
        }
    }

    if (showDatePicker) {
        // Material 日期选择器以 UTC 午夜表示日历日期，本地时分单独保留。
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = localStart.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                Button(onClick = {
                    picker.selectedDateMillis?.let {
                        val date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        startTimeMillis = date.atTime(localStart.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                    }
                    showDatePicker = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("取消") } }
        ) { JournalDatePicker(picker) }
    }

    if (showTimePicker) {
        val picker = rememberTimePickerState(initialHour = localStart.hour, initialMinute = localStart.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("起始时间") },
            text = { TimePicker(state = picker, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                Button(onClick = {
                    startTimeMillis = localStart.toLocalDate().atTime(picker.hour, picker.minute)
                        .atZone(zone).toInstant().toEpochMilli()
                    showTimePicker = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("取消") } }
        )
    }

    if (busy && preview == null) {
        Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
    }
    preview?.let { current ->
        val batch = current.batch
        val reference = batch.manual?.call
        val simHint = when {
            reference != null -> {
                val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone)
                    .format(Instant.ofEpochMilli(reference.dateMillis))
                val direction = if (reference.outgoing) "呼出" else "已接"
                "手动核对：$time，$direction ${reference.durationSeconds} 秒。请确认是 SIM ${batch.sim}，核对写入成功后将记住此账户。"
            }
            current.account?.viaDefault == true -> "已核对系统默认拨号卡与电话账户。"
            current.account?.viaSaved == true -> "已匹配上次确认的 SIM ${batch.sim} 账户。"
            else -> null
        }
        JournalConfirmation(
            plan = current.plan, refreshed = current.refreshed, busy = busy,
            sim = batch.sim, simHint = simHint,
            onReselect = if (current.account?.viaSaved == true || reference != null) ({
                if (!busy && preview === current) {
                    preview = null
                    checkBatch(batch.copy(manual = null), reselect = true)
                }
            }) else null,
            type = batch.type, duration = batch.durationLabel,
            interval = batch.intervalLabel,
            onDismiss = { if (!busy) preview = null },
            onConfirm = {
                if (!busy && preview === current) checkBatch(batch, current)
            }
        )
    }
}

/** 在后台按已确认的时间逐条新增，失败时停止并报告实际已写入数量。 */
private suspend fun insertCalls(
    context: Context,
    resolver: ContentResolver,
    preview: CallPreview,
    trace: List<String>
): ErrorReport? {
    val batch = preview.batch
    val account = preview.account
    val phone = account?.phone
    var verification: SimWriteCheck? = null
    var written = 0
    var stage = "构建通话记录"
    try {
        preview.plan.forEachIndexed { index, call ->
            currentCoroutineContext().ensureActive()
            stage = "构建第 ${index + 1} 条记录"
            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, batch.numbers[index])
                put(CallLog.Calls.DATE, call.startMillis)
                put(CallLog.Calls.NEW, 1)
                put(CallLog.Calls.CACHED_NAME, "")
                put(CallLog.Calls.CACHED_NUMBER_TYPE, 0)
                put(CallLog.Calls.COUNTRY_ISO, Locale.getDefault().country)
                CallLogGenerator.createCallByType(this, batch.type, call.durationSeconds, batch.ringSeconds, context)
                preview.account?.putInto(this)
            }
            // 某些系统拒绝写入时会返回末段为 0 的 URI。停止该批次，避免误报或重复写入。
            stage = "写入第 ${index + 1} 条记录"
            val result = resolver.insert(CallLog.Calls.CONTENT_URI, values)
            val rowId = result?.lastPathSegment?.toLongOrNull()
            if (rowId == null || rowId <= 0) {
                val reason = if (result == null) "写入接口：返回 null" else "写入接口：未返回有效记录 ID"
                return GenerationError.write(written).report(batch, stage, trace + reason)
            }
            written++
            if (account != null && phone != null) {
                stage = "核对第 $written 条记录的卡标"
                val check = resolver.checkWrittenSim(rowId, phone, account.markers)
                if (!check.matched) {
                    return GenerationError.simWritten(written, false).report(batch, stage, trace + check.details)
                }
                verification = check
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return GenerationError.write(written, e).report(batch, stage, trace + "系统异常：${e.systemFeedback()}")
    }
    val checked = verification
    if (checked != null && account != null && phone != null) {
        val details = if (batch.manual != null) {
            val saved = SimBindingStore(context).save(account.entry, phone, account.markers)
            trace + if (saved) "选卡记忆：已保存到本机" else "选卡记忆：保存失败，下次需重新选卡"
        } else trace
        return GenerationError.simWritten(written, true).report(batch, "写入后复核", details + checked.details)
    }
    return null
}

// 预览函数
@Composable
@Preview(showBackground = true)
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
fun CallLogGeneratorAppPreview() {
    CallSlateTheme {
        CallLogGeneratorApp(contentResolver = LocalContext.current.contentResolver) { _, callback ->
            callback(true)
        }
    }
}
