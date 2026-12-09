package com.frenchprep.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ======================= Colours =======================
// Calm "study desk" palette: ink blue for action, warm paper background, Canada red used sparingly as an accent.

private val Light = lightColorScheme(
    primary = Color(0xFF1E4D8C), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7F7), onPrimaryContainer = Color(0xFF0E2A52),
    secondary = Color(0xFF55607A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F2), onSecondaryContainer = Color(0xFF1C2638),
    tertiary = Color(0xFFC62839), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE4E6), onTertiaryContainer = Color(0xFF5C0A14),
    background = Color(0xFFF6F5F1), onBackground = Color(0xFF1A1C20),
    surface = Color(0xFFF6F5F1), onSurface = Color(0xFF1A1C20),
    surfaceVariant = Color(0xFFE7E5DF), onSurfaceVariant = Color(0xFF5A5F69),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFAF7),
    surfaceContainer = Color(0xFFF1F0EB), surfaceContainerHigh = Color(0xFFEBEAE4),
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF8C9099), outlineVariant = Color(0xFFDDDAD2),
    error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9C7F5), onPrimary = Color(0xFF0B2547),
    primaryContainer = Color(0xFF1F3D66), onPrimaryContainer = Color(0xFFD6E4FA),
    secondary = Color(0xFFBCC5D6), onSecondary = Color(0xFF263042),
    secondaryContainer = Color(0xFF2C3545), onSecondaryContainer = Color(0xFFDCE3EF),
    tertiary = Color(0xFFFFB3B5), onTertiary = Color(0xFF5C0A14),
    tertiaryContainer = Color(0xFF6E1A24), onTertiaryContainer = Color(0xFFFFDADB),
    background = Color(0xFF10141B), onBackground = Color(0xFFE3E5EA),
    surface = Color(0xFF10141B), onSurface = Color(0xFFE3E5EA),
    surfaceVariant = Color(0xFF2A313D), onSurfaceVariant = Color(0xFFA9AFBB),
    surfaceContainerLowest = Color(0xFF0C1016), surfaceContainerLow = Color(0xFF141922),
    surfaceContainer = Color(0xFF171C26), surfaceContainerHigh = Color(0xFF1A202B),
    surfaceContainerHighest = Color(0xFF1E2532),
    outline = Color(0xFF7B828F), outlineVariant = Color(0xFF303846),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

private val AppType = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(lineHeight = 25.sp),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, typography = AppType, content = content)

// ======================= Level colours =======================

/** A colour per CEFR level, so the level reads at a glance. */
@Composable
fun levelColor(level: String): Color {
    val dark = MaterialTheme.colorScheme.background.red < 0.3f
    return when (level) {
        "A1" -> if (dark) Color(0xFF6FD3A0) else Color(0xFF1C7C54)
        "A2" -> if (dark) Color(0xFF5ECFD6) else Color(0xFF0E7C86)
        "B1" -> if (dark) Color(0xFF8DB8FF) else Color(0xFF1E5BB8)
        "B2" -> if (dark) Color(0xFFC2A2FF) else Color(0xFF6B3FC0)
        "C1", "C2" -> if (dark) Color(0xFFFFB27A) else Color(0xFFB0510F)
        "EXAM" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
}

/** Small tinted pill: a level ("B1") gets its level colour, anything else ("Best 80%") a neutral one. */
@Composable
fun Pill(text: String, color: Color = levelColor(text)) {
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 4.dp))
}

// ======================= Answer options =======================

/** State of one answer option: not answered yet, the right answer, the wrong pick, or another option after answering. */
enum class Opt { Idle, Right, Wrong, Dim }

/** One multiple-choice option with a letter bubble; turns green / red after answering. */
@Composable
fun OptionRow(index: Int, text: String, state: Opt, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val accent = when (state) { Opt.Right -> Good; Opt.Wrong -> Bad; else -> cs.outline }
    val bg = when (state) { Opt.Right -> Good.copy(alpha = 0.10f); Opt.Wrong -> Bad.copy(alpha = 0.10f); else -> cs.surfaceContainerHighest }
    val border = when (state) { Opt.Right, Opt.Wrong -> BorderStroke(2.dp, accent); else -> BorderStroke(1.dp, cs.outlineVariant) }
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(bg).border(border, MaterialTheme.shapes.small)
            .clickable(enabled = state == Opt.Idle, onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(if (state == Opt.Right || state == Opt.Wrong) accent else cs.secondaryContainer),
            contentAlignment = Alignment.Center) {
            Text(when (state) { Opt.Right -> "✓"; Opt.Wrong -> "✕"; else -> ('A' + index).toString() },
                style = MaterialTheme.typography.labelLarge,
                color = if (state == Opt.Right || state == Opt.Wrong) Color.White else cs.onSecondaryContainer)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge,
            color = if (state == Opt.Dim) cs.onSurfaceVariant else cs.onSurface, modifier = Modifier.weight(1f))
    }
}

fun optState(i: Int, picked: Int, right: Int) = when {
    picked < 0 -> Opt.Idle
    i == right -> Opt.Right
    i == picked -> Opt.Wrong
    else -> Opt.Dim
}

/** Text style for the small all-caps section headings. */
@Composable
fun eyebrow(): TextStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
