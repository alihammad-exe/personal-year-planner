package com.agon.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agon.app.R
import com.agon.app.domain.Priority

private val Figtree = FontFamily(
    Font(R.font.figtree_400, FontWeight.Normal), Font(R.font.figtree_500, FontWeight.Medium),
    Font(R.font.figtree_600, FontWeight.SemiBold), Font(R.font.figtree_700, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(fontFamily = Figtree, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val Type = Typography(
    displaySmall = style(34, 40, FontWeight.SemiBold), headlineMedium = style(26, 32, FontWeight.SemiBold), headlineSmall = style(22, 28, FontWeight.SemiBold),
    titleLarge = style(20, 26, FontWeight.SemiBold), titleMedium = style(16, 22, FontWeight.SemiBold), titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal), bodyMedium = style(14, 21, FontWeight.Normal), bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.SemiBold), labelMedium = style(12, 16, FontWeight.Medium), labelSmall = style(11, 14, FontWeight.Medium),
)

private val PlannerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp),
)

val LocalDark = staticCompositionLocalOf { false }

@Composable
fun PlannerTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) MidnightDark else CalmLight, typography = Type, shapes = PlannerShapes, content = content)
    }
}

fun parseHex(hex: String): Color = runCatching { Color(0xFF000000 or hex.removePrefix("#").toLong(16)) }.getOrDefault(Color(0xFF5B6FB5))

/** A user colour adapted to the theme so it stays legible on both backgrounds. */
@Composable
@ReadOnlyComposable
fun itemColor(hex: String): Color = parseHex(hex).let { if (LocalDark.current) lerp(it, Color.White, 0.32f) else it }

/** The pastel (light) or deep (dark) companion used behind content. */
@Composable
@ReadOnlyComposable
fun itemSoft(hex: String): Color = lerp(MaterialTheme.colorScheme.background, parseHex(hex), if (LocalDark.current) 0.30f else 0.17f)

@Composable
@ReadOnlyComposable
fun priorityColor(p: Priority): Color = when (p) {
    Priority.LOW -> itemColor("#6B7785")
    Priority.MEDIUM -> itemColor("#3E7CB0")
    Priority.HIGH -> itemColor("#B5740F")
    Priority.URGENT -> MaterialTheme.colorScheme.error
}
