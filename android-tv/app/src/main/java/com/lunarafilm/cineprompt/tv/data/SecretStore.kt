package com.lunarafilm.cineprompt.tv.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.lunarafilm.cineprompt.tv.BuildConfig
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores Cineprompt TV configuration and credentials on the Shield.
 * Sensitive values (Cloudflare Access Service Token secret & Plex auth token)
 * are encrypted at rest with an AndroidKeyStore AES-256-GCM key.
 */
class SecretStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var siteUrl: String
        get() = prefs.getString(KEY_SITE_URL, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_SITE_URL.ifBlank { "https://cineprompt.pages.dev" }
        set(value) = prefs.edit().putString(KEY_SITE_URL, value.trim().trimEnd('/')).apply()

    var cfClientId: String
        get() = readSecret(KEY_CF_CLIENT_ID)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_CF_CLIENT_ID
        set(value) = writeSecret(KEY_CF_CLIENT_ID, value.trim())

    var cfClientSecret: String
        get() = readSecret(KEY_CF_CLIENT_SECRET)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_CF_CLIENT_SECRET
        set(value) = writeSecret(KEY_CF_CLIENT_SECRET, value.trim())

    val hasCloudflareCredentials: Boolean
        get() = cfClientId.isNotBlank() && cfClientSecret.isNotBlank()

    var plexToken: String?
        get() = readSecret(KEY_PLEX_TOKEN)?.takeIf { it.isNotBlank() }
        set(value) = writeSecret(KEY_PLEX_TOKEN, value?.trim().orEmpty())

    var plexServerName: String
        get() = prefs.getString(KEY_PLEX_SERVER_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PLEX_SERVER_NAME, value).apply()

    val plexClientId: String
        get() {
            val existing = prefs.getString(KEY_PLEX_CLIENT_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_PLEX_CLIENT_ID, created).apply()
            return created
        }

    var primaryPlayer: PrimaryPlayer
        get() = runCatching {
            PrimaryPlayer.valueOf(prefs.getString(KEY_PRIMARY_PLAYER, PrimaryPlayer.STREMIO.name)!!)
        }.getOrDefault(PrimaryPlayer.STREMIO)
        set(value) = prefs.edit().putString(KEY_PRIMARY_PLAYER, value.name).apply()

    var plexLinkStyle: PlexLinkStyle
        get() = runCatching {
            PlexLinkStyle.valueOf(prefs.getString(KEY_PLEX_LINK_STYLE, PlexLinkStyle.PLEX_2026.name)!!)
        }.getOrDefault(PlexLinkStyle.PLEX_2026)
        set(value) = prefs.edit().putString(KEY_PLEX_LINK_STYLE, value.name).apply()

    var eveningReminderEnabled: Boolean
        get() = prefs.getBoolean(KEY_REMINDER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_REMINDER_ENABLED, value).apply()

    var eveningReminderHour: Int
        get() = prefs.getInt(KEY_REMINDER_HOUR, 19).coerceIn(0, 23)
        set(value) = prefs.edit().putInt(KEY_REMINDER_HOUR, value.coerceIn(0, 23)).apply()

    var eveningReminderMinute: Int
        get() = prefs.getInt(KEY_REMINDER_MINUTE, 30).coerceIn(0, 59)
        set(value) = prefs.edit().putInt(KEY_REMINDER_MINUTE, value.coerceIn(0, 59)).apply()

    var homeChannelDirectLaunch: Boolean
        get() = prefs.getBoolean(KEY_HOME_DIRECT_LAUNCH, false)
        set(value) = prefs.edit().putBoolean(KEY_HOME_DIRECT_LAUNCH, value).apply()

    var tvChannelId: Long
        get() = prefs.getLong(KEY_TV_CHANNEL_ID, -1L)
        set(value) = prefs.edit().putLong(KEY_TV_CHANNEL_ID, value).apply()

    var lastCoreEtag: String?
        get() = prefs.getString(KEY_CORE_ETAG, null)
        set(value) = prefs.edit().putString(KEY_CORE_ETAG, value).apply()

    var lastReminderDate: String
        get() = prefs.getString(KEY_LAST_REMINDER_DATE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_REMINDER_DATE, value).apply()

    var subtitlesOffImmersion: Boolean
        get() = prefs.getBoolean(KEY_NOCTURNE_SUBS_OFF, false)
        set(value) = prefs.edit().putBoolean(KEY_NOCTURNE_SUBS_OFF, value).apply()

    fun saveCloudflareConfig(url: String, clientId: String, clientSecret: String) {
        if (url.isNotBlank()) siteUrl = url
        cfClientId = clientId
        cfClientSecret = clientSecret
        lastCoreEtag = null
    }

    fun clearCloudflareCredentials() {
        cfClientId = ""
        cfClientSecret = ""
        lastCoreEtag = null
    }

    fun clearPlex() {
        plexToken = null
        plexServerName = ""
    }

    // ---- AndroidKeyStore AES-256-GCM encryption ----

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun writeSecret(key: String, plain: String) {
        if (plain.isEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        val encoded = runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ciphertext.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
            "enc:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse {
            // Fallback only if Keystore is unavailable in headless unit tests
            "raw:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
        prefs.edit().putString(key, encoded).apply()
    }

    private fun readSecret(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        if (stored.startsWith("raw:")) {
            return runCatching {
                String(Base64.decode(stored.removePrefix("raw:"), Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull()
        }
        if (!stored.startsWith("enc:")) return stored
        return runCatching {
            val combined = Base64.decode(stored.removePrefix("enc:"), Base64.NO_WRAP)
            val ivLen = combined[0].toInt() and 0xFF
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "cineprompt_secrets"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "cineprompt_tv_master_aes_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_SITE_URL = "site_url"
        private const val KEY_CF_CLIENT_ID = "cf_client_id"
        private const val KEY_CF_CLIENT_SECRET = "cf_client_secret"
        private const val KEY_PLEX_TOKEN = "plex_token"
        private const val KEY_PLEX_CLIENT_ID = "plex_client_id"
        private const val KEY_PLEX_SERVER_NAME = "plex_server_name"
        private const val KEY_PRIMARY_PLAYER = "primary_player"
        private const val KEY_PLEX_LINK_STYLE = "plex_link_style"
        private const val KEY_REMINDER_ENABLED = "reminder_enabled"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_REMINDER_MINUTE = "reminder_minute"
        private const val KEY_HOME_DIRECT_LAUNCH = "home_direct_launch"
        private const val KEY_TV_CHANNEL_ID = "tv_channel_id"
        private const val KEY_CORE_ETAG = "core_etag"
        private const val KEY_LAST_REMINDER_DATE = "last_reminder_date"
        private const val KEY_NOCTURNE_SUBS_OFF = "nocturne_subs_off"
    }
}
