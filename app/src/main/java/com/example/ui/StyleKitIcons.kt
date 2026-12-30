package com.example.ui

import android.content.Context
import androidx.annotation.AnyRes
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ember.EmberScreen
import com.example.ui.theme.TrakrIconToken

/**
 * Centralized style kit icon tokens for vSeeTrakr.
 *
 * Each token maps to a bundled Android vector/drawable resource in `res/drawable` when available
 * (`ic_trakr_*.xml`) and always declares a deterministic `Icons.Rounded.*` fallback so missing
 * resources never crash or render blank icons.
 */
enum class StyleKitIconToken(
    val token: String,
    @DrawableRes val drawableRes: Int?,
    val fallbackVector: ImageVector
) {
    // Bundled custom @vseetrakr / @trakrstyle vector drawables
    INFO("@info", R.drawable.ic_trakr_info, Icons.Rounded.Info),
    FILTER("@filter", R.drawable.ic_trakr_filter, Icons.Rounded.Tune),
    TRAILER("@trailer", R.drawable.ic_trakr_trailer, Icons.Rounded.PlayCircle),
    SYNC("@sync", R.drawable.ic_trakr_sync, Icons.Rounded.Sync),
    WATCHLIST("@watchlist", R.drawable.ic_trakr_watchlist, Icons.Rounded.BookmarkAdd),
    WATCHLIST_FILLED("@watchlist_filled", R.drawable.ic_trakr_watchlist_filled, Icons.Rounded.Bookmark),
    WATCHED("@watched", R.drawable.ic_trakr_watched, Icons.Rounded.CheckCircle),
    UNWATCHED("@unwatched", R.drawable.ic_trakr_unwatched, Icons.Rounded.RadioButtonUnchecked),
    PLAY("@play", R.drawable.ic_trakr_play, Icons.Rounded.PlayArrow),
    REFRESH("@refresh", R.drawable.ic_trakr_refresh, Icons.Rounded.Refresh),
    MANAGE_LISTS("@manage_lists", R.drawable.ic_trakr_manage_lists, Icons.AutoMirrored.Rounded.ViewList),

    // Primary Navigation & Sidebar tokens
    HOME("@home", null, Icons.Rounded.Home),
    CONTINUE_WATCHING("@continue_watching", null, Icons.Rounded.PlayCircle),
    NAV_LISTS("@nav_lists", R.drawable.ic_nav_lists, Icons.AutoMirrored.Rounded.ViewList),
    SMART_LISTS("@smart_lists", null, Icons.Rounded.AutoAwesome),
    CALENDAR("@calendar", null, Icons.Rounded.CalendarMonth),
    DISCOVER("@discover", null, Icons.Rounded.Explore),
    WATCHLISTS("@watchlists", R.drawable.ic_nav_lists, Icons.Rounded.Bookmarks),
    LIVE_TV("@live_tv", null, Icons.Rounded.LiveTv),
    SETTINGS("@settings", null, Icons.Rounded.Settings),
    PROFILE("@profile", null, Icons.Rounded.AccountCircle),

    // Media, Badges & Metadata tokens
    TV_SHOW("@tv_show", null, Icons.Rounded.Tv),
    MOVIE("@movie", null, Icons.Rounded.Movie),
    STAR("@star", null, Icons.Rounded.Star),
    STAR_OUTLINE("@star_outline", null, Icons.Rounded.StarOutline),
    SCHEDULE("@schedule", null, Icons.Rounded.Schedule),
    TODAY("@today", null, Icons.Rounded.Today),
    SERVICE("@service", null, Icons.Rounded.LiveTv),
    PERSON("@person", null, Icons.Rounded.Person),
    LAYERS("@layers", null, Icons.Rounded.Layers),

    // Controls, Actions & Directional tokens
    BACK("@back", null, Icons.AutoMirrored.Rounded.ArrowBack),
    CLOSE("@close", null, Icons.Rounded.Close),
    CLEAR("@clear", null, Icons.Rounded.Close),
    SEARCH("@search", null, Icons.Rounded.Search),
    MIC("@mic", null, Icons.Rounded.Mic),
    ADD("@add", null, Icons.Rounded.Add),
    REMOVE("@remove", null, Icons.Rounded.Remove),
    DELETE("@delete", null, Icons.Rounded.Delete),
    DELETE_SWEEP("@delete_sweep", null, Icons.Rounded.DeleteSweep),
    SAVE("@save", null, Icons.Rounded.Save),
    BOOKMARK_ADD("@bookmark_add", null, Icons.Rounded.BookmarkAdd),
    BOOKMARK_REMOVE("@bookmark_remove", null, Icons.Rounded.BookmarkRemove),
    CHECK("@check", null, Icons.Rounded.Check),
    CHECK_CIRCLE("@check_circle", null, Icons.Rounded.CheckCircle),
    DONE_ALL("@done_all", null, Icons.Rounded.DoneAll),
    REMOVE_DONE("@remove_done", null, Icons.Rounded.RemoveDone),
    REMOVE_CIRCLE("@remove_circle", null, Icons.Rounded.RemoveCircleOutline),
    CANCEL("@cancel", null, Icons.Rounded.Cancel),
    CONTENT_COPY("@content_copy", null, Icons.Rounded.ContentCopy),
    EXIT("@exit", null, Icons.AutoMirrored.Rounded.ExitToApp),

    // View Modes & Expansion tokens
    GRID_VIEW("@grid_view", null, Icons.Rounded.GridView),
    AGENDA_VIEW("@agenda_view", null, Icons.Rounded.ViewAgenda),
    CHEVRON_LEFT("@chevron_left", null, Icons.AutoMirrored.Rounded.KeyboardArrowLeft),
    CHEVRON_RIGHT("@chevron_right", null, Icons.AutoMirrored.Rounded.KeyboardArrowRight),
    EXPAND_MORE("@expand_more", null, Icons.Rounded.ExpandMore),
    EXPAND_LESS("@expand_less", null, Icons.Rounded.ExpandLess),
    DROPDOWN("@dropdown", null, Icons.Rounded.KeyboardArrowDown),

    // Visibility, Safety & Status tokens
    VISIBLE("@visible", null, Icons.Rounded.Visibility),
    VISIBLE_OFF("@visible_off", null, Icons.Rounded.VisibilityOff),
    SHIELD("@shield", null, Icons.Rounded.Shield),
    WARNING("@warning", null, Icons.Rounded.WarningAmber),
    ERROR_OUTLINE("@error_outline", null, Icons.Rounded.ErrorOutline),

    // Cloud, Sync, Pairing & System Settings tokens
    CLOUD_QUEUE("@cloud_queue", null, Icons.Rounded.CloudQueue),
    CLOUD_DONE("@cloud_done", null, Icons.Rounded.CloudDone),
    QR_CODE("@qr_code", null, Icons.Rounded.QrCode2),
    UPLOAD_FILE("@upload_file", null, Icons.Rounded.UploadFile),
    LINK("@link", null, Icons.Rounded.Link),
    LINK_OFF("@link_off", null, Icons.Rounded.LinkOff),
    SYSTEM_UPDATE("@system_update", null, Icons.Rounded.SystemUpdate),
    ACCESSIBILITY("@accessibility", null, Icons.Rounded.AccessibilityNew);

    companion object {
        fun fromToken(raw: String): StyleKitIconToken? {
            val normalized = raw.trim().lowercase()
            if (normalized.isEmpty()) return null
            val withAt = if (normalized.startsWith("@")) normalized else "@$normalized"
            return entries.firstOrNull { it.token == withAt || it.name.equals(normalized.removePrefix("@"), ignoreCase = true) }
        }
    }
}

/**
 * Brand emblem roles for vSeeTrakr sidebar, headers, dialogs, and partner attributions.
 */
enum class BrandEmblemRole(
    val roleKey: String,
    @DrawableRes val drawableRes: Int?,
    val fallbackMonogram: String,
    val fallbackAccentHex: Long
) {
    /** Glossy slate & silver V emblem for sidebar, Settings header, About, launcher, and dialogs. */
    SLATE_SILVER("slate_silver", R.drawable.img_emblem_slate_silver, "V", 0xFF94A3B8),
    /** Brand V emblem unified to img_emblem_slate_silver across sidebar and integration headers. */
    TRAKT_VIOLET("trakt_violet", R.drawable.img_emblem_slate_silver, "V", 0xFF94A3B8),
    /** Collapsed navigation rail V emblem unified to img_emblem_slate_silver. */
    COLLAPSED_RAIL_MONOCHROME("collapsed_rail_monochrome", R.drawable.img_emblem_slate_silver, "V", 0xFFE2E8F0),
    /** Adaptive launcher foreground artwork unified to img_emblem_slate_silver. */
    LAUNCHER_FOREGROUND("launcher_foreground", R.drawable.img_emblem_slate_silver, "V", 0xFF94A3B8),
    /** TMDB attribution vector logo. */
    TMDB_LOGO("tmdb_logo", R.drawable.ic_tmdb_logo, "TMDB", 0xFF01B4E4)
}

/** Deterministic resolved result for a style kit icon. */
sealed interface ResolvedStyleKitIcon {
    data class Drawable(@DrawableRes val resId: Int) : ResolvedStyleKitIcon
    data class Vector(val imageVector: ImageVector) : ResolvedStyleKitIcon
}

/** Deterministic resolved result for a brand emblem. */
sealed interface ResolvedBrandEmblem {
    data class Drawable(@DrawableRes val resId: Int) : ResolvedBrandEmblem
    data class Monogram(val label: String, val accentColor: Color) : ResolvedBrandEmblem
}

/**
 * Single centralized Style Kit & Emblem resolver (`StyleKitIcons` / `AppIconHelper`) for vSeeTrakr.
 *
 * Resolves custom drawable/vector/mipmap assets when present and valid in Android resources,
 * and safely falls back to deterministic Material Rounded vectors or brand monograms if a
 * resource ID is missing or unavailable.
 */
object StyleKitIcons {

    fun isValidDrawableOrMipmapResource(context: Context, @AnyRes resId: Int?): Boolean {
        if (resId == null || resId == 0) return false
        return runCatching {
            val typeName = context.resources.getResourceTypeName(resId)
            typeName == "drawable" || typeName == "mipmap"
        }.getOrDefault(false)
    }

    fun resolve(
        context: Context,
        token: StyleKitIconToken,
        @DrawableRes overrideDrawableRes: Int? = token.drawableRes
    ): ResolvedStyleKitIcon {
        val candidate = overrideDrawableRes
        return if (isValidDrawableOrMipmapResource(context, candidate) && candidate != null) {
            ResolvedStyleKitIcon.Drawable(candidate)
        } else {
            ResolvedStyleKitIcon.Vector(token.fallbackVector)
        }
    }

    fun resolveByName(context: Context, rawToken: String): ResolvedStyleKitIcon? {
        val token = StyleKitIconToken.fromToken(rawToken) ?: return null
        return resolve(context, token)
    }

    fun resolveEmblem(
        context: Context,
        role: BrandEmblemRole,
        @DrawableRes overrideDrawableRes: Int? = role.drawableRes
    ): ResolvedBrandEmblem {
        val candidate = overrideDrawableRes
        return if (isValidDrawableOrMipmapResource(context, candidate) && candidate != null) {
            ResolvedBrandEmblem.Drawable(candidate)
        } else {
            ResolvedBrandEmblem.Monogram(
                label = role.fallbackMonogram,
                accentColor = Color(role.fallbackAccentHex)
            )
        }
    }

    fun vectorFor(token: StyleKitIconToken): ImageVector = token.fallbackVector

    fun fromLegacyToken(legacy: TrakrIconToken): StyleKitIconToken = when (legacy) {
        TrakrIconToken.TRAILER -> StyleKitIconToken.TRAILER
        TrakrIconToken.INFO -> StyleKitIconToken.INFO
        TrakrIconToken.WATCHLIST -> StyleKitIconToken.WATCHLIST
        TrakrIconToken.WATCHLIST_FILLED -> StyleKitIconToken.WATCHLIST_FILLED
        TrakrIconToken.FILTER -> StyleKitIconToken.FILTER
        TrakrIconToken.SYNC -> StyleKitIconToken.SYNC
        TrakrIconToken.WATCHED -> StyleKitIconToken.WATCHED
        TrakrIconToken.UNWATCHED -> StyleKitIconToken.UNWATCHED
        TrakrIconToken.PLAY -> StyleKitIconToken.PLAY
        TrakrIconToken.REFRESH -> StyleKitIconToken.REFRESH
        TrakrIconToken.MANAGE_LISTS -> StyleKitIconToken.MANAGE_LISTS
    }

    fun screenIconToken(screen: EmberScreen): StyleKitIconToken = when (screen) {
        EmberScreen.Home -> StyleKitIconToken.CONTINUE_WATCHING
        EmberScreen.Watchlists -> StyleKitIconToken.NAV_LISTS
        EmberScreen.Discover -> StyleKitIconToken.DISCOVER
        EmberScreen.Calendar -> StyleKitIconToken.CALENDAR
        EmberScreen.Lists -> StyleKitIconToken.SMART_LISTS
        EmberScreen.Trakt -> StyleKitIconToken.SYNC
        EmberScreen.Live -> StyleKitIconToken.LIVE_TV
        EmberScreen.Settings -> StyleKitIconToken.SETTINGS
    }
}

typealias AppIconHelper = StyleKitIcons

/**
 * Renders a style kit icon via [StyleKitIcons], preferring its bundled vector/drawable resource
 * when present and falling back safely to its rounded Material vector icon.
 */
@Composable
fun StyleKitIcon(
    token: StyleKitIconToken,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    @DrawableRes overrideDrawableRes: Int? = token.drawableRes
) {
    val context = LocalContext.current
    val resolved = remember(token, overrideDrawableRes, context) {
        StyleKitIcons.resolve(context, token, overrideDrawableRes)
    }
    when (resolved) {
        is ResolvedStyleKitIcon.Drawable -> {
            Icon(
                painter = painterResource(id = resolved.resId),
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier
            )
        }
        is ResolvedStyleKitIcon.Vector -> {
            Icon(
                imageVector = resolved.imageVector,
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier
            )
        }
    }
}

/**
 * Renders a vSeeTrakr brand emblem or partner logo via [StyleKitIcons], falling back to a clean
 * monogram badge if the drawable asset is unavailable.
 */
@Composable
fun StyleKitEmblem(
    role: BrandEmblemRole,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    contentScale: ContentScale = ContentScale.Crop,
    @DrawableRes overrideDrawableRes: Int? = role.drawableRes
) {
    val context = LocalContext.current
    val resolved = remember(role, overrideDrawableRes, context) {
        StyleKitIcons.resolveEmblem(context, role, overrideDrawableRes)
    }
    when (resolved) {
        is ResolvedBrandEmblem.Drawable -> {
            Image(
                painter = painterResource(id = resolved.resId),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = modifier.clip(shape)
            )
        }
        is ResolvedBrandEmblem.Monogram -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .clip(shape)
                    .background(resolved.accentColor.copy(alpha = 0.24f))
                    .then(
                        if (!contentDescription.isNullOrBlank()) {
                            Modifier.semantics { this.contentDescription = contentDescription }
                        } else {
                            Modifier
                        }
                    )
            ) {
                Text(
                    text = resolved.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = resolved.accentColor,
                    maxLines = 1
                )
            }
        }
    }
}
