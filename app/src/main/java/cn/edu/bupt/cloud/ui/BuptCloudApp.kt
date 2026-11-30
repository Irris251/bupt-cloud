package cn.edu.bupt.cloud.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.screens.AssignmentDetailDialog
import cn.edu.bupt.cloud.ui.screens.CampusScreen
import cn.edu.bupt.cloud.ui.screens.EventEditorScreen
import cn.edu.bupt.cloud.ui.screens.PlannerScreen
import cn.edu.bupt.cloud.ui.screens.QrScannerScreen
import cn.edu.bupt.cloud.ui.screens.SettingsDialog
import cn.edu.bupt.cloud.ui.screens.TimetableScreen
import cn.edu.bupt.cloud.ui.screens.TodayScreen
import cn.edu.bupt.cloud.ui.screens.TodoEditorScreen
import cn.edu.bupt.cloud.ui.screens.UcloudScreen
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette

private data class NavItem(val tab: MainTab, val label: String, val icon: ImageVector)

private val NAV_ITEMS = listOf(
    NavItem(MainTab.TODAY, "今日", AppIcons.Today),
    NavItem(MainTab.TIMETABLE, "课表", AppIcons.Timetable),
    NavItem(MainTab.UCLOUD, "云邮", AppIcons.Ucloud),
    NavItem(MainTab.CAMPUS, "空教室", AppIcons.Campus),
    NavItem(MainTab.PLANNER, "日程", AppIcons.Planner)
)

@Composable
fun BuptCloudApp(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val p = LocalCloudPalette.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(p.bg)) {
        Scaffold(
            containerColor = p.bg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                MiuixBottomBar(
                    selected = state.tab,
                    onSelect = vm::selectTab
                )
            }
        ) { innerPadding ->
            AnimatedContent(
                targetState = state.tab,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val enterOffset = { fullWidth: Int -> if (forward) fullWidth / 14 else -fullWidth / 14 }
                    val exitOffset = { fullWidth: Int -> if (forward) -fullWidth / 18 else fullWidth / 18 }
                    (slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                        initialOffsetX = enterOffset
                    ) + fadeIn(tween(180))) togetherWith (slideOutHorizontally(
                        animationSpec = tween(160),
                        targetOffsetX = exitOffset
                    ) + fadeOut(tween(140)))
                },
                label = "tabTransition"
            ) { currentTab ->
                when (currentTab) {
                    MainTab.TODAY -> TodayScreen(state = state, vm = vm)
                    MainTab.TIMETABLE -> TimetableScreen(state = state, vm = vm)
                    MainTab.UCLOUD -> UcloudScreen(state = state, vm = vm)
                    MainTab.CAMPUS -> CampusScreen(state = state, vm = vm)
                    MainTab.PLANNER -> PlannerScreen(state = state, vm = vm)
                }
            }
        }

        AnimatedVisibility(
            visible = state.showScanner,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it / 6 }
            ) + fadeIn(tween(200)),
            exit = slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it / 6 }
            ) + fadeOut(tween(160))
        ) {
            QrScannerScreen(
                state = state,
                vm = vm,
                onClose = { vm.setShowScanner(false) }
            )
        }

        AnimatedVisibility(
            visible = state.showSettings,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it / 8 }
            ) + fadeIn(tween(200)),
            exit = slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it / 8 }
            ) + fadeOut(tween(160))
        ) {
            SettingsDialog(
                state = state,
                vm = vm,
                onClose = { vm.setShowSettings(false) }
            )
        }

        AnimatedVisibility(
            visible = state.loadingDetail || state.activeDetail != null,
            enter = slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetX = { it / 3 }
            ) + fadeIn(tween(200)),
            exit = slideOutHorizontally(
                animationSpec = tween(180),
                targetOffsetX = { it / 3 }
            ) + fadeOut(tween(160))
        ) {
            AssignmentDetailDialog(
                state = state,
                vm = vm,
                onDismiss = vm::closeAssignmentDetail
            )
        }

        var lastEditor by remember { mutableStateOf<PlannerEditorTarget?>(null) }
        if (state.plannerEditor != null) {
            lastEditor = state.plannerEditor
        }
        AnimatedVisibility(
            visible = state.plannerEditor != null,
            enter = slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetX = { it / 3 }
            ) + fadeIn(tween(200)),
            exit = slideOutHorizontally(
                animationSpec = tween(180),
                targetOffsetX = { it / 3 }
            ) + fadeOut(tween(160))
        ) {
            when (val target = lastEditor) {
                is PlannerEditorTarget.Todo -> TodoEditorScreen(
                    initial = target.initial,
                    defaultDate = target.defaultDate,
                    onSave = { todo ->
                        vm.saveLocalTodo(todo)
                        vm.closePlannerEditor()
                    },
                    onDelete = target.initial?.let { t ->
                        {
                            vm.deleteLocalTodo(t.id)
                            vm.closePlannerEditor()
                        }
                    },
                    onDismiss = vm::closePlannerEditor
                )
                is PlannerEditorTarget.Event -> EventEditorScreen(
                    initial = target.initial,
                    defaultDate = target.defaultDate,
                    onSave = { ev ->
                        vm.saveLocalEvent(ev)
                        vm.closePlannerEditor()
                    },
                    onDelete = target.initial?.let { e ->
                        {
                            vm.deleteLocalEvent(e.id)
                            vm.closePlannerEditor()
                        }
                    },
                    onDismiss = vm::closePlannerEditor
                )
                null -> Unit
            }
        }

        // Top floating MIUIX toast banner above overlays and soft keyboard
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            snackbar = { data ->
                val msg = data.visuals.message
                val isError = listOf("失败", "错误", "无法", "异常", "请先", "无效", "超时", "过期", "不正确").any { msg.contains(it) }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isError) p.danger else if (p.isDark) Color(0xFF2C2C2E) else p.ink,
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        )
    }
}

/**
 * MIUIX bottom navigation bar: zero background pill shadow, spring press scale, crisp tint transition.
 */
@Composable
private fun MiuixBottomBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.surface.copy(alpha = 0.96f))
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(p.border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NAV_ITEMS.forEach { item ->
                val isSelected = item.tab == selected
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (pressed) 0.92f else 1f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
                    label = "navScale"
                )
                val tintColor by animateColorAsState(
                    targetValue = if (isSelected) p.accent else p.ink3,
                    animationSpec = tween(150),
                    label = "navTint"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            Haptics.medium(context, view)
                            onSelect(item.tab)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = tintColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = item.label,
                        fontSize = 10.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tintColor
                    )
                }
            }
        }
    }
}
