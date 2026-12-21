package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.ember.EmberScreen
import com.example.ui.AppIconHelper
import com.example.ui.BrandEmblemRole
import com.example.ui.ResolvedBrandEmblem
import com.example.ui.ResolvedStyleKitIcon
import com.example.ui.StyleKitEmblem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.VSeeTrakrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-tvdpi")
class StyleKitIconsRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun resolvesAllBundledStyleKitDrawableTokensDeterministically() {
        val context: Context = ApplicationProvider.getApplicationContext()

        val expectedBundled = mapOf(
            StyleKitIconToken.INFO to R.drawable.ic_trakr_info,
            StyleKitIconToken.FILTER to R.drawable.ic_trakr_filter,
            StyleKitIconToken.TRAILER to R.drawable.ic_trakr_trailer,
            StyleKitIconToken.SYNC to R.drawable.ic_trakr_sync,
            StyleKitIconToken.WATCHLIST to R.drawable.ic_trakr_watchlist,
            StyleKitIconToken.WATCHLIST_FILLED to R.drawable.ic_trakr_watchlist_filled,
            StyleKitIconToken.WATCHED to R.drawable.ic_trakr_watched,
            StyleKitIconToken.UNWATCHED to R.drawable.ic_trakr_unwatched,
            StyleKitIconToken.PLAY to R.drawable.ic_trakr_play,
            StyleKitIconToken.REFRESH to R.drawable.ic_trakr_refresh,
            StyleKitIconToken.MANAGE_LISTS to R.drawable.ic_trakr_manage_lists
        )

        expectedBundled.forEach { (token, expectedResId) ->
            val resolved = AppIconHelper.resolve(context, token)
            assertEquals(
                "Token ${token.token} should resolve to bundled drawable",
                ResolvedStyleKitIcon.Drawable(expectedResId),
                resolved
            )
        }

        // Verify token-string lookup with and without '@'
        assertEquals(
            ResolvedStyleKitIcon.Drawable(R.drawable.ic_trakr_info),
            StyleKitIcons.resolveByName(context, "@info")
        )
        assertEquals(
            ResolvedStyleKitIcon.Drawable(R.drawable.ic_trakr_filter),
            StyleKitIcons.resolveByName(context, "FILTER")
        )
        assertNull(StyleKitIcons.resolveByName(context, "@does_not_exist"))

        // Verify legacy TrakrIconToken mapping and screen icon tokens
        TrakrIconToken.entries.forEach { legacy ->
            val mapped = StyleKitIcons.fromLegacyToken(legacy)
            assertTrue(StyleKitIcons.resolve(context, mapped) is ResolvedStyleKitIcon.Drawable)
        }
        EmberScreen.entries.forEach { screen ->
            val screenToken = StyleKitIcons.screenIconToken(screen)
            assertTrue(StyleKitIcons.vectorFor(screenToken).name.isNotBlank())
        }
    }

    @Test
    fun resolvesAllBrandEmblemRolesToBundledAssets() {
        val context: Context = ApplicationProvider.getApplicationContext()

        assertEquals(
            ResolvedBrandEmblem.Drawable(R.drawable.img_emblem_slate_silver),
            StyleKitIcons.resolveEmblem(context, BrandEmblemRole.SLATE_SILVER)
        )
        assertEquals(
            ResolvedBrandEmblem.Drawable(R.drawable.img_emblem_slate_silver),
            StyleKitIcons.resolveEmblem(context, BrandEmblemRole.TRAKT_VIOLET)
        )
        assertEquals(
            ResolvedBrandEmblem.Drawable(R.drawable.img_emblem_slate_silver),
            StyleKitIcons.resolveEmblem(context, BrandEmblemRole.COLLAPSED_RAIL_MONOCHROME)
        )
        assertEquals(
            ResolvedBrandEmblem.Drawable(R.drawable.img_emblem_slate_silver),
            StyleKitIcons.resolveEmblem(context, BrandEmblemRole.LAUNCHER_FOREGROUND)
        )
        assertEquals(
            ResolvedBrandEmblem.Drawable(R.drawable.ic_tmdb_logo),
            StyleKitIcons.resolveEmblem(context, BrandEmblemRole.TMDB_LOGO)
        )
    }

    @Test
    fun invalidOrMissingResourceIdsFallBackSafelyWithoutCrashing() {
        val context: Context = ApplicationProvider.getApplicationContext()

        assertFalse(StyleKitIcons.isValidDrawableOrMipmapResource(context, null))
        assertFalse(StyleKitIcons.isValidDrawableOrMipmapResource(context, 0))
        assertFalse(StyleKitIcons.isValidDrawableOrMipmapResource(context, -1))
        assertFalse(StyleKitIcons.isValidDrawableOrMipmapResource(context, 0x7f999999))

        val iconFallback = StyleKitIcons.resolve(
            context = context,
            token = StyleKitIconToken.INFO,
            overrideDrawableRes = 0x7f999999
        )
        assertEquals(
            ResolvedStyleKitIcon.Vector(StyleKitIconToken.INFO.fallbackVector),
            iconFallback
        )

        val emblemFallback = StyleKitIcons.resolveEmblem(
            context = context,
            role = BrandEmblemRole.COLLAPSED_RAIL_MONOCHROME,
            overrideDrawableRes = 0x7f999999
        )
        assertTrue(emblemFallback is ResolvedBrandEmblem.Monogram)
        assertEquals("V", (emblemFallback as ResolvedBrandEmblem.Monogram).label)
    }

    @Test
    fun styleKitComposablesAndIconOnlyChipRenderAndPreserveContentDescriptions() {
        var syncClicks = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                Column {
                    StyleKitIcon(
                        token = StyleKitIconToken.FILTER,
                        contentDescription = "Open Filters",
                        modifier = Modifier
                            .size(20.dp)
                            .testTag("test_style_kit_filter_icon")
                    )
                    StyleKitIcon(
                        token = StyleKitIconToken.INFO,
                        contentDescription = "Fallback Info",
                        overrideDrawableRes = 0x7f999999,
                        modifier = Modifier
                            .size(20.dp)
                            .testTag("test_style_kit_fallback_icon")
                    )
                    StyleKitEmblem(
                        role = BrandEmblemRole.SLATE_SILVER,
                        contentDescription = "vSeeTrakr Emblem",
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("test_style_kit_emblem")
                    )
                    StyleKitEmblem(
                        role = BrandEmblemRole.TRAKT_VIOLET,
                        contentDescription = "Fallback Violet Emblem",
                        overrideDrawableRes = 0x7f999999,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("test_style_kit_emblem_fallback")
                    )
                    TrakrIconOnlyChip(
                        styleToken = StyleKitIconToken.SYNC,
                        contentDescription = "Sync now",
                        onClick = { syncClicks++ },
                        testTag = "test_style_kit_sync_chip"
                    )
                }
            }
        }

        composeRule.onNodeWithTag("test_style_kit_filter_icon")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Open Filters")
        composeRule.onNodeWithTag("test_style_kit_fallback_icon")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Fallback Info")
        composeRule.onNodeWithTag("test_style_kit_emblem")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("vSeeTrakr Emblem")
        composeRule.onNodeWithTag("test_style_kit_emblem_fallback")
            .assertIsDisplayed()
        composeRule.onNodeWithText("V").assertIsDisplayed()

        composeRule.onNodeWithTag("test_style_kit_sync_chip")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithContentDescription("Sync now").assertIsDisplayed()
        assertEquals(1, syncClicks)
    }
}
