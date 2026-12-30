package ir.rakhsh.dl.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Signal Room palette (aligned with the NetGozar style reference): deep navy glass in the
 * dark, airy cool mist in the light, teal → cyan → blue as the one alive accent, violet and
 * amber kept as quiet secondary/tertiary marks.
 */
val Teal = Color(0xFF0E9A8E)
val TealSoft = Color(0xFFDDF5F1)
/** The cyan bridge between teal and blue in the signature gradient. */
val Cyan = Color(0xFF0A87A6)
/** The far end of the signature primary gradient; teal flows into this blue. */
val SoftBlue = Color(0xFF2F6FEB)
val Lavender = Color(0xFF7448D8)
val LavenderSoft = Color(0xFFEEE6FF)
val Apricot = Color(0xFFBE7503)

// Light
val LightPrimary = Teal
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = TealSoft
val LightOnPrimaryContainer = Color(0xFF06302C)
val LightSecondary = Cyan
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFD7F1F7)
val LightOnSecondaryContainer = Color(0xFF06323E)
val LightTertiary = Apricot
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFFFEDD6)
val LightOnTertiaryContainer = Color(0xFF47280A)
val LightBackground = Color(0xFFF3F7FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF7FAFE)
val LightOnSurface = Color(0xFF0C1B2A)
val LightOnSurfaceVariant = Color(0xFF51687E)
val LightOutline = Color(0xFF8AA3BC)
val LightOutlineVariant = Color(0xFFDCE7F2)
val LightError = Color(0xFFD32E4B)

// Dark
val DarkPrimary = Color(0xFF2DD4BF)
val DarkOnPrimary = Color(0xFF041820)
val DarkPrimaryContainer = Color(0xFF16304A)
val DarkOnPrimaryContainer = Color(0xFFFDF6EC)
val DarkSecondary = Color(0xFF22D3EE)
val DarkOnSecondary = Color(0xFF041820)
val DarkSecondaryContainer = Color(0xFF0E3B4A)
val DarkOnSecondaryContainer = Color(0xFFCFF7FF)
val DarkTertiary = Color(0xFFFFB020)
val DarkOnTertiary = Color(0xFF3A2200)
val DarkTertiaryContainer = Color(0xFF5C3306)
val DarkOnTertiaryContainer = Color(0xFFFFE1BE)
val DarkBackground = Color(0xFF04080F)
val DarkSurface = Color(0xFF0B1728)
val DarkSurfaceVariant = Color(0xFF102338)
val DarkOnSurface = Color(0xFFEAF4FF)
val DarkOnSurfaceVariant = Color(0xFF93AEC8)
val DarkOutline = Color(0x4278B4E1)
val DarkOutlineVariant = Color(0x2178B4E1)
val DarkError = Color(0xFFFF5470)
val DarkOnError = Color(0xFF2A0000)

// Pure black variant
val AmoledBackground = Color(0xFF000000)
val AmoledSurface = Color(0xFF080B0F)
val AmoledSurfaceVariant = Color(0xFF161D27)

/** Text drawn on the teal → cyan → blue gradient button: dark in dark mode. */
val DarkOnAccent = Color(0xFF041820)