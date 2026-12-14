package cn.edu.bupt.cloud.ui.screens

import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.edu.bupt.cloud.domain.DormBuilding
import cn.edu.bupt.cloud.network.ElectricityClient
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmbeddedAuthWebView
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.MiuixSearchBar
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.components.rememberWebViewController
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle

internal data class DormZoneGroup(
    val label: String,
    val buildings: List<DormBuilding>
)

internal fun dormZoneGroupsForArea(areaId: Int): List<DormZoneGroup> {
    val all = ElectricityClient.buildingsForArea(areaId)
    return if (areaId == 2) {
        listOf(
            DormZoneGroup("雁北园", all.filter { it.name.contains("雁北") }),
            DormZoneGroup("雁南园", all.filter { it.name.contains("雁南") }),
            DormZoneGroup("雁西园", all.filter { it.name.contains("雁西") })
        ).filter { it.buildings.isNotEmpty() }
    } else {
        val g1 = all.filter { it.shortLabel in setOf("学一楼", "学二楼", "学三楼", "学四楼", "学五楼", "学六楼") }
        val g2 = all.filter { it.shortLabel in setOf("学八楼", "学九楼", "学十楼", "学十一楼") }
        val g3 = all.filter { b -> b !in g1 && b !in g2 }
        listOf(
            DormZoneGroup("学一 ~ 学六", g1),
            DormZoneGroup("学八 ~ 学十一", g2),
            DormZoneGroup("学二十九", g3)
        ).filter { it.buildings.isNotEmpty() }
    }
}

private fun compactBuildingLabel(building: DormBuilding, zoneLabel: String): String {
    val base = building.shortLabel
    return when {
        zoneLabel.startsWith("雁北") -> base.removePrefix("雁北")
        zoneLabel.startsWith("雁南") -> base.removePrefix("雁南")
        zoneLabel.startsWith("雁西") -> base.removePrefix("雁西")
        else -> base
    }
}

@Composable
fun ElectricityScreen(
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var showRechargeWeb by remember { mutableStateOf(false) }
    var showBindDialog by remember { mutableStateOf(false) }

    val isShahe = state.elecAreaId == 2
    val rechargeUrl = ElectricityClient.rechargeUrlForArea(state.elecAreaId)

    if (showRechargeWeb) {
        val controller = rememberWebViewController()
        var progress by remember { mutableIntStateOf(0) }
        var banner by remember { mutableStateOf<String?>(null) }
        val appCookies = remember(isShahe) {
            if (isShahe) emptyList() else ElectricityClient.cachedCookiesForAppHost()
        }

        fun closeRechargeWeb() {
            if (!isShahe) {
                val webCookie = try {
                    CookieManager.getInstance().getCookie("https://app.bupt.edu.cn").orEmpty()
                } catch (_: Throwable) {
                    ""
                }
                if (webCookie.isNotBlank()) {
                    ElectricityClient.adoptWebViewCookies(state.ucloudSession.username, webCookie)
                }
            }
            showRechargeWeb = false
        }

        BackHandler {
            if (!controller.goBack()) closeRechargeWeb()
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            if (!controller.goBack()) closeRechargeWeb()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.ChevronLeft, contentDescription = "返回", tint = p.ink, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = if (isShahe) "沙河宿舍电费在线充值" else "西土城宿舍电费在线充值",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .clickable {
                            Haptics.light(context, view)
                            controller.reload()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Refresh, contentDescription = "刷新", tint = p.accent, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .clickable {
                            Haptics.light(context, view)
                            val target = controller.currentUrl().ifBlank { rechargeUrl }
                            try {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.ExternalLink, contentDescription = "浏览器打开", tint = p.ink2, modifier = Modifier.size(16.dp))
                }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = p.accent,
                    trackColor = p.border
                )
            }
            if (!banner.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.accentSoft)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(banner.orEmpty(), fontSize = 11.5.sp, color = p.accent)
                }
            }
            EmbeddedAuthWebView(
                url = rechargeUrl,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                controller = controller,
                casUsername = if (isShahe) "" else state.ucloudSession.username,
                casPassword = if (isShahe) "" else state.ucloudSession.password,
                preSyncCookies = if (!isShahe && appCookies.isNotEmpty()) mapOf("app.bupt.edu.cn" to appCookies) else emptyMap(),
                enableAutoCasLogin = !isShahe,
                onProgressChanged = { progress = it },
                onStatusBanner = { banner = it }
            )
        }
        return
    }

    val selectedBuilding = remember(state.elecBuildingId, state.elecAreaId) {
        ElectricityClient.findBuilding(state.elecBuildingId, state.elecAreaId)
    }
    val isBound = state.elecRoom.isNotBlank()

    // 进入页面或登录态更新时，只要已绑定宿舍，默认自动查询最新电费（内置短时间节流）
    LaunchedEffect(state.ucloudSession.username, state.ucloudSession.password) {
        val canAutoQuery = state.elecRoom.isNotBlank() &&
            (state.elecAreaId == 2 || state.ucloudSession.username.isNotBlank())
        if (canAutoQuery && !state.loadingElec) {
            vm.queryElectricity(force = false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ToolSubHeader(
            title = "宿舍电费",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 始终保持在最上方：我的宿舍绑定卡片
            if (isBound) {
                HairlineCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = if (isShahe) "我的宿舍（沙河校区）" else "我的宿舍（西土城校区）",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = p.accent
                            )
                            Text(
                                text = "${selectedBuilding.shortLabel}  ${state.elecRoom}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TabularStyle
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "更换",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.surfaceMuted)
                                .clickable {
                                    Haptics.light(context, view)
                                    showBindDialog = true
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            } else {
                HairlineCard {
                    Text("绑定我的宿舍", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "绑定宿舍楼与房间号后，自动识别楼层，每次进入页面默认查询剩余电费。",
                        fontSize = 12.sp,
                        color = p.ink3
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            Haptics.medium(context, view)
                            showBindDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("去绑定宿舍")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            Haptics.light(context, view)
                            showRechargeWeb = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("打开官方电费网页端")
                    }
                }
            }

            // 2. 下方：宿舍电费结果卡片
            val info = state.elecInfo
            if (isBound && info == null && state.loadingElec) {
                HairlineCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = p.accent
                        )
                        Text("正在查询宿舍电费…", fontSize = 13.5.sp, color = p.ink2)
                    }
                }
            }

            if (info != null) {
                HairlineCard(containerColor = if (info.isLowBalance) p.dangerSoft else p.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${info.building} ${info.room}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.ink
                            )
                            val metaLine = buildList {
                                if (info.floor.isNotBlank()) add("楼层 ${info.floor}")
                                if (info.meterStatus.isNotBlank()) add(info.meterStatus)
                            }.joinToString("，").ifEmpty { "宿舍电表" }
                            Text(
                                text = metaLine,
                                fontSize = 11.5.sp,
                                color = p.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (info.isLowBalance) "余额不足" else "电量正常",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (info.isLowBalance) p.danger else p.ok,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (info.isLowBalance) p.surface else p.okSoft)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (info.isLowBalance) p.surface else p.surfaceMuted)
                                    .clickable(enabled = !state.loadingElec) {
                                        Haptics.light(context, view)
                                        vm.queryElectricity()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.loadingElec) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 1.8.dp,
                                        color = p.accent
                                    )
                                } else {
                                    Icon(
                                        AppIcons.Refresh,
                                        contentDescription = "刷新电费",
                                        tint = p.accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text("剩余电费", fontSize = 11.5.sp, color = p.ink3)
                            Text(
                                text = "¥${"%.2f".format(info.surplus)}",
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (info.isLowBalance) p.danger else p.accent,
                                style = TabularStyle
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "约 ${"%.2f".format(info.remainingKwh)} 度",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.ink,
                                style = TabularStyle
                            )
                            val priceAndDays = buildList {
                                add("电价 ¥${"%.2f".format(info.price)}/度")
                                if (info.preUseDay.isNotBlank()) add("预计可用 ${info.preUseDay} 天")
                            }.joinToString("，")
                            Text(
                                text = priceAndDays,
                                fontSize = 11.sp,
                                color = p.ink3,
                                style = TabularStyle
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (info.totalConsumedKwh != null) {
                            Text(
                                text = "累计用电：${"%.2f".format(info.totalConsumedKwh)} 度",
                                fontSize = 11.5.sp,
                                color = p.ink2,
                                style = TabularStyle
                            )
                        }
                        if (info.time.isNotBlank()) {
                            Text(
                                text = "抄表：${info.time.substringBefore('.')}",
                                fontSize = 11.sp,
                                color = p.ink3,
                                style = TabularStyle
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            Haptics.medium(context, view)
                            showRechargeWeb = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isShahe) "去沙河公寓电费平台在线充值" else "去北邮电费平台在线充值")
                    }
                }
            }

            if (state.elecError.isNotBlank()) {
                val needsSettings = !isShahe && state.ucloudSession.username.isBlank()
                HairlineCard {
                    Text("电费查询未完成", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(state.elecError, fontSize = 12.sp, color = p.ink3)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (needsSettings) {
                            Button(
                                onClick = {
                                    Haptics.medium(context, view)
                                    vm.setShowSettings(true)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("去设置登录")
                            }
                        } else {
                            Button(
                                onClick = {
                                    Haptics.medium(context, view)
                                    vm.queryElectricity(force = true)
                                },
                                enabled = !state.loadingElec,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (state.loadingElec) "查询中…" else "重新查询")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                Haptics.light(context, view)
                                showRechargeWeb = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("打开官方网页端")
                        }
                    }
                }
            }
        }
    }

    if (showBindDialog) {
        DormBindDialog(
            initialAreaId = state.elecAreaId,
            initialBuildingId = selectedBuilding.id,
            initialRoom = state.elecRoom,
            onDismiss = { showBindDialog = false },
            onConfirm = { areaId, buildingId, room ->
                showBindDialog = false
                vm.bindDormAndQuery(areaId, buildingId, room)
            }
        )
    }
}

@Composable
private fun DormBindDialog(
    initialAreaId: Int,
    initialBuildingId: String,
    initialRoom: String,
    onDismiss: () -> Unit,
    onConfirm: (areaId: Int, buildingId: String, room: String) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    var areaId by remember { mutableIntStateOf(if (initialAreaId == 1) 1 else 2) }
    val groups = remember(areaId) { dormZoneGroupsForArea(areaId) }
    val initZoneIdx = remember(groups, initialBuildingId) {
        groups.indexOfFirst { g -> g.buildings.any { it.id == initialBuildingId } }.coerceAtLeast(0)
    }
    var selectedZoneIdx by remember(areaId) { mutableIntStateOf(initZoneIdx) }
    val currentGroup = groups.getOrElse(selectedZoneIdx) { groups.first() }
    var selectedBuildingId by remember(areaId, selectedZoneIdx) {
        val existing = currentGroup.buildings.firstOrNull { it.id == initialBuildingId }
        mutableStateOf(existing?.id ?: currentGroup.buildings.first().id)
    }
    var roomText by remember { mutableStateOf(initialRoom) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(p.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("绑定我的宿舍", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(p.surfaceMuted)
                        .clickable {
                            Haptics.light(context, view)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Close, contentDescription = "关闭", tint = p.ink2, modifier = Modifier.size(15.dp))
                }
            }

            // 上方：校区切换
            SegmentedTabs(
                options = listOf("沙河校区", "西土城校区"),
                selectedIndex = if (areaId == 2) 0 else 1,
                onSelect = { idx ->
                    areaId = if (idx == 0) 2 else 1
                }
            )

            // 中部：左列宿舍区，右列宿舍楼
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, p.border, RoundedCornerShape(14.dp))
            ) {
                // 左列：宿舍区
                Column(
                    modifier = Modifier
                        .weight(0.40f)
                        .fillMaxHeight()
                        .background(p.surfaceMuted)
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    groups.forEachIndexed { idx, group ->
                        val active = idx == selectedZoneIdx
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.surface else p.surfaceMuted)
                                .clickable {
                                    Haptics.light(context, view)
                                    selectedZoneIdx = idx
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = group.label,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) p.accent else p.ink2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 右列：宿舍楼标号
                Column(
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight()
                        .background(p.surface)
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    currentGroup.buildings.forEach { b ->
                        val active = b.id == selectedBuildingId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.accentSoft else p.surface)
                                .clickable {
                                    Haptics.light(context, view)
                                    selectedBuildingId = b.id
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = compactBuildingLabel(b, currentGroup.label),
                                fontSize = 13.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) p.accent else p.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (active) {
                                Icon(
                                    AppIcons.Check,
                                    contentDescription = null,
                                    tint = p.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 下方：房间号输入（自动识别楼层）
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("房间号", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = p.ink2)
                MiuixSearchBar(
                    value = roomText,
                    onValueChange = { roomText = it },
                    placeholder = "输入房间号（如 203 / 512）",
                    containerColor = p.surfaceMuted
                )
            }

            // 底部操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        Haptics.light(context, view)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        Haptics.medium(context, view)
                        onConfirm(areaId, selectedBuildingId, roomText.trim())
                    },
                    enabled = roomText.trim().isNotEmpty(),
                    modifier = Modifier.weight(1.4f)
                ) {
                    Text("绑定并查询")
                }
            }
            }
        }
    }
}
