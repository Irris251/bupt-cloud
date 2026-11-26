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
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.FreeGap
import cn.edu.bupt.cloud.domain.JwglCredentials
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.PendingUploadFile
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.domain.SignInLog
import cn.edu.bupt.cloud.domain.TimetableSnapshot
import cn.edu.bupt.cloud.domain.TodoRecurrence
import cn.edu.bupt.cloud.domain.UcloudAssignmentDetail
import cn.edu.bupt.cloud.domain.UcloudCourse
import cn.edu.bupt.cloud.domain.UcloudSession
import cn.edu.bupt.cloud.domain.UcloudTodo
import cn.edu.bupt.cloud.domain.WanxiaoDoor
import cn.edu.bupt.cloud.domain.WanxiaoSession
import cn.edu.bupt.cloud.network.CasLoginStepResult
import cn.edu.bupt.cloud.network.JwglMobileClient
import cn.edu.bupt.cloud.network.UcloudClient
import cn.edu.bupt.cloud.network.UcloudPendingCas
import cn.edu.bupt.cloud.network.WanxiaoClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

enum class MainTab { TODAY, TIMETABLE, UCLOUD, CAMPUS, PLANNER }

data class AppUiState(
    val ready: Boolean = false,
    val tab: MainTab = MainTab.TODAY,
    val showScanner: Boolean = false,
    val showSettings: Boolean = false,
    val snackbarMessage: String? = null,

    // Auth / Sessions
    val jwglCreds: JwglCredentials = JwglCredentials(),
    val ucloudSession: UcloudSession = UcloudSession(),
    val wanxiaoSession: WanxiaoSession = WanxiaoSession(),
    val pendingCas: UcloudPendingCas? = null,
    val pendingCasCaptchaBytes: ByteArray? = null,
    val casCaptchaError: String = "",
    val pendingWanxiaoExchange: WanxiaoClient.SecretExchange? = null,
    val wanxiaoSmsCooldownSec: Int = 0,
    val wanxiaoFeedback: Pair<Boolean, String>? = null,

    // Timetable
    val timetable: TimetableSnapshot = TimetableSnapshot(),
    val selectedWeek: Int = 1,
    val syncingJwgl: Boolean = false,

    // Empty Classrooms
    val campusId: String = "04", // 04 Shahe, 01 Xitucheng
    val emptyRooms: List<EmptyRoom> = emptyList(),
    val selectedRoomSlots: Set<Int> = emptySet(),
    val roomBuildingFilter: String = "",
    val roomMinCapacity: Int = 0,
    val roomSearchQuery: String = "",
    val freeGapsToday: List<FreeGap> = emptyList(),
    val loadingRooms: Boolean = false,
    val roomsError: String = "",

    // UCloud
    val ucloudTodos: List<UcloudTodo> = emptyList(),
    val ucloudCourses: List<UcloudCourse> = emptyList(),
    val selectedCourseWorks: List<UcloudTodo> = emptyList(),
    val selectedCourseForWorks: UcloudCourse? = null,
    val syncingUcloud: Boolean = false,
    val loadingCourseWorks: Boolean = false,
    val activeDetail: UcloudAssignmentDetail? = null,
    val loadingDetail: Boolean = false,
    val submittingWork: Boolean = false,
    val uploadProgressText: String = "",

    // Wanxiao Keychain
    val doors: List<WanxiaoDoor> = emptyList(),
    val runningDoorId: String? = null,
    val wanxiaoBusy: Boolean = false,

    // Local Todos & Events
    val localTodos: List<LocalTodo> = emptyList(),
    val localEvents: List<LocalEvent> = emptyList(),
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
    private var smsCooldownJob: Job? = null

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch(Dispatchers.IO) {
            val jwgl = vault.loadJwgl()
            val ucloud = vault.loadUcloud()
            val wanxiao = vault.loadWanxiao()
            val tt = db.loadTimetable()
            val ucTodos = db.loadUcloudTodos()
            val ucCourses = db.loadUcloudCourses()
            val localTodos = db.loadLocalTodos()
            val localEvents = db.loadLocalEvents()
            val logs = db.loadSignInLogs()
            val doors = db.loadDoors()

            val curWeek = SchedulePlanner.calculateWeek(tt)
            val todayCourses = SchedulePlanner.coursesForDate(tt, LocalDate.now())
            val gaps = SchedulePlanner.computeTodayFreeGaps(todayCourses)
            val savedCampus = db.getMeta("default_campus").ifBlank {
                if (tt.courses.isNotEmpty()) SchedulePlanner.inferDefaultCampus(tt.courses) else "04"
            }

            _state.update {
                it.copy(
                    ready = true,
                    jwglCreds = jwgl,
                    ucloudSession = ucloud,
                    wanxiaoSession = wanxiao,
                    timetable = tt,
                    selectedWeek = curWeek,
                    campusId = savedCampus,
                    freeGapsToday = gaps,
                    ucloudTodos = ucTodos,
                    ucloudCourses = ucCourses,
                    localTodos = localTodos,
                    localEvents = localEvents,
                    signInLogs = logs,
                    doors = doors
                )
            }
        }
    }

    fun selectTab(tab: MainTab) = _state.update { it.copy(tab = tab) }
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
                campusId = inferredCampus,
                selectedRoomSlots = nextSlots,
                roomBuildingFilter = ""
            )
        }
        fetchEmptyClassrooms(inferredCampus)
    }

    fun setCampus(campusId: String) {
        viewModelScope.launch(Dispatchers.IO) { db.setMeta("default_campus", campusId) }
        _state.update { it.copy(campusId = campusId, roomBuildingFilter = "") }
        fetchEmptyClassrooms(campusId)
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
        forceRelogin: Boolean = false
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
            _state.update { it.copy(loadingRooms = true, roomsError = "") }
            try {
                val (c2, rooms) = withContext(Dispatchers.IO) {
                    val pair = JwglMobileClient.fetchTodayClassrooms(creds, targetCampus, forceRelogin)
                    vault.saveJwgl(pair.first)
                    pair
                }
                _state.update {
                    it.copy(
                        loadingRooms = false,
                        jwglCreds = c2,
                        emptyRooms = rooms,
                        roomsError = if (rooms.isEmpty()) "今日暂无可用空教室数据" else ""
                    )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update {
                    it.copy(loadingRooms = false, roomsError = e.message ?: "空教室查询失败")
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
                db.saveUcloudTodos(res.second)
                db.saveUcloudCourses(res.third)
                res
            }
            _state.update {
                it.copy(
                    syncingUcloud = false,
                    ucloudSession = s2,
                    ucloudTodos = todos,
                    ucloudCourses = courses,
                    snackbarMessage = "云邮已登录，待办 ${todos.size} 项"
                )
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.IO) { vault.saveUcloud(session) }
            _state.update {
                it.copy(
                    syncingUcloud = false,
                    ucloudSession = session,
                    snackbarMessage = "登录成功，但待办拉取失败：${e.message}"
                )
            }
        }
    }

    fun syncUcloudTodos() {
        val s = _state.value.ucloudSession
        if (s.username.isBlank() && s.accessToken.isBlank()) {
            _state.update { it.copy(showSettings = true, snackbarMessage = "请先在设置中登录统一认证") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(syncingUcloud = true) }
            try {
                val (s2, todos, courses) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchUndoneAndCourses(s)
                    vault.saveUcloud(res.first)
                    db.saveUcloudTodos(res.second)
                    db.saveUcloudCourses(res.third)
                    res
                }
                _state.update {
                    it.copy(
                        syncingUcloud = false,
                        ucloudSession = s2,
                        ucloudTodos = todos,
                        ucloudCourses = courses,
                        snackbarMessage = "云邮已同步（${todos.size} 项未完成）"
                    )
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(syncingUcloud = false, snackbarMessage = e.message ?: "云邮同步失败")
                }
            }
        }
    }

    fun selectCourseForWorks(course: UcloudCourse?) {
        _state.update { it.copy(selectedCourseForWorks = course, selectedCourseWorks = emptyList()) }
        if (course == null) return
        viewModelScope.launch {
            _state.update { it.copy(loadingCourseWorks = true) }
            try {
                val (s2, list) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchCourseHomeworks(_state.value.ucloudSession, course)
                    vault.saveUcloud(res.first)
                    res
                }
                _state.update {
                    it.copy(loadingCourseWorks = false, ucloudSession = s2, selectedCourseWorks = list)
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(loadingCourseWorks = false, snackbarMessage = e.message ?: "课程作业获取失败")
                }
            }
        }
    }

    fun openAssignmentDetail(assignmentId: String) {
        viewModelScope.launch {
            _state.update { it.copy(loadingDetail = true, activeDetail = null) }
            try {
                val (s2, detail) = withContext(Dispatchers.IO) {
                    val res = UcloudClient.fetchAssignmentDetail(_state.value.ucloudSession, assignmentId)
                    vault.saveUcloud(res.first)
                    res
                }
                _state.update { it.copy(loadingDetail = false, ucloudSession = s2, activeDetail = detail) }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(loadingDetail = false, snackbarMessage = e.message ?: "加载作业详情失败")
                }
            }
        }
    }

    fun closeAssignmentDetail() {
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

    // ===================== Wanmei Campus v4 & Keychain =====================

    fun clearWanxiaoFeedback() = _state.update { it.copy(wanxiaoFeedback = null) }

    private fun startWanxiaoSmsCooldown(seconds: Int = 50) {
        smsCooldownJob?.cancel()
        smsCooldownJob = viewModelScope.launch {
            for (rem in seconds downTo 1) {
                _state.update { it.copy(wanxiaoSmsCooldownSec = rem) }
                delay(1_000L)
            }
            _state.update { it.copy(wanxiaoSmsCooldownSec = 0) }
        }
    }

    fun loginWanxiaoPassword(phone: String, password: String, deviceId: String) {
        viewModelScope.launch {
            _state.update { it.copy(wanxiaoBusy = true, wanxiaoFeedback = null) }
            try {
                val sess = withContext(Dispatchers.IO) {
                    val s = WanxiaoClient.loginWithPassword(
                        phone, password, deviceId.ifBlank { vault.getOrCreateDefaultDeviceId() },
                        existingH5Url = _state.value.wanxiaoSession.h5Url
                    )
                    vault.saveWanxiao(s)
                    s
                }
                val msg = "完美校园 v4 已登录${if (sess.schoolName.isNotBlank()) "（${sess.schoolName}）" else ""}"
                _state.update {
                    it.copy(
                        wanxiaoBusy = false,
                        wanxiaoSession = sess,
                        wanxiaoFeedback = true to msg,
                        snackbarMessage = msg
                    )
                }
            } catch (e: Throwable) {
                val msg = e.message ?: "登录失败"
                _state.update {
                    it.copy(
                        wanxiaoBusy = false,
                        wanxiaoFeedback = false to msg,
                        snackbarMessage = msg
                    )
                }
            }
        }
    }

    fun sendWanxiaoSms(phone: String, deviceId: String) {
        if (_state.value.wanxiaoBusy || _state.value.wanxiaoSmsCooldownSec > 0) return
        if (phone.trim().isEmpty()) {
            _state.update {
                it.copy(
                    wanxiaoFeedback = false to "请先填写手机号",
                    snackbarMessage = "请先填写手机号"
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(wanxiaoBusy = true, wanxiaoFeedback = null) }
            try {
                val ex = withContext(Dispatchers.IO) {
                    WanxiaoClient.sendSmsCode(phone, deviceId.ifBlank { vault.getOrCreateDefaultDeviceId() })
                }
                _state.update {
                    it.copy(
                        wanxiaoBusy = false,
                        pendingWanxiaoExchange = ex,
                        wanxiaoFeedback = true to "短信验证码已发送，请查收",
                        snackbarMessage = "短信验证码已发送"
                    )
                }
                startWanxiaoSmsCooldown(50)
            } catch (e: Throwable) {
                val msg = e.message ?: "发送验证码失败"
                _state.update {
                    it.copy(
                        wanxiaoBusy = false,
                        wanxiaoFeedback = false to msg,
                        snackbarMessage = msg
                    )
                }
            }
        }
    }

    fun loginWanxiaoSms(phone: String, smsCode: String, deviceId: String) {
        val ex = _state.value.pendingWanxiaoExchange
        if (ex == null) {
            _state.update {
                it.copy(
                    wanxiaoFeedback = false to "请先点击发送短信验证码",
                    snackbarMessage = "请先点击发送短信验证码"
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(wanxiaoBusy = true, wanxiaoFeedback = null) }
            try {
                val sess = withContext(Dispatchers.IO) {
                    val s = WanxiaoClient.loginWithSms(
                        phone, smsCode, deviceId.ifBlank { vault.getOrCreateDefaultDeviceId() }, ex,
                        existingH5Url = _state.value.wanxiaoSession.h5Url
                    )
                    vault.saveWanxiao(s)
                    s
                }
                _state.update {
                    it.copy(
                        wanxiaoBusy = false,
                        pendingWanxiaoExchange = null,
                        wanxiaoSession = sess,
                        wanxiaoFeedback = true to "完美校园 v4 已登录",
                        snackbarMessage = "完美校园 v4 已登录"
                    )
                }
            } catch (e: Throwable) {
                val msg = e.message ?: "短信登录失败"
                _state.update {
                    it.copy(
                        wanxiaoBusy = false,
                        wanxiaoFeedback = false to msg,
                        snackbarMessage = msg
                    )
                }
            }
        }
    }

    fun updateWanxiaoManualSession(token: String, deviceId: String, h5Url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val cur = _state.value.wanxiaoSession
            val next = cur.copy(
                token = token.trim(),
                deviceId = deviceId.trim().ifBlank { cur.deviceId },
                h5Url = h5Url.trim(),
                schoolName = if (token.isNotBlank()) WanxiaoClient.fetchSchoolName(token.trim()) else cur.schoolName
            )
            vault.saveWanxiao(next)
            _state.update { it.copy(wanxiaoSession = next, snackbarMessage = "完美校园配置已保存") }
        }
    }

    fun saveDoor(door: WanxiaoDoor) {
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertDoor(door)
            val list = db.loadDoors()
            _state.update { it.copy(doors = list, snackbarMessage = "已保存门禁「${door.name}」") }
        }
    }

    fun deleteDoor(doorId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteDoor(doorId)
            val list = db.loadDoors()
            _state.update { it.copy(doors = list) }
        }
    }

    fun executeDoor(door: WanxiaoDoor) {
        viewModelScope.launch {
            _state.update { it.copy(runningDoorId = door.id) }
            try {
                val (res, updatedList) = withContext(Dispatchers.IO) {
                    val out = WanxiaoClient.executeDoorUnlock(door, _state.value.wanxiaoSession)
                    val updatedDoor = door.copy(
                        lastResult = if (out.success) "成功：${out.message}" else "失败(${out.httpCode})：${out.message}",
                        lastUsedAt = System.currentTimeMillis()
                    )
                    db.upsertDoor(updatedDoor)
                    out to db.loadDoors()
                }
                _state.update {
                    it.copy(
                        runningDoorId = null,
                        doors = updatedList,
                        snackbarMessage = if (res.success) "开门指令已响应：${res.message}" else "开门失败：${res.message}"
                    )
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(runningDoorId = null, snackbarMessage = e.message ?: "开门请求出错")
                }
            }
        }
    }

    // ===================== Local Todos & Events =====================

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
                val json = LocalBackup.exportToJson(st.localTodos, st.localEvents, st.doors, st.timetable)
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
                imported.doors.forEach { db.upsertDoor(it) }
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
            vault.clearAll()
            db.clearAllTables()
            loadInitialData()
            toast("已清除所有本地账号凭据与缓存数据")
        }
    }
}
