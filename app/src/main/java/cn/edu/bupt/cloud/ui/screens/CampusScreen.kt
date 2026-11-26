package cn.edu.bupt.cloud.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.domain.WanxiaoDoor
import cn.edu.bupt.cloud.network.WanxiaoClient
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.SectionHeading
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun CampusScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = 空教室, 1 = 钥匙串

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("校园服务", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = p.ink)

        SegmentedTabs(
            options = listOf("联动空教室", "完美校园钥匙串"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )

        if (subTab == 0) {
            EmptyClassroomsPanel(state = state, vm = vm)
        } else {
            WanxiaoKeychainPanel(state = state, vm = vm)
        }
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

@Composable
private fun ColumnScope.WanxiaoKeychainPanel(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val ctx = LocalContext.current
    val wx = state.wanxiaoSession

    var showLoginDialog by remember { mutableStateOf(false) }
    var showAddDoorDialog by remember { mutableStateOf(false) }
    var showH5Dialog by remember { mutableStateOf(false) }

    val isInstalled = remember {
        try {
            ctx.packageManager.getPackageInfo("com.newcapec.mobile.ncp", 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // v4 Session Status Card
        item {
            HairlineCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (wx.token.isNotBlank()) "完美校园 v4 会话已就绪" else "未登录完美校园 v4",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (wx.token.isNotBlank()) p.ok else p.ink
                        )
                        val info = buildList {
                            if (wx.schoolName.isNotBlank()) add(wx.schoolName)
                            if (wx.phone.isNotBlank()) add(wx.phone)
                            add("DeviceID: ${wx.deviceId.take(8)}…")
                        }.joinToString(" · ")
                        Text(info, fontSize = 11.5.sp, color = p.ink3, style = TabularStyle)
                    }
                    FilterChip(
                        label = if (wx.token.isNotBlank()) "切换/重登" else "v4 登录",
                        selected = true,
                        onClick = { showLoginDialog = true }
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showAddDoorDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.Plus, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("添加门禁", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            if (wx.h5Url.isNotBlank()) {
                                showH5Dialog = true
                            } else {
                                showLoginDialog = true
                                vm.toast("可在配置中填写钥匙串 H5 地址，或直接导入开门接口")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("H5 钥匙串", fontSize = 12.sp)
                    }
                    if (isInstalled) {
                        OutlinedButton(
                            onClick = {
                                val launch = ctx.packageManager.getLaunchIntentForPackage("com.newcapec.mobile.ncp")
                                if (launch != null) ctx.startActivity(launch)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("原 App", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            SectionHeading(
                title = "远程开门钥匙 (${state.doors.size})",
                trailing = "支持 cURL 导入",
                onTrailingClick = { showAddDoorDialog = true }
            )
        }

        if (state.doors.isEmpty()) {
            item {
                HairlineCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("尚未配置门禁请求", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
                        Text(
                            "完美校园 v4 远程开门接口由校方私有网关鉴权，未在公开仓库公布。你可先在此登录 v4 账号获取 session token，再将抓包到的开门 cURL 一键导入（自动替换 {{token}} 与 {{deviceId}} 变量）即可实现纯本地一键远程开门。",
                            fontSize = 12.sp,
                            color = p.ink2,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        } else {
            items(state.doors, key = { it.id }) { door ->
                val running = state.runningDoorId == door.id
                HairlineCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(door.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                            if (door.location.isNotBlank()) {
                                Text(door.location, fontSize = 12.sp, color = p.ink2)
                            }
                            if (door.lastResult.isNotBlank()) {
                                val timeStr = if (door.lastUsedAt > 0L) {
                                    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(door.lastUsedAt)) + " · "
                                } else ""
                                Text(
                                    text = "$timeStr${door.lastResult}",
                                    fontSize = 11.sp,
                                    color = if (door.lastResult.startsWith("成功")) p.ok else p.warn,
                                    style = TabularStyle
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                AppIcons.Delete,
                                contentDescription = "删除",
                                tint = p.ink3,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { vm.deleteDoor(door.id) }
                            )
                            Button(
                                onClick = { vm.executeDoor(door) },
                                enabled = !running
                            ) {
                                if (running) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = p.surface)
                                } else {
                                    Text("开门")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLoginDialog) {
        WanxiaoLoginDialog(
            state = state,
            vm = vm,
            onDismiss = { showLoginDialog = false }
        )
    }

    if (showAddDoorDialog) {
        AddDoorDialog(
            session = wx,
            onSave = { door ->
                vm.saveDoor(door)
                showAddDoorDialog = false
            },
            onDismiss = { showAddDoorDialog = false }
        )
    }

    if (showH5Dialog && wx.h5Url.isNotBlank()) {
        H5KeychainWebViewDialog(
            url = wx.h5Url,
            onDismiss = { showH5Dialog = false }
        )
    }
}

@Composable
private fun WanxiaoLoginDialog(
    state: AppUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    val cur = state.wanxiaoSession
    var mode by remember { mutableIntStateOf(0) } // 0=密码, 1=短信, 2=手动Token/H5
    var phone by remember { mutableStateOf(cur.phone) }
    var pwd by remember { mutableStateOf("") }
    var sms by remember { mutableStateOf("") }
    var deviceId by remember { mutableStateOf(cur.deviceId) }
    var manualToken by remember { mutableStateOf(cur.token) }
    var h5Url by remember { mutableStateOf(cur.h5Url) }

    LaunchedEffect(Unit) {
        vm.clearWanxiaoFeedback()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text("完美校园 v4 账号与钥匙串", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SegmentedTabs(
                    options = listOf("密码登录", "短信登录", "Token/H5"),
                    selectedIndex = mode,
                    onSelect = {
                        mode = it
                        vm.clearWanxiaoFeedback()
                    }
                )
                state.wanxiaoFeedback?.let { (ok, msg) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (ok) p.okSoft else p.dangerSoft)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = if (ok) p.ok else p.danger
                        )
                    }
                }
                if (mode < 2) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("手机号") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = deviceId,
                        onValueChange = { deviceId = it },
                        label = { Text("Device ID（可填原设备 ID）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (mode == 0) {
                    OutlinedTextField(
                        value = pwd,
                        onValueChange = { pwd = it },
                        label = { Text("完美校园密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (mode == 1) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = sms,
                            onValueChange = { sms = it },
                            label = { Text("短信验证码") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        val cooldown = state.wanxiaoSmsCooldownSec
                        OutlinedButton(
                            onClick = { vm.sendWanxiaoSms(phone, deviceId) },
                            enabled = !state.wanxiaoBusy && cooldown == 0
                        ) {
                            Text(
                                text = if (cooldown > 0) "${cooldown}s" else "发送",
                                fontSize = 12.sp,
                                style = TabularStyle
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = manualToken,
                        onValueChange = { manualToken = it },
                        label = { Text("Session Token（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = deviceId,
                        onValueChange = { deviceId = it },
                        label = { Text("Device ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = h5Url,
                        onValueChange = { h5Url = it },
                        label = { Text("钥匙串 H5 网址（https://...）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !state.wanxiaoBusy,
                onClick = {
                    when (mode) {
                        0 -> vm.loginWanxiaoPassword(phone, pwd, deviceId)
                        1 -> vm.loginWanxiaoSms(phone, sms, deviceId)
                        else -> {
                            vm.updateWanxiaoManualSession(manualToken, deviceId, h5Url)
                            onDismiss()
                        }
                    }
                }
            ) {
                Text(if (mode == 2) "保存" else "登录")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun AddDoorDialog(
    session: cn.edu.bupt.cloud.domain.WanxiaoSession,
    onSave: (WanxiaoDoor) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    var mode by remember { mutableIntStateOf(0) } // 0=cURL导入, 1=手动配置
    var name by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var curlText by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("POST") }
    var url by remember { mutableStateOf("https://") }
    var headersJson by remember { mutableStateOf("{\"Content-Type\":\"application/json\"}") }
    var bodyTemplate by remember { mutableStateOf("") }
    var parseErr by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text("添加远程开门指令", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SegmentedTabs(
                    options = listOf("从 cURL 导入", "手动填写"),
                    selectedIndex = mode,
                    onSelect = { mode = it }
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("门禁名称（如：宿舍门 / 浴室闸机）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("位置备注（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (mode == 0) {
                    OutlinedTextField(
                        value = curlText,
                        onValueChange = { curlText = it; parseErr = "" },
                        label = { Text("粘贴抓包得到的 cURL 命令") },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "自动识别 URL / Header / Body，并将当前 token 与 deviceId 替换为 {{token}} / {{deviceId}}。",
                        fontSize = 11.sp,
                        color = p.ink3
                    )
                } else {
                    OutlinedTextField(
                        value = method,
                        onValueChange = { method = it.uppercase() },
                        label = { Text("HTTP Method (POST/GET)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("HTTPS 接口地址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = headersJson,
                        onValueChange = { headersJson = it },
                        label = { Text("Headers JSON") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bodyTemplate,
                        onValueChange = { bodyTemplate = it },
                        label = { Text("Body 模板（支持 {{token}} / {{deviceId}}）") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (parseErr.isNotBlank()) {
                    Text(parseErr, fontSize = 12.sp, color = p.danger)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                try {
                    val door = if (mode == 0) {
                        WanxiaoClient.parseCurlCommand(
                            curlText = curlText,
                            doorName = name.ifBlank { "门禁开门" },
                            location = location,
                            currentToken = session.token,
                            currentDeviceId = session.deviceId
                        )
                    } else {
                        require(url.startsWith("https://", true)) { "接口地址必须以 https:// 开头" }
                        WanxiaoDoor(
                            id = UUID.randomUUID().toString().take(12),
                            name = name.ifBlank { "门禁开门" },
                            location = location,
                            method = method.ifBlank { "POST" },
                            url = url.trim(),
                            headersJson = headersJson.ifBlank { "{}" },
                            bodyTemplate = bodyTemplate
                        )
                    }
                    onSave(door)
                } catch (e: Throwable) {
                    parseErr = e.message ?: "解析失败"
                }
            }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun H5KeychainWebViewDialog(url: String, onDismiss: () -> Unit) {
    val p = LocalCloudPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.surface)
                    .border(0.5.dp, p.border)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("H5 钥匙串", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                Icon(AppIcons.Close, contentDescription = "关闭", tint = p.ink, modifier = Modifier.size(22.dp).clickable(onClick = onDismiss))
            }
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, urlStr: String?): Boolean {
                                val u = urlStr ?: return false
                                if (u.startsWith("http://") || u.startsWith("https://")) return false
                                return try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                                    true
                                } catch (_: Throwable) {
                                    true
                                }
                            }
                        }
                        loadUrl(url)
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}
