package cn.edu.bupt.cloud.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle

@Composable
fun CampusScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("空教室", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = p.ink)
        EmptyClassroomsPanel(state = state, vm = vm)
    }
}

@Composable
private fun ColumnScope.EmptyClassroomsPanel(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current

    LaunchedEffect(state.jwglCreds.username, state.campusId) {
        if (state.jwglCreds.username.isNotBlank() && state.emptyRooms.isEmpty() && !state.loadingRooms && state.roomsError.isEmpty()) {
            vm.fetchEmptyClassrooms()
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

    // Campus switcher + Refresh
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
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
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(11.dp))
                .background(p.surface)
                .clickable(enabled = !state.loadingRooms) { vm.fetchEmptyClassrooms(forceRelogin = true) }
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (state.loadingRooms) {
                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = p.accent)
            } else {
                Icon(AppIcons.Refresh, contentDescription = "刷新", tint = p.accent, modifier = Modifier.size(14.dp))
            }
            Text("查询今日", fontSize = 12.sp, color = p.ink)
        }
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

    OutlinedTextField(
        value = state.roomSearchQuery,
        onValueChange = vm::setRoomSearchQuery,
        placeholder = { Text("搜索教室号，如 N103 / 2-201", fontSize = 13.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    if (state.roomsError.isNotBlank()) {
        EmptyNoteCard(
            title = "暂无法获取空教室",
            subtitle = state.roomsError,
            actionLabel = if (state.jwglCreds.username.isBlank()) "去设置登录" else "重试",
            onAction = {
                if (state.jwglCreds.username.isBlank()) vm.setShowSettings(true) else vm.fetchEmptyClassrooms(forceRelogin = true)
            }
        )
    } else if (state.loadingRooms && state.emptyRooms.isEmpty()) {
        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = p.accent)
        }
    } else if (filteredRooms.isEmpty()) {
        EmptyNoteCard(title = "无符合条件的空教室", subtitle = "可尝试减少节次筛选或切换楼栋/校区")
    } else {
        Text(
            text = "共 ${filteredRooms.size} 间符合条件（今日实时）",
            fontSize = 12.sp,
            color = p.ink3,
            style = TabularStyle
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(filteredRooms, key = { it.name }) { room ->
                EmptyRoomRow(room)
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
