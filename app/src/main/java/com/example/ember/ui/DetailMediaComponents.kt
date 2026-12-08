package com.example.ember.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.ui.components.tvSelectionOutline
import java.util.Locale

private val TrailerAccentRed = Color(0xFFEF4444)
private val DescriptorBadgeBg = Color(0xFF1E293B)
private val DescriptorBadgeBorder = Color(0xFF64748B)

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

            // Check explicit descriptor codes embedded in ratingString e.g. "TV-MA (L, V, AS)" or "TV-14-DLV"
            val embeddedTwoLetterRegex = Regex("\\b(AL|AS|BN|GL|GV|MV|N|RP|SC)\\b")
            embeddedTwoLetterRegex.findAll(ratingString.uppercase(Locale.US)).forEach { match ->
                byCode[match.value]?.let { found.add(it) }
            }
            // Match single-letter FCC TV rating suffix codes after rating base (e.g., "TV-MA-LSV", "TV-14 (D, L, V)")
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
 * Normalizes and formats MPAA Content Advisory Reasons for Row 3 of the Movie Detail header.
 */
object MpaaAdvisoryFormatter {
    fun formatReason(rating: String, rawNote: String?): String {
        val cleanNote = rawNote?.trim().orEmpty()
        if (cleanNote.isBlank()) return ""
        val lower = cleanNote.lowercase(Locale.US)
        // Ignore pure release-type labels that are not MPAA content advisories
        val nonAdvisoryLabels = setOf(
            "theatrical", "digital", "physical", "blu-ray", "dvd", "limited",
            "premiere", "festival", "imax", "netflix", "hulu", "amazon", "apple tv+"
        )
        if (lower in nonAdvisoryLabels) return ""
        if (lower.startsWith("rated ")) return cleanNote
        val cleanRating = rating.trim()
        return if (cleanRating.isNotBlank() && lower.startsWith("for ")) {
            "Rated $cleanRating $cleanNote"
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
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.testTag("tv_parental_descriptors_row")
    ) {
        descriptors.forEach { descriptor ->
            Surface(
                color = DescriptorBadgeBg,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, DescriptorBadgeBorder.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("tv_descriptor_badge_${descriptor.code}")
            ) {
                Text(
                    text = descriptor.code,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFE2E8F0),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/**
 * Embedded inline Compose YouTube trailer player rendered directly inside the detail screen
 * (EmberTitleOverlay or EpisodeDetailOverlay). Uses Android WebView on real Android TV devices
 * and a clean preview surface fallback in Robolectric/preview inspection modes.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbeddedInlineTrailerPlayer(
    title: String,
    youtubeKey: String,
    backdropUrl: String? = null,
    onClose: () -> Unit,
    onOpenExternalYouTube: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanKey = youtubeKey.trim()
    val embedUrl = "https://www.youtube-nocookie.com/embed/$cleanKey?autoplay=1&rel=0&playsinline=1&modestbranding=1"
    val isInspection = LocalInspectionMode.current
    var webViewFailed by remember(cleanKey) { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0A0D14),
        border = BorderStroke(1.5.dp, TrailerAccentRed.copy(alpha = 0.75f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("embedded_inline_trailer_player")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                        tint = TrailerAccentRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "$title — Official Trailer",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("inline_trailer_title")
                        )
                        Text(
                            text = "Embedded Trailer Player • Press Back to close",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onOpenExternalYouTube(cleanKey) },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                            .testTag("inline_trailer_external_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("YouTube TV", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(40.dp)
                            .tvSelectionOutline(shape = CircleShape)
                            .testTag("inline_trailer_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close trailer player",
                            tint = Color.White
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .heightIn(max = 320.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val isRobolectric = remember {
                    android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
                }
                if (cleanKey.isNotBlank() && !isInspection && !isRobolectric && !webViewFailed) {
                    AndroidView(
                        factory = { ctx ->
                            runCatching {
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                                    webChromeClient = WebChromeClient()
                                    webViewClient = WebViewClient()
                                    loadUrl(embedUrl)
                                }
                            }.getOrElse {
                                webViewFailed = true
                                android.view.View(ctx)
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inline_trailer_webview")
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inline_trailer_surface"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!backdropUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = backdropUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.65f))
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = TrailerAccentRed,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Playing trailer",
                                        tint = Color.White,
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
                                    color = Color(0xFF94A3B8)
                                )
                            }
                            Button(
                                onClick = { onOpenExternalYouTube(cleanKey) },
                                colors = ButtonDefaults.buttonColors(containerColor = TrailerAccentRed),
                                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                            ) {
                                Text("Open Fullscreen in YouTube TV")
                            }
                        }
                    }
                }
            }
        }
    }
}
