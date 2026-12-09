package cn.edu.bupt.cloud.ui.screens

import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.OutlinedTextField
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
import cn.edu.bupt.cloud.network.ElectricityClient
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmbeddedAuthWebView
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.rememberWebViewController
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle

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

    val buildings = remember(state.elecAreaId) { ElectricityClient.buildingsForArea(state.elecAreaId) }
    val selectedBuilding = remember(state.elecBuildingId, state.elecAreaId) {
        ElectricityClient.findBuilding(state.elecBuildingId, state.elecAreaId)
    }

    LaunchedEffect(Unit) {
        val canAutoQuery = state.elecRoom.isNotBlank() &&
            (state.elecAreaId == 2 || state.ucloudSession.username.isNotBlank())
        if (canAutoQuery && !state.loadingElec && state.elecInfo == null && state.elecError.isEmpty()) {
            vm.queryElectricity()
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
            onBack = onBack,
            trailing = {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(p.accentSoft)
                        .clickable {
                            Haptics.medium(context, view)
                            showRechargeWeb = true
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(AppIcons.FlashOn, contentDescription = null, tint = p.accent, modifier = Modifier.size(14.dp))
                    Text("在线充值", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
                }
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Balance Hero Card
            val info = state.elecInfo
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
                        Text(
                            text = if (info.isLowBalance) "余额不足" else "电量正常",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (info.isLowBalance) p.danger else p.ok,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (info.isLowBalance) p.surface else p.okSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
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
                    Spacer(Modifier.height(10.dp))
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

            // Dormitory selector & query card
            HairlineCard {
                Text("选择宿舍楼与房间号", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                Text(
                    text = if (isShahe) {
                        "自动记住上次查询配置，直连 shgyfk.bupt.edu.cn（免统一认证登录）"
                    } else {
                        "自动记住上次查询配置，直连 app.bupt.edu.cn"
                    },
                    fontSize = 11.5.sp,
                    color = p.ink3
                )
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        label = "沙河校区",
                        selected = isShahe,
                        onClick = {
                            val first = ElectricityClient.buildingsForArea(2).first()
                            vm.updateDormSelection(2, first.id, "", state.elecRoom)
                        }
                    )
                    FilterChip(
                        label = "西土城校区",
                        selected = !isShahe,
                        onClick = {
                            val first = ElectricityClient.buildingsForArea(1).first()
                            vm.updateDormSelection(1, first.id, "", state.elecRoom)
                        }
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    buildings.forEach { b ->
                        FilterChip(
                            label = b.shortLabel,
                            selected = selectedBuilding.id == b.id,
                            onClick = { vm.updateDormSelection(state.elecAreaId, b.id, "", state.elecRoom) }
                        )
                    }
                }

                if (selectedBuilding.defaultFloors.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            label = "自动识别楼层",
                            selected = state.elecFloor.isBlank(),
                            onClick = { vm.updateDormSelection(state.elecAreaId, selectedBuilding.id, "", state.elecRoom) }
                        )
                        selectedBuilding.defaultFloors.forEach { fl ->
                            FilterChip(
                                label = fl,
                                selected = state.elecFloor == fl,
                                onClick = { vm.updateDormSelection(state.elecAreaId, selectedBuilding.id, fl, state.elecRoom) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.elecRoom,
                    onValueChange = { vm.updateDormSelection(state.elecAreaId, selectedBuilding.id, state.elecFloor, it) },
                    label = { Text("宿舍房间号（如 203 / 512）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            Haptics.medium(context, view)
                            vm.queryElectricity()
                        },
                        enabled = !state.loadingElec,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (state.loadingElec) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = p.surface)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("查询电费")
                    }
                    OutlinedButton(
                        onClick = {
                            Haptics.light(context, view)
                            showRechargeWeb = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("网页端充值")
                    }
                }
            }

            if (state.elecError.isNotBlank()) {
                val needsSettings = !isShahe && state.ucloudSession.username.isBlank()
                EmptyNoteCard(
                    title = "电费查询未完成",
                    subtitle = state.elecError,
                    actionLabel = if (needsSettings) "去设置登录" else "打开官方网页端",
                    onAction = {
                        if (needsSettings) {
                            vm.setShowSettings(true)
                        } else {
                            showRechargeWeb = true
                        }
                    }
                )
            }
        }
    }
}
