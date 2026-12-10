package cn.edu.bupt.cloud.domain

import java.time.LocalDate

enum class RepeatRule(val label: String) {
    SINGLE("单次"),
    DAILY("每日"),
    WORKDAY("工作日"),
    WEEKEND("休息日"),
    WEEKLY_DAYS("每周"),
    MONTHLY_DAYS("每月"),
    EVERY_N_DAYS("每隔N天")
}

data class CourseSlot(
    val id: String,
    val name: String,
    val teacher: String = "",
    val building: String = "",
    val room: String = "",
    val weekday: Int, // 1..7 (Mon..Sun)
    val sectionStart: Int, // 1..14
    val sectionEnd: Int, // 1..14
    val startTime: String = "",
    val endTime: String = "",
    val weeks: List<Int> = emptyList(),
    val weekText: String = "",
    val classCohort: String = "",
    val jx0408Id: String = ""
) {
    val locationDisplay: String
        get() = when {
            room.isNotBlank() && building.isNotBlank() ->
                if (room.startsWith(building)) room else "$building-$room"
            room.isNotBlank() -> room
            else -> building
        }

    /**
     * Compact classroom label for narrow 7-column timetable grid cells so room numbers are never clipped.
     */
    val gridLocationDisplay: String
        get() {
            val full = locationDisplay.trim()
            if (full.isEmpty()) return ""
            return full
                .replace("教学实验综合楼-", "教综 ")
                .replace("教学实验综合楼", "教综")
                .replace("沙河校区", "")
                .replace("西土城路校区", "")
                .replace("西土城校区", "")
                .replace("教一楼-", "教一 ")
                .replace("教二楼-", "教二 ")
                .replace("教三楼-", "教三 ")
                .replace("教四楼-", "教四 ")
                .replace("主楼-", "主楼 ")
                .trim()
        }

    val sectionLabel: String
        get() = if (sectionStart == sectionEnd) "第${sectionStart}节" else "第${sectionStart}-${sectionEnd}节"
}

data class TimetableSnapshot(
    val semesterId: String = "",
    val termStart: LocalDate? = null,
    val currentWeek: Int = 1,
    val maxWeek: Int = 20,
    val courses: List<CourseSlot> = emptyList(),
    val syncedAt: Long = 0L
)

data class EmptyRoom(
    val name: String,
    val building: String,
    val capacity: Int?,
    val freeSlots: List<Int>
) {
    val freeSpansDisplay: String
        get() {
            if (freeSlots.isEmpty()) return ""
            val sorted = freeSlots.distinct().sorted()
            val spans = mutableListOf<String>()
            var s = sorted[0]
            var p = sorted[0]
            for (i in 1 until sorted.size) {
                val cur = sorted[i]
                if (cur == p + 1) {
                    p = cur
                } else {
                    spans += if (s == p) "${s}节" else "$s-${p}节"
                    s = cur
                    p = cur
                }
            }
            spans += if (s == p) "${s}节" else "$s-${p}节"
            return spans.joinToString(" / ")
        }
}

data class FreeGap(
    val label: String,
    val slots: List<Int>
)

data class UcloudTodo(
    val activityId: String,
    val title: String,
    val siteId: String = "",
    val siteName: String = "",
    val endTime: String = "",
    val beginTime: String = "",
    val type: Int = 3, // 2=survey, 3=homework, 4=quiz
    val status: Int = 0,
    val isSubmitted: Boolean = false,
    val submitTime: String = "",
    val score: String = ""
)

data class UcloudCourse(
    val siteId: String,
    val siteName: String,
    val teacherName: String = "",
    val termId: String = ""
)

data class UcloudAttachment(
    val resourceId: String,
    val name: String,
    val ext: String = "",
    val sizeUnit: String = ""
)

data class PendingUploadFile(
    val uriString: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class UcloudAssignmentDetail(
    val assignmentId: String,
    val title: String,
    val contentText: String,
    val beginTime: String,
    val endTime: String,
    val attachments: List<UcloudAttachment>,
    val isSubmitted: Boolean,
    val submittedContent: String,
    val submittedAttachments: List<UcloudAttachment>,
    val score: String,
    val teacherComment: String,
    val submitTime: String = ""
)

data class SubTask(
    val id: String,
    val title: String,
    val done: Boolean = false
)

data class LocalTodo(
    val id: String,
    val title: String,
    val note: String = "",
    val dueDate: String = "", // yyyy-MM-dd or empty
    val dueTime: String = "", // HH:mm or empty
    val priority: Int = 1, // 0=low, 1=normal, 2=high
    val category: String = "个人",
    val repeatRule: RepeatRule = RepeatRule.SINGLE,
    val repeatParam: String = "", // e.g. "1,3,5" for WEEKLY_DAYS, "1,15" for MONTHLY_DAYS, "3" for EVERY_N_DAYS
    val subtasks: List<SubTask> = emptyList(),
    val completedDates: Set<String> = emptySet(),
    val isDone: Boolean = false,
    val reminderEnabled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class LocalEvent(
    val id: String,
    val title: String,
    val date: String, // yyyy-MM-dd
    val startTime: String = "09:00",
    val endTime: String = "10:00",
    val location: String = "",
    val note: String = "",
    val colorIndex: Int = 0,
    val reminderEnabled: Boolean = false
)

data class SignInLog(
    val id: String,
    val timestamp: Long,
    val qrRaw: String,
    val courseHint: String,
    val success: Boolean,
    val message: String
)

data class JwglCredentials(
    val username: String = "",
    val password: String = "",
    val token: String = "",
    val tokenExpiresAt: Long = 0L
)

data class UcloudSession(
    val username: String = "",
    val password: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val userInfoId: String = "",
    val roleId: String = "",
    val identity: String = "",
    val tokenAt: Long = 0L
)

data class DormBuilding(
    val id: String,
    val name: String,
    val areaId: Int, // 1 = 西土城, 2 = 沙河
    val defaultFloors: List<String>,
    val displayLabel: String = ""
) {
    val shortLabel: String
        get() = displayLabel.ifBlank { name.removePrefix("沙河校区").trim() }
}

data class ElectricityInfo(
    val surplus: Double,
    val price: Double,
    val totalConsumedKwh: Double?,
    val time: String,
    val building: String,
    val floor: String,
    val room: String,
    val meterNumber: String,
    val meterStatus: String = "",
    val preUseDay: String = ""
) {
    val remainingKwh: Double
        get() = if (price <= 0.0) 0.0 else surplus / price

    val isLowBalance: Boolean
        get() = surplus < 10.0
}

data class CourseScore(
    val scoreId: String,
    val courseName: String,
    val courseCode: String = "",
    val credit: Double? = null,
    val attributes: String = "", // 必修 / 选修
    val courseNature: String = "",
    val examNature: String = "",
    val scoreText: String = "",
    val scoreFlag: String = "",
    val semester: String = ""
)

data class ScoreReport(
    val studentId: String = "",
    val averageScore: Double? = null,
    val courses: List<CourseScore> = emptyList(),
    val syncedAt: Long = 0L
)

data class ExamItem(
    val id: String,
    val courseName: String,
    val examTime: String = "",
    val location: String = "",
    val seatNo: String = "",
    val classCohort: String = "",
    val examType: String = ""
)
