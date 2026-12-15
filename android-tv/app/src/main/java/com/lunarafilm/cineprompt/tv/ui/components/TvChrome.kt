package com.lunarafilm.cineprompt.tv.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.lunarafilm.cineprompt.tv.data.AccountabilityStatus
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.data.SyncState
import com.lunarafilm.cineprompt.tv.data.UrgencyLevel
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors

@Composable
fun CineActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    accent: Boolean = false,
    enabled: Boolean = true,
) {
    val container = when {
        primary -> CineColors.Amber
        accent -> Color(0xFF261E11)
        else -> CineColors.SurfaceElevated
    }
    val content = when {
        primary -> Color(0xFF0A0A0C)
        accent -> CineColors.AmberBright
        else -> CineColors.Ivory
    }
    val focusedContainer = when {
        primary -> CineColors.AmberBright
        else -> CineColors.Amber
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(6.dp)),
        colors = ButtonDefaults.colors(
            containerColor = container,
            contentColor = content,
            focusedContainerColor = focusedContainer,
            focusedContentColor = Color(0xFF08080A),
            pressedContainerColor = CineColors.Amber,
            pressedContentColor = Color(0xFF08080A),
        ),
        border = ButtonDefaults.border(
            border = Border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (primary) CineColors.Amber else CineColors.BorderSubtle,
                ),
                shape = RoundedCornerShape(6.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, CineColors.Ivory),
                shape = RoundedCornerShape(6.dp),
            ),
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CineChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0xFF2D2314) else CineColors.SurfaceElevated,
            contentColor = if (selected) CineColors.AmberBright else CineColors.Muted,
            focusedContainerColor = CineColors.Amber,
            focusedContentColor = Color(0xFF09090B),
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (selected) CineColors.Amber else CineColors.BorderSubtle),
                shape = RoundedCornerShape(999.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, CineColors.Ivory),
                shape = RoundedCornerShape(999.dp),
            ),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Text(
            text = label.uppercase(),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

@Composable
fun AccountabilityBadge(
    status: AccountabilityStatus,
    thisWeekCount: Int,
    syncState: SyncState,
    modifier: Modifier = Modifier,
) {
    val (bg, border, dot, text) = when (status.urgency) {
        UrgencyLevel.LOGGED_TODAY -> Quad(CineColors.SuccessBg, CineColors.SuccessGreen.copy(alpha = 0.5f), CineColors.SuccessGreen, CineColors.Ivory)
        UrgencyLevel.FRESH -> Quad(Color(0xFF141310), CineColors.AmberDim, CineColors.Amber, CineColors.Ivory)
        UrgencyLevel.GENTLE -> Quad(Color(0xFF1E170C), CineColors.Amber.copy(alpha = 0.65f), CineColors.AmberBright, CineColors.AmberBright)
        UrgencyLevel.ELEVATED -> Quad(Color(0xFF28160E), CineColors.UrgentRed.copy(alpha = 0.65f), CineColors.UrgentRed, Color(0xFFFFD6C9))
        UrgencyLevel.URGENT -> Quad(CineColors.UrgentBg, CineColors.UrgentRed, CineColors.UrgentRed, Color(0xFFFFE5E2))
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Column {
            Text(
                text = status.headline.uppercase(),
                color = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
            val syncTag = when (syncState) {
                SyncState.SYNCED -> "D1 synced"
                SyncState.AUTH_NEEDED -> "Setup CF Token"
                SyncState.CHECKING -> "Syncing…"
                SyncState.OFFLINE -> "Local cache"
            }
            Text(
                text = "$thisWeekCount this week · $syncTag",
                color = CineColors.Muted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun FilmPosterCard(
    film: QueueFilm,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    plexMatch: PlexMatch? = null,
    isShortlisted: Boolean = false,
    badge: String? = null,
    width: Dp = 156.dp,
    onFocused: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "posterScale")
    val borderColor by animateColorAsState(
        if (focused) CineColors.AmberBright else CineColors.BorderSubtle,
        label = "posterBorder",
    )

    Column(
        modifier = modifier
            .width(width)
            .scale(scale)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .focusable()
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(6.dp))
                .background(CineColors.SurfaceElevated)
                .border(if (focused) 2.5.dp else 1.dp, borderColor, RoundedCornerShape(6.dp)),
        ) {
            val url = film.posterUrl("w342")
            if (url != null) {
                AsyncImage(
                    model = url,
                    contentDescription = film.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = film.title.take(1).uppercase(),
                        style = MaterialTheme.typography.displayLarge,
                        color = CineColors.AmberDim,
                    )
                }
            }

            // Corner badges (Plex Server / Shortlist / Custom)
            val tag = when {
                plexMatch?.matched == true -> "PLEX"
                isShortlisted -> "SHORTLIST"
                !badge.isNullOrBlank() -> badge
                else -> null
            }
            if (tag != null) {
                val tagBg = if (tag == "PLEX") CineColors.PlexGold else CineColors.Amber
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(tagBg.copy(alpha = 0.95f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = tag,
                        color = Color(0xFF08080A),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        letterSpacing = 0.8.sp,
                    )
                }
            }

            if (film.runtime > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.82f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = film.formattedRuntime().orEmpty(),
                        color = CineColors.Ivory,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = film.title,
            color = if (focused) CineColors.AmberBright else CineColors.Ivory,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Serif,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = listOfNotNull(
            film.year.takeIf { it.isNotBlank() },
            film.directors.firstOrNull(),
        ).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                color = CineColors.Muted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SectionHeader(
    kicker: String,
    title: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = kicker.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = CineColors.Amber,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = CineColors.Ivory,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(CineColors.BorderSubtle)
        )
    }
}

@Composable
fun QrCodeImage(
    content: String,
    sizeDp: Dp = 180.dp,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(content) {
        runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 360, 360)
            val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
            for (x in 0 until matrix.width) {
                for (y in 0 until matrix.height) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }

    if (bitmap != null) {
        Box(
            modifier = modifier
                .size(sizeDp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .padding(8.dp),
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "QR Code",
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
