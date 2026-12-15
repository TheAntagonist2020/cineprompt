package com.lunarafilm.cineprompt.tv.tv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lunarafilm.cineprompt.tv.CinepromptApp
import com.lunarafilm.cineprompt.tv.MainActivity
import com.lunarafilm.cineprompt.tv.R
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.launch.MediaLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object PromptScheduler {
    const val NOTIF_CHANNEL_ID = "cineprompt_evening_prompt"
    private const val PERIODIC_SYNC_WORK = "cineprompt_periodic_sync"
    private const val EVENING_PROMPT_WORK = "cineprompt_evening_prompt"

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIF_CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun schedulePeriodicSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<CatalogSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_SYNC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    fun scheduleNextEveningPrompt(context: Context) {
        val app = context.applicationContext as CinepromptApp
        val secrets = app.secrets
        val wm = WorkManager.getInstance(context)
        if (!secrets.eveningReminderEnabled) {
            wm.cancelUniqueWork(EVENING_PROMPT_WORK)
            return
        }

        val now = LocalDateTime.now()
        var next = LocalDateTime.of(
            LocalDate.now(),
            LocalTime.of(secrets.eveningReminderHour, secrets.eveningReminderMinute),
        )
        if (!next.isAfter(now)) {
            next = next.plusDays(1)
        }
        val delayMinutes = Duration.between(now, next).toMinutes().coerceAtLeast(1L)

        val req = OneTimeWorkRequestBuilder<EveningPromptWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniqueWork(EVENING_PROMPT_WORK, ExistingWorkPolicy.REPLACE, req)
    }

    suspend fun postEveningNotification(context: Context, force: Boolean = false): Boolean {
        ensureNotificationChannel(context)
        val app = context.applicationContext as CinepromptApp
        app.repository.ensureLoaded()
        val core = app.repository.core.value
        val state = app.repository.stateMap.value
        val today = LocalDate.now()
        val todayStr = FilmEngine.todayIso(today)
        val accountability = FilmEngine.computeAccountability(core, state, today)

        if (!force && accountability.loggedToday) return false
        if (!force && app.secrets.lastReminderDate == todayStr) return false

        val selection = FilmEngine.selectTonight(core, state, today)
        val film = selection.tonight ?: return false

        val openAppIntent = PendingIntent.getActivity(
            context,
            1001,
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("cineprompt://film/${film.tmdbId}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stremioActionIntent = PendingIntent.getBroadcast(
            context,
            1002,
            Intent(context, PromptActionReceiver::class.java).apply {
                action = PromptActionReceiver.ACTION_PLAY_STREMIO
                putExtra(PromptActionReceiver.EXTRA_TMDB_ID, film.tmdbId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val posterBitmap = film.posterUrl("w342")?.let { loadBitmap(it) }
        val subtitle = buildString {
            append("Tonight: ${film.title}")
            if (film.year.isNotBlank()) append(" (${film.year})")
            film.formattedRuntime()?.let { append(" · $it") }
            film.reasons.firstOrNull()?.let { append(" — $it") }
        }

        val notif = NotificationCompat.Builder(context, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_reel)
            .setContentTitle(accountability.headline)
            .setContentText(subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(subtitle))
            .setLargeIcon(posterBitmap)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Play in Stremio", stremioActionIntent)
            .addAction(0, "Open Cineprompt", openAppIntent)
            .build()

        val posted = runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID, notif)
            true
        }.getOrDefault(false)

        if (posted && !force) {
            app.secrets.lastReminderDate = todayStr
        }
        return posted
    }

    private suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            URL(url).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    private const val NOTIF_ID = 7301
}

class CatalogSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CinepromptApp
        app.repository.syncAll(forceCore = false)
        app.channelPublisher.publish(app.repository.core.value, app.repository.stateMap.value)
        return Result.success()
    }
}

class EveningPromptWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CinepromptApp
        app.repository.syncAll(forceCore = false)
        app.channelPublisher.publish(app.repository.core.value, app.repository.stateMap.value)
        PromptScheduler.postEveningNotification(applicationContext, force = false)
        // Schedule tomorrow's evening prompt automatically
        PromptScheduler.scheduleNextEveningPrompt(applicationContext)
        return Result.success()
    }
}

class PromptActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_PLAY_STREMIO) return
        val tmdbId = intent.getIntExtra(EXTRA_TMDB_ID, -1)
        val app = context.applicationContext as CinepromptApp
        val film: QueueFilm? = FilmEngine.buildFilmIndex(app.repository.core.value)[tmdbId]
            ?: FilmEngine.selectTonight(app.repository.core.value, app.repository.stateMap.value).tonight
        if (film != null) {
            MediaLauncher.launchInStremio(context, film)
        }
    }

    companion object {
        const val ACTION_PLAY_STREMIO = "com.lunarafilm.cineprompt.tv.ACTION_PLAY_STREMIO"
        const val EXTRA_TMDB_ID = "tmdb_id"
    }
}
