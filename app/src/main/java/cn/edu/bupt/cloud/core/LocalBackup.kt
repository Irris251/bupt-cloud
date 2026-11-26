package cn.edu.bupt.cloud.core

import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.RepeatRule
import cn.edu.bupt.cloud.domain.SubTask
import cn.edu.bupt.cloud.domain.TimetableSnapshot
import cn.edu.bupt.cloud.domain.WanxiaoDoor
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Pure local JSON backup export/import. Explicitly excludes passwords and auth tokens.
 */
object LocalBackup {

    fun exportToJson(
        todos: List<LocalTodo>,
        events: List<LocalEvent>,
        doors: List<WanxiaoDoor>,
        timetable: TimetableSnapshot
    ): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val todoArr = JSONArray()
        todos.forEach { t ->
            todoArr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("note", t.note)
                put("dueDate", t.dueDate)
                put("dueTime", t.dueTime)
                put("priority", t.priority)
                put("category", t.category)
                put("repeatRule", t.repeatRule.name)
                put("repeatParam", t.repeatParam)
                put("isDone", t.isDone)
                put("reminderEnabled", t.reminderEnabled)
                put("createdAt", t.createdAt)
                put("completedDates", JSONArray(t.completedDates.toList()))
                put("subtasks", JSONArray().apply {
                    t.subtasks.forEach { st ->
                        put(JSONObject().apply {
                            put("id", st.id)
                            put("title", st.title)
                            put("done", st.done)
                        })
                    }
                })
            })
        }
        root.put("todos", todoArr)

        val eventArr = JSONArray()
        events.forEach { e ->
            eventArr.put(JSONObject().apply {
                put("id", e.id)
                put("title", e.title)
                put("date", e.date)
                put("startTime", e.startTime)
                put("endTime", e.endTime)
                put("location", e.location)
                put("note", e.note)
                put("colorIndex", e.colorIndex)
                put("reminderEnabled", e.reminderEnabled)
            })
        }
        root.put("events", eventArr)

        val doorArr = JSONArray()
        doors.forEach { d ->
            doorArr.put(JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("location", d.location)
                put("method", d.method)
                put("url", d.url)
                put("headersJson", d.headersJson)
                put("bodyTemplate", d.bodyTemplate)
            })
        }
        root.put("doors", doorArr)

        root.put("timetable", JSONObject().apply {
            put("semesterId", timetable.semesterId)
            put("termStart", timetable.termStart?.toString().orEmpty())
            put("currentWeek", timetable.currentWeek)
            put("maxWeek", timetable.maxWeek)
            put("syncedAt", timetable.syncedAt)
            put("courses", JSONArray().apply {
                timetable.courses.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("teacher", c.teacher)
                        put("building", c.building)
                        put("room", c.room)
                        put("weekday", c.weekday)
                        put("sectionStart", c.sectionStart)
                        put("sectionEnd", c.sectionEnd)
                        put("startTime", c.startTime)
                        put("endTime", c.endTime)
                        put("weeks", JSONArray(c.weeks))
                        put("weekText", c.weekText)
                        put("classCohort", c.classCohort)
                        put("jx0408Id", c.jx0408Id)
                    })
                }
            })
        })
        return root.toString(2)
    }

    data class ImportedData(
        val todos: List<LocalTodo>,
        val events: List<LocalEvent>,
        val doors: List<WanxiaoDoor>,
        val timetable: TimetableSnapshot?
    )

    fun importFromJson(raw: String): ImportedData {
        val root = JSONObject(raw)
        val todos = mutableListOf<LocalTodo>()
        val tArr = root.optJSONArray("todos") ?: JSONArray()
        for (i in 0 until tArr.length()) {
            val o = tArr.optJSONObject(i) ?: continue
            val rule = try {
                RepeatRule.valueOf(o.optString("repeatRule", "SINGLE"))
            } catch (_: Throwable) {
                RepeatRule.SINGLE
            }
            val compArr = o.optJSONArray("completedDates") ?: JSONArray()
            val compSet = LinkedHashSet<String>()
            for (j in 0 until compArr.length()) {
                val s = compArr.optString(j)
                if (s.isNotBlank()) compSet += s
            }
            val subArr = o.optJSONArray("subtasks") ?: JSONArray()
            val subs = mutableListOf<SubTask>()
            for (j in 0 until subArr.length()) {
                val so = subArr.optJSONObject(j) ?: continue
                subs += SubTask(so.optString("id"), so.optString("title"), so.optBoolean("done"))
            }
            todos += LocalTodo(
                id = o.optString("id"),
                title = o.optString("title"),
                note = o.optString("note"),
                dueDate = o.optString("dueDate"),
                dueTime = o.optString("dueTime"),
                priority = o.optInt("priority", 1),
                category = o.optString("category", "个人"),
                repeatRule = rule,
                repeatParam = o.optString("repeatParam"),
                subtasks = subs,
                completedDates = compSet,
                isDone = o.optBoolean("isDone", false),
                reminderEnabled = o.optBoolean("reminderEnabled", false),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }

        val events = mutableListOf<LocalEvent>()
        val eArr = root.optJSONArray("events") ?: JSONArray()
        for (i in 0 until eArr.length()) {
            val o = eArr.optJSONObject(i) ?: continue
            events += LocalEvent(
                id = o.optString("id"),
                title = o.optString("title"),
                date = o.optString("date"),
                startTime = o.optString("startTime", "09:00"),
                endTime = o.optString("endTime", "10:00"),
                location = o.optString("location"),
                note = o.optString("note"),
                colorIndex = o.optInt("colorIndex", 0),
                reminderEnabled = o.optBoolean("reminderEnabled", false)
            )
        }

        val doors = mutableListOf<WanxiaoDoor>()
        val dArr = root.optJSONArray("doors") ?: JSONArray()
        for (i in 0 until dArr.length()) {
            val o = dArr.optJSONObject(i) ?: continue
            doors += WanxiaoDoor(
                id = o.optString("id"),
                name = o.optString("name"),
                location = o.optString("location"),
                method = o.optString("method", "POST"),
                url = o.optString("url"),
                headersJson = o.optString("headersJson", "{}"),
                bodyTemplate = o.optString("bodyTemplate")
            )
        }

        var timetable: TimetableSnapshot? = null
        val ttObj = root.optJSONObject("timetable")
        if (ttObj != null) {
            val courses = mutableListOf<CourseSlot>()
            val cArr = ttObj.optJSONArray("courses") ?: JSONArray()
            for (i in 0 until cArr.length()) {
                val co = cArr.optJSONObject(i) ?: continue
                val wArr = co.optJSONArray("weeks") ?: JSONArray()
                val weeks = (0 until wArr.length()).map { wArr.optInt(it) }
                courses += CourseSlot(
                    id = co.optString("id"),
                    name = co.optString("name"),
                    teacher = co.optString("teacher"),
                    building = co.optString("building"),
                    room = co.optString("room"),
                    weekday = co.optInt("weekday", 1),
                    sectionStart = co.optInt("sectionStart", 1),
                    sectionEnd = co.optInt("sectionEnd", 2),
                    startTime = co.optString("startTime"),
                    endTime = co.optString("endTime"),
                    weeks = weeks,
                    weekText = co.optString("weekText"),
                    classCohort = co.optString("classCohort"),
                    jx0408Id = co.optString("jx0408Id")
                )
            }
            val tsRaw = ttObj.optString("termStart")
            val ts = try {
                if (tsRaw.isNotBlank()) LocalDate.parse(tsRaw) else null
            } catch (_: Throwable) {
                null
            }
            if (courses.isNotEmpty()) {
                timetable = TimetableSnapshot(
                    semesterId = ttObj.optString("semesterId"),
                    termStart = ts,
                    currentWeek = ttObj.optInt("currentWeek", 1),
                    maxWeek = ttObj.optInt("maxWeek", 20),
                    courses = courses,
                    syncedAt = ttObj.optLong("syncedAt", System.currentTimeMillis())
                )
            }
        }
        return ImportedData(todos, events, doors, timetable)
    }
}
