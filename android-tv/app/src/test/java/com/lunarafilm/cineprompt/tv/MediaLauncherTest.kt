package com.lunarafilm.cineprompt.tv

import com.lunarafilm.cineprompt.tv.launch.MediaLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLauncherTest {

    @Test
    fun stremioMovieUriUsesImdbId() {
        assertTrue(MediaLauncher.isValidImdbId("tt0123948"))
        assertFalse(MediaLauncher.isValidImdbId("not-an-id"))
        assertEquals("stremio:///detail/movie/tt0123948", MediaLauncher.stremioMovieUri("tt0123948"))
        assertEquals(
            "https://web.stremio.com/#/detail/movie/tt0123948/tt0123948",
            MediaLauncher.stremioWebUri("tt0123948"),
        )
    }

    @Test
    fun plexDirectLibraryUriEncodesMetadataPathOnce() {
        val uri = MediaLauncher.plexDirectLibraryUri("server123", "45678")
        assertEquals(
            "plex://libraries/server123/unmatched/%2Flibrary%2Fmetadata%2F45678",
            uri,
        )
        val legacy = MediaLauncher.plexLegacyPreplayUri("server123", "45678")
        assertEquals(
            "plex://preplay/?metadataKey=%2Flibrary%2Fmetadata%2F45678&server=server123",
            legacy,
        )
    }
}
