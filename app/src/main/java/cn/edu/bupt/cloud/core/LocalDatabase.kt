package cn.edu.bupt.cloud.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import cn.edu.bupt.cloud.domain.CourseScore
import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.ExamItem
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.RepeatRule
import cn.edu.bupt.cloud.domain.ScoreReport
import cn.edu.bupt.cloud.domain.SignInLog
import cn.edu.bupt.cloud.domain.SubTask
import cn.edu.bupt.cloud.domain.TimetableSnapshot
import cn.edu.bupt.cloud.domain.UcloudAssignmentDetail
import cn.edu.bupt.cloud.domain.UcloudAttachment
import cn.edu.bupt.cloud.domain.UcloudCourse
import cn.edu.bupt.cloud.domain.UcloudTodo
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class LocalDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE kv_meta (
                k TEXT PRIMARY KEY,
                v TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE courses (
                id TEXT PRIMARY KEY,
                course_name TEXT NOT NULL,
                teacher TEXT NOT NULL,
                building TEXT NOT NULL,
                room TEXT NOT NULL,
                weekday INTEGER NOT NULL,
                section_start INTEGER NOT NULL,
                section_end INTEGER NOT NULL,
                start_time TEXT NOT NULL,
                end_time TEXT NOT NULL,
                weeks_csv TEXT NOT NULL,
                week_text TEXT NOT NULL,
                class_cohort TEXT NOT NULL,
                jx0408id TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE ucloud_todos (
                activity_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                site_id TEXT NOT NULL,
                site_name TEXT NOT NULL,
                end_time TEXT NOT NULL,
                begin_time TEXT NOT NULL,
                type INTEGER NOT NULL,
                status INTEGER NOT NULL,
                is_submitted INTEGER NOT NULL,
                submit_time TEXT NOT NULL DEFAULT '',
                score TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE ucloud_courses (
                site_id TEXT PRIMARY KEY,
                site_name TEXT NOT NULL,
                teacher_name TEXT NOT NULL,
                term_id TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE local_todos (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                note TEXT NOT NULL,
                due_date TEXT NOT NULL,
                due_time TEXT NOT NULL,
                priority INTEGER NOT NULL,
                category TEXT NOT NULL,
                repeat_rule TEXT NOT NULL,
                repeat_param TEXT NOT NULL,
                subtasks_json TEXT NOT NULL,
                completed_dates_json TEXT NOT NULL,
                is_done INTEGER NOT NULL,
                reminder_enabled INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE local_events (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                date TEXT NOT NULL,
                start_time TEXT NOT NULL,
                end_time TEXT NOT NULL,
                location TEXT NOT NULL,
                note TEXT NOT NULL,
                color_index INTEGER NOT NULL,
                reminder_enabled INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE signin_logs (
                id TEXT PRIMARY KEY,
                timestamp INTEGER NOT NULL,
                qr_raw TEXT NOT NULL,
                course_hint TEXT NOT NULL,
                success INTEGER NOT NULL,
                message TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE ucloud_todos ADD COLUMN submit_time TEXT NOT NULL DEFAULT ''")
            } catch (_: Throwable) {
            }
            try {
                db.execSQL("ALTER TABLE ucloud_todos ADD COLUMN score TEXT NOT NULL DEFAULT ''")
            } catch (_: Throwable) {
            }
        }
    }

    fun getMeta(key: String, default: String = ""): String {
        readableDatabase.rawQuery("SELECT v FROM kv_meta WHERE k = ?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else default
        }
    }

    fun setMeta(key: String, value: String) {
        val cv = ContentValues().apply {
            put("k", key)
            put("v", value)
        }
        writableDatabase.insertWithOnConflict("kv_meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadTimetable(): TimetableSnapshot {
        val courses = mutableListOf<CourseSlot>()
        readableDatabase.rawQuery(
            "SELECT id,course_name,teacher,building,room,weekday,section_start,section_end,start_time,end_time,weeks_csv,week_text,class_cohort,jx0408id FROM courses ORDER BY weekday, section_start",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val weeks = c.getString(10).split(',')
                    .mapNotNull { it.trim().toIntOrNull() }
                courses += CourseSlot(
                    id = c.getString(0),
                    name = c.getString(1),
                    teacher = c.getString(2),
                    building = c.getString(3),
                    room = c.getString(4),
                    weekday = c.getInt(5),
                    sectionStart = c.getInt(6),
                    sectionEnd = c.getInt(7),
                    startTime = c.getString(8),
                    endTime = c.getString(9),
                    weeks = weeks,
                    weekText = c.getString(11),
                    classCohort = c.getString(12),
                    jx0408Id = c.getString(13)
                )
            }
        }
        val termStartRaw = getMeta("term_start")
        val termStart = try {
            if (termStartRaw.isNotBlank()) LocalDate.parse(termStartRaw) else null
        } catch (_: Throwable) {
            null
        }
        return TimetableSnapshot(
            semesterId = getMeta("semester_id"),
            termStart = termStart,
            currentWeek = getMeta("current_week", "1").toIntOrNull() ?: 1,
            maxWeek = getMeta("max_week", "20").toIntOrNull() ?: 20,
            courses = courses,
            syncedAt = getMeta("jwgl_synced_at", "0").toLongOrNull() ?: 0L
        )
    }

    fun saveTimetable(snapshot: TimetableSnapshot) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("courses", null, null)
            for (course in snapshot.courses) {
                val cv = ContentValues().apply {
                    put("id", course.id)
                    put("course_name", course.name)
                    put("teacher", course.teacher)
                    put("building", course.building)
                    put("room", course.room)
                    put("weekday", course.weekday)
                    put("section_start", course.sectionStart)
                    put("section_end", course.sectionEnd)
                    put("start_time", course.startTime)
                    put("end_time", course.endTime)
                    put("weeks_csv", course.weeks.joinToString(","))
                    put("week_text", course.weekText)
                    put("class_cohort", course.classCohort)
                    put("jx0408id", course.jx0408Id)
                }
                db.insert("courses", null, cv)
            }
            setMeta("semester_id", snapshot.semesterId)
            setMeta("term_start", snapshot.termStart?.toString().orEmpty())
            setMeta("current_week", snapshot.currentWeek.toString())
            setMeta("max_week", snapshot.maxWeek.toString())
            setMeta("jwgl_synced_at", snapshot.syncedAt.toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadUcloudTodos(): List<UcloudTodo> {
        val out = mutableListOf<UcloudTodo>()
        readableDatabase.rawQuery(
            "SELECT activity_id,title,site_id,site_name,end_time,begin_time,type,status,is_submitted,submit_time,score FROM ucloud_todos ORDER BY is_submitted ASC, CASE WHEN end_time = '' THEN 1 ELSE 0 END ASC, end_time ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += UcloudTodo(
                    activityId = c.getString(0),
                    title = c.getString(1),
                    siteId = c.getString(2),
                    siteName = c.getString(3),
                    endTime = c.getString(4),
                    beginTime = c.getString(5),
                    type = c.getInt(6),
                    status = c.getInt(7),
                    isSubmitted = c.getInt(8) == 1,
                    submitTime = c.getString(9),
                    score = c.getString(10)
                )
            }
        }
        return out
    }

    fun saveUcloudTodos(items: List<UcloudTodo>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("ucloud_todos", null, null)
            for (item in items) {
                val cv = ContentValues().apply {
                    put("activity_id", item.activityId)
                    put("title", item.title)
                    put("site_id", item.siteId)
                    put("site_name", item.siteName)
                    put("end_time", item.endTime)
                    put("begin_time", item.beginTime)
                    put("type", item.type)
                    put("status", item.status)
                    put("is_submitted", if (item.isSubmitted) 1 else 0)
                    put("submit_time", item.submitTime)
                    put("score", item.score)
                }
                db.insert("ucloud_todos", null, cv)
            }
            setMeta("ucloud_synced_at", System.currentTimeMillis().toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadUcloudCourses(): List<UcloudCourse> {
        val out = mutableListOf<UcloudCourse>()
        readableDatabase.rawQuery(
            "SELECT site_id,site_name,teacher_name,term_id FROM ucloud_courses ORDER BY site_name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += UcloudCourse(c.getString(0), c.getString(1), c.getString(2), c.getString(3))
            }
        }
        return out
    }

    fun saveUcloudCourses(courses: List<UcloudCourse>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("ucloud_courses", null, null)
            for (c in courses) {
                val cv = ContentValues().apply {
                    put("site_id", c.siteId)
                    put("site_name", c.siteName)
                    put("teacher_name", c.teacherName)
                    put("term_id", c.termId)
                }
                db.insert("ucloud_courses", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadLocalTodos(): List<LocalTodo> {
        val out = mutableListOf<LocalTodo>()
        readableDatabase.rawQuery(
            "SELECT id,title,note,due_date,due_time,priority,category,repeat_rule,repeat_param,subtasks_json,completed_dates_json,is_done,reminder_enabled,created_at FROM local_todos ORDER BY is_done ASC, CASE WHEN due_date = '' THEN 1 ELSE 0 END ASC, due_date ASC, CASE WHEN due_time = '' THEN 1 ELSE 0 END ASC, due_time ASC, priority DESC, created_at ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val rule = try {
                    RepeatRule.valueOf(c.getString(7))
                } catch (_: Throwable) {
                    RepeatRule.SINGLE
                }
                out += LocalTodo(
                    id = c.getString(0),
                    title = c.getString(1),
                    note = c.getString(2),
                    dueDate = c.getString(3),
                    dueTime = c.getString(4),
                    priority = c.getInt(5),
                    category = c.getString(6),
                    repeatRule = rule,
                    repeatParam = c.getString(8),
                    subtasks = decodeSubtasks(c.getString(9)),
                    completedDates = decodeStringSet(c.getString(10)),
                    isDone = c.getInt(11) == 1,
                    reminderEnabled = c.getInt(12) == 1,
                    createdAt = c.getLong(13)
                )
            }
        }
        return out
    }

    fun upsertLocalTodo(todo: LocalTodo) {
        val cv = ContentValues().apply {
            put("id", todo.id)
            put("title", todo.title)
            put("note", todo.note)
            put("due_date", todo.dueDate)
            put("due_time", todo.dueTime)
            put("priority", todo.priority)
            put("category", todo.category)
            put("repeat_rule", todo.repeatRule.name)
            put("repeat_param", todo.repeatParam)
            put("subtasks_json", encodeSubtasks(todo.subtasks))
            put("completed_dates_json", encodeStringSet(todo.completedDates))
            put("is_done", if (todo.isDone) 1 else 0)
            put("reminder_enabled", if (todo.reminderEnabled) 1 else 0)
            put("created_at", todo.createdAt)
        }
        writableDatabase.insertWithOnConflict("local_todos", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteLocalTodo(id: String) {
        writableDatabase.delete("local_todos", "id = ?", arrayOf(id))
    }

    fun loadLocalEvents(): List<LocalEvent> {
        val out = mutableListOf<LocalEvent>()
        readableDatabase.rawQuery(
            "SELECT id,title,date,start_time,end_time,location,note,color_index,reminder_enabled FROM local_events ORDER BY date ASC, start_time ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += LocalEvent(
                    id = c.getString(0),
                    title = c.getString(1),
                    date = c.getString(2),
                    startTime = c.getString(3),
                    endTime = c.getString(4),
                    location = c.getString(5),
                    note = c.getString(6),
                    colorIndex = c.getInt(7),
                    reminderEnabled = c.getInt(8) == 1
                )
            }
        }
        return out
    }

    fun upsertLocalEvent(event: LocalEvent) {
        val cv = ContentValues().apply {
            put("id", event.id)
            put("title", event.title)
            put("date", event.date)
            put("start_time", event.startTime)
            put("end_time", event.endTime)
            put("location", event.location)
            put("note", event.note)
            put("color_index", event.colorIndex)
            put("reminder_enabled", if (event.reminderEnabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("local_events", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteLocalEvent(id: String) {
        writableDatabase.delete("local_events", "id = ?", arrayOf(id))
    }

    fun loadSignInLogs(): List<SignInLog> {
        val out = mutableListOf<SignInLog>()
        readableDatabase.rawQuery(
            "SELECT id,timestamp,qr_raw,course_hint,success,message FROM signin_logs ORDER BY timestamp DESC LIMIT 50",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += SignInLog(
                    id = c.getString(0),
                    timestamp = c.getLong(1),
                    qrRaw = c.getString(2),
                    courseHint = c.getString(3),
                    success = c.getInt(4) == 1,
                    message = c.getString(5)
                )
            }
        }
        return out
    }

    fun addSignInLog(log: SignInLog) {
        val cv = ContentValues().apply {
            put("id", log.id)
            put("timestamp", log.timestamp)
            put("qr_raw", log.qrRaw)
            put("course_hint", log.courseHint)
            put("success", if (log.success) 1 else 0)
            put("message", log.message)
        }
        writableDatabase.insertWithOnConflict("signin_logs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadScoreReportCache(): ScoreReport? = decodeScoreReport(getMeta("exam_score_report_cache"))

    fun saveScoreReportCache(report: ScoreReport) {
        setMeta("exam_score_report_cache", encodeScoreReport(report))
    }

    fun loadExamItemsCache(): List<ExamItem> = decodeExamItems(getMeta("exam_items_cache"))

    fun saveExamItemsCache(items: List<ExamItem>) {
        setMeta("exam_items_cache", encodeExamItems(items))
    }

    fun loadExamsSyncedAt(): Long = getMeta("exams_synced_at", "0").toLongOrNull() ?: 0L

    fun saveExamsSyncedAt(timestampMs: Long) {
        setMeta("exams_synced_at", timestampMs.toString())
    }

    fun loadTodayEmptyRoomsCache(
        campusId: String,
        today: LocalDate = LocalDate.now()
    ): Pair<List<EmptyRoom>, Long>? {
        val decoded = decodeEmptyRoomsCache(getMeta("empty_rooms_cache_$campusId")) ?: return null
        if (decoded.date != today.toString() || decoded.rooms.isEmpty()) return null
        return decoded.rooms to decoded.syncedAt
    }

    fun saveTodayEmptyRoomsCache(
        campusId: String,
        rooms: List<EmptyRoom>,
        date: LocalDate = LocalDate.now(),
        syncedAt: Long = System.currentTimeMillis()
    ) {
        setMeta(
            "empty_rooms_cache_$campusId",
            encodeEmptyRoomsCache(CachedEmptyRooms(date.toString(), syncedAt, rooms))
        )
    }

    fun loadUcloudDetailCache(assignmentId: String): UcloudAssignmentDetail? {
        if (assignmentId.isBlank()) return null
        val map = decodeDetailCacheMap(getMeta("ucloud_detail_cache"))
        return map[assignmentId]
    }

    fun saveUcloudDetailCache(detail: UcloudAssignmentDetail) {
        if (detail.assignmentId.isBlank()) return
        val map = LinkedHashMap(decodeDetailCacheMap(getMeta("ucloud_detail_cache")))
        map.remove(detail.assignmentId)
        map[detail.assignmentId] = detail
        while (map.size > MAX_CACHED_DETAILS) {
            val oldestKey = map.keys.firstOrNull() ?: break
            map.remove(oldestKey)
        }
        setMeta("ucloud_detail_cache", encodeDetailCacheMap(map))
    }

    fun clearAllTables() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            listOf(
                "kv_meta", "courses", "ucloud_todos", "ucloud_courses",
                "local_todos", "local_events", "signin_logs"
            ).forEach { db.delete(it, null, null) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    internal data class CachedEmptyRooms(
        val date: String,
        val syncedAt: Long,
        val rooms: List<EmptyRoom>
    )

    companion object {
        private const val DB_NAME = "bupt_cloud_local.db"
        private const val DB_VERSION = 2
        private const val MAX_CACHED_DETAILS = 40

        private fun encodeSubtasks(list: List<SubTask>): String {
            val arr = JSONArray()
            list.forEach { st ->
                arr.put(JSONObject().apply {
                    put("id", st.id)
                    put("title", st.title)
                    put("done", st.done)
                })
            }
            return arr.toString()
        }

        private fun decodeSubtasks(raw: String): List<SubTask> {
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    SubTask(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        done = o.optBoolean("done", false)
                    )
                }
            } catch (_: Throwable) {
                emptyList()
            }
        }

        private fun encodeStringSet(set: Set<String>): String {
            val arr = JSONArray()
            set.forEach { arr.put(it) }
            return arr.toString()
        }

        private fun decodeStringSet(raw: String): Set<String> {
            return try {
                val arr = JSONArray(raw)
                val out = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i)
                    if (s.isNotBlank()) out += s
                }
                out
            } catch (_: Throwable) {
                emptySet()
            }
        }

        internal fun encodeScoreReport(report: ScoreReport): String {
            val coursesArr = JSONArray()
            report.courses.forEach { c ->
                coursesArr.put(JSONObject().apply {
                    put("scoreId", c.scoreId)
                    put("courseName", c.courseName)
                    put("courseCode", c.courseCode)
                    if (c.credit != null) put("credit", c.credit)
                    put("attributes", c.attributes)
                    put("courseNature", c.courseNature)
                    put("examNature", c.examNature)
                    put("scoreText", c.scoreText)
                    put("scoreFlag", c.scoreFlag)
                    put("semester", c.semester)
                })
            }
            return JSONObject().apply {
                put("studentId", report.studentId)
                if (report.averageScore != null) put("averageScore", report.averageScore)
                put("syncedAt", report.syncedAt)
                put("courses", coursesArr)
            }.toString()
        }

        internal fun decodeScoreReport(raw: String): ScoreReport? {
            if (raw.isBlank()) return null
            return try {
                val o = JSONObject(raw)
                val arr = o.optJSONArray("courses") ?: JSONArray()
                val courses = (0 until arr.length()).mapNotNull { idx ->
                    val c = arr.optJSONObject(idx) ?: return@mapNotNull null
                    CourseScore(
                        scoreId = c.optString("scoreId"),
                        courseName = c.optString("courseName"),
                        courseCode = c.optString("courseCode"),
                        credit = if (c.has("credit") && !c.isNull("credit")) c.optDouble("credit") else null,
                        attributes = c.optString("attributes"),
                        courseNature = c.optString("courseNature"),
                        examNature = c.optString("examNature"),
                        scoreText = c.optString("scoreText"),
                        scoreFlag = c.optString("scoreFlag"),
                        semester = c.optString("semester")
                    )
                }
                ScoreReport(
                    studentId = o.optString("studentId"),
                    averageScore = if (o.has("averageScore") && !o.isNull("averageScore")) {
                        o.optDouble("averageScore")
                    } else null,
                    courses = courses,
                    syncedAt = o.optLong("syncedAt", 0L)
                )
            } catch (_: Throwable) {
                null
            }
        }

        internal fun encodeExamItems(items: List<ExamItem>): String {
            val arr = JSONArray()
            items.forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.id)
                    put("courseName", e.courseName)
                    put("examTime", e.examTime)
                    put("location", e.location)
                    put("seatNo", e.seatNo)
                    put("classCohort", e.classCohort)
                    put("examType", e.examType)
                })
            }
            return arr.toString()
        }

        internal fun decodeExamItems(raw: String): List<ExamItem> {
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    ExamItem(
                        id = o.optString("id"),
                        courseName = o.optString("courseName"),
                        examTime = o.optString("examTime"),
                        location = o.optString("location"),
                        seatNo = o.optString("seatNo"),
                        classCohort = o.optString("classCohort"),
                        examType = o.optString("examType")
                    )
                }
            } catch (_: Throwable) {
                emptyList()
            }
        }

        internal fun encodeEmptyRoomsCache(cache: CachedEmptyRooms): String {
            val arr = JSONArray()
            cache.rooms.forEach { r ->
                val slotsArr = JSONArray()
                r.freeSlots.forEach { slotsArr.put(it) }
                arr.put(JSONObject().apply {
                    put("name", r.name)
                    put("building", r.building)
                    if (r.capacity != null) put("capacity", r.capacity)
                    put("freeSlots", slotsArr)
                })
            }
            return JSONObject().apply {
                put("date", cache.date)
                put("syncedAt", cache.syncedAt)
                put("rooms", arr)
            }.toString()
        }

        internal fun decodeEmptyRoomsCache(raw: String): CachedEmptyRooms? {
            if (raw.isBlank()) return null
            return try {
                val root = JSONObject(raw)
                val date = root.optString("date")
                val syncedAt = root.optLong("syncedAt", 0L)
                val arr = root.optJSONArray("rooms") ?: JSONArray()
                val rooms = (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val sArr = o.optJSONArray("freeSlots") ?: JSONArray()
                    val slots = (0 until sArr.length()).map { sArr.optInt(it) }
                    EmptyRoom(
                        name = o.optString("name"),
                        building = o.optString("building"),
                        capacity = if (o.has("capacity") && !o.isNull("capacity")) o.optInt("capacity") else null,
                        freeSlots = slots
                    )
                }
                CachedEmptyRooms(date = date, syncedAt = syncedAt, rooms = rooms)
            } catch (_: Throwable) {
                null
            }
        }

        internal fun encodeDetailCacheMap(map: Map<String, UcloudAssignmentDetail>): String {
            fun encodeAttachments(list: List<UcloudAttachment>): JSONArray = JSONArray().apply {
                list.forEach { a ->
                    put(JSONObject().apply {
                        put("resourceId", a.resourceId)
                        put("name", a.name)
                        put("ext", a.ext)
                        put("sizeUnit", a.sizeUnit)
                    })
                }
            }
            val arr = JSONArray()
            map.values.forEach { d ->
                arr.put(JSONObject().apply {
                    put("assignmentId", d.assignmentId)
                    put("title", d.title)
                    put("contentText", d.contentText)
                    put("beginTime", d.beginTime)
                    put("endTime", d.endTime)
                    put("attachments", encodeAttachments(d.attachments))
                    put("isSubmitted", d.isSubmitted)
                    put("submittedContent", d.submittedContent)
                    put("submittedAttachments", encodeAttachments(d.submittedAttachments))
                    put("score", d.score)
                    put("teacherComment", d.teacherComment)
                    put("submitTime", d.submitTime)
                })
            }
            return arr.toString()
        }

        internal fun decodeDetailCacheMap(raw: String): Map<String, UcloudAssignmentDetail> {
            if (raw.isBlank()) return emptyMap()
            fun decodeAttachments(arr: JSONArray?): List<UcloudAttachment> {
                if (arr == null) return emptyList()
                return (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    UcloudAttachment(
                        resourceId = o.optString("resourceId"),
                        name = o.optString("name"),
                        ext = o.optString("ext"),
                        sizeUnit = o.optString("sizeUnit")
                    )
                }
            }
            return try {
                val arr = JSONArray(raw)
                val out = LinkedHashMap<String, UcloudAssignmentDetail>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("assignmentId")
                    if (id.isBlank()) continue
                    out[id] = UcloudAssignmentDetail(
                        assignmentId = id,
                        title = o.optString("title"),
                        contentText = o.optString("contentText"),
                        beginTime = o.optString("beginTime"),
                        endTime = o.optString("endTime"),
                        attachments = decodeAttachments(o.optJSONArray("attachments")),
                        isSubmitted = o.optBoolean("isSubmitted", false),
                        submittedContent = o.optString("submittedContent"),
                        submittedAttachments = decodeAttachments(o.optJSONArray("submittedAttachments")),
                        score = o.optString("score"),
                        teacherComment = o.optString("teacherComment"),
                        submitTime = o.optString("submitTime")
                    )
                }
                out
            } catch (_: Throwable) {
                emptyMap()
            }
        }
    }
}
