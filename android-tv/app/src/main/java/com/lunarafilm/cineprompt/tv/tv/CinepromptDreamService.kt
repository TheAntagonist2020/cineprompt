package com.lunarafilm.cineprompt.tv.tv

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.lunarafilm.cineprompt.tv.CinepromptApp
import com.lunarafilm.cineprompt.tv.MainActivity
import com.lunarafilm.cineprompt.tv.data.AccountabilityStatus
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * OLED-Safe Android TV Screensaver (Daydream) for LG OLED + NVIDIA Shield Pro.
 *
 * Burn-in safety guarantees:
 *  - Pure #000000 black background (OLED pixels off across >80% of the screen).
 *  - Low-luminance cinema palette (muted ivory & warm amber — never harsh white bars).
 *  - Smooth fade-out -> reposition across screen quadrants -> fade-in every 40 seconds
 *    while cycling through Tonight's Pick, Shortlist, Focus, and Wildcard.
 *  - Pressing OK / D-Pad Center wakes straight into Cineprompt focused on the displayed film.
 */
class CinepromptDreamService : DreamService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var films: List<QueueFilm> = emptyList()
    private var accountability: AccountabilityStatus? = null
    private var currentIndex = 0
    private var quadrantIndex = 0

    private lateinit var rootFrame: FrameLayout
    private lateinit var cardContainer: LinearLayout
    private lateinit var posterView: ImageView
    private lateinit var kickerView: TextView
    private lateinit var titleView: TextView
    private lateinit var metaView: TextView
    private lateinit var reasonView: TextView
    private lateinit var promptHintView: TextView

    private val quadrants = listOf(
        Gravity.TOP or Gravity.START,
        Gravity.BOTTOM or Gravity.END,
        Gravity.TOP or Gravity.END,
        Gravity.BOTTOM or Gravity.START,
        Gravity.CENTER,
    )

    private val cycleRunnable = object : Runnable {
        override fun run() {
            if (films.isEmpty()) return
            cardContainer.animate().alpha(0f).setDuration(900L).withEndAction {
                currentIndex = (currentIndex + 1) % films.size
                quadrantIndex = (quadrantIndex + 1) % quadrants.size
                bindCurrentFilm()
                cardContainer.animate().alpha(0.92f).setDuration(1100L).start()
            }.start()
            handler.postDelayed(this, 40_000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        isScreenBright = false // OLED-friendly gentle brightness!

        buildUi()
        setContentView(rootFrame)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        scope.launch {
            val app = applicationContext as CinepromptApp
            app.repository.ensureLoaded()
            val core = app.repository.core.value
            val state = app.repository.stateMap.value
            val selection = FilmEngine.selectTonight(core, state)
            accountability = FilmEngine.computeAccountability(core, state)
            films = buildList {
                selection.tonight?.let(::add)
                addAll(selection.shortlist)
                addAll(selection.focus)
                selection.wildcard?.let(::add)
            }.distinctBy { it.tmdbId }.take(8)

            if (films.isNotEmpty()) {
                bindCurrentFilm()
                cardContainer.animate().alpha(0.92f).setDuration(1000L).start()
                handler.postDelayed(cycleRunnable, 40_000L)
            }
        }
    }

    override fun onDreamingStopped() {
        handler.removeCallbacks(cycleRunnable)
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(cycleRunnable)
        scope.cancel()
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    val active = films.getOrNull(currentIndex)
                    if (active != null) {
                        val intent = Intent(this, MainActivity::class.java).apply {
                            action = Intent.ACTION_VIEW
                            data = Uri.parse("cineprompt://film/${active.tmdbId}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        startActivity(intent)
                        finish()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (films.isNotEmpty()) {
                        handler.removeCallbacks(cycleRunnable)
                        currentIndex = (currentIndex + 1) % films.size
                        quadrantIndex = (quadrantIndex + 1) % quadrants.size
                        bindCurrentFilm()
                        handler.postDelayed(cycleRunnable, 40_000L)
                        return true
                    }
                }
                else -> {
                    finish()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun buildUi() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            setPadding(dp(64), dp(48), dp(64), dp(48))
        }

        cardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = 0f
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                quadrants[0],
            )
        }

        posterView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.parseColor("#0D0D10"))
            layoutParams = LinearLayout.LayoutParams(dp(160), dp(240)).apply {
                marginEnd = dp(28)
            }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(dp(480), ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        kickerView = TextView(this).apply {
            setTextColor(Color.parseColor("#C7934B"))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.14f
        }
        titleView = TextView(this).apply {
            setTextColor(Color.parseColor("#E3DDD2"))
            textSize = 34f
            typeface = Typeface.SERIF
            maxLines = 2
            setPadding(0, dp(6), 0, dp(6))
        }
        metaView = TextView(this).apply {
            setTextColor(Color.parseColor("#8F887D"))
            textSize = 13f
            typeface = Typeface.MONOSPACE
        }
        reasonView = TextView(this).apply {
            setTextColor(Color.parseColor("#CFC7BA"))
            textSize = 15f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            maxLines = 2
            setPadding(0, dp(12), 0, dp(14))
        }
        promptHintView = TextView(this).apply {
            setTextColor(Color.parseColor("#736C62"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.12f
            text = "PRESS OK TO WATCH IN STREMIO OR PLEX  ·  ▶ NEXT PICK"
        }

        textCol.addView(kickerView)
        textCol.addView(titleView)
        textCol.addView(metaView)
        textCol.addView(reasonView)
        textCol.addView(promptHintView)

        cardContainer.addView(posterView)
        cardContainer.addView(textCol)
        rootFrame.addView(cardContainer)
    }

    private fun bindCurrentFilm() {
        val film = films.getOrNull(currentIndex) ?: return
        val params = cardContainer.layoutParams as FrameLayout.LayoutParams
        params.gravity = quadrants[quadrantIndex]
        cardContainer.layoutParams = params

        val status = accountability?.headline?.uppercase() ?: "CINEPROMPT · TONIGHT"
        kickerView.text = if (currentIndex == 0) "$status · TONIGHT'S PICK" else status
        titleView.text = film.title
        metaView.text = listOfNotNull(
            film.year.takeIf { it.isNotBlank() },
            film.directors.firstOrNull(),
            film.formattedRuntime(),
        ).joinToString(" · ")
        reasonView.text = film.reasons.firstOrNull()?.let { "→ $it" }
            ?: accountability?.subline.orEmpty()

        val posterUrl = film.posterUrl("w342")
        if (posterUrl != null) {
            scope.launch {
                val bmp = loadBitmap(posterUrl)
                if (bmp != null) posterView.setImageBitmap(bmp)
            }
        } else {
            posterView.setImageDrawable(null)
        }
    }

    private suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            URL(url).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
}
