package com.lunarafilm.cineprompt.tv.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lunarafilm.cineprompt.tv.CinepromptApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Re-publishes the Shield Home Screen channel and re-arms the daily evening check-in
 * whenever the NVIDIA Shield Pro boots or Android TV requests initial channel programs.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.media.tv.action.INITIALIZE_PROGRAMS"
        ) {
            PromptScheduler.schedulePeriodicSync(context)
            PromptScheduler.scheduleNextEveningPrompt(context)
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val app = context.applicationContext as CinepromptApp
                    app.repository.ensureLoaded()
                    app.channelPublisher.publish(app.repository.core.value, app.repository.stateMap.value)
                }
                pending.finish()
            }
        }
    }
}
