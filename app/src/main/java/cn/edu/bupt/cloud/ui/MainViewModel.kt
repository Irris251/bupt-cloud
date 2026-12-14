package cn.edu.bupt.cloud.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.edu.bupt.cloud.core.LocalBackup
import cn.edu.bupt.cloud.core.LocalDatabase
import cn.edu.bupt.cloud.core.ReminderScheduler
import cn.edu.bupt.cloud.core.SecureVault
import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.ElectricityInfo
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.ExamItem
import cn.edu.bupt.cloud.domain.FreeGap
import cn.edu.bupt.cloud.domain.JwglCredentials
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.PendingUploadFile
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.domain.ScoreReport
import cn.edu.bupt.cloud.domain.SignInLog
import cn.edu.bupt.cloud.domain.TimetableSnapshot
import cn.edu.bupt.cloud.domain.TodoRecurrence
import cn.edu.bupt.cloud.domain.UcloudAssignmentDetail
import cn.edu.bupt.cloud.domain.UcloudCourse
import cn.edu.bupt.cloud.domain.UcloudSession
import cn.edu.bupt.cloud.domain.UcloudTodo
import cn.edu.bupt.cloud.network.CasLoginStepResult
import cn.edu.bupt.cloud.network.ElectricityClient
import cn.edu.bupt.cloud.network.JwglMobileClient
import cn.edu.bupt.cloud.network.JwglWebClient
import cn.edu.bupt.cloud.network.UcloudClient
import cn.edu.bupt.cloud.network.UcloudPendingCas
import cn.edu.bupt.cloud.ui.components.Haptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

enum class MainTab { TODAY, TIMETABLE, UCLOUD, PLANNER, CAMPUS }

enum class ToolPage { HUB, CLASSROOMS, ELECTRICITY, EXAMS, UCLOUD_WEB }

sealed class PlannerEditorTarget {
    data class Todo(val initial: LocalTodo?, val defaultDate: String) : PlannerEditorTarget()
    data class Event(val initial: LocalEvent?, val defaultDate: String) : PlannerEditorTarget()
}

data class AppUiState(
    val ready: Boolean = false,
    val tab: MainTab = MainTab.TODAY,
    val showScanner: Boolean = false,
    val showSettings: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val snackbarMessage: String? = null,

    // Auth / Sessions
    val jwglCreds: JwglCredentials = JwglCredentials(),
    val ucloudSession: UcloudSession = UcloudSession(),
    val pendingCas: UcloudPendingCas? = null,
    val pendingCasCaptchaBytes: ByteArray? = null,
    val casCaptchaError: String = "",

    // Timetable
    val timetable: TimetableSnapshot = TimetableSnapshot(),
    val selectedWeek: Int = 1,
    val syncingJwgl: Boolean = false,

    // Empty Classrooms & Tools
    val activeTool: ToolPage = ToolPage.HUB,
    val campusId: String = "04", // 04 Shahe, 01 Xitucheng
    val emptyRooms: List<EmptyRoom> = emptyList(),
    val roomsSyncedAt: Long = 0L,
    val roomsFromCache: Boolean = false,
    val selectedRoomSlots: Set<Int> = emptySet(),
    val roomBuildingFilter: String = "",
    val roomMinCapacity: Int = 0,
    val roomSearchQuery: String = "",
    val freeGapsToday: List<FreeGap> = emptyList(),
    val loadingRooms: Boolean = false,
    val roomsError: String = "",

    // Dormitory Electricity
    val elecAreaId: Int = 2,
    val elecBuildingId: String = "001000001001001",
    val elecFloor: String = "",
    val elecRoom: String = "",
    val elecInfo: ElectricityInfo? = null,
    val loadingElec: Boolean = false,
    val elecError: String = "",

    // Exam Scores & Schedule
    val scoreReport: ScoreReport? = null,
    val examItems: List<ExamItem> = emptyList(),
    val examsSyncedAt: Long = 0L,
    val examsFromCache: Boolean = false,
    val examScheduleNote: String = "",
    val loadingExams: Boolean = false,
    val examError: String = "",

    // UCloud
    val ucloudTodos: List<UcloudTodo> = emptyList(),
    val ucloudSubmittedTodos: List<UcloudTodo> = emptyList(),
    val ucloudCourses: List<UcloudCourse> = emptyList(),
    val syncingUcloud: Boolean = false,
    val loadingSubmittedTodos: Boolean = false,
    val activeDetail: UcloudAssignmentDetail? = null,
    val loadingDetail: Boolean = false,
    val submittingWork: Boolean = false,
    val uploadProgressText: String = "",

    // Local Todos & Events
    val localTodos: List<LocalTodo> = emptyList(),
    val localEvents: List<LocalEvent> = emptyList(),
    val plannerEditor: PlannerEditorTarget? = null,
    val signInLogs: List<SignInLog> = emptyList(),
    val signInBusy: Boolean = false,
    val lastSignInStatus: Pair<Boolean, String>? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val vault by lazy { SecureVault(ctx) }
    private val db by lazy { LocalDatabase(ctx) }

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()
    private var roomsJob: Job? = null
    private var ucloudSyncJob: Job? = null
    private var submittedTodosJob: Job? = null
    private var detailJob: Job? = null

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch(Dispatchers.IO) {
            val jwgl = vault.loadJwgl()
            val ucloud = vault.loadUcloud()
            val tt = db.loadTimetable()
            val allUcTodos = db.loadUcloudTodos()
            val ucUndone = allUcTodos
                .filter { !it.isSubmitted }
                .sortedWith(compareBy({ it.endTime.isBlank() }, { it.endTime }))
            val ucSubmitted = allUcTodos
                .filter { it.isSubmitted }
                .sortedWith(compareBy<UcloudTodo> { it.endTime.isBlank() }.thenByDescending { it.endTime })
            val ucCourses = db.loadUcloudCourses()
            val localTodos = db.loadLocalTodos()
            val localEvents = db.loadLocalEvents()
            val logs = db.loadSignInLogs()

            val curWeek = SchedulePlanner.calculateWeek(tt)
            val todayCourses = SchedulePlanner.coursesForDate(tt, LocalDate.now())
            val gaps = SchedulePlanner.computeTodayFreeGaps(todayCourses)
            val savedCampus = db.getMeta("default_campus").ifBlank {
                if (tt.courses.isNotEmpty()) SchedulePlanner.inferDefaultCampus(tt.courses) else "04"
            }
            val hapticsEnabled = db.getMeta("haptics_enabled", "1") != "0"
            Haptics.enabled = hapticsEnabled

            val defaultElecArea = if (savedCampus == "01") 1 else 2
            val elecAreaId = db.getMeta("elec_area_id").toIntOrNull()?.takeIf { it in 1..2 } ?: defaultElecArea
            val rawSavedBuilding = db.getMeta("elec_building_id")
            val savedElecBuilding = if (rawSavedBuilding.isBlank()) {
                ElectricityClient.buildingsForArea(elecAreaId).firstOrNull()?.id ?: "001000001001001"
            } else {
                ElectricityClient.findBuilding(rawSavedBuilding, elecAreaId).id
            }
            val savedElecFloor = ""
            val savedElecRoom = db.getMeta("elec_room")
            val savedElecInfo = decodeElectricityInfo(db.getMeta("elec_last_info"))
            val savedScoreReport = db.loadScoreReportCache()
            val savedExamItems = db.loadExamItemsCache()
            val savedExamsSyncedAt = db.loadExamsSyncedAt().takeIf { it > 0L }
                ?: savedScoreReport?.syncedAt
                ?: 0L
            val hasExamCache = savedExamsSyncedAt > 0L || savedScoreReport != null || savedExamItems.isNotEmpty()
            val savedTodayRooms = db.loadTodayEmptyRoomsCache(savedCampus)

            _state.update {
                it.copy(
                    ready = true,
                    hapticsEnabled = hapticsEnabled,
                    jwglCreds = jwgl,
                    ucloudSession = ucloud,
                    timetable = tt,
                    selectedWeek = curWeek,
                    campusId = savedCampus,
                    emptyRooms = savedTodayRooms?.first.orEmpty(),
                    roomsSyncedAt = savedTodayRooms?.second ?: 0L,
                    roomsFromCache = savedTodayRooms != null,
                    elecAreaId = elecAreaId,
                    elecBuildingId = savedElecBuilding,
                    elecFloor = savedElecFloor,
                    elecRoom = savedElecRoom,
                    elecInfo = savedElecInfo,
                    scoreReport = savedScoreReport,
                    examItems = savedExamItems,
                    examsSyncedAt = savedExamsSyncedAt,
                    examsFromCache = hasExamCache,
                    freeGapsToday = gaps,
                    ucloudTodos = ucUndone,
                    ucloudSubmittedTodos = ucSubmitted,
                    ucloudCourses = ucCourses,
                    localTodos = localTodos,
                    localEvents = localEvents,
                    signInLogs = logs
                )
            }

            // 每次打开应用时自动重排本地提醒，并强制刷新一次云邮作业（避免应用内切页频繁刷新）
            ReminderScheduler.rescheduleAll(ctx)
            if (ucloud.accessToken.isNotBlank() || ucloud.username.isNotBlank()) {
                syncUcloudTodos(silent = true)
            }
        }
    }

    fun selectTab(tab: MainTab) = _state.update {
        if (tab == MainTab.CAMPUS && it.tab == MainTab.CAMPUS) {
            it.copy(tab = tab, activeTool = ToolPage.HUB)
        } else {
            it.copy(tab = tab)
        }
    }
    fun setActiveTool(tool: ToolPage) = _state.update { it.copy(activeTool = tool) }
    fun updateUcloudSession(session: UcloudSession) {
        _state.update { it.copy(ucloudSession = session) }
        viewModelScope.launch(Dispatchers.IO) { vault.saveUcloud(session) }
    }
    fun setHapticsEnabled(enabled: Boolean) {
        Haptics.enabled = enabled
        _state.update { it.copy(hapticsEnabled = enabled) }
        viewModelScope.launch(Dispatchers.IO) {
            db.setMeta("haptics_enabled", if (enabled) "1" else "0")
        }
    }
    fun setShowScanner(show: Boolean) = _state.update {
        it.copy(showScanner = show, lastSignInStatus = if (show) null else it.lastSignInStatus)
    }
    fun setShowSettings(show: Boolean) = _state.update { it.copy(showSettings = show) }
    fun clearSnackbar() = _state.update { it.copy(snackbarMessage = null) }
    fun toast(msg: String) = _state.update { it.copy(snackbarMessage = msg) }
    fun selectWeek(week: Int) = _state.update {
        it.copy(selectedWeek = week.coerceIn(1, maxOf(it.timetable.maxWeek, 25)))
    }

    // ===================== JWGL & Empty Classrooms =====================

    fun loginAndSyncJwgl(username: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(syncingJwgl = true, roomsError = "") }
            try {
                val (creds, tt, resolvedCampus) = withContext(Dispatchers.IO) {
                    val c = JwglMobileClient.login(username, password)
                    val (c2, snap) = JwglMobileClient.fetchCurriculum(c)
                    vault.saveJwgl(c2)
                    db.saveTimetable(snap)
                    val inferred = SchedulePlanner.inferDefaultCampus(snap.courses)
                    val saved = db.getMeta("default_campus")
                    val finalCampus = if (saved.isBlank()) {
                        db.setMeta("default_campus", inferred)
                        inferred
                    } else saved
                    Triple(c2, snap, finalCampus)
                }
                val curWeek = SchedulePlanner.calculateWeek(tt)
                val gaps = SchedulePlanner.computeTodayFreeGaps(SchedulePlanner.coursesForDate(tt, LocalDate.now()))
                _state.update {
                    it.copy(
                        syncingJwgl = false,
                        jwglCreds = creds,
                        timetable = tt,
                        selectedWeek = curWeek,
                        freeGapsToday = gaps,
                        campusId = resolvedCampus,
                        roomsError = "",
                        snackbarMessage = "课表已同步（共 ${tt.courses.size} 条课程安排）"
                    )
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(syncingJwgl = false, snackbarMessage = e.message ?: "教务同步失败")
                }
            }
        }
    }

    fun syncTimetableOnly() {
        val creds = _state.value.jwglCreds
        if (creds.username.isBlank() || creds.password.isBlank()) {
            _state.update { it.copy(showSettings = true, snackbarMessage = "请先填写教务系统账号与密码") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(syncingJwgl = true) }
            try {
                val (c2, tt) = withContext(Dispatchers.IO) {
                    val (updated, snap) = JwglMobileClient.fetchCurriculum(creds)
                    vault.saveJwgl(updated)
                    db.saveTimetable(snap)
                    updated to snap
                }
                val curWeek = SchedulePlanner.calculateWeek(tt)
                val gaps = SchedulePlanner.computeTodayFreeGaps(SchedulePlanner.coursesForDate(tt, LocalDate.now()))
                _state.update {
                    it.copy(
                        syncingJwgl = false,
                        jwglCreds = c2,
                        timetable = tt,
                        selectedWeek = curWeek,
                        freeGapsToday = gaps,
                        snackbarMessage = "课表已更新至第 $curWeek 周"
                    )
                }
            } catch (e: Throwable) {
                _state.update { it.copy(syncingJwgl = false, snackbarMessage = e.message ?: "课表刷新失败") }
            }
        }
    }

    fun openLinkedEmptyClassrooms(afterCourse: CourseSlot? = null) {
        val current = _state.value
        val nextSlots = if (afterCourse != null) {
            val nextStart = (afterCourse.sectionEnd + 1).coerceAtMost(14)
            val nextEnd = (nextStart + 1).coerceAtMost(14)
            (nextStart..nextEnd).toSet()
        } else {
            current.freeGapsToday.firstOrNull()?.slots?.toSet()
                ?: setOf(SchedulePlanner.currentOrNextPeriod())
        }
        val inferredCampus = if (afterCourse != null) {
            SchedulePlanner.inferDefaultCampus(listOf(afterCourse))
        } else current.campusId

        _state.update {
            it.copy(
                tab = MainTab.CAMPUS,
                activeTool = ToolPage.CLASSROOMS,
                campusId = inferredCampus,
                selectedRoomSlots = nextSlots,
                roomBuildingFilter = ""
            )
        }
    }

    fun setCampus(campusId: String) {
        viewModelScope.launch(Dispatchers.IO) { db.setMeta("default_campus", campusId) }
        _state.update { it.copy(campusId = campusId, roomBuildingFilter = "") }
    }

    fun toggleRoomSlot(slot: Int) {
        _state.update { st ->
            val next = st.selectedRoomSlots.toMutableSet()
            if (slot in next) next.remove(slot) else next.add(slot)
            st.copy(selectedRoomSlots = next)
        }
    }

    fun applyFreeGap(gap: FreeGap) {
        _state.update { it.copy(selectedRoomSlots = gap.slots.toSet()) }
        if (_state.value.emptyRooms.isEmpty()) fetchEmptyClassrooms()
    }

    fun setRoomBuildingFilter(building: String) = _state.update { it.copy(roomBuildingFilter = building) }
    fun setRoomMinCapacity(cap: Int) = _state.update { it.copy(roomMinCapacity = cap) }
    fun setRoomSearchQuery(q: String) = _state.update { it.copy(roomSearchQuery = q) }

    fun fetchEmptyClassrooms(
        targetCampus: String = _state.value.campusId,
        forceRelogin: Boolean = false,
        forceRefresh: Boolean = false
    ) {
        val creds = _state.value.jwglCreds
        if (creds.username.isBlank() || creds.password.isBlank()) {
            _state.update {
                it.copy(loadingRooms = false, roomsError = "请先在设置中登录教务系统以查询今日空教室")
            }
            return
        }
        roomsJob?.cancel()
        roomsJob = viewModelScope.launch {
            var hasCachedForCampus = false
            if (!forceRefresh && !forceRelogin) {
                val cached = withContext(Dispatchers.IO) { db.loadTodayEmptyRoomsCache(targetCampus) }
                if (cached != null) {
                    val (cachedRooms, cachedAt) = cached
                    hasCachedForCampus = true
                    _state.update {
                        it.copy(
                            emptyRooms = cachedRooms,
                            roomsSyncedAt = cachedAt,
                            roomsFromCache = true,
                            roomsError = "",
                            loadingRooms = false
                        )
                    }
                    // 当日 1 小时内直接复用缓存，免重复请求
                    if (System.currentTimeMillis() - cachedAt < ROOMS_CACHE_TTL_MS) {
                        return@launch
                    }
                }
            }

            _state.update { it.copy(loadingRooms = true, roomsError = "") }
            try {
                val (c2, rooms, syncedAt) = withContext(Dispatchers.IO) {
                    val pair = JwglMobileClient.fetchTodayClassrooms(creds, targetCampus, forceRelogin)
                    vault.saveJwgl(pair.first)
                    val now = System.currentTimeMillis()
                    if (pair.second.isNotEmpty()) {
                        db.saveTodayEmptyRoomsCache(targetCampus, pair.second, syncedAt = now)
                    }
                    Triple(pair.first, pair.second, now)
                }
                _state.update {
                    it.copy(
                        loadingRooms = false,
                        jwglCreds = c2,
                        emptyRooms = rooms,
                        roomsSyncedAt = syncedAt,
                        roomsFromCache = false,
                        roomsError = if (rooms.isEmpty()) "今日暂无可用空教室数据" else ""
                    )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update {
                    it.copy(
                        loadingRooms = false,
                        roomsError = if (hasCachedForCampus) "" else (e.message ?: "空教室查询失败")
                    )
                }
            }
        }
    }

    // ===================== UCloud Login, Homework & QR Sign-in =====================

    fun beginUcloudLogin(username: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(syncingUcloud = true, casCaptchaError = "") }
            try {
                val step = withContext(Dispatchers.IO) {
                    UcloudClient.beginCasLogin(username, password)
                }
                when (step) {
                    is CasLoginStepResult.Success -> {
                        finishUcloudLoginSync(step.session)
                    }
                    is CasLoginStepResult.CaptchaRequired -> {
                        _state.update {
                            it.copy(
                                syncingUcloud = false,
                                pendingCas = step.pendingSession,
                                pendingCasCaptchaBytes = step.imageBytes,
                                casCaptchaError = ""
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(syncingUcloud = false, snackbarMessage = e.message ?: "统一认证登录失败")
                }
            }
        }
    }

    fun completeUcloudCaptcha(captchaText: String) {
        val pending = _state.value.pendingCas ?: return
        viewModelScope.launch {
            _state.update { it.copy(syncingUcloud = true, casCaptchaError = "") }
            try {
                val session = withContext(Dispatchers.IO) {
                    UcloudClient.completeCasLogin(pending, captchaText)
                }
                _state.update { it.copy(pendingCas = null, pendingCasCaptchaBytes = null, casCaptchaError = "") }
                finishUcloudLoginSync(session)
            } catch (e: Throwable) {
                val msg = e.message ?: "验证码校验失败"
                _state.update {
                    it.copy(syncingUcloud = false, casCaptchaError = msg, snackbarMessage = msg)
                }
            }
        }
    }

    fun dismissCaptcha() {
        _state.update { it.copy(pendingCas = null, pendingCasCaptchaBytes = null, casCaptchaError = "") }
    }

    private suspend fun finishUcloudLoginSync(session: UcloudSession) {
        try {
            val (s2, todos, courses) = withContext(Dispatchers.IO) {
                val res = UcloudClient.fetchUndoneAndCourses(session)
                vault.saveUcloud(res.first)
                db.saveUcloudTodos(res.second + _state.value.ucloudSubmittedTodos)
                db.saveUcloudCourses(res.third)
                res
            }
            _state.update {
                it.copy(
                    syncingUcloud = false,
                    ucloudSession = s2,
                    ucloudTodos = todos,
                    ucloudCourses = courses,
                    loadingSubmittedTodos = courses.isNotEmpty(),
                    snackbarMessage = "云邮已登录，待办 ${todos.size} 项"
                )
            }
            if (courses.isNotEmpty()) {
                refreshSubmittedTodosAsync(s2, courses, todos)
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.IO) { vault.saveUcloud(session) }
            _state.update {
                it.copy(
                    syncingUcloud = false,
                    loadingSubmittedTodos = false,
                    ucloudSession = session,
                    snackbarMessage = "登录成功，但待办拉取失败：${e.message}"
                )
            }
        }
    }

    fun syncUcloudTodos(silent: Boolean = false) {
        val s = _state.value.ucloudSession
        if (s.username.isBlank() && s.accessToken.isBlank()) {
            if (!silent) {
                _state.update { it.copy(showSettings = true, snackbarMessage = "请先在设置中登录统一认证") }
            }
            return
        }
        ucloudSyncJob?.cancel()
        submittedTodosJob?.cancel()
        ucloudSyncJob = viewModelScope.launch {
            _state.update { it.copy(syncingUcloud = true) }
            try {
                val (s2, todos, courses) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchUndoneAndCourses(s)
                    vault.saveUcloud(res.first)
                    db.saveUcloudTodos(res.second + _state.value.ucloudSubmittedTodos)
                    db.saveUcloudCourses(res.third)
                    res
                }
                _state.update {
                    it.copy(
                        syncingUcloud = false,
                        ucloudSession = s2,
                        ucloudTodos = todos,
                        ucloudCourses = courses,
                        loadingSubmittedTodos = courses.isNotEmpty(),
                        snackbarMessage = if (silent) it.snackbarMessage else "云邮已同步（${todos.size} 项未完成）"
                    )
                }
                if (courses.isNotEmpty()) {
                    refreshSubmittedTodosAsync(s2, courses, todos)
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update {
                    it.copy(
                        syncingUcloud = false,
                        loadingSubmittedTodos = false,
                        snackbarMessage = if (silent) it.snackbarMessage else (e.message ?: "云邮同步失败")
                    )
                }
            }
        }
    }

    private fun refreshSubmittedTodosAsync(
        session: UcloudSession,
        courses: List<UcloudCourse>,
        undoneTodos: List<UcloudTodo>
    ) {
        submittedTodosJob?.cancel()
        val cachedSubmittedById = _state.value.ucloudSubmittedTodos.associateBy { it.activityId }
        submittedTodosJob = viewModelScope.launch {
            try {
                val (s3, submitted) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchSubmittedHomeworks(session, courses, cachedSubmittedById)
                    vault.saveUcloud(res.first)
                    db.saveUcloudTodos(undoneTodos + res.second)
                    res
                }
                _state.update {
                    it.copy(
                        ucloudSession = s3,
                        ucloudSubmittedTodos = submitted,
                        loadingSubmittedTodos = false
                    )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loadingSubmittedTodos = false) }
            }
        }
    }

    fun openAssignmentDetail(assignmentId: String) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { db.loadUcloudDetailCache(assignmentId) }
            if (cached != null) {
                // 先秒开本地缓存，随后后台静默拉取最新题目、批改分数与评语
                _state.update { it.copy(loadingDetail = false, activeDetail = cached) }
            } else {
                _state.update { it.copy(loadingDetail = true, activeDetail = null) }
            }
            try {
                val (s2, detail) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchAssignmentDetail(_state.value.ucloudSession, assignmentId)
                    vault.saveUcloud(res.first)
                    db.saveUcloudDetailCache(res.second)
                    res
                }
                _state.update { cur ->
                    val updatedSubmitted = if (detail.isSubmitted && (detail.score.isNotBlank() || detail.submitTime.isNotBlank())) {
                        cur.ucloudSubmittedTodos.map { item ->
                            if (item.activityId == assignmentId) {
                                item.copy(
                                    status = if (detail.score.isNotBlank()) 1 else item.status,
                                    submitTime = detail.submitTime.ifBlank { item.submitTime },
                                    score = detail.score.ifBlank { item.score }
                                )
                            } else item
                        }
                    } else cur.ucloudSubmittedTodos
                    cur.copy(
                        loadingDetail = false,
                        ucloudSession = s2,
                        activeDetail = detail,
                        ucloudSubmittedTodos = updatedSubmitted
                    )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (cached == null) {
                    _state.update {
                        it.copy(loadingDetail = false, snackbarMessage = e.message ?: "加载作业详情失败")
                    }
                }
            }
        }
    }

    fun closeAssignmentDetail() {
        detailJob?.cancel()
        _state.update { it.copy(activeDetail = null, loadingDetail = false, uploadProgressText = "") }
    }

    fun openAttachmentPreview(resourceId: String) {
        viewModelScope.launch {
            try {
                val (s2, url) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchPreviewUrl(_state.value.ucloudSession, resourceId)
                    vault.saveUcloud(res.first)
                    res
                }
                _state.update { it.copy(ucloudSession = s2) }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
            } catch (e: Throwable) {
                _state.update { it.copy(snackbarMessage = e.message ?: "无法打开附件预览") }
            }
        }
    }

    fun resolvePickedFile(uri: Uri): PendingUploadFile? {
        var name = "attachment"
        var size = 0L
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = c.getLong(sizeIdx)
            }
        }
        val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
        return PendingUploadFile(uri.toString(), name, mime, size)
    }

    fun submitUcloudHomework(
        assignmentId: String,
        contentText: String,
        files: List<PendingUploadFile>,
        existingAttachmentIds: List<String>
    ) {
        viewModelScope.launch {
            _state.update { it.copy(submittingWork = true, uploadProgressText = "准备提交...") }
            try {
                val (updatedSession, detail) = withContext(Dispatchers.IO) {
                    var sess = _state.value.ucloudSession
                    val uploadedIds = existingAttachmentIds.toMutableList()
                    files.forEachIndexed { idx, file ->
                        _state.update {
                            it.copy(uploadProgressText = "正在上传附件 (${idx + 1}/${files.size}): ${file.fileName}")
                        }
                        val uri = Uri.parse(file.uriString)
                        val (_, att) = UcloudClient.uploadAttachment(sess, file.fileName, file.mimeType) {
                            ctx.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("无法读取文件 ${file.fileName}")
                        }
                        uploadedIds += att.resourceId
                    }
                    _state.update { it.copy(uploadProgressText = "正在提交作业...") }
                    sess = UcloudClient.submitAssignment(sess, assignmentId, contentText, uploadedIds)
                    val (sAfter, refreshed) = UcloudClient.fetchAssignmentDetail(sess, assignmentId)
                    vault.saveUcloud(sAfter)
                    sAfter to refreshed
                }
                _state.update {
                    it.copy(
                        submittingWork = false,
                        uploadProgressText = "",
                        ucloudSession = updatedSession,
                        activeDetail = detail,
                        snackbarMessage = "作业提交成功"
                    )
                }
                syncUcloudTodos()
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        submittingWork = false,
                        uploadProgressText = "",
                        snackbarMessage = e.message ?: "提交失败"
                    )
                }
            }
        }
    }

    fun submitQrSignIn(rawQr: String) {
        val session = _state.value.ucloudSession
        if (session.accessToken.isBlank() && session.username.isBlank()) {
            _state.update {
                it.copy(lastSignInStatus = false to "请先在设置中登录统一认证（云邮账号）")
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(signInBusy = true) }
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val res = UcloudClient.submitQrSign(session, rawQr)
                    vault.saveUcloud(res.session)
                    val log = SignInLog(
                        id = UUID.randomUUID().toString().take(10),
                        timestamp = System.currentTimeMillis(),
                        qrRaw = rawQr.take(180),
                        courseHint = if (rawQr.contains("checkwork", true)) "云邮课堂签到" else "二维码签到",
                        success = res.success,
                        message = res.message
                    )
                    db.addSignInLog(log)
                    res to db.loadSignInLogs()
                }
                _state.update {
                    it.copy(
                        signInBusy = false,
                        ucloudSession = outcome.first.session,
                        signInLogs = outcome.second,
                        lastSignInStatus = outcome.first.success to outcome.first.message
                    )
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        signInBusy = false,
                        lastSignInStatus = false to (e.message ?: "签到请求异常")
                    )
                }
            }
        }
    }

    // ===================== Local Todos & Events =====================

    fun openTodoEditor(initial: LocalTodo?, defaultDate: String) {
        _state.update { it.copy(plannerEditor = PlannerEditorTarget.Todo(initial, defaultDate)) }
    }

    fun openEventEditor(initial: LocalEvent?, defaultDate: String) {
        _state.update { it.copy(plannerEditor = PlannerEditorTarget.Event(initial, defaultDate)) }
    }

    fun closePlannerEditor() {
        _state.update { it.copy(plannerEditor = null) }
    }

    fun saveLocalTodo(todo: LocalTodo) {
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertLocalTodo(todo)
            ReminderScheduler.scheduleTodo(ctx, todo)
            val list = db.loadLocalTodos()
            _state.update { it.copy(localTodos = list) }
        }
    }

    fun toggleLocalTodo(todo: LocalTodo, date: LocalDate = LocalDate.now()) {
        val next = TodoRecurrence.toggleForDate(todo, date)
        saveLocalTodo(next)
    }

    fun deleteLocalTodo(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            ReminderScheduler.cancel(ctx, id.hashCode())
            db.deleteLocalTodo(id)
            val list = db.loadLocalTodos()
            _state.update { it.copy(localTodos = list) }
        }
    }

    fun saveLocalEvent(event: LocalEvent) {
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertLocalEvent(event)
            ReminderScheduler.scheduleEvent(ctx, event)
            val list = db.loadLocalEvents()
            _state.update { it.copy(localEvents = list) }
        }
    }

    fun deleteLocalEvent(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            ReminderScheduler.cancel(ctx, id.hashCode())
            db.deleteLocalEvent(id)
            val list = db.loadLocalEvents()
            _state.update { it.copy(localEvents = list) }
        }
    }

    // ===================== Backup & Data Hygiene =====================

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val st = _state.value
                val json = LocalBackup.exportToJson(st.localTodos, st.localEvents, st.timetable)
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("无法写入目标文件")
                toast("本地备份导出成功（不含任何账号密码）")
            } catch (e: Throwable) {
                toast("导出失败：${e.message}")
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw IllegalStateException("无法读取备份文件")
                val imported = LocalBackup.importFromJson(raw)
                imported.todos.forEach { db.upsertLocalTodo(it) }
                imported.events.forEach { db.upsertLocalEvent(it) }
                imported.timetable?.let { db.saveTimetable(it) }
                loadInitialData()
                toast("已恢复 ${imported.todos.size} 条待办、${imported.events.size} 条日程")
            } catch (e: Throwable) {
                toast("导入失败：${e.message}")
            }
        }
    }

    fun clearAllLocalData() {
        viewModelScope.launch(Dispatchers.IO) {
            ElectricityClient.clearSession()
            vault.clearAll()
            db.clearAllTables()
            try {
                java.io.File(ctx.cacheDir, "preview_cache").deleteRecursively()
            } catch (_: Throwable) {
            }
            loadInitialData()
            toast("已清除所有本地账号凭据与缓存数据")
        }
    }

    // ===================== Dormitory Electricity =====================

    private var elecJob: kotlinx.coroutines.Job? = null
    private var lastElecSuccessAtMs: Long = 0L
    private var lastElecSuccessKey: String = ""

    fun bindDormAndQuery(areaId: Int, buildingId: String, room: String) {
        val cleanRoom = room.trim()
        val prev = _state.value
        val changed = prev.elecAreaId != areaId ||
            prev.elecBuildingId != buildingId ||
            prev.elecRoom.trim() != cleanRoom
        elecJob?.cancel()
        if (changed) {
            lastElecSuccessAtMs = 0L
            lastElecSuccessKey = ""
        }
        _state.update {
            it.copy(
                elecAreaId = areaId,
                elecBuildingId = buildingId,
                elecFloor = "",
                elecRoom = cleanRoom,
                elecInfo = if (changed) null else it.elecInfo,
                loadingElec = false,
                elecError = ""
            )
        }
        if (cleanRoom.isNotEmpty()) {
            queryElectricity(force = true, clearCacheBeforeFetch = changed)
        } else {
            elecJob = viewModelScope.launch(Dispatchers.IO) {
                db.setMeta("elec_area_id", areaId.toString())
                db.setMeta("elec_building_id", buildingId)
                db.setMeta("elec_floor", "")
                db.setMeta("elec_room", cleanRoom)
                if (changed) {
                    db.setMeta("elec_last_info", "")
                }
            }
        }
    }

    fun queryElectricity(force: Boolean = true, clearCacheBeforeFetch: Boolean = false) {
        val st = _state.value
        val reqAreaId = st.elecAreaId
        val building = ElectricityClient.findBuilding(st.elecBuildingId, reqAreaId)
        val room = st.elecRoom.trim()
        val requestKey = "$reqAreaId|${building.id}|$room"

        if (!force && st.elecInfo != null &&
            requestKey == lastElecSuccessKey &&
            (System.currentTimeMillis() - lastElecSuccessAtMs) < 120_000L
        ) {
            return
        }

        val u = st.ucloudSession.username.trim()
        val p = st.ucloudSession.password
        if (reqAreaId == 1 && (u.isEmpty() || p.isEmpty())) {
            elecJob?.cancel()
            elecJob = viewModelScope.launch(Dispatchers.IO) {
                db.setMeta("elec_area_id", reqAreaId.toString())
                db.setMeta("elec_building_id", building.id)
                db.setMeta("elec_floor", "")
                db.setMeta("elec_room", room)
                if (clearCacheBeforeFetch) {
                    db.setMeta("elec_last_info", "")
                }
            }
            _state.update {
                it.copy(loadingElec = false, elecError = "查询西土城校区电费需先在设置中登录统一身份认证账号")
            }
            return
        }
        if (room.isEmpty()) {
            _state.update { it.copy(loadingElec = false, elecError = "请输入宿舍房间号（如 203 / 512）") }
            return
        }

        elecJob?.cancel()
        elecJob = viewModelScope.launch {
            _state.update { it.copy(loadingElec = true, elecError = "") }
            try {
                val info = withContext(Dispatchers.IO) {
                    db.setMeta("elec_area_id", reqAreaId.toString())
                    db.setMeta("elec_building_id", building.id)
                    db.setMeta("elec_floor", "")
                    db.setMeta("elec_room", room)
                    if (clearCacheBeforeFetch) {
                        db.setMeta("elec_last_info", "")
                    }
                    val fetched = ElectricityClient.queryElectricity(u, p, building, room, "")
                    val cur = _state.value
                    val curBuildingId = ElectricityClient.findBuilding(cur.elecBuildingId, cur.elecAreaId).id
                    if (cur.elecAreaId == reqAreaId && curBuildingId == building.id && cur.elecRoom.trim() == room) {
                        db.setMeta("elec_last_info", encodeElectricityInfo(fetched))
                    }
                    fetched
                }
                val cur = _state.value
                val curBuildingId = ElectricityClient.findBuilding(cur.elecBuildingId, cur.elecAreaId).id
                if (cur.elecAreaId == reqAreaId && curBuildingId == building.id && cur.elecRoom.trim() == room) {
                    lastElecSuccessAtMs = System.currentTimeMillis()
                    lastElecSuccessKey = requestKey
                    _state.update {
                        it.copy(
                            loadingElec = false,
                            elecInfo = info,
                            elecError = ""
                        )
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Throwable) {
                val cur = _state.value
                val curBuildingId = ElectricityClient.findBuilding(cur.elecBuildingId, cur.elecAreaId).id
                if (cur.elecAreaId == reqAreaId && curBuildingId == building.id && cur.elecRoom.trim() == room) {
                    _state.update {
                        it.copy(
                            loadingElec = false,
                            elecError = e.message ?: "电费查询失败，请检查网络或宿舍信息"
                        )
                    }
                }
            }
        }
    }

    // ===================== Exam Scores & Schedule =====================

    fun fetchScoresAndExams(forceRelogin: Boolean = false) {
        val st = _state.value
        val creds = st.jwglCreds
        if (creds.username.isBlank() || creds.password.isBlank()) {
            _state.update {
                it.copy(loadingExams = false, examError = "请先在设置中登录教务系统以查询成绩与考试安排")
            }
            return
        }
        val preferredSemester = st.timetable.semesterId
        viewModelScope.launch {
            _state.update { it.copy(loadingExams = true, examError = "", examScheduleNote = "") }
            try {
                val (updatedCreds, report, exams, scheduleNote, syncedAt) = withContext(Dispatchers.IO) {
                    var activeCreds = creds
                    var scoreReport: ScoreReport? = null
                    var examList: List<ExamItem> = emptyList()
                    var scoreErr: Throwable? = null
                    var note = ""

                    try {
                        val (c1, rep) = JwglMobileClient.fetchScoreReport(activeCreds, forceRelogin)
                        activeCreds = c1
                        scoreReport = rep
                    } catch (e: Throwable) {
                        scoreErr = e
                    }

                    val targetSem = preferredSemester.ifBlank {
                        scoreReport?.courses?.mapNotNull { it.semester.ifBlank { null } }?.maxOrNull().orEmpty()
                    }

                    // 1. Try Mobile JWGL (jwglweixin.bupt.edu.cn)
                    try {
                        val (c2, ex) = JwglMobileClient.fetchExamSchedule(activeCreds, targetSem, false)
                        activeCreds = c2
                        examList = ex
                    } catch (_: Throwable) {
                    }

                    // 2. Fallback to Qiangzhi Web JWGL (jwgl.bupt.edu.cn/jsxsd/xsks/xsksap_list)
                    if (examList.isEmpty()) {
                        try {
                            examList = JwglWebClient.fetchExamSchedule(
                                activeCreds.username,
                                activeCreds.password,
                                targetSem
                            )
                        } catch (webErr: Throwable) {
                            val m = webErr.message.orEmpty()
                            note = if (m.contains("timeout", true) || m.contains("Unable to resolve", true) ||
                                m.contains("failed to connect", true) || m.contains("Connect", true)
                            ) {
                                "本科教务网（jwgl.bupt.edu.cn）需连接校园网或校内 VPN 才可直连查询考试安排"
                            } else {
                                "移动教务未返回考试安排；本科教务网查询提示：${m.ifBlank { "暂不可访问（校外请连校园网/VPN）" }}"
                            }
                        }
                    }

                    if (scoreReport == null && examList.isEmpty() && scoreErr != null) {
                        throw scoreErr
                    }
                    vault.saveJwgl(activeCreds)
                    val syncedAt = System.currentTimeMillis()
                    val finalReport = scoreReport?.copy(syncedAt = syncedAt) ?: st.scoreReport
                    val preserveCachedExams = examList.isEmpty() && note.isNotBlank() && st.examItems.isNotEmpty()
                    val finalExams = if (preserveCachedExams) st.examItems else examList
                    val finalNote = if (preserveCachedExams) "$note（已保留上次缓存的考试安排）" else note

                    if (finalReport != null) db.saveScoreReportCache(finalReport)
                    if (!preserveCachedExams) db.saveExamItemsCache(finalExams)
                    db.saveExamsSyncedAt(syncedAt)
                    ExamSyncResult(activeCreds, finalReport, finalExams, finalNote, syncedAt)
                }
                _state.update {
                    it.copy(
                        loadingExams = false,
                        jwglCreds = updatedCreds,
                        scoreReport = report ?: it.scoreReport,
                        examItems = exams,
                        examsSyncedAt = syncedAt,
                        examsFromCache = false,
                        examScheduleNote = scheduleNote,
                        examError = ""
                    )
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        loadingExams = false,
                        examError = e.message ?: "成绩与考试安排获取失败"
                    )
                }
            }
        }
    }

    private data class ExamSyncResult(
        val creds: JwglCredentials,
        val report: ScoreReport?,
        val exams: List<ExamItem>,
        val note: String,
        val syncedAt: Long
    )

    companion object {
        private const val ROOMS_CACHE_TTL_MS = 60L * 60L * 1000L // 1 hour
    }

    private fun encodeElectricityInfo(info: ElectricityInfo): String = JSONObject().apply {
        put("surplus", info.surplus)
        put("price", info.price)
        if (info.totalConsumedKwh != null) put("totalConsumedKwh", info.totalConsumedKwh)
        put("time", info.time)
        put("building", info.building)
        put("floor", info.floor)
        put("room", info.room)
        put("meterNumber", info.meterNumber)
        put("meterStatus", info.meterStatus)
        put("preUseDay", info.preUseDay)
    }.toString()

    private fun decodeElectricityInfo(raw: String): ElectricityInfo? {
        if (raw.isBlank()) return null
        return try {
            val o = JSONObject(raw)
            ElectricityInfo(
                surplus = o.optDouble("surplus", 0.0),
                price = o.optDouble("price", 0.48),
                totalConsumedKwh = if (o.has("totalConsumedKwh") && !o.isNull("totalConsumedKwh")) {
                    o.optDouble("totalConsumedKwh")
                } else null,
                time = o.optString("time"),
                building = o.optString("building"),
                floor = o.optString("floor"),
                room = o.optString("room"),
                meterNumber = o.optString("meterNumber"),
                meterStatus = o.optString("meterStatus"),
                preUseDay = o.optString("preUseDay")
            )
        } catch (_: Throwable) {
            null
        }
    }
}
