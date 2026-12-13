package cn.edu.bupt.cloud.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.ToolPage
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.MiuixSearchBar
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CampusScreen(state: AppUiState, vm: MainViewModel) {
    BackHandler(enabled = state.activeTool != ToolPage.HUB) {
        vm.setActiveTool(ToolPage.HUB)
    }

    AnimatedContent(
        targetState = state.activeTool,
        transitionSpec = {
            val enteringTool = targetState != ToolPage.HUB
            val enterX = { fullWidth: Int -> if (enteringTool) fullWidth / 3 else -fullWidth / 5 }
            val exitX = { fullWidth: Int -> if (enteringTool) -fullWidth / 5 else fullWidth / 3 }
            (slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetX = enterX
            ) + fadeIn(tween(180))) togetherWith (slideOutHorizontally(
                animationSpec = tween(160),
                targetOffsetX = exitX
            ) + fadeOut(tween(140)))
        },
        label = "toolsNavigation"
    ) { page ->
        when (page) {
            ToolPage.HUB -> ToolsHubScreen(state = state, vm = vm)
            ToolPage.CLASSROOMS -> EmptyClassroomsToolScreen(
                state = state,
                vm = vm,
                onBack = { vm.setActiveTool(ToolPage.HUB) }
            )
            ToolPage.ELECTRICITY -> ElectricityScreen(
                state = state,
                vm = vm,
                onBack = { vm.setActiveTool(ToolPage.HUB) }
            )
            ToolPage.EXAMS -> ExamScreen(
                state = state,
                vm = vm,
                onBack = { vm.setActiveTool(ToolPage.HUB) }
            )
            ToolPage.UCLOUD_WEB -> UcloudWebScreen(
                state = state,
                vm = vm,
                onBack = { vm.setActiveTool(ToolPage.HUB) }
            )
        }
    }
}

@Composable
internal fun ToolSubHeader(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        onBack()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(AppIcons.ChevronLeft, contentDescription = "返回工具", tint = p.ink, modifier = Modifier.size(18.dp))
            }
            Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = p.ink)
        }
        trailing?.invoke()
    }
}

@Composable
private fun ToolsHubScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    val campusLabel = if (state.campusId == "01") "西土城校区" else "沙河校区"
    val elecSubtitle = state.elecInfo?.let {
        "余 ¥${"%.2f".format(it.surplus)}（${it.room}）"
    } ?: if (state.elecRoom.isNotBlank()) "宿舍 ${state.elecRoom}" else "余额查询与在线充值"
    val examSubtitle = when {
        state.examItems.isNotEmpty() -> "${state.examItems.size} 场考试待考"
        state.scoreReport != null -> "已同步 ${state.scoreReport.courses.size} 门成绩"
        else -> "历年均分与考场安排"
    }
    val ucloudWebSubtitle = if (state.ucloudSession.username.isNotBlank()) {
        "可自动登录"
    } else {
        "ucloud.bupt.edu.cn"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("工具", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.ink)

        // 2x2 MIUIX Bento Tool Grid
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ToolTileCard(
                    modifier = Modifier.weight(1f),
                    icon = AppIcons.Campus,
                    iconTint = p.accent,
                    iconBg = p.accentSoft,
                    title = "空教室查询",
                    subtitle = "${campusLabel}实时空教室",
                    onClick = {
                        Haptics.medium(context, view)
                        vm.setActiveTool(ToolPage.CLASSROOMS)
                    }
                )
                ToolTileCard(
                    modifier = Modifier.weight(1f),
                    icon = AppIcons.FlashOn,
                    iconTint = p.warn,
                    iconBg = p.warnSoft,
                    title = "宿舍电费",
                    subtitle = elecSubtitle,
                    onClick = {
                        Haptics.medium(context, view)
                        vm.setActiveTool(ToolPage.ELECTRICITY)
                    }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ToolTileCard(
                    modifier = Modifier.weight(1f),
                    icon = AppIcons.Exam,
                    iconTint = p.ok,
                    iconBg = p.okSoft,
                    title = "成绩与考试",
                    subtitle = examSubtitle,
                    onClick = {
                        Haptics.medium(context, view)
                        vm.setActiveTool(ToolPage.EXAMS)
                    }
                )
                ToolTileCard(
                    modifier = Modifier.weight(1f),
                    icon = AppIcons.Globe,
                    iconTint = p.accent,
                    iconBg = p.accentSoft,
                    title = "云邮网页版",
                    subtitle = ucloudWebSubtitle,
                    onClick = {
                        Haptics.medium(context, view)
                        vm.setActiveTool(ToolPage.UCLOUD_WEB)
                    }
                )
            }
        }

        // Account status overview card
        val jwglReady = state.jwglCreds.username.isNotBlank()
        val casReady = state.ucloudSession.username.isNotBlank()
        HairlineCard(
            onClick = {
                Haptics.light(context, view)
                vm.setShowSettings(true)
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("服务鉴权状态", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text(
                        text = "移动教务：${if (jwglReady) "已配置（空教室 / 成绩考试）" else "未配置"}",
                        fontSize = 11.5.sp,
                        color = if (jwglReady) p.ink2 else p.warn
                    )
                    Text(
                        text = "统一认证：${if (casReady) "已配置（宿舍电费 / 云邮网页）" else "未配置"}",
                        fontSize = 11.5.sp,
                        color = if (casReady) p.ink2 else p.warn
                    )
                }
                Icon(AppIcons.ChevronRight, contentDescription = "前往设置", tint = p.ink3, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ToolTileCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val p = LocalCloudPalette.current
    HairlineCard(modifier = modifier, onClick = onClick) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(21.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = p.ink3,
                    maxLines = 2,
                    lineHeight = 15.sp,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyClassroomsToolScreen(
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val p = LocalCloudPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ToolSubHeader(
            title = "空教室查询",
            onBack = onBack,
            trailing = if (state.loadingRooms) {
                {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = p.accent
                    )
                }
            } else null
        )
        EmptyClassroomsPanel(state = state, vm = vm)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.EmptyClassroomsPanel(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var filtersCollapsed by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // 进入空教室页或切换校区时优先读取当日缓存（1小时内免重复请求，超期后台静默更新）
    LaunchedEffect(state.ready, state.jwglCreds.username, state.campusId) {
        if (state.ready && state.jwglCreds.username.isNotBlank()) {
            vm.fetchEmptyClassrooms(targetCampus = state.campusId, forceRefresh = false)
        }
    }

    val buildings = remember(state.emptyRooms) {
        state.emptyRooms.map { it.building }.distinct().sorted()
    }
    val filteredRooms = remember(
        state.emptyRooms,
        state.selectedRoomSlots,
        state.roomBuildingFilter,
        state.roomMinCapacity,
        state.roomSearchQuery
    ) {
        SchedulePlanner.filterRooms(
            rooms = state.emptyRooms,
            selectedSlots = state.selectedRoomSlots,
            buildingFilter = state.roomBuildingFilter,
            minCapacity = state.roomMinCapacity,
            query = state.roomSearchQuery
        )
    }

    val listNestedScroll = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y < -12f && !filtersCollapsed) {
                        filtersCollapsed = true
                    } else if (
                        available.y > 16f &&
                        filtersCollapsed &&
                        listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset == 0
                    ) {
                        filtersCollapsed = false
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (
                    source == NestedScrollSource.UserInput &&
                    available.y > 14f &&
                    consumed.y == 0f &&
                    filtersCollapsed &&
                    listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
                ) {
                    filtersCollapsed = false
                }
                return Offset.Zero
            }
        }
    }

    // Collapsible upper filter section
    AnimatedVisibility(
        visible = !filtersCollapsed,
        enter = expandVertically(animationSpec = tween(220)) + fadeIn(tween(180)),
        exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(tween(140))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    label = "沙河校区",
                    selected = state.campusId == "04",
                    onClick = { vm.setCampus("04") }
                )
                FilterChip(
                    label = "西土城校区",
                    selected = state.campusId == "01",
                    onClick = { vm.setCampus("01") }
                )
            }

            // Timetable-linked free gap shortcuts
            if (state.freeGapsToday.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.freeGapsToday.forEach { gap ->
                        val active = state.selectedRoomSlots == gap.slots.toSet()
                        FilterChip(
                            label = gap.label,
                            selected = active,
                            onClick = { vm.applyFreeGap(gap) }
                        )
                    }
                    if (state.selectedRoomSlots.isNotEmpty()) {
                        FilterChip(
                            label = "清空节次",
                            selected = false,
                            onClick = { state.selectedRoomSlots.toList().forEach { vm.toggleRoomSlot(it) } }
                        )
                    }
                }
            }

            // Period 1-14 filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                (1..14).forEach { period ->
                    FilterChip(
                        label = "${period}节",
                        selected = period in state.selectedRoomSlots,
                        onClick = { vm.toggleRoomSlot(period) }
                    )
                }
            }

            // Building & Capacity filters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    label = "全部楼栋",
                    selected = state.roomBuildingFilter.isEmpty(),
                    onClick = { vm.setRoomBuildingFilter("") }
                )
                buildings.forEach { b ->
                    FilterChip(
                        label = b,
                        selected = state.roomBuildingFilter == b,
                        onClick = { vm.setRoomBuildingFilter(if (state.roomBuildingFilter == b) "" else b) }
                    )
                }
                listOf(50, 100, 150).forEach { cap ->
                    FilterChip(
                        label = "${cap}+座",
                        selected = state.roomMinCapacity == cap,
                        onClick = { vm.setRoomMinCapacity(if (state.roomMinCapacity == cap) 0 else cap) }
                    )
                }
            }

            MiuixSearchBar(
                value = state.roomSearchQuery,
                onValueChange = vm::setRoomSearchQuery,
                placeholder = "搜索教室号，如 N103 / 2-201"
            )
        }
    }

    // Compact expand bar shown while upper filter section is collapsed
    AnimatedVisibility(
        visible = filtersCollapsed,
        enter = expandVertically(animationSpec = tween(180)) + fadeIn(tween(150)),
        exit = shrinkVertically(animationSpec = tween(160)) + fadeOut(tween(120))
    ) {
        val summary = buildList {
            add(if (state.campusId == "01") "西土城校区" else "沙河校区")
            if (state.selectedRoomSlots.isNotEmpty()) {
                val sorted = state.selectedRoomSlots.sorted()
                add(if (sorted.size <= 3) sorted.joinToString("/") { "${it}节" } else "已选 ${sorted.size} 节")
            }
            if (state.roomBuildingFilter.isNotBlank()) add(state.roomBuildingFilter)
            if (state.roomMinCapacity > 0) add("${state.roomMinCapacity}+座")
            if (state.roomSearchQuery.isNotBlank()) add("「${state.roomSearchQuery.trim()}」")
        }.joinToString("，")

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(p.surface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    Haptics.light(context, view)
                    filtersCollapsed = false
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = summary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = p.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text("展开筛选", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
                Icon(AppIcons.ChevronDown, contentDescription = "展开筛选", tint = p.accent, modifier = Modifier.size(14.dp))
            }
        }
    }

    if (state.roomsError.isNotBlank() && state.emptyRooms.isEmpty()) {
        EmptyNoteCard(
            title = "暂无法获取空教室",
            subtitle = state.roomsError,
            actionLabel = if (state.jwglCreds.username.isBlank()) "去设置登录" else "重试",
            onAction = {
                if (state.jwglCreds.username.isBlank()) vm.setShowSettings(true)
                else vm.fetchEmptyClassrooms(forceRelogin = true, forceRefresh = true)
            }
        )
    } else if (state.loadingRooms && state.emptyRooms.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = p.accent)
        }
    } else {
        val syncTimeStr = remember(state.roomsSyncedAt) {
            if (state.roomsSyncedAt <= 0L) ""
            else try {
                Instant.ofEpochMilli(state.roomsSyncedAt)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("HH:mm"))
            } catch (_: Throwable) {
                ""
            }
        }
        val statusSuffix = when {
            state.roomsFromCache && syncTimeStr.isNotBlank() -> "当日缓存 $syncTimeStr，下拉可刷新"
            syncTimeStr.isNotBlank() -> "今日实时 $syncTimeStr，下拉可刷新"
            else -> "今日实时，下拉可刷新"
        }
        Text(
            text = "共 ${filteredRooms.size} 间符合条件（$statusSuffix）",
            fontSize = 12.sp,
            color = p.ink3,
            style = TabularStyle
        )
        PullToRefreshBox(
            isRefreshing = state.loadingRooms,
            onRefresh = {
                Haptics.light(context, view)
                vm.fetchEmptyClassrooms(targetCampus = state.campusId, forceRefresh = true)
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (filteredRooms.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    EmptyNoteCard(title = "无符合条件的空教室", subtitle = "可尝试减少节次筛选、切换楼栋/校区或下拉刷新")
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(listNestedScroll),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(filteredRooms, key = { it.name }) { room ->
                        EmptyRoomRow(room)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyRoomRow(room: EmptyRoom) {
    val p = LocalCloudPalette.current
    HairlineCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(room.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, style = TabularStyle)
                Text(
                    text = "空闲：${room.freeSpansDisplay}",
                    fontSize = 12.sp,
                    color = p.ok,
                    style = TabularStyle
                )
            }
            if (room.capacity != null) {
                Text(
                    text = "${room.capacity} 座",
                    fontSize = 12.sp,
                    color = p.ink2,
                    style = TabularStyle,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(p.surfaceMuted)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
