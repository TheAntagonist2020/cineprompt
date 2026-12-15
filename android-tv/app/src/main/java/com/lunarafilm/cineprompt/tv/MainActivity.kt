package com.lunarafilm.cineprompt.tv

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lunarafilm.cineprompt.tv.ui.CinepromptTvRoot
import com.lunarafilm.cineprompt.tv.ui.theme.CinepromptTvTheme

class MainActivity : ComponentActivity() {

    private var deepLinkTmdbId by mutableStateOf<Int?>(null)
    private var deepLinkDirectPlay by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parseIntent(intent)

        val app = applicationContext as CinepromptApp
        setContent {
            CinepromptTvTheme {
                CinepromptTvRoot(
                    app = app,
                    deepLinkTmdbId = deepLinkTmdbId,
                    deepLinkDirectPlay = deepLinkDirectPlay,
                    onConsumeDeepLink = {
                        deepLinkTmdbId = null
                        deepLinkDirectPlay = false
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "cineprompt" && data.host == "film") {
            val id = data.pathSegments.firstOrNull()?.toIntOrNull()
            if (id != null && id > 0) {
                deepLinkTmdbId = id
                deepLinkDirectPlay = data.getQueryParameter("direct") == "1"
            }
        }
    }
}
