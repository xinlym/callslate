package com.uselesswater.multicallloggeneration

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalSheet(title: String, onDismiss: () -> Unit, busy: Boolean = false, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val processing by rememberUpdatedState(busy)
    ModalBottomSheet(
        onDismissRequest = { if (!processing) onDismiss() },
        sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !processing }
        ),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surface,
        contentColor = colors.onSurface
    ) {
        Column(
            Modifier.fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 22.dp, end = 22.dp, bottom = 22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss, enabled = !busy) {
                    Icon(
                        painterResource(R.drawable.ic_close), "关闭",
                        Modifier.size(34.dp).background(colors.surfaceContainerLow, CircleShape).padding(8.dp),
                        tint = colors.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
internal fun JournalDuration(
    state: CallTypeUIState,
    ranges: List<TimeRange>,
    onDismiss: () -> Unit,
    onApply: (CallTypeUIState) -> Unit
) {
    var selection by rememberSaveable { mutableIntStateOf(state.selectedTimeRangeIndex) }
    var minText by rememberSaveable { mutableStateOf(state.customMinDuration.toString()) }
    var maxText by rememberSaveable { mutableStateOf(state.customMaxDuration.toString()) }
    val selected = state.updateTimeRangeIndex(selection)
    val custom = selected.shouldShowCustomDurationSettings
    val min = minText.toIntOrNull()
    val max = maxText.toIntOrNull()
    val draft = if (custom && min != null && max != null) selected.updateCustomDuration(min, max) else selected
    val bounds = Constants.TIME_RANGE_CUSTOM_MIN..Constants.TIME_RANGE_CUSTOM_MAX
    val error = when {
        !custom -> null
        min == null || max == null -> "请填写最短和最长时长"
        min !in bounds || max !in bounds -> "请输入 ${bounds.first} 至 ${bounds.last} 秒之间的整数"
        else -> draft.validateCurrentState().errorMessage.ifEmpty { null }
    }
    val colors = MaterialTheme.colorScheme
    JournalSheet("通话时长", onDismiss) {
        val focus = LocalFocusManager.current
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceContainerLow).selectableGroup()
        ) {
            ranges.forEachIndexed { index, range ->
                val active = selection == index
                val title = if (index == ranges.lastIndex) {
                    "自定义时长"
                } else {
                    "${range.minSeconds} 秒 – ${range.maxSeconds} 秒"
                }
                if (index > 0) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                }
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(active, role = Role.RadioButton, onClick = {
                            focus.clearFocus()
                            selection = index
                        })
                        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title, Modifier.weight(1f),
                        color = if (active) colors.primary else colors.onSurface,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    RadioButton(selected = active, onClick = null)
                }
            }
        }
        if (custom) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DurationField("最短（秒）", minText, { minText = it }, ImeAction.Next, error != null, Modifier.weight(1f))
                DurationField("最长（秒）", maxText, { maxText = it }, ImeAction.Done, error != null, Modifier.weight(1f))
            }
            if (error != null) {
                Text(error, Modifier.padding(top = 6.dp), color = colors.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                listOf("短通话" to (5..30), "中等通话" to (60..300), "长通话" to (600..1800)).forEach { (label, span) ->
                    TextButton(
                        onClick = {
                            focus.clearFocus()
                            minText = span.first.toString()
                            maxText = span.last.toString()
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(label) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onApply(draft) },
            enabled = error == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = RoundedCornerShape(17.dp)
        ) {
            Text("确定", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun JournalInterval(
    interval: CallInterval,
    onDismiss: () -> Unit,
    onApply: (CallInterval) -> Unit
) {
    val defaults = CallInterval()
    val range = if (interval.isFixed) defaults else interval
    var fixed by rememberSaveable { mutableStateOf(interval.isFixed) }
    var fixedText by rememberSaveable { mutableStateOf(if (interval.isFixed) interval.minSeconds.toString() else "60") }
    var minText by rememberSaveable { mutableStateOf(range.minSeconds.toString()) }
    var maxText by rememberSaveable { mutableStateOf(range.maxSeconds.toString()) }
    val min = (if (fixed) fixedText else minText).toIntOrNull()
    val max = if (fixed) min else maxText.toIntOrNull()
    val bounds = 0..CallInterval.MAX_SECONDS
    val error = when {
        min == null || max == null || min !in bounds || max !in bounds -> "请输入 0 至 ${bounds.last} 之间的整数"
        min > max -> "最短间隔不能大于最长间隔"
        else -> null
    }
    val draft = if (error == null && min != null && max != null) CallInterval(min, max) else null
    val colors = MaterialTheme.colorScheme
    JournalSheet("通话间隔", onDismiss) {
        val focus = LocalFocusManager.current
        Text("从上一通结束到下一通开始的时间。", color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, CircleShape).padding(4.dp).selectableGroup()) {
            listOf(false to "随机间隔", true to "固定间隔").forEach { (isFixed, title) ->
                val selected = fixed == isFixed
                Text(
                    title,
                    modifier = Modifier.weight(1f).clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceContainer)
                        .selectable(selected, role = Role.RadioButton) {
                            focus.clearFocus()
                            fixed = isFixed
                        }
                        .padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                    color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (fixed) {
            DurationField("间隔（秒）", fixedText, { fixedText = it }, ImeAction.Done, error != null, Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DurationField("最短（秒）", minText, { minText = it }, ImeAction.Next, error != null, Modifier.weight(1f))
                DurationField("最长（秒）", maxText, { maxText = it }, ImeAction.Done, error != null, Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                error ?: when {
                    draft?.isFixed == true -> "每次间隔 ${draft.minSeconds} 秒"
                    else -> "每次在范围内随机取值"
                },
                Modifier.weight(1f), color = if (error != null) colors.error else colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = {
                focus.clearFocus()
                fixed = false
                minText = defaults.minSeconds.toString()
                maxText = defaults.maxSeconds.toString()
            }) { Text("恢复默认") }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { if (draft != null) onApply(draft) },
            enabled = draft != null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = RoundedCornerShape(17.dp)
        ) {
            Text("确定", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun DurationField(
    label: String,
    text: String,
    onChange: (String) -> Unit,
    action: ImeAction,
    invalid: Boolean,
    modifier: Modifier
) {
    OutlinedTextField(
        value = text,
        onValueChange = { if (it.all(Char::isDigit)) onChange(it) },
        modifier = modifier,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = action),
        singleLine = true,
        isError = invalid,
        shape = RoundedCornerShape(14.dp)
    )
}

@Composable
internal fun JournalErrorDialog(
    title: String,
    details: String,
    diagnostics: String,
    onDismiss: () -> Unit,
    onSettings: (() -> Unit)?,
    onUnspecified: (() -> Unit)?,
    verified: Boolean = false,
    onChooseCall: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var copied by remember(title, details, diagnostics) { mutableStateOf<Boolean?>(null) }
    var expanded by remember(diagnostics) { mutableStateOf(onChooseCall == null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, Modifier.semantics { heading() }, color = if (verified || onChooseCall != null) colors.primary else colors.error,
                    style = MaterialTheme.typography.titleLarge)
                Text(details, color = colors.onSurface, style = MaterialTheme.typography.bodyLarge)
                if (onChooseCall != null) {
                    Button(
                        onClick = onChooseCall,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_phone), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("按已有通话选卡", textAlign = TextAlign.Center)
                    }
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "收起诊断详情" else "查看诊断详情")
                    }
                }
                if (expanded) Column(
                    Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(16.dp))
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (verified) "写入详情" else "诊断详情", Modifier.weight(1f), color = colors.onSurface,
                            style = MaterialTheme.typography.titleSmall)
                        TextButton(modifier = Modifier.weight(1f), onClick = {
                            copied = try {
                                clipboard.setText(AnnotatedString("$title\n$details\n\n$diagnostics"))
                                true
                            } catch (_: RuntimeException) {
                                false
                            }
                        }) {
                            Text(if (copied == true) "已复制" else "复制详情",
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center)
                        }
                    }
                    if (copied == false) {
                        Text("复制失败，可长按下方文字手动复制。", color = colors.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(bottom = 8.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    SelectionContainer {
                        Text(diagnostics, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            if (onUnspecified != null && onChooseCall != null) {
                TextButton(onClick = onUnspecified) { Text("不指定 SIM 卡") }
            } else if (onUnspecified != null) {
                Button(onClick = onUnspecified) { Text("不指定 SIM 卡") }
            } else if (onSettings != null) {
                Button(onClick = onSettings) { Text("去设置") }
            } else {
                Button(onClick = onDismiss) { Text(if (onChooseCall != null) "取消" else "知道了") }
            }
        },
        dismissButton = {
            if (onUnspecified != null || onSettings != null) {
                TextButton(onClick = onDismiss) { Text("取消") }
            }
            if (onUnspecified != null && onSettings != null) {
                TextButton(onClick = onSettings) { Text("去设置") }
            }
        },
        containerColor = colors.surface
    )
}

@Composable
internal fun JournalAccountPicker(
    sim: Int,
    calls: List<ReferenceCall>,
    onDismiss: () -> Unit,
    onSelect: (ReferenceCall) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val localTime = planDateTime.withZone(ZoneId.systemDefault())
    JournalSheet("按已有通话选卡", onDismiss) {
        if (calls.isEmpty()) {
            Text("没有可用的已接通记录，请返回重新选卡。", style = MaterialTheme.typography.bodyLarge)
        } else {
            Text("请选一通你确定用 SIM $sim 接听或拨出的已接通电话。",
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("请对照系统电话的卡标、时间和时长选择。写入并核对成功后，手记会在本机记住这张卡的账户。",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerLow)
            ) {
                items(calls.size) { index ->
                    val call = calls[index]
                    if (index > 0) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.Button, onClickLabel = "使用此账户预览") { onSelect(call) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            painterResource(if (call.outgoing) R.drawable.ic_outgoing else R.drawable.ic_incoming),
                            null, Modifier.size(22.dp), tint = colors.primary
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(localTime.format(Instant.ofEpochMilli(call.dateMillis)),
                                style = MaterialTheme.typography.titleSmall)
                            val direction = if (call.outgoing) "呼出" else "已接"
                            Text("$direction · ${call.durationSeconds} 秒", color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("预览", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("取消", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun JournalConfirmation(
    plan: List<PlannedCall>,
    refreshed: Boolean,
    busy: Boolean,
    sim: Int,
    simHint: String?,
    onReselect: (() -> Unit)?,
    type: CallType,
    duration: String?,
    interval: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val count = plan.size
    val start = plan.first().startMillis
    val end = plan.last().let { it.startMillis + it.durationSeconds * Constants.MILLISECONDS_PER_SECOND }
    val zone = ZoneId.systemDefault()
    val conflicts = remember(plan) { plan.indices.filter { plan[it].startMillis > plan[it].requestedMillis } }
    JournalSheet("确认生成", onDismiss, busy) {
        Text(
            buildAnnotatedString {
                append("确认后将向系统写入 ")
                withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) {
                    append("$count 条")
                }
                append("通话记录。")
            },
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(16.dp))
        if (conflicts.isNotEmpty()) {
            ConflictPreview(plan, conflicts, zone)
            Spacer(Modifier.height(12.dp))
        }
        Column(
            Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            DetailRow(R.drawable.ic_phone, "通话类型", type.displayName)
            DetailRow(R.drawable.ic_sim, "SIM 卡", if (sim == Constants.SIM_UNSPECIFIED) "不指定" else "SIM $sim")
            if (!simHint.isNullOrBlank()) {
                Text(
                    simHint,
                    Modifier.fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    color = colors.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium
                )
            }
            if (onReselect != null) {
                TextButton(onClick = onReselect, enabled = !busy) { Text("重新选卡") }
            }
            DetailRow(R.drawable.ic_calendar, "起始时间", planDateTime.withZone(zone).format(Instant.ofEpochMilli(start)))
            if (count > 1) {
                DetailRow(R.drawable.ic_clock, "结束时间", planDateTime.withZone(zone).format(Instant.ofEpochMilli(end)))
            }
            if (duration != null) {
                DetailRow(R.drawable.ic_timer, if (type == CallType.MISSED) "响铃时长" else "通话时长", duration)
            }
            if (count > 1) {
                DetailRow(R.drawable.ic_interval, "通话间隔", interval)
            }
        }
        if (refreshed) {
            val change = if (sim == Constants.SIM_UNSPECIFIED) "通话时间" else "通话时间或 SIM 卡信息"
            Text("${change}已变化，请重新确认", Modifier.padding(top = 12.dp),
                color = colors.onTertiaryContainer, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                shape = RoundedCornerShape(17.dp)
            ) {
                Text("取消", style = MaterialTheme.typography.titleMedium)
            }
            Button(
                onClick = onConfirm,
                enabled = !busy,
                modifier = Modifier.weight(2f).heightIn(min = 54.dp),
                shape = RoundedCornerShape(17.dp)
            ) {
                if (!busy) {
                    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (busy) "处理中…" else "确认写入", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private val planDateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private val planTime = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable
private fun ConflictPreview(plan: List<PlannedCall>, conflicts: List<Int>, zone: ZoneId) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember(plan) { mutableStateOf(false) }
    val firstDay = Instant.ofEpochMilli(plan.first().startMillis).atZone(zone).toLocalDate()
    Column(
        Modifier.fillMaxWidth().background(colors.primaryContainer, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("${conflicts.size} 条与已有通话冲突，将顺延", color = colors.onPrimaryContainer,
            style = MaterialTheme.typography.titleSmall)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 160.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(if (expanded) conflicts else conflicts.take(1)) { index ->
                val call = plan[index]
                val from = Instant.ofEpochMilli(call.requestedMillis).atZone(zone)
                val to = Instant.ofEpochMilli(call.startMillis).atZone(zone)
                val sameDay = from.toLocalDate() == firstDay && to.toLocalDate() == firstDay
                val times = if (sameDay) "${from.format(planTime)} → ${to.format(planTime)}"
                    else "\n${from.format(planDateTime)}\n→ ${to.format(planDateTime)}"
                Text("第 ${index + 1} 条  $times", color = colors.onPrimaryContainer,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (conflicts.size > 1) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Text(if (expanded) "收起" else "查看全部调整")
            }
        }
    }
}

@Composable
private fun DetailRow(icon: Int, label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = colors.primary)
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(
            value, Modifier.weight(1f), textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
        )
    }
}
