package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light-mode compatibility constants (preserved for tests/utilities)
val PaperCream = Color(0xFFFBF7F0)
val PaperLinen = Color(0xFFF3EDE2)
val PaperSheet = Color(0xFFFFFDF9)
val PaperElevated = Color(0xFFFFFFFF)
val PaperBorder = Color(0xFFE5DDD0)

// Brand & Studio Accent Palette
val StudioCoral = Color(0xFFFF6D5A)
val StudioCoralSoft = Color(0xFFFFE7E3)
val StudioLavender = Color(0xFF8C7AFF)
val StudioLavenderSoft = Color(0xFFEEEBFF)
val StudioMint = Color(0xFF28C798)
val StudioMintSoft = Color(0xFFDDF7EE)
val StudioSky = Color(0xFF45A8FF)
val StudioSkySoft = Color(0xFFE2F0FF)
val StudioButter = Color(0xFFFBBF24)
val StudioButterSoft = Color(0xFFFFF5D6)

val InkCharcoal = Color(0xFF1E2028)
val InkSlate = Color(0xFF5C6070)
val InkMuted = Color(0xFF8C90A0)

val StudioError = Color(0xFFE54858)
val StudioErrorSoft = Color(0xFFFFE5E8)

@Immutable
data class StudioPalette(
    val isDark: Boolean,
    val background: Color,
    val canvasDeskTop: Color,
    val canvasDeskBottom: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceGlass: Color,
    val well: Color,
    val border: Color,
    val borderHighlight: Color,
    val ink: Color,
    val inkSlate: Color,
    val inkMuted: Color,
    val onAccent: Color,
    val coral: Color,
    val coralSoft: Color,
    val lavender: Color,
    val lavenderSoft: Color,
    val mint: Color,
    val mintSoft: Color,
    val sky: Color,
    val skySoft: Color,
    val butter: Color,
    val butterSoft: Color,
    val error: Color,
    val errorSoft: Color
)

// Obsidian Atelier Dark Studio Palette
val ObsidianDarkPalette = StudioPalette(
    isDark = true,
    background = Color(0xFF0A0B10),
    canvasDeskTop = Color(0xFF07080D),
    canvasDeskBottom = Color(0xFF121521),
    surface = Color(0xFF131621),
    surfaceElevated = Color(0xFF1A1E2D),
    surfaceGlass = Color(0xEB151825),
    well = Color(0xFF0D1018),
    border = Color(0xFF272D40),
    borderHighlight = Color(0x1CFFFFFF),
    ink = Color(0xFFF3F5FA),
    inkSlate = Color(0xFFA3AAC0),
    inkMuted = Color(0xFF6B728A),
    onAccent = Color(0xFFFFFFFF),
    coral = Color(0xFFFF6D5A),
    coralSoft = Color(0xFF361D22),
    lavender = Color(0xFF9687FF),
    lavenderSoft = Color(0xFF241F42),
    mint = Color(0xFF2DD4A3),
    mintSoft = Color(0xFF123029),
    sky = Color(0xFF52B5FF),
    skySoft = Color(0xFF152A40),
    butter = Color(0xFFFBBF24),
    butterSoft = Color(0xFF332612),
    error = Color(0xFFFF5E6E),
    errorSoft = Color(0xFF3A1820)
)

// Warm Editorial Light Studio Palette
val EditorialLightPalette = StudioPalette(
    isDark = false,
    background = Color(0xFFFAF6EE),
    canvasDeskTop = Color(0xFFEFE9DE),
    canvasDeskBottom = Color(0xFFE5DDD0),
    surface = Color(0xFFFFFDF9),
    surfaceElevated = Color(0xFFFFFFFF),
    surfaceGlass = Color(0xF2FFFDF9),
    well = Color(0xFFF1EBE0),
    border = Color(0xFFE2D9CB),
    borderHighlight = Color(0x99FFFFFF),
    ink = Color(0xFF1E2028),
    inkSlate = Color(0xFF5A5E70),
    inkMuted = Color(0xFF8C90A2),
    onAccent = Color(0xFFFFFFFF),
    coral = Color(0xFFFF6B5B),
    coralSoft = Color(0xFFFFE7E3),
    lavender = Color(0xFF7E6BFF),
    lavenderSoft = Color(0xFFEEEBFF),
    mint = Color(0xFF23B98E),
    mintSoft = Color(0xFFDDF7EE),
    sky = Color(0xFF3E9BFF),
    skySoft = Color(0xFFE2F0FF),
    butter = Color(0xFFF59E0B),
    butterSoft = Color(0xFFFFF5D6),
    error = Color(0xFFD93D4C),
    errorSoft = Color(0xFFFFE5E8)
)

// Curated drawing swatches
val StudioSwatches = listOf(
    "#1E2028", // Charcoal Ink
    "#FF6D5A", // Coral
    "#FF9F43", // Tangerine
    "#FFD15C", // Butter Yellow
    "#2DD4A3", // Fresh Mint
    "#52B5FF", // Sky Blue
    "#9687FF", // Iris Lavender
    "#FF6BB5", // Bubblegum Pink
    "#8D5B4C", // Warm Earth
    "#FFFFFF", // Pure White
)
