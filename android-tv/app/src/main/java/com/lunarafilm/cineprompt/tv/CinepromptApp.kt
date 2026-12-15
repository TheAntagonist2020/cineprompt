package com.lunarafilm.cineprompt.tv

import android.app.Application
import com.lunarafilm.cineprompt.tv.data.CinepromptApi
import com.lunarafilm.cineprompt.tv.data.CinepromptRepository
import com.lunarafilm.cineprompt.tv.data.PlexClient
import com.lunarafilm.cineprompt.tv.data.SecretStore
import com.lunarafilm.cineprompt.tv.tv.ChannelPublisher
import com.lunarafilm.cineprompt.tv.tv.PromptScheduler

class CinepromptApp : Application() {

    lateinit var secrets: SecretStore
        private set

    lateinit var api: CinepromptApi
        private set

    lateinit var plex: PlexClient
        private set

    lateinit var channelPublisher: ChannelPublisher
        private set

    lateinit var repository: CinepromptRepository
        private set

    override fun onCreate() {
        super.onCreate()
        secrets = SecretStore(this)
        api = CinepromptApi(this, secrets)
        plex = PlexClient(secrets)
        channelPublisher = ChannelPublisher(this, secrets)
        repository = CinepromptRepository(
            secrets = secrets,
            api = api,
            plex = plex,
            onStateChanged = {
                channelPublisher.publish(repository.core.value, repository.stateMap.value)
            },
        )

        PromptScheduler.ensureNotificationChannel(this)
        PromptScheduler.schedulePeriodicSync(this)
        PromptScheduler.scheduleNextEveningPrompt(this)
    }
}
