package app.rollbook.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.rollbook.R
import app.rollbook.core.model.RollColour

/**
 * The Helios look, after the Helios 44-2: anodised black body, paint-filled white engraving, grey scale marks,
 * a red working index (used for the index and the Log button and nothing else) and edge-print ochre for numbers.
 */
@Immutable
data class Palette(
    val body: Color,
    val panel: Color,
    val well: Color,
    val rule: Color,
    val engraving: Color,
    val scale: Color,
    val index: Color,
    val edgePrint: Color,
)

val Helios = Palette(
    body = Color(0xFF111112),
    panel = Color(0xFF1B1B1C),
    well = Color(0xFF0A0A0B),
    rule = Color(0xFF2A2A2B),
    engraving = Color(0xFFF2F1EC),
    scale = Color(0xFF8F8E89),
    index = Color(0xFFE8553D),
    edgePrint = Color(0xFFD9A441),
)

val PtSansNarrow = FontFamily(
    Font(R.font.pt_sans_narrow_regular, FontWeight.Normal),
    Font(R.font.pt_sans_narrow_bold, FontWeight.Bold),
)

/** For the user's own words: notes and places. */
val Newsreader = FontFamily(Font(R.font.newsreader_italic, FontWeight.Normal, FontStyle.Italic))

/** Text styles named after what they are on the lens, not after Material roles. */
object Engraving {
    /** Small caps labels with wide tracking: SHUTTER · AUTO, tab names. */
    val label = TextStyle(fontFamily = PtSansNarrow, fontSize = 12.sp, letterSpacing = 0.16.em)
    /** Values on the scales. */
    val scale = TextStyle(fontFamily = PtSansNarrow, fontSize = 15.sp)
    val value = TextStyle(fontFamily = PtSansNarrow, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    /** Big numbers: the roll number on New roll, the reading. */
    val big = TextStyle(fontFamily = PtSansNarrow, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    /** Frame and roll numbers in edge-print ochre. */
    val edgePrint = TextStyle(fontFamily = PtSansNarrow, fontSize = 12.sp, letterSpacing = 0.18.em)
    val note = TextStyle(fontFamily = Newsreader, fontStyle = FontStyle.Italic, fontSize = 17.sp)
}

fun RollColour.toColor(): Color = when (this) {
    RollColour.OCHRE -> Color(0xFFD9A441)
    RollColour.RED -> Color(0xFFC8553D)
    RollColour.ORANGE -> Color(0xFFE08A3C)
    RollColour.GREEN -> Color(0xFF6E9E5A)
    RollColour.BLUE -> Color(0xFF5B83B0)
    RollColour.VIOLET -> Color(0xFF8C6BAE)
    RollColour.GREY -> Color(0xFF8F8E89)
    RollColour.WHITE -> Color(0xFFF2F1EC)
}

val LocalPalette = staticCompositionLocalOf { Helios }

@Composable
fun RollbookTheme(content: @Composable () -> Unit) {
    val p = Helios
    // Material is only here for the few stock components we still use (text fields, sheets); colours map onto Helios.
    val scheme = darkColorScheme(
        primary = p.engraving,
        onPrimary = p.body,
        secondary = p.edgePrint,
        background = p.body,
        onBackground = p.engraving,
        surface = p.panel,
        onSurface = p.engraving,
        onSurfaceVariant = p.scale,
        outline = p.rule,
        error = p.index,
    )
    val type = Typography(
        bodyLarge = Engraving.scale,
        bodyMedium = Engraving.scale.copy(fontSize = 14.sp),
        labelSmall = Engraving.label,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
