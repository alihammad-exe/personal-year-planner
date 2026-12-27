package com.agon.app.reminders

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
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.agon.app.MainActivity
import com.agon.app.PlannerApp
import com.agon.app.R
import com.agon.app.data.Prefs
import com.agon.app.domain.Bundle
import com.agon.app.domain.Task
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

data class Note(val id: Int, val title: String, val text: String)

/** Pure text for the daily summary. */
object ReminderContent {
    fun daily(bundles: List<Bundle>, today: LocalDate, p: Prefs): List<Note> {
        val live = bundles.filter { it.workspace.archivedAt == null }.map { it.live() }
        val tasks = live.flatMap { it.tasks }.filter { !it.done }
        val due = tasks.filter { it.day == today }
        val out = mutableListOf<Note>()
        if (p.remindTasks && due.isNotEmpty()) out += Note(1, count(due.size, "task") + " today", names(due.map { it.title }))
        if (p.remindDeadlines) {
            val range = today..today.plusDays(p.deadlineLead.toLong())
            val names = tasks.filter { t -> t.deadline?.let { it in range } == true && t.day != today }.map { it.title } +
                live.flatMap { it.milestones }.filter { m -> !m.isDone && m.due?.let { it in range } == true }.map { it.title } +
                live.flatMap { it.goals }.filter { g -> !g.isDone && (g.deadline ?: g.endDate)?.let { it in range } == true }.map { it.title }
            if (names.isNotEmpty()) out += Note(2, count(names.size, "deadline") + " coming up", names(names))
        }
        if (p.remindOverdue) {
            val names = tasks.filter { it.isOverdue(today) }.map { it.title } +
                live.flatMap { it.milestones }.filter { m -> !m.isDone && m.due?.isBefore(today) == true }.map { it.title }
            if (names.isNotEmpty()) out += Note(3, count(names.size, "overdue item"), names(names))
        }
        if (p.remindPlanning && due.isEmpty()) out += Note(4, "Plan your day", "Nothing is scheduled today. Pick one thing to move forward.")
        return out
    }

    private fun count(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"
    private fun names(all: List<String>) = all.take(4).joinToString(", ") + if (all.size > 4) " and ${all.size - 4} more" else ""

    fun nextTimed(tasks: List<Task>, now: LocalDateTime): Pair<Task, LocalDateTime>? = tasks
        .filter { !it.done && it.archivedAt == null && it.date != null && it.time != null }
        .map { it to it.date!!.atTime(it.time) }.filter { it.second > now }.minByOrNull { it.second }
}

object Reminders {
    const val CHANNEL = "planner"
    private const val DAILY = "daily-reminder"
    private const val TIMED = "task-reminder"
    private const val SYNC = "markdown-sync"
    private const val RETRY = "markdown-retry"

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Planner reminders", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun scheduleDaily(context: Context, p: Prefs, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        val wm = WorkManager.getInstance(context)
        if (!p.reminders) { wm.cancelUniqueWork(DAILY); wm.cancelUniqueWork(TIMED); return }
        val now = LocalDateTime.now()
        val at = LocalDate.now().atTime(LocalTime.ofSecondOfDay(p.reminderMinute * 60L)).let { if (it > now) it else it.plusDays(1) }
        wm.enqueueUniqueWork(DAILY, policy, OneTimeWorkRequestBuilder<DailyWorker>().setInitialDelay(Duration.between(now, at).toMillis(), TimeUnit.MILLISECONDS).build())
    }

    /** One pending reminder at a time, for the next task with a start time. */
    fun scheduleTimed(context: Context, p: Prefs, tasks: List<Task>, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        val wm = WorkManager.getInstance(context)
        val now = LocalDateTime.now()
        val next = if (p.reminders && p.remindTasks) ReminderContent.nextTimed(tasks, now) else null
        if (next == null) { wm.cancelUniqueWork(TIMED); return }
        val delay = ChronoUnit.MILLIS.between(now, next.second.minusMinutes(10)).coerceAtLeast(0)
        // Already inside the ten-minute window: the pending reminder has fired or is firing.
        val target = if (delay == 0L) ReminderContent.nextTimed(tasks, next.second) ?: return else next
        wm.enqueueUniqueWork(
            TIMED, policy,
            OneTimeWorkRequestBuilder<TimedWorker>().setInputData(workDataOf("at" to target.second.toString()))
                .setInitialDelay(ChronoUnit.MILLIS.between(now, target.second.minusMinutes(10)).coerceAtLeast(0), TimeUnit.MILLISECONDS).build(),
        )
    }

    fun scheduleSync(context: Context) = WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        SYNC, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SyncWorker>(12, TimeUnit.HOURS).build(),
    )

    fun retrySync(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork(
        RETRY, ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(30, TimeUnit.SECONDS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build(),
    )

    fun show(context: Context, note: Note) {
        if (!allowed(context)) return
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notify).setContentTitle(note.title).setContentText(note.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(note.text)).setContentIntent(open).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(context).notify(note.id, n) } catch (_: SecurityException) { /* permission withdrawn meanwhile */ }
    }
}

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as PlannerApp).container
        app.settings.prefs.value.let { p ->
            if (p.reminders) {
                val dao = app.db.dao()
                ReminderContent.daily(dao.workspaces().mapNotNull { dao.bundle(it.id) }, LocalDate.now(), p).forEach { Reminders.show(applicationContext, it) }
            }
            // Appending lets this run finish before the next one is queued.
            Reminders.scheduleDaily(applicationContext, p, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }
}

class TimedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as PlannerApp).container
        val at = inputData.getString("at")?.let(LocalDateTime::parse) ?: return Result.success()
        val dao = app.db.dao()
        val tasks = dao.workspaces().filter { it.archivedAt == null }.flatMap { dao.tasks(it.id) }.filter { it.archivedAt == null }
        tasks.filter { !it.done && it.date == at.toLocalDate() && it.time == at.toLocalTime() }.forEachIndexed { i, t ->
            Reminders.show(applicationContext, Note(100 + i, t.title, "Starts at ${at.toLocalTime()}"))
        }
        Reminders.scheduleTimed(applicationContext, app.settings.prefs.value, tasks, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

/** Safety net: finishes interrupted writes and picks up edits in the linked folder. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as PlannerApp).container
        app.ready.await()
        app.sync.syncNow()
        return if (app.sync.status.value.errors.isEmpty() || runAttemptCount >= 5) Result.success() else Result.retry()
    }
}
