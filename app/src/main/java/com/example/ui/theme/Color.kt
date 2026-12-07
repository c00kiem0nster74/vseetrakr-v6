package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Metallic Slate, Gunmetal Grey & Brushed Silver Dark Palette + Trakt Violet (#8B5CF6) Accent
val MetallicSlateCanvas = Color(0xFF10131A)
val MetallicSlateSurface = Color(0xFF1B202B)
val MetallicSilverPill = Color(0xFF272E3B)
val MetallicSilverBorder = Color(0x2ECBD5E1) // 18% brushed silver hairline border
val MetallicSilverAccent = Color(0xFFC8D2E0)
val TraktViolet = Color(0xFF8B5CF6)
val TraktVioletDeep = Color(0xFF6D28D9)
val TraktVioletContainer = Color(0xFF312264)

val CharcoalCanvas = MetallicSlateCanvas
val CharcoalElevatedSurface = MetallicSlateSurface
val CharcoalInteractivePill = MetallicSilverPill
val CharcoalPillBorder = MetallicSilverBorder

val AmberGold = Color(0xFFFFB300)
val EmeraldWatched = Color(0xFF34D399)
val CoralError = Color(0xFFFB7185)
val TextPrimaryDark = Color(0xFFF4F6FA)
val TextSecondaryDark = Color(0xFFA8B3C4)
val BorderSubtleDark = MetallicSilverBorder

// Backward-compatible semantic aliases mapped to the Metallic Slate & Silver palette
val ObsidianBg = MetallicSlateCanvas
val ObsidianSurface = MetallicSlateSurface
val ObsidianSurfaceVariant = MetallicSilverPill
val ObsidianCardElevated = Color(0xFF313949)
val ElectricCyan = TraktViolet
val DeepCyan = TraktVioletDeep

// Crisp Daylight Palette (when user toggles Light Mode)
val DaylightBg = Color(0xFFF4F7FB)
val DaylightSurface = Color(0xFFFFFFFF)
val DaylightSurfaceVariant = Color(0xFFE9EFF7)
val DaylightPrimary = Color(0xFF7C3AED)
val DaylightSecondary = Color(0xFFD97706)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)
val BorderSubtleLight = Color(0xFFCBD5E1)

// High-Visibility TV Remote Focus & Selection Outline (crisp 2.dp Color.White ring)
val FocusWhite = Color.White
val FocusYellowDark = FocusWhite
val FocusYellowLight = Color(0xFF111827)
