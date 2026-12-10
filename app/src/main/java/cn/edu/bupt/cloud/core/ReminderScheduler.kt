package cn.edu.bupt.cloud.core

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import cn.edu.bupt.cloud.MainActivity
import cn.edu.bupt.cloud.R
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.RepeatRule
import cn.edu.bupt.cloud.domain.TodoRecurrence
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object ReminderScheduler {
    const val CHANNEL_ID = "bupt_cloud_local_reminders"
    internal const val EXTRA_TITLE = "title"
    internal const val EXTRA_BODY = "body"
    internal const val EXTRA_NOTIF_ID = "notif_id"
    internal const val EXTRA_TODO_ID = "todo_id"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "本地日程与待办提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "离线本地定时提醒，不依赖任何云端推送服务"
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            openAppDetailsSettings(context)
        }
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
        openAppDetailsSettings(context)
    }

    private fun openAppDetailsSettings(context: Context) {
        try {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        } catch (_: Throwable) {
        }
    }

    fun sendTestNotification(context: Context): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureChannel(context)
        val id = 900001
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            id,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bupt)
            .setContentTitle("邮云本地通知测试")
            .setContentText("通知通道正常，到点后即使未打开应用也会推送提醒")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(id, notif)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun scheduleTodo(
        context: Context,
        todo: LocalTodo,
        after: LocalDateTime = LocalDateTime.now()
    ) {
        val code = todo.id.hashCode()
        val nextTrigger = TodoRecurrence.nextTriggerDateTime(todo, after)
        if (nextTrigger == null) {
            cancel(context, code)
            return
        }
        val triggerMs = nextTrigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val title = if (todo.category.isNotBlank()) "待办提醒（${todo.category}）" else "待办提醒"
        val chainId = if (todo.repeatRule != RepeatRule.SINGLE) todo.id else ""
        scheduleAlarm(context, code, triggerMs, title, todo.title, todoIdForRepeat = chainId)
    }

    fun scheduleEvent(context: Context, event: LocalEvent) {
        val code = event.id.hashCode()
        if (!event.reminderEnabled || event.date.isBlank() || event.startTime.isBlank()) {
            cancel(context, code)
            return
        }
        val triggerMs = parseTriggerMs(event.date, event.startTime) ?: return
        if (triggerMs <= System.currentTimeMillis()) {
            cancel(context, code)
            return
        }
        val body = if (event.location.isNotBlank()) "${event.title}（${event.location}）" else event.title
        scheduleAlarm(context, code, triggerMs, "日程提醒（${event.startTime}）", body, todoIdForRepeat = "")
    }

    fun rescheduleAll(context: Context) {
        try {
            val db = LocalDatabase(context.applicationContext)
            val now = LocalDateTime.now()
            db.loadLocalTodos().forEach { todo ->
                if (todo.reminderEnabled) scheduleTodo(context, todo, now)
            }
            db.loadLocalEvents().forEach { event ->
                if (event.reminderEnabled) scheduleEvent(context, event)
            }
        } catch (_: Throwable) {
        }
    }

    fun cancel(context: Context, requestCode: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
    }

    private fun scheduleAlarm(
        context: Context,
        requestCode: Int,
        triggerAtMs: Long,
        title: String,
        body: String,
        todoIdForRepeat: String
    ) {
        ensureChannel(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
            putExtra(EXTRA_NOTIF_ID, requestCode)
            if (todoIdForRepeat.isNotEmpty()) putExtra(EXTRA_TODO_ID, todoIdForRepeat)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (canScheduleExactAlarms(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    private fun parseTriggerMs(dateStr: String, timeStr: String): Long? {
        return try {
            val d = LocalDate.parse(dateStr.trim())
            val t = LocalTime.parse(timeStr.trim(), DateTimeFormatter.ofPattern("H:mm"))
            LocalDateTime.of(d, t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (_: Throwable) {
            null
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.ensureChannel(context)
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "日程提醒"
        val body = intent.getStringExtra(ReminderScheduler.EXTRA_BODY) ?: ""
        val id = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIF_ID, (System.currentTimeMillis() % 100000).toInt())
        val repeatTodoId = intent.getStringExtra(ReminderScheduler.EXTRA_TODO_ID).orEmpty()

        if (ReminderScheduler.hasNotificationPermission(context)) {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPi = PendingIntent.getActivity(
                context,
                id,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = Notification.Builder(context, ReminderScheduler.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bupt)
                .setContentTitle(title)
                .setContentText(body)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .build()

            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(id, notif)
            } catch (_: SecurityException) {
            }
        }

        // Automatically chain-schedule the next occurrence for repeating todos even when app is closed
        if (repeatTodoId.isNotEmpty()) {
            val pendingResult = goAsync()
            val appCtx = context.applicationContext
            Thread {
                try {
                    val todo = LocalDatabase(appCtx).loadLocalTodos().firstOrNull { it.id == repeatTodoId }
                    if (todo != null && todo.reminderEnabled) {
                        ReminderScheduler.scheduleTodo(
                            appCtx,
                            todo,
                            after = LocalDateTime.now().plusSeconds(5)
                        )
                    }
                } catch (_: Throwable) {
                } finally {
                    pendingResult.finish()
                }
            }.start()
        }
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val allowed = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
        if (action !in allowed) return

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        Thread {
            try {
                ReminderScheduler.rescheduleAll(appCtx)
            } finally {
                pendingResult.finish()
            }
        }.start()
    }
}
