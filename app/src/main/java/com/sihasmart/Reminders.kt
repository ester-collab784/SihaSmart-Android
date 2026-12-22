package com.sihasmart

import android.app.*
import android.content.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.*

private fun pending(c: Context, id: Int, i: Intent = Intent(c, ReminderReceiver::class.java)) =
    PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

fun cancel(c: Context, id: Int) = c.getSystemService(AlarmManager::class.java).cancel(pending(c, id))

private fun schedule(c: Context, id: Int, time: String, title: String, kind: String, on: Boolean) {
    cancel(c, id)
    val t = runCatching { LocalTime.parse(time.trim()) }.getOrNull() ?: return
    if (!on) return
    var at = LocalDate.now().atTime(t)
    if (!at.isAfter(LocalDateTime.now())) at = at.plusDays(1)
    val i = Intent(c, ReminderReceiver::class.java).putExtra("id", id).putExtra("title", title).putExtra("kind", kind).putExtra("time", time)
    c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
        at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pending(c, id, i))
}

suspend fun syncReminders(c: Context) {
    val s = c.settings().first()
    fun on(k: String) = s[k] == "true"
    Db.get(c).dao().meds().first().forEach {
        schedule(c, 1000 + it.id, it.time, "Take ${it.name} (${it.dose})", "med", on("medOn"))
    }
    (1..12).forEach { cancel(c, 100 + it) }
    s["waterTimes"]!!.split(",").take(12).forEachIndexed { n, t ->
        schedule(c, 101 + n, t, "Time to drink water", "water", on("waterOn"))
    }
    listOf("breakfast", "lunch", "dinner").forEachIndexed { n, m ->
        schedule(c, 201 + n, s[m]!!, "Time for $m", "meal", on("mealOn"))
    }
    schedule(c, 301, "09:00", "Your period is expected soon (estimate)", "period", on("periodOn"))
    schedule(c, 401, s["activityTime"]!!, "Keep moving towards your step goal", "activity", on("activityOn"))
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val records = Db.get(c).dao().records().first()
            val today = LocalDate.now().toEpochDay()
            val show = when (i.getStringExtra("kind")) {
                "period" -> nextPeriod(records.filter { it.type == "PERIOD" })?.let { it.toEpochDay() - today in 0..2 } == true
                "activity" -> (records.find { it.type == "STEPS" && it.date == today }?.amount ?: 0) <
                    (c.settings().first()["stepGoal"]?.toLongOrNull() ?: 8000)
                else -> true
            }
            if (show) {
                val nm = c.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel("siha", "Reminders", NotificationManager.IMPORTANCE_HIGH))
                nm.notify(i.getIntExtra("id", 0), Notification.Builder(c, "siha")
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("SihaSmart").setContentText(i.getStringExtra("title"))
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).build())
            }
            delay(1000)
            schedule(c, i.getIntExtra("id", 0), i.getStringExtra("time")!!,
                i.getStringExtra("title")!!, i.getStringExtra("kind")!!, true)
            result.finish()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch { syncReminders(c); result.finish() }
    }
}
