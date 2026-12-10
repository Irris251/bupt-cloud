package cn.edu.bupt.cloud.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.edu.bupt.cloud.domain.CampusCalendar
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private val PICKER_WEEKDAYS = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
private const val PICKER_BASE_PAGE = 600
private const val PICKER_PAGE_COUNT = 1201

/**
 * HyperOS / MIUI Clock-style 2-column vertical wheel picker for 24-hour time selection.
 * Supports smooth snap-fling wrap-around scrolling, center highlight with hairline dividers,
 * light haptic tick on value change, and nested-scroll isolation inside scrollable pages.
 */
@Composable
fun MiuixTimeWheelPicker(
    hour: Int,
    minute: Int,
    onTimeChanged: (hour: Int, minute: Int) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = LocalCloudPalette.current.surfaceMuted,
    itemHeight: Dp = 44.dp
) {
    val p = LocalCloudPalette.current
    val latestHour by rememberUpdatedState(hour.coerceIn(0, 23))
    val latestMinute by rememberUpdatedState(minute.coerceIn(0, 59))
    val latestOnChanged by rememberUpdatedState(onTimeChanged)

    // Absorb leftover vertical drag/fling so scrolling the wheel never moves an outer verticalScroll parent.
    val isolateScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = Offset(0f, available.y)

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                Velocity(0f, available.y)
        }
    }

    val totalHeight = itemHeight * 3

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor)
            .nestedScroll(isolateScroll),
        contentAlignment = Alignment.Center
    ) {
        // Two subtle horizontal hairline dividers framing the centered selected row
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(itemHeight),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(p.border.copy(alpha = 0.85f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(p.border.copy(alpha = 0.85f))
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            CircularNumberWheelColumn(
                count = 24,
                selectedValue = latestHour,
                itemHeight = itemHeight,
                modifier = Modifier.weight(1f),
                onValueSelected = { newH ->
                    if (newH != latestHour) latestOnChanged(newH, latestMinute)
                }
            )
            Text(
                text = ":",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink2,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            CircularNumberWheelColumn(
                count = 60,
                selectedValue = latestMinute,
                itemHeight = itemHeight,
                modifier = Modifier.weight(1f),
                onValueSelected = { newM ->
                    if (newM != latestMinute) latestOnChanged(latestHour, newM)
                }
            )
        }
    }
}

@Composable
private fun CircularNumberWheelColumn(
    count: Int,
    selectedValue: Int,
    itemHeight: Dp,
    modifier: Modifier = Modifier,
    onValueSelected: (Int) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }.coerceAtLeast(1f)
    val latestOnSelected by rememberUpdatedState(onValueSelected)

    val totalVirtualItems = count * 400
    val middleCycleStart = (totalVirtualItems / 2 / count) * count
    val initialIndex = middleCycleStart + selectedValue.coerceIn(0, count - 1)

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    val centeredIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                listState.firstVisibleItemIndex
            } else {
                val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
                visible.minByOrNull { item ->
                    abs((item.offset + item.size / 2) - viewportCenter)
                }?.index ?: listState.firstVisibleItemIndex
            }
        }
    }

    // Track internal emission to avoid redundant programmatic jump
    var lastEmitted by remember { mutableIntStateOf(selectedValue.coerceIn(0, count - 1)) }

    LaunchedEffect(listState) {
        snapshotFlow { centeredIndex % count }
            .distinctUntilChanged()
            .collect { value ->
                if (value != lastEmitted) {
                    lastEmitted = value
                    Haptics.light(context, view)
                    latestOnSelected(value)
                }
            }
    }

    // Sync external value changes (e.g. quick preset or editor reopen)
    LaunchedEffect(selectedValue) {
        val clamped = selectedValue.coerceIn(0, count - 1)
        if (clamped != lastEmitted) {
            lastEmitted = clamped
            val cur = listState.firstVisibleItemIndex
            val curMod = cur % count
            var delta = clamped - curMod
            if (delta > count / 2) delta -= count
            if (delta < -count / 2) delta += count
            val target = (cur + delta).coerceIn(count, totalVirtualItems - count)
            listState.scrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = itemHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxHeight()
    ) {
        items(totalVirtualItems) { idx ->
            val value = idx % count
            val distanceFromCenter by remember(idx) {
                derivedStateOf {
                    val info = listState.layoutInfo
                    val itemInfo = info.visibleItemsInfo.firstOrNull { it.index == idx }
                    if (itemInfo == null) {
                        1f
                    } else {
                        val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        val itemCenter = itemInfo.offset + itemInfo.size / 2f
                        (abs(itemCenter - viewportCenter) / itemHeightPx).coerceIn(0f, 1.3f)
                    }
                }
            }
            val isFocused = distanceFromCenter < 0.45f
            val alpha = (1f - distanceFromCenter * 0.65f).coerceIn(0.28f, 1f)
            val scale = (1f - distanceFromCenter * 0.18f).coerceIn(0.78f, 1f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        scope.launch { listState.animateScrollToItem(idx) }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "%02d".format(value),
                    fontSize = 24.sp,
                    fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isFocused) p.ink else p.ink3,
                    style = TabularStyle,
                    modifier = Modifier.graphicsLayer {
                        this.alpha = alpha
                        scaleX = scale
                        scaleY = scale
                    }
                )
            }
        }
    }
}

/**
 * MIUIX-styled dialog wrapping [MiuixTimeWheelPicker] for secondary time fields (e.g. event start/end).
 */
@Composable
fun MiuixTimeWheelDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var curHour by remember(initialHour) { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var curMinute by remember(initialMinute) { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(p.surface)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.ink)
                Text(
                    text = "%02d:%02d".format(curHour, curMinute),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accent,
                    style = TabularStyle
                )
            }

            MiuixTimeWheelPicker(
                hour = curHour,
                minute = curMinute,
                onTimeChanged = { h, m ->
                    curHour = h
                    curMinute = m
                },
                containerColor = p.surfaceMuted
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(p.surfaceMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(p.accent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.confirm(context, view)
                            onConfirm(curHour, curMinute)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("确定", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}

/**
 * Custom MIUIX-styled calendar date picker dialog, unified with the app's palette, rounded corners,
 * campus holiday highlights, and horizontal swipe month switching.
 */
@Composable
fun MiuixDatePickerDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val baseMonth = remember { YearMonth.from(today) }

    var picked by remember(initialDate) { mutableStateOf(initialDate) }
    val initialOffset = remember(initialDate) {
        ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(initialDate)).toInt()
    }
    val pagerState = rememberPagerState(
        initialPage = (PICKER_BASE_PAGE + initialOffset).coerceIn(0, PICKER_PAGE_COUNT - 1),
        pageCount = { PICKER_PAGE_COUNT }
    )
    val displayMonth = remember(pagerState.currentPage) {
        baseMonth.plusMonths((pagerState.currentPage - PICKER_BASE_PAGE).toLong())
    }

    LaunchedEffect(pagerState) {
        var lastPage = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != lastPage) {
                lastPage = page
                Haptics.light(context, view)
            }
        }
    }

    fun jumpToDate(date: LocalDate) {
        picked = date
        val diff = ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(date)).toInt()
        val targetPage = (PICKER_BASE_PAGE + diff).coerceIn(0, PICKER_PAGE_COUNT - 1)
        if (targetPage != pagerState.currentPage) {
            scope.launch { pagerState.animateScrollToPage(targetPage) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(p.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top selected date summary & quick jump chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${picked.year}年${picked.monthValue}月${picked.dayOfMonth}日 ${PICKER_WEEKDAYS[picked.dayOfWeek.value]}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    style = TabularStyle
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("今天" to today, "明天" to today.plusDays(1), "后天" to today.plusDays(2)).forEach { (label, d) ->
                        FilterChip(
                            label = label,
                            selected = picked == d,
                            onClick = { jumpToDate(d) }
                        )
                    }
                }
            }

            Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(p.border))

            // Month navigation header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(p.surfaceMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            if (pagerState.currentPage > 0) {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.ChevronLeft, contentDescription = "上月", tint = p.ink, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "${displayMonth.year}年${displayMonth.monthValue}月",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    style = TabularStyle
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(p.surfaceMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            if (pagerState.currentPage < PICKER_PAGE_COUNT - 1) {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.ChevronRight, contentDescription = "下月", tint = p.ink, modifier = Modifier.size(16.dp))
                }
            }

            // Weekday labels
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                    Text(
                        text = wd,
                        fontSize = 11.sp,
                        color = p.ink3,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Swipeable month grid (fixed 6-row height so dialog never jumps during swipe)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp)
            ) { page ->
                val pageMonth = baseMonth.plusMonths((page - PICKER_BASE_PAGE).toLong())
                val firstDay = pageMonth.atDay(1)
                val leadingBlanks = firstDay.dayOfWeek.value - 1
                val daysInMonth = pageMonth.lengthOfMonth()

                Column(modifier = Modifier.fillMaxSize()) {
                    for (row in 0 until 6) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (col in 0 until 7) {
                                val dayNum = row * 7 + col - leadingBlanks + 1
                                if (dayNum in 1..daysInMonth) {
                                    val date = pageMonth.atDay(dayNum)
                                    val dayInfo = remember(date) { CampusCalendar.dayInfo(date) }
                                    val isSelected = date == picked
                                    val isToday = date == today
                                    val shape = RoundedCornerShape(9.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(1.5.dp)
                                            .height(33.dp)
                                            .clip(shape)
                                            .background(
                                                when {
                                                    isSelected -> p.accent
                                                    dayInfo.isHoliday -> p.holidayBg
                                                    isToday -> p.accentSoft
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .then(
                                                if (isToday && !isSelected) {
                                                    Modifier.border(1.dp, p.accent, shape)
                                                } else Modifier
                                            )
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                Haptics.light(context, view)
                                                picked = date
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = dayNum.toString(),
                                                fontSize = 12.sp,
                                                lineHeight = 13.sp,
                                                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                                color = when {
                                                    isSelected -> Color.White
                                                    isToday -> p.accent
                                                    dayInfo.isHoliday -> p.holidayInk
                                                    else -> p.ink
                                                },
                                                style = TabularStyle
                                            )
                                            if (dayInfo.shortLabel.isNotBlank()) {
                                                Text(
                                                    text = dayInfo.shortLabel,
                                                    fontSize = 7.5.sp,
                                                    lineHeight = 8.5.sp,
                                                    maxLines = 1,
                                                    color = when {
                                                        isSelected -> Color.White.copy(alpha = 0.9f)
                                                        dayInfo.isTermStart -> p.accent
                                                        else -> p.holidayInk
                                                    }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.weight(1f).padding(1.5.dp).height(33.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Equal-width MIUIX confirm/cancel buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(p.surfaceMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(p.accent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.confirm(context, view)
                            onConfirm(picked)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("确定", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}
