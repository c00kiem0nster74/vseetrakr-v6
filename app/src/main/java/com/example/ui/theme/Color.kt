package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Unified 3-Tier Charcoal Dark Palette + Single Trakt Violet Accent
val CharcoalCanvas = Color(0xFF0E1014)
val CharcoalElevatedSurface = Color(0xFF171A21)
val CharcoalInteractivePill = Color(0xFF222630)
val CharcoalPillBorder = Color(0x14FFFFFF) // 8% white border
val TraktViolet = Color(0xFF8B5CF6)
val TraktVioletDeep = Color(0xFF6D28D9)

val AmberGold = Color(0xFFFFB300)
val EmeraldWatched = Color(0xFF34D399)
val CoralError = Color(0xFFFB7185)
val TextPrimaryDark = Color(0xFFF3F4F6)
val TextSecondaryDark = Color(0xFF9CA3AF)
val BorderSubtleDark = CharcoalPillBorder

// Backward-compatible semantic aliases mapped to the 3-Tier Charcoal palette
val ObsidianBg = CharcoalCanvas
val ObsidianSurface = CharcoalElevatedSurface
val ObsidianSurfaceVariant = CharcoalInteractivePill
val ObsidianCardElevated = Color(0xFF2A2F3C)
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
