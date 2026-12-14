package com.uselesswater.multicallloggeneration

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.launch

// 与 LocalDate.dayOfWeek 的 ISO 顺序一致，避开部分系统把中文星期都缩写为「星」的问题。
private const val WEEKDAYS = "一二三四五六日"

private val LocalDate.chineseLabel: String
    get() = "${year}年${monthValue}月${dayOfMonth}日"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalDatePicker(state: DatePickerState) {
    if (ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.language != "zh") {
        DatePicker(state = state, showModeToggle = false)
        return
    }
    val today = LocalDate.now()
    val selected = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
        ?: today
    val years = state.yearRange
    val first = YearMonth.of(years.first, 1)
    val pager = rememberPagerState(
        initialPage = (selected.year - years.first) * 12 + selected.monthValue - 1,
        pageCount = { (years.last - years.first + 1) * 12 }
    )
    val month = first.plusMonths(pager.currentPage.toLong())
    val scope = rememberCoroutineScope()
    var choosingYear by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 18.dp)) {
            Text("选择日期", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Text("${selected.chineseLabel}  星期${WEEKDAYS[selected.dayOfWeek.value - 1]}",
                style = MaterialTheme.typography.headlineSmall, color = colors.onSurface)
        }
        HorizontalDivider(color = colors.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { choosingYear = !choosingYear }) {
                    Text("${month.year}年${month.monthValue}月", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(4.dp))
                    Icon(painterResource(R.drawable.ic_chevron), if (choosingYear) "返回日历" else "选择年份",
                        Modifier.size(18.dp).rotate(if (choosingYear) -90f else 90f))
                }
            }
            if (!choosingYear) {
                IconButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                    enabled = pager.currentPage > 0
                ) { Icon(painterResource(R.drawable.ic_chevron), "上个月", Modifier.size(20.dp).rotate(180f)) }
                IconButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    enabled = pager.currentPage < pager.pageCount - 1
                ) { Icon(painterResource(R.drawable.ic_chevron), "下个月", Modifier.size(20.dp)) }
            }
        }
        if (choosingYear) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = rememberLazyGridState(initialFirstVisibleItemIndex = (month.year - years.first - 6).coerceAtLeast(0)),
                modifier = Modifier.fillMaxWidth().height(294.dp).padding(horizontal = 12.dp)
            ) {
                items(years.last - years.first + 1) { index ->
                    val year = years.first + index
                    CalendarCell("$year", "${year}年", year == month.year, year == today.year,
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp).height(40.dp)) {
                        choosingYear = false
                        scope.launch { pager.scrollToPage(index * 12 + month.monthValue - 1) }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                WEEKDAYS.forEach { day ->
                    Text(day.toString(), Modifier.weight(1f).padding(vertical = 8.dp)
                        .semantics { heading(); contentDescription = "星期$day" },
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant)
                }
            }
            HorizontalPager(state = pager, modifier = Modifier.padding(horizontal = 12.dp)) { page ->
                MonthGrid(first.plusMonths(page.toLong()), selected, today) { date ->
                    state.selectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    val leading = month.atDay(1).dayOfWeek.value - 1
    Column {
        repeat(6) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(WEEKDAYS.length) { column ->
                    val day = week * WEEKDAYS.length + column - leading + 1
                    Box(Modifier.weight(1f).height(44.dp), contentAlignment = Alignment.Center) {
                        if (day in 1..month.lengthOfMonth()) {
                            val date = month.atDay(day)
                            CalendarCell("$day", "${date.chineseLabel}星期${WEEKDAYS[column]}",
                                date == selected, date == today, Modifier.size(40.dp)) { onSelect(date) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarCell(
    text: String, description: String, selected: Boolean, current: Boolean,
    modifier: Modifier, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val decoration = when {
        selected -> Modifier.background(colors.primary)
        current -> Modifier.border(1.dp, colors.primary, CircleShape)
        else -> Modifier
    }
    Box(modifier.clip(CircleShape).then(decoration)
        .selectable(selected, onClick = onClick)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) colors.onPrimary else if (current) colors.primary else colors.onSurface)
    }
}
