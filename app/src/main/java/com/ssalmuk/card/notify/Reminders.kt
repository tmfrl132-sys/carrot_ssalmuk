package com.ssalmuk.card.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ssalmuk.card.R
import com.ssalmuk.card.data.Repository
import com.ssalmuk.card.domain.Schedule
import com.ssalmuk.card.ui.MainActivity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Reminders {
    private const val CHANNEL = "deadlines"
    private const val DAILY = "daily-check"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "카드 이벤트 일정", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "실적 마감, 지급 확인, 해지 가능일, 연회비 청구 알림"
        })
    }

    /** 매일 설정한 시각 즈음 한 번 확인. 앱을 열 때도 한 번 확인. */
    fun schedule(ctx: Context, hour: Int) {
        val now = LocalDateTime.now()
        var first = now.toLocalDate().atTime(hour, 0)
        if (!first.isAfter(now)) first = first.plusDays(1)
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, first).toMinutes(), TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun checkNow(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork("check-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ReminderWorker>().build())
    }

    fun post(ctx: Context, today: LocalDate = LocalDate.now()): Int {
        val repo = Repository.get(ctx)
        val due = Schedule.dueNotifications(repo.data.value, today)
        if (due.isEmpty()) return 0
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return 0
        ensureChannel(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        due.forEach { item ->
            val open = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                item.eventId?.let { putExtra(MainActivity.EXTRA_EVENT_ID, it) }
            }
            val pi = PendingIntent.getActivity(ctx, item.notifyKey.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(item.title)
                .setContentText(item.detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(item.detail))
                .setPriority(if (item.urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try { nm.notify(item.notifyKey.hashCode(), n) } catch (_: SecurityException) { return 0 }
        }
        repo.markNotified(due.mapNotNull { it.notifyKey })
        return due.size
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Reminders.post(applicationContext)
        return Result.success()
    }
}
