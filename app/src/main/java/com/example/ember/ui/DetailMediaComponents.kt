package com.example.ember.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.ui.components.tvSelectionOutline
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Authentic third-party rating brand colors (exempt from global slate monochrome override)
private val RtTomatoRed = Color(0xFFFA320A)
private val RtLeafGreen = Color(0xFF16A34A)
private val RtRottenSplatGreen = Color(0xFF16B83C)
private val RtCertifiedGold = Color(0xFFFACC15)
private val RtCertifiedBorderOrange = Color(0xFFF97316)

private val MetacriticLogoBg = Color(0xFF111827)
private val MetacriticLogoGold = Color(0xFFFFCC33)
private val MetacriticGreen = Color(0xFF54B948)
private val MetacriticYellow = Color(0xFFFFCC33)
private val MetacriticRed = Color(0xFFFF3333)

/**
 * Canonical season/episode code formatter used across TV Shows, Calendar, Home Hero,
 * Detail-Shows, Episode Detail, and Trakt Up Next.
 * Format: `S01 : E04`.
 */
object EpisodeCodeFormatter {
    fun format(seasonNumber: Int, episodeNumber: Int): String =
        "S%02d : E%02d".format(
            Locale.US,
            seasonNumber.coerceAtLeast(0),
            episodeNumber.coerceAtLeast(0)
        )

    fun formatOrNull(seasonNumber: Int?, episodeNumber: Int?): String? {
        if (seasonNumber == null || episodeNumber == null || episodeNumber <= 0) return null
        return format(seasonNumber, episodeNumber)
    }
}

/**
 * Tomatometer visual rating tier based on percentage score:
 * - [CERTIFIED_FRESH]: 75%+
 * - [FRESH]: 60–74%
 * - [ROTTEN]: <60%
 */
enum class TomatometerTier(val accessibilityLabel: String) {
    CERTIFIED_FRESH("Certified Fresh"),
    FRESH("Fresh"),
    ROTTEN("Rotten");

    companion object {
        fun parsePercent(scoreText: String): Int? =
            Regex("""(\d{1,3})""").find(scoreText)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)

        fun fromPercent(percent: Int?): TomatometerTier = when {
            percent == null -> FRESH
            percent >= 75 -> CERTIFIED_FRESH
            percent >= 60 -> FRESH
            else -> ROTTEN
        }
    }
}

/**
 * Visual Rotten Tomatoes Tomatometer badge displaying the authentic Tomatometer icon
 * (Certified Fresh seal ≥75%, Fresh Red Tomato 60–74%, Rotten Green Splat <60%)
 * paired directly with the percentage (never an "RT" text prefix).
 */
@Composable
fun RottenTomatoesBadge(
    scoreText: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    testTag: String = "header_rating_rt"
) {
    val cleanScore = scoreText.trim()
    if (cleanScore.isBlank()) return
    val percent = TomatometerTier.parsePercent(cleanScore)
    val displayText = if (cleanScore.endsWith("%")) cleanScore else percent?.let { "$it%" } ?: cleanScore
    val tier = TomatometerTier.fromPercent(percent)
    val iconSize = if (compact) 16.dp else 18.dp
    val accentBorder = when (tier) {
        TomatometerTier.CERTIFIED_FRESH -> RtCertifiedGold.copy(alpha = 0.65f)
        TomatometerTier.FRESH -> RtTomatoRed.copy(alpha = 0.55f)
        TomatometerTier.ROTTEN -> RtRottenSplatGreen.copy(alpha = 0.55f)
    }

    UnscaledChipScope {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, accentBorder),
            modifier = modifier
                .semantics(mergeDescendants = true) {
                    contentDescription = "Rotten Tomatoes ${tier.accessibilityLabel} $displayText"
                }
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 6.dp else 8.dp,
                    vertical = if (compact) 2.dp else 3.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                TomatometerIcon(
                    tier = tier,
                    size = iconSize,
                    modifier = Modifier.testTag("${testTag}_icon_${tier.name.lowercase(Locale.US)}")
                )
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun TomatometerIcon(
    tier: TomatometerTier,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f

        when (tier) {
            TomatometerTier.FRESH -> {
                // Plump red tomato body
                drawOval(
                    color = RtTomatoRed,
                    topLeft = Offset(w * 0.08f, h * 0.22f),
                    size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.72f)
                )
                // Subtle specular highlight
                drawOval(
                    color = Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(w * 0.22f, h * 0.34f),
                    size = androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.14f)
                )
                // Green star-shaped calyx & stem
                val leafPath = Path().apply {
                    moveTo(cx, h * 0.08f)
                    lineTo(w * 0.57f, h * 0.24f)
                    lineTo(w * 0.78f, h * 0.20f)
                    lineTo(w * 0.62f, h * 0.34f)
                    lineTo(w * 0.68f, h * 0.44f)
                    lineTo(cx, h * 0.35f)
                    lineTo(w * 0.32f, h * 0.44f)
                    lineTo(w * 0.38f, h * 0.34f)
                    lineTo(w * 0.22f, h * 0.20f)
                    lineTo(w * 0.43f, h * 0.24f)
                    close()
                }
                drawPath(leafPath, color = RtLeafGreen)
            }

            TomatometerTier.ROTTEN -> {
                // Organic green rotten splat matching reference icon
                val centerRadius = w * 0.22f
                drawCircle(
                    color = RtRottenSplatGreen,
                    radius = centerRadius,
                    center = Offset(cx, cy * 1.02f)
                )
                val lobes = listOf(
                    Triple(-90.0, 0.36f, 0.13f),
                    Triple(-32.0, 0.34f, 0.11f),
                    Triple(26.0, 0.36f, 0.12f),
                    Triple(92.0, 0.34f, 0.13f),
                    Triple(150.0, 0.35f, 0.12f),
                    Triple(-148.0, 0.33f, 0.11f)
                )
                lobes.forEach { (deg, distFactor, radFactor) ->
                    val rad = deg * PI / 180.0
                    val lx = cx + (cos(rad) * w * distFactor).toFloat()
                    val ly = cy + (sin(rad) * h * distFactor).toFloat()
                    drawLine(
                        color = RtRottenSplatGreen,
                        start = Offset(cx, cy),
                        end = Offset(lx, ly),
                        strokeWidth = w * 0.13f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = RtRottenSplatGreen,
                        radius = w * radFactor,
                        center = Offset(lx, ly)
                    )
                }
            }

            TomatometerTier.CERTIFIED_FRESH -> {
                // Circular Certified Fresh gold badge with orange rim, inner red tomato & green ribbon base
                drawCircle(
                    color = RtCertifiedGold,
                    radius = w * 0.46f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = RtCertifiedBorderOrange,
                    radius = w * 0.46f,
                    center = Offset(cx, cy),
                    style = Stroke(width = w * 0.08f)
                )
                // Inner tomato disc
                drawCircle(
                    color = RtTomatoRed,
                    radius = w * 0.30f,
                    center = Offset(cx, cy * 1.02f)
                )
                // Green stem crown at top of inner tomato
                val crown = Path().apply {
                    moveTo(cx, h * 0.14f)
                    lineTo(w * 0.62f, h * 0.31f)
                    lineTo(cx, h * 0.27f)
                    lineTo(w * 0.38f, h * 0.31f)
                    close()
                }
                drawPath(crown, color = RtLeafGreen)
                // White center highlight bar (evoking FRESH band)
                drawLine(
                    color = Color.White,
                    start = Offset(w * 0.28f, cy * 1.04f),
                    end = Offset(w * 0.72f, cy * 1.04f),
                    strokeWidth = h * 0.12f,
                    cap = StrokeCap.Round
                )
                // Bottom green Certified Fresh ribbon
                drawLine(
                    color = RtLeafGreen,
                    start = Offset(w * 0.20f, h * 0.84f),
                    end = Offset(w * 0.80f, h * 0.84f),
                    strokeWidth = h * 0.15f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * Visual Metacritic badge displaying the Metacritic circular 'M' emblem paired with a
 * color-coded score tile (green ≥61, yellow 40–60, red <40). Never renders "Meta" or "Metascore" text.
 */
@Composable
fun MetacriticBadge(
    scoreText: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    testTag: String = "header_rating_metascore"
) {
    val cleanScore = scoreText.trim()
    if (cleanScore.isBlank()) return
    val scoreNum = Regex("""(\d{1,3})""").find(cleanScore)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
    val displayNumber = scoreNum?.toString() ?: cleanScore
    val tileBg = when {
        scoreNum == null -> MetacriticGreen
        scoreNum >= 61 -> MetacriticGreen
        scoreNum >= 40 -> MetacriticYellow
        else -> MetacriticRed
    }
    val tileTextColor = if (scoreNum != null && scoreNum in 40..60) Color(0xFF111827) else Color.White
    val logoSize = if (compact) 16.dp else 18.dp

    UnscaledChipScope {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, tileBg.copy(alpha = 0.65f)),
            modifier = modifier
                .semantics(mergeDescendants = true) {
                    contentDescription = "Metacritic $displayNumber"
                }
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 5.dp else 6.dp,
                    vertical = if (compact) 2.dp else 3.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MetacriticLogoIcon(
                    size = logoSize,
                    modifier = Modifier.testTag("${testTag}_logo")
                )
                Surface(
                    color = tileBg,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = displayNumber,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (compact) 10.sp else 11.sp
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = tileTextColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MetacriticLogoIcon(
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f

        // Dark circular seal with gold border ring
        drawCircle(
            color = MetacriticLogoBg,
            radius = w * 0.48f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = MetacriticLogoGold,
            radius = w * 0.46f,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.10f)
        )
        // Bold crisp tilted 'M' monogram
        val mPath = Path().apply {
            moveTo(w * 0.27f, h * 0.72f)
            lineTo(w * 0.27f, h * 0.30f)
            lineTo(cx, h * 0.56f)
            lineTo(w * 0.73f, h * 0.30f)
            lineTo(w * 0.73f, h * 0.72f)
        }
        drawPath(
            path = mPath,
            color = Color.White,
            style = Stroke(
                width = w * 0.13f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/**
 * Standard TV parental content descriptors rendered alongside age rating badges
 * (e.g., TV-MA, TV-14, TV-PG) on Show Detail and Episode Drill-Down screens.
 */
enum class TvContentDescriptor(val code: String, val label: String) {
    D("D", "Suggestive Dialogue"),
    L("L", "Coarse Language"),
    S("S", "Sexual Situations"),
    V("V", "Violence"),
    AL("AL", "Adult Language"),
    AS("AS", "Adult Situations"),
    BN("BN", "Brief Nudity"),
    GL("GL", "Graphic Language"),
    GV("GV", "Graphic Violence"),
    MV("MV", "Mild Violence"),
    N("N", "Nudity"),
    RP("RP", "Rape / Sexual Violence"),
    SC("SC", "Strong Sexual Content");

    companion object {
        private val byCode: Map<String, TvContentDescriptor> = entries.associateBy { it.code }

        fun fromCodeOrNull(raw: String?): TvContentDescriptor? {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            return byCode[clean]
        }

        /**
         * Parses explicit descriptor codes (D, L, S, V, AL, AS, BN, GL, GV, MV, N, RP, SC) and
         * natural-language advisory descriptions (from TMDB `content_ratings.descriptors` or
         * MPAA/parental notes) into a deduplicated, canonically ordered list of [TvContentDescriptor]s.
         */
        fun parseDescriptors(
            rawCodes: List<String> = emptyList(),
            advisoryText: String = "",
            ratingString: String = ""
        ): List<TvContentDescriptor> {
            val found = linkedSetOf<TvContentDescriptor>()

            fun absorbToken(token: String) {
                val upper = token.trim().uppercase(Locale.US)
                if (upper.isBlank()) return
                byCode[upper]?.let {
                    found.add(it)
                    return
                }
                val lower = token.lowercase(Locale.US)
                if (lower.contains("suggestive dialogue") || lower.contains("dialogue")) {
                    found.add(D)
                }
                if (lower.contains("graphic language") || lower.contains("pervasive language") || lower.contains("strong language")) {
                    found.add(GL)
                } else if (lower.contains("adult language") || lower.contains("language") || lower.contains("profanity") || lower.contains("coarse")) {
                    found.add(AL)
                }
                if (lower.contains("adult situation") || lower.contains("adult content") || lower.contains("mature theme") || lower.contains("suggestive")) {
                    found.add(AS)
                }
                if (lower.contains("brief nudity") || lower.contains("partial nudity")) {
                    found.add(BN)
                } else if (lower.contains("nudity") || lower.contains("nude")) {
                    found.add(N)
                }
                if (lower.contains("graphic violence") || lower.contains("intense violence") || lower.contains("bloody violence") || lower.contains("brutal violence") || lower.contains("gore")) {
                    found.add(GV)
                } else if (lower.contains("mild violence") || lower.contains("action violence") || lower.contains("fantasy violence")) {
                    found.add(MV)
                } else if (lower.contains("violence")) {
                    found.add(V)
                }
                if (lower.contains("rape") || lower.contains("sexual assault") || lower.contains("sexual violence")) {
                    found.add(RP)
                }
                if (lower.contains("strong sexual") || lower.contains("sexual content") || lower.contains("sexual material") || lower.contains("explicit sex")) {
                    found.add(SC)
                } else if (lower.contains("sexual situation")) {
                    found.add(S)
                }
            }

            rawCodes.forEach { raw ->
                raw.split(',', ';', '/', '|', ' ', '-').forEach { part ->
                    byCode[part.trim().uppercase(Locale.US)]?.let { found.add(it) }
                }
                absorbToken(raw)
            }

            val embeddedTwoLetterRegex = Regex("\\b(AL|AS|BN|GL|GV|MV|N|RP|SC)\\b")
            embeddedTwoLetterRegex.findAll(ratingString.uppercase(Locale.US)).forEach { match ->
                byCode[match.value]?.let { found.add(it) }
            }
            val strippedRating = ratingString.uppercase(Locale.US)
                .replace(Regex("TV-(Y7|Y|G|PG|14|MA)"), " ")
            Regex("\\b([DLSV]{1,4})\\b").findAll(strippedRating).forEach { match ->
                match.value.forEach { ch ->
                    byCode[ch.toString()]?.let { found.add(it) }
                }
            }

            if (advisoryText.isNotBlank()) {
                embeddedTwoLetterRegex.findAll(advisoryText.uppercase(Locale.US)).forEach { match ->
                    byCode[match.value]?.let { found.add(it) }
                }
                absorbToken(advisoryText)
            }

            return entries.filter { it in found }
        }
    }
}

/**
 * Normalizes and strictly validates MPAA Content Advisory Reasons.
 * Rejects geographic premiere locations, cities/states, film festivals, venues, and format notes
 * from TMDB `release_dates.note` (e.g., "Los Angeles, California", "Toronto International Film Festival",
 * "New York City, New York", "SXSW", "IMAX") so only genuine MPAA content advisories ever appear.
 */
object MpaaAdvisoryFormatter {
    private val advisoryKeywords = listOf(
        "violence", "language", "nudity", "sexual", "sexuality", "terror", "peril",
        "drug", "smoking", "drinking", "alcohol", "thematic", "crude humor", "rude humor",
        "profanity", "gore", "horror", "bloody", "grisly", "disturbing", "sensuality",
        "suggestive", "scary", "frightening", "substance", "gambling", "suicide",
        "self-harm", "action sequences", "sci-fi action", "fantasy action", "martial arts",
        "adult content", "mature theme", "brief strong", "mild peril", "comic mischief",
        "slapstick", "vulgar", "obscenity", "assault", "abuse", "brutality"
    )

    private val locationOrReleaseKeywords = listOf(
        "festival", "premiere", "screening", "showcase", "theatre", "theater", "cinema",
        "los angeles", "new york", "california", "texas", "florida", "illinois", "georgia",
        "nevada", "utah", "washington", "massachusetts", "pennsylvania", "chicago", "boston",
        "austin", "seattle", "miami", "hollywood", "beverly hills", "westwood", "manhattan",
        "brooklyn", "london", "paris", "toronto", "montreal", "vancouver", "venice", "cannes",
        "berlin", "sundance", "sxsw", "south by southwest", "tribeca", "telluride", "locarno",
        "san sebastian", "sitges", "fantasia", "tiff", "biff", "nyff", "afi fest", "fantastic fest",
        "imax", "dolby", "3d", "4dx", "screenx", "limited", "wide", "re-release", "rerelease",
        "anniversary", "streaming", "vod", "blu-ray", "bluray", "dvd", "theatrical", "digital",
        "physical", "netflix", "hulu", "amazon", "prime video", "apple tv", "disney+", "max",
        "peacock", "paramount+", "shudder", "mubi", "tubi", "youtube", "home video", "on demand"
    )

    fun formatReason(rating: String, rawNote: String?): String {
        val cleanNote = rawNote?.trim().orEmpty()
        if (cleanNote.isBlank()) return ""
        val lower = cleanNote.lowercase(Locale.US)

        // Strip anything that explicitly references a location, festival, venue, or release format
        if (locationOrReleaseKeywords.any { lower.contains(it) }) {
            // Only keep if it ALSO explicitly begins with "rated " and has genuine MPAA advisory content
            val hasGenuineAdvisory = lower.startsWith("rated ") && advisoryKeywords.any { lower.contains(it) }
            if (!hasGenuineAdvisory) return ""
        }

        val hasAdvisoryKeyword = advisoryKeywords.any { lower.contains(it) }
        val looksLikeMpaaPhrase = (lower.startsWith("rated ") || lower.startsWith("for ")) && hasAdvisoryKeyword

        if (!looksLikeMpaaPhrase && !hasAdvisoryKeyword) {
            return ""
        }

        if (lower.startsWith("rated ")) return cleanNote
        val cleanRating = rating.trim()
        return if (cleanRating.isNotBlank() && lower.startsWith("for ")) {
            "Rated $cleanRating $cleanNote"
        } else if (cleanRating.isNotBlank()) {
            "Rated $cleanRating for $cleanNote"
        } else {
            cleanNote
        }
    }
}

/**
 * Compact badge strip rendering standard TV Parental Content Descriptors (AL, AS, BN, GL, GV, MV, N, RP, SC)
 * directly alongside TV age rating badges (TV-MA, TV-14, TV-PG, etc.).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvParentalDescriptorsStrip(
    descriptors: List<TvContentDescriptor>,
    modifier: Modifier = Modifier
) {
    if (descriptors.isEmpty()) return
    UnscaledChipScope {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = modifier.testTag("tv_parental_descriptors_row")
        ) {
            descriptors.forEach { descriptor ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.testTag("tv_descriptor_badge_${descriptor.code}")
                ) {
                    Text(
                        text = descriptor.code,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Embedded inline Compose YouTube trailer player rendered directly inside the detail screen
 * (EmberTitleOverlay or EpisodeDetailOverlay).
 *
 * Android 14 TV Compositing Guarantee (vSeeBox V6 Plus):
 * - No `Surface`, rounded `.clip()`, non-1f `alpha`, or offscreen `graphicsLayer` wraps the
 *   `AndroidView(WebView)`, preventing GPU compositing black-screen bugs where audio plays
 *   without video.
 * - Opaque `Color.Black` backing sits strictly beneath the WebView; no backdrop/poster overlay
 *   or crossfade is drawn while the WebView is active.
 * - Releases Chromium hardware decoders deterministically via `onRelease` and `LifecycleEventObserver`.
 * - Falls back cleanly to any alternate [fallbackTrailerKeys] before launching external YouTube TV.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbeddedInlineTrailerPlayer(
    title: String,
    youtubeKey: String,
    backdropUrl: String? = null,
    onClose: () -> Unit,
    onOpenExternalYouTube: (String) -> Unit,
    fallbackTrailerKeys: List<String> = emptyList(),
    handleBack: Boolean = true,
    modifier: Modifier = Modifier
) {
    val candidateKeys = remember(youtubeKey, fallbackTrailerKeys) {
        (listOf(youtubeKey) + fallbackTrailerKeys)
            .map { YouTubeEmbedConfig.sanitizeVideoId(it) }
            .filter { it.isNotBlank() }
            .distinct()
    }
    var activeKeyIndex by remember(candidateKeys) { mutableIntStateOf(0) }
    val cleanKey = candidateKeys.getOrNull(activeKeyIndex).orEmpty()

    val isInspection = LocalInspectionMode.current
    var webViewFailed by remember(cleanKey) { mutableStateOf(false) }
    var recoveryState by remember(cleanKey) { mutableStateOf(YouTubeError153RecoveryState()) }
    var externalFallbackTriggered by remember(candidateKeys) { mutableStateOf(false) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activeWebView) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = activeWebView ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching {
                    wv.onResume()
                    wv.resumeTimers()
                }
                Lifecycle.Event.ON_PAUSE -> runCatching {
                    wv.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    androidx.compose.runtime.LaunchedEffect(recoveryState.shouldFallbackToExternal, cleanKey, activeKeyIndex) {
        if (recoveryState.shouldFallbackToExternal) {
            if (activeKeyIndex + 1 < candidateKeys.size) {
                activeKeyIndex += 1
            } else if (!externalFallbackTriggered && cleanKey.isNotBlank()) {
                externalFallbackTriggered = true
                webViewFailed = true
                onOpenExternalYouTube(cleanKey)
            }
        }
    }

    BackHandler(enabled = handleBack, onBack = onClose)

    // Unclipped opaque container so hardware WebView video surfaces composite directly on Android 14 TV.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .testTag("embedded_inline_trailer_player")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayCircleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "$title — Official Trailer",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("inline_trailer_title")
                    )
                    Text(
                        text = when {
                            recoveryState.shouldFallbackToExternal -> "Embed blocked • Opening in YouTube TV"
                            recoveryState.hasRetried -> "Retrying trailer embed (${recoveryState.origin.host})…"
                            else -> "Embedded Trailer Player • Press Back to close"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val externalShape = RoundedCornerShape(10.dp)
                OutlinedButton(
                    onClick = { onOpenExternalYouTube(cleanKey) },
                    shape = externalShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .tvSelectionOutline(shape = externalShape, focusScale = 1.0f)
                        .testTag("inline_trailer_external_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "YouTube TV",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(40.dp)
                        .tvSelectionOutline(shape = CircleShape, focusScale = 1.0f)
                        .testTag("inline_trailer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close trailer player",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Video Viewport: strictly unclipped (NO .clip(), NO Surface, NO backdrop overlay over WebView)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .heightIn(max = 360.dp)
                .background(Color.Black)
                .testTag("inline_trailer_video_viewport"),
            contentAlignment = Alignment.Center
        ) {
            val isRobolectric = remember {
                android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
            }
            if (cleanKey.isNotBlank() && !isInspection && !isRobolectric && !webViewFailed && !recoveryState.shouldFallbackToExternal) {
                androidx.compose.runtime.key(cleanKey, recoveryState.attempt, recoveryState.origin) {
                    AndroidView(
                        factory = { ctx ->
                            runCatching {
                                WebView(ctx).apply {
                                    activeWebView = this
                                    configureAndLoadYouTubeTrailerWebView(
                                        webView = this,
                                        videoId = cleanKey,
                                        origin = recoveryState.origin,
                                        onPlaybackError = { code ->
                                            recoveryState = recoveryState.onPlaybackError(code)
                                        }
                                    )
                                }
                            }.getOrElse {
                                recoveryState = recoveryState.onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153)
                                android.view.View(ctx)
                            }
                        },
                        onRelease = { view ->
                            if (view is WebView) {
                                if (activeWebView === view) activeWebView = null
                                releaseYouTubeTrailerWebView(view)
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inline_trailer_webview")
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .testTag("inline_trailer_surface"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Playing trailer",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Text(
                            text = "Playing Trailer: $title",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        if (cleanKey.isNotBlank()) {
                            Text(
                                text = "youtube.com/watch?v=$cleanKey",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val ytShape = RoundedCornerShape(18.dp)
                        Button(
                            onClick = { onOpenExternalYouTube(cleanKey) },
                            shape = ytShape,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.tvSelectionOutline(shape = ytShape, focusScale = 1.0f)
                        ) {
                            Text("Open Fullscreen in YouTube TV", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}


