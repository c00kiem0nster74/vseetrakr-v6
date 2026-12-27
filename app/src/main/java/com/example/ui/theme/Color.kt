package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// @vseetrakr Obsidian Slate, Brushed Silver, Trakt Violet (#8B5CF6) & Cohesive Teal-Cyan Secondary Palette
val MetallicSlateCanvas = Color(0xFF0C1118)
val MetallicSlateSurface = Color(0xFF151C27)
val MetallicSilverPill = Color(0xFF212A38)
val MetallicSilverBorder = Color(0x33CBD5E1) // 20% brushed silver hairline border
val MetallicSilverAccent = Color(0xFF5EEAD4) // Cohesive cool teal-silver secondary accent from @vseetrakr palette
val VSeeSecondaryContainer = Color(0xFF16323B)
val VSeeOnSecondaryContainer = Color(0xFFD6F7F2)
val TraktViolet = Color(0xFF8B5CF6)
val TraktVioletDeep = Color(0xFF6D28D9)
val TraktVioletContainer = Color(0xFF2E215E)

val CharcoalCanvas = MetallicSlateCanvas
val CharcoalElevatedSurface = MetallicSlateSurface
val CharcoalInteractivePill = MetallicSilverPill
val CharcoalPillBorder = MetallicSilverBorder

val AmberGold = Color(0xFFFFB300)
val EmeraldWatched = Color(0xFF34D399)
val CoralError = Color(0xFFFB7185)
val TextPrimaryDark = Color(0xFFF4F7FB)
val TextSecondaryDark = Color(0xFFA7B5C8)
val BorderSubtleDark = MetallicSilverBorder

// Backward-compatible semantic aliases mapped to the @vseetrakr palette
val ObsidianBg = MetallicSlateCanvas
val ObsidianSurface = MetallicSlateSurface
val ObsidianSurfaceVariant = MetallicSilverPill
val ObsidianCardElevated = Color(0xFF2A3446)
val ElectricCyan = TraktViolet
val DeepCyan = TraktVioletDeep

// Crisp Daylight Palette (when user toggles Light Mode)
val DaylightBg = Color(0xFFF4F7FB)
val DaylightSurface = Color(0xFFFFFFFF)
val DaylightSurfaceVariant = Color(0xFFE9EFF7)
val DaylightPrimary = Color(0xFF7C3AED)
val DaylightSecondary = Color(0xFF0D9488)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)
val BorderSubtleLight = Color(0xFFCBD5E1)

// High-Visibility TV Remote Focus & Selection Outline
// Luminous bright green (#00E676) stays unmistakably high-contrast on TV surfaces and distinct from
// EmeraldWatched (#34D399) watched-badge chips across cards, pills, and circles.
val FocusBrightGreen = Color(0xFF00E676)
val FocusGreenLight = Color(0xFF00A854)
val FocusGoldDark = Color(0xFFFFD54F)
val FocusGoldLight = Color(0xFFD97706)
val FocusWhite = Color.White
val FocusYellowDark = FocusBrightGreen
val FocusYellowLight = FocusBrightGreen

// Future Release / Air Date Accent (dark yellow/gold — legible on dark TV surfaces and distinct
// from the bright-green #00E676 D-pad focus outline and emerald #34D399 watched indicators)
val FutureReleaseDateGold = Color(0xFFD97706)
val FutureReleaseDateGoldDark = Color(0xFFB45309)
