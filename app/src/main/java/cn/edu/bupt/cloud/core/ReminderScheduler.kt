package cn.edu.bupt.cloud.core

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import cn.edu.bupt.cloud.MainActivity
import cn.edu.bupt.cloud.R
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object ReminderScheduler {
    const val CHANNEL_ID = "bupt_cloud_local_reminders"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_BODY = "body"
    private const val EXTRA_NOTIF_ID = "notif_id"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "本地日程与待办提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "离线本地定时提醒，不依赖任何云端推送服务"
            }
            nm.createNotificationChannel(ch)
        }
    }

    fun scheduleTodo(context: Context, todo: LocalTodo) {
        val code = todo.id.hashCode()
        if (!todo.reminderEnabled || todo.isDone || todo.dueDate.isBlank() || todo.dueTime.isBlank()) {
            cancel(context, code)
            return
        }
        val triggerMs = parseTriggerMs(todo.dueDate, todo.dueTime) ?: return
        if (triggerMs <= System.currentTimeMillis()) return
        scheduleAlarm(context, code, triggerMs, "待办提醒 · ${todo.category}", todo.title)
    }

    fun scheduleEvent(context: Context, event: LocalEvent) {
        val code = event.id.hashCode()
        if (!event.reminderEnabled || event.date.isBlank() || event.startTime.isBlank()) {
            cancel(context, code)
            return
        }
        val triggerMs = parseTriggerMs(event.date, event.startTime) ?: return
        if (triggerMs <= System.currentTimeMillis()) return
        val body = if (event.location.isNotBlank()) "${event.title}（${event.location}）" else event.title
        scheduleAlarm(context, code, triggerMs, "日程提醒 · ${event.startTime}", body)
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
        body: String
    ) {
        ensureChannel(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
            putExtra(EXTRA_NOTIF_ID, requestCode)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else true
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    private fun parseTriggerMs(dateStr: String, timeStr: String): Long? {
        return try {
            val d = LocalDate.parse(dateStr.trim())
            val t = LocalTime.parse(timeStr.trim())
            LocalDateTime.of(d, t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (_: Throwable) {
            null
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.ensureChannel(context)
        val title = intent.getStringExtra("title") ?: "日程提醒"
        val body = intent.getStringExtra("body") ?: ""
        val id = intent.getIntExtra("notif_id", (System.currentTimeMillis() % 100000).toInt())

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            id,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = android.app.Notification.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bupt)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(contentPi)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, builder.build())
    }
}
