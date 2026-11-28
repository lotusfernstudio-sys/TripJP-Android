package com.lotusfern.tripjp.trip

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
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lotusfern.tripjp.MainActivity
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.data.AppDatabase
import com.lotusfern.tripjp.data.todayInJapan
import java.util.concurrent.TimeUnit

/**
 * Daily check (WorkManager survives reboots): the day before departure and on departure day, remind the user of the
 * departure checklist. One place decides; nothing is scheduled per trip.
 */
class TripReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val today = todayInJapan().toEpochDay()
        val prefs = ctx.getSharedPreferences("trip", Context.MODE_PRIVATE)
        AppDatabase.get(ctx).cardDao().activeTrips().filter { it.remindersOn }.forEach { trip ->
            val text = when (trip.departEpochDay - today) {
                1L -> R.string.trip_remind_tomorrow
                0L -> R.string.trip_remind_today
                else -> return@forEach
            }
            val key = "notified_${trip.id}_$today"
            if (prefs.getBoolean(key, false)) return@forEach
            if (TripReminders.notify(ctx, trip.id, trip.name, ctx.getString(text))) prefs.edit().putBoolean(key, true).apply()
        }
        return Result.success()
    }
}

object TripReminders {
    private const val CHANNEL = "trip_reminders"
    const val EXTRA_TRIP = "open_trip"

    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "trip-reminders", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<TripReminderWorker>(6, TimeUnit.HOURS).build()
        )
    }

    fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @android.annotation.SuppressLint("MissingPermission") // checked by canNotify() above
    fun notify(context: Context, tripId: Long, title: String, text: String): Boolean {
        if (!canNotify(context)) return false
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.trip_reminder_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, tripId.toInt(),
            Intent(context, MainActivity::class.java).putExtra(EXTRA_TRIP, tripId).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_trip)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(tripId.toInt(), n) }
        return true
    }
}
