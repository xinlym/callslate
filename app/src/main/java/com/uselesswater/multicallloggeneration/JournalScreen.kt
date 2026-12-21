package com.uselesswater.multicallloggeneration

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
private fun compactLayout(): Boolean =
    LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale < 340

@Composable
internal fun JournalScreen(
    numbers: String,
    count: Int,
    onNumbers: (String) -> Unit,
    callType: CallType,
    onCallType: (CallType) -> Unit,
    sim: Int,
    onSim: (Int) -> Unit,
    date: String,
    time: String,
    onDate: () -> Unit,
    onTime: () -> Unit,
    duration: String?,
    onDuration: () -> Unit,
    interval: String,
    onInterval: () -> Unit,
    ringSeconds: Int,
    onRing: (Int) -> Unit,
    inputError: String,
    message: String,
    onMessage: (String) -> Unit,
    onSimDetails: (() -> Unit)?,
    onGenerate: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (message.isNotBlank()) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Short)
            onMessage("")
        }
    }
    Box(
        Modifier.fillMaxSize().background(colors.background).drawBehind {
            val top = 292.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(colors.primaryContainer, Color.Transparent), endY = top))
            drawRect(Brush.radialGradient(listOf(colors.secondaryContainer, Color.Transparent),
                center = Offset(size.width * .91f, 80.dp.toPx()), radius = 252.dp.toPx()))
        }.windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {
                JournalHeader()
                NumberPanel(numbers, count, onNumbers, onMessage)
                Spacer(Modifier.height(14.dp))
                CallPanel(callType, onCallType, sim, onSim)
                if (onSimDetails != null) {
                    TextButton(onClick = onSimDetails, modifier = Modifier.align(Alignment.End)) {
                        Text("查看上次 SIM $sim 写入详情")
                    }
                }
                Spacer(Modifier.height(14.dp))
                TimePanel(date, time, onDate, onTime, callType, duration, onDuration, ringSeconds, onRing,
                    interval, onInterval)
                Spacer(Modifier.height(6.dp))
            }
            if (inputError.isNotBlank()) {
                Text(
                    inputError,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
                        .background(colors.errorContainer, MaterialTheme.shapes.small)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Box(Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
                GenerateButton {
                    focus.clearFocus()
                    onGenerate()
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
    }
}

@Composable
private fun JournalHeader() {
    val colors = MaterialTheme.colorScheme
    val compact = compactLayout()
    Row(Modifier.fillMaxWidth().heightIn(min = 94.dp).padding(start = 6.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Text(stringResource(R.string.app_name),
                modifier = Modifier.semantics { heading() }.drawBehind {
                    val w = size.width
                    val h = size.height
                    val flourish = Path().apply {
                        moveTo(0f, h * .92f)
                        quadraticTo(w * .5f, h * .79f, w + 6.dp.toPx(), h * .89f)
                    }
                    drawPath(flourish, Color(0xFFFFBE58).copy(alpha = .66f),
                        style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                },
                style = MaterialTheme.typography.headlineLarge,
                fontSize = if (compact) 26.sp else 32.sp,
                color = colors.onBackground)
        }
        Box(Modifier.width(if (compact) 110.dp else 142.dp).height(94.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                fun star(x: Float, y: Float, r: Float, color: Color) {
                    val cx = x * size.width
                    val cy = y * size.height
                    val rx = r.dp.toPx()
                    val ry = rx * 1.25f
                    val path = Path().apply {
                        moveTo(cx, cy - ry)
                        quadraticTo(cx + rx * .12f, cy - ry * .12f, cx + rx, cy)
                        quadraticTo(cx + rx * .12f, cy + ry * .12f, cx, cy + ry)
                        quadraticTo(cx - rx * .12f, cy + ry * .12f, cx - rx, cy)
                        quadraticTo(cx - rx * .12f, cy - ry * .12f, cx, cy - ry)
                    }
                    drawPath(path, color)
                }
                star(.085f, .44f, 7f, Color(0xFFF5A532))
                star(.84f, .29f, 5.5f, Color(0xFFAB74E2))
                star(.94f, .62f, 4f, Color(0xFFF4A531))
                drawCircle(Color(0xFFFF8EAA), 2.3.dp.toPx(), Offset(size.width * .29f, size.height * .13f))
                drawCircle(Color(0xFFC39BE5), 2.dp.toPx(), Offset(size.width * .12f, size.height * .75f))
            }
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(if (compact) 82.dp else 90.dp))
        }
    }
}

@Composable
private fun Glyph(@DrawableRes icon: Int, color: Color, size: Dp = 20.dp, label: String? = null) {
    Icon(painterResource(icon), label, tint = color, modifier = Modifier.size(size))
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        border = BorderStroke(.7.dp, colors.outlineVariant.copy(alpha = .85f)), color = colors.surface) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), content = content)
    }
}

@Composable
private fun PanelHeading(@DrawableRes icon: Int, title: String, background: Color, tint: Color,
                         modifier: Modifier = Modifier.fillMaxWidth(),
                         trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(background, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center) { Glyph(icon, tint, 19.dp) }
        Text(title, Modifier.padding(start = 9.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium)
        trailing()
    }
}

@Composable
private fun NumberPanel(numbers: String, count: Int, onChange: (String) -> Unit, onMessage: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(15.dp)
    Panel {
        PanelHeading(R.drawable.ic_phone, "电话号码", colors.primaryContainer, colors.primary) {
            Spacer(Modifier.weight(1f))
            Text("$count / ${Constants.MAX_RECORDS}", style = MaterialTheme.typography.labelMedium,
                color = if (count > Constants.MAX_RECORDS) colors.error else colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, shape)
            .border(if (focused) 1.4.dp else 1.dp, if (focused) colors.primary else colors.outlineVariant, shape)) {
            BasicTextField(
                value = numbers, onValueChange = onChange,
                interactionSource = interactions,
                modifier = Modifier.fillMaxWidth().heightIn(min = 74.dp).padding(horizontal = 14.dp, vertical = 11.dp)
                    .semantics { contentDescription = "电话号码，每行一个" },
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false),
                decorationBox = { field ->
                    Box {
                        if (numbers.isEmpty()) Text(if (compactLayout()) "输入号码，每行一个" else "输入或粘贴电话号码，每行一个", color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium)
                        field()
                    }
                }
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = {
                    val pasted = try {
                        clipboard.getText()?.text?.trim().orEmpty()
                    } catch (_: SecurityException) {
                        onMessage("系统拒绝读取剪贴板，请检查粘贴权限或手动输入号码")
                        return@TextButton
                    } catch (_: RuntimeException) {
                        onMessage("剪贴板读取失败，请重新复制后再试或手动输入号码")
                        return@TextButton
                    }
                    if (pasted.isBlank()) onMessage("剪贴板中没有文字")
                    else onChange(if (numbers.isBlank()) pasted else numbers.trimEnd() + "\n" + pasted)
                }) {
                    Glyph(R.drawable.ic_clipboard, colors.primary, 16.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("粘贴", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = { onChange("") }, enabled = numbers.isNotEmpty(),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant,
                        disabledContentColor = colors.outline)) {
                    Glyph(R.drawable.ic_clear, LocalContentColor.current, 16.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("清空", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private data class CallOption(val type: CallType, val label: String, @DrawableRes val icon: Int)

private val callOptions = listOf(
    CallOption(CallType.OUTGOING, "呼出", R.drawable.ic_outgoing),
    CallOption(CallType.INCOMING, "已接", R.drawable.ic_incoming),
    CallOption(CallType.MISSED, "未接", R.drawable.ic_missed),
    CallOption(CallType.REJECTED, "拒接", R.drawable.ic_reject),
    CallOption(CallType.OUTGOING_UNANSWERED, CallType.OUTGOING_UNANSWERED.displayName, R.drawable.ic_unanswered)
)

private val simOptions = listOf(
    Constants.SIM_UNSPECIFIED to "不指定",
    1 to Constants.SIM_OPTION_SIM1,
    2 to Constants.SIM_OPTION_SIM2
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallPanel(type: CallType, onType: (CallType) -> Unit, sim: Int, onSim: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val narrow = compactLayout()
    Panel {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PanelHeading(R.drawable.ic_sim, "通话设置", colors.tertiaryContainer, colors.onTertiaryContainer,
                modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
            // 整组按最长标签等分宽度，共用行高，切换时只改变配色。
            Row(
                Modifier.align(Alignment.CenterVertically)
                    .background(colors.surfaceContainer, CircleShape)
                    .padding(3.dp).selectableGroup()
                    .width(IntrinsicSize.Max).height(IntrinsicSize.Min)
            ) {
                simOptions.forEach { (slot, name) ->
                    val selected = sim == slot
                    Box(Modifier.weight(1f).fillMaxHeight().widthIn(min = 48.dp).clip(CircleShape)
                        .background(if (selected) colors.primary else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) { focus.clearFocus(); onSim(slot) }
                        .padding(horizontal = if (narrow) 6.dp else 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center) {
                        Text(name, maxLines = 1, color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            callOptions.chunked(if (narrow) 3 else callOptions.size).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        val weight = if (!narrow && item.type == CallType.OUTGOING_UNANSWERED) 1.65f else 1f
                        CallTile(Modifier.weight(weight), item.icon, item.label, item.type == type) {
                            focus.clearFocus()
                            onType(item.type)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallTile(modifier: Modifier, @DrawableRes icon: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val background by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        label = "通话类型底色")
    val ink = if (selected) colors.primary else colors.onSurfaceVariant
    Column(modifier.clip(shape).background(background)
        .border(1.2.dp, if (selected) colors.primary else Color.Transparent, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Glyph(icon, ink, 23.dp)
        Spacer(Modifier.height(6.dp))
        Text(label, color = ink, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun TimePanel(
    date: String, time: String, onDate: () -> Unit, onTime: () -> Unit,
    type: CallType, duration: String?, onDuration: () -> Unit, ringSeconds: Int, onRing: (Int) -> Unit,
    interval: String, onInterval: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Panel {
        PanelHeading(R.drawable.ic_clock, "时间设置", colors.secondaryContainer, colors.onSecondaryContainer)
        Spacer(Modifier.height(5.dp))
        SettingRow(R.drawable.ic_calendar, "起始日期", date, onDate)
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
        SettingRow(R.drawable.ic_clock, "起始时间", time, onTime)
        if (type.requiresDuration) {
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
            SettingRow(R.drawable.ic_timer, "通话时长", duration.orEmpty(), onDuration)
        } else if (type == CallType.MISSED) {
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_timer, colors.onSurfaceVariant, 19.dp)
                Text("响铃时长", Modifier.padding(start = 11.dp), style = MaterialTheme.typography.bodyMedium)
                Slider(value = ringSeconds.toFloat(), onValueChange = { onRing(it.roundToInt()) },
                    valueRange = 1f..60f, steps = 58,
                    colors = SliderDefaults.colors(
                        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
                        inactiveTrackColor = colors.primaryContainer
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                        .semantics { contentDescription = "响铃时长（秒）" })
                Text("$ringSeconds 秒", color = colors.primary, style = MaterialTheme.typography.titleSmall)
            }
        }
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .7f))
        SettingRow(R.drawable.ic_interval, "通话间隔", interval, onInterval)
    }
}

@Composable
private fun SettingRow(@DrawableRes icon: Int, title: String, value: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
        .clickable(role = Role.Button) { focus.clearFocus(); onClick() }
        .padding(start = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, colors.onSurfaceVariant, 19.dp)
        Text(title, Modifier.padding(start = 11.dp, end = 10.dp).weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.width(6.dp))
        Glyph(R.drawable.ic_chevron, colors.outline, 17.dp)
    }
}

@Composable
private fun GenerateButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val gradient = Brush.horizontalGradient(listOf(Color(0xFF7545D1), Color(0xFF9551CF)))
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .shadow(8.dp, shape, ambientColor = Color(0xFF8056D8), spotColor = Color(0xFF8056D8))
            .background(gradient, shape),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White)
    ) {
        Glyph(R.drawable.ic_sparkles, Color.White, 22.dp)
        Spacer(Modifier.width(9.dp))
        Text("生成", style = MaterialTheme.typography.titleMedium)
    }
}
