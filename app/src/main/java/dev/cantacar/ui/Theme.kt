package dev.cantacar.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.cantacar.R

/** Colori del marchio CantaCar. */
object Brand {
    val Blu = Color(0xFF1F5FA8)
    val BluScuro = Color(0xFF123A6B)
    val BluChiaro = Color(0xFF9CC7FF)
    val Corallo = Color(0xFFFF7A59)

    /** In scadenza. */
    val Giallo = Color(0xFFFFD166)

    /** Solo per ciò che è scaduto: gli errori dei moduli usano `colorScheme.error`, che non è rosso. */
    val Rosso = Color(0xFFE02D3C)
}

private val LightColors = lightColorScheme(
    primary = Brand.Blu,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4EDF8),
    onPrimaryContainer = Brand.BluScuro,
    secondary = Brand.Corallo,
    onSecondary = Color(0xFF3A1206),
    secondaryContainer = Color(0xFFE4EDF8),
    onSecondaryContainer = Brand.BluScuro,
    background = Color(0xFFF3F5F8),
    onBackground = Color(0xFF14233A),
    surface = Color(0xFFF3F5F8),
    onSurface = Color(0xFF14233A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF4A5A70),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FAFC),
    surfaceContainer = Color(0xFFEDF1F6),
    surfaceContainerHigh = Color(0xFFE6ECF3),
    surfaceContainerHighest = Color(0xFFDFE6EF),
    inverseSurface = Color(0xFF14233A),
    inverseOnSurface = Color.White,
    inversePrimary = Brand.BluChiaro,
    outline = Color(0xFF8796A9),
    outlineVariant = Color(0xFFD2DBE6),
    error = Color(0xFFA8431F),
)

private val DarkColors = darkColorScheme(
    primary = Brand.BluChiaro,
    onPrimary = Color(0xFF0A2547),
    primaryContainer = Color(0xFF1B4377),
    onPrimaryContainer = Color(0xFFDCEAFB),
    secondary = Color(0xFFFF9F85),
    onSecondary = Color(0xFF4A1405),
    secondaryContainer = Color(0xFF1B4377),
    onSecondaryContainer = Color(0xFFDCEAFB),
    background = Color(0xFF0B121C),
    onBackground = Color(0xFFE2E9F2),
    surface = Color(0xFF0B121C),
    onSurface = Color(0xFFE2E9F2),
    surfaceVariant = Color(0xFF243142),
    onSurfaceVariant = Color(0xFFB3C0D0),
    surfaceContainerLowest = Color(0xFF070C13),
    surfaceContainerLow = Color(0xFF111A26),
    surfaceContainer = Color(0xFF17212E),
    surfaceContainerHigh = Color(0xFF1F2B3A),
    surfaceContainerHighest = Color(0xFF283648),
    inverseSurface = Color(0xFFE2E9F2),
    inverseOnSurface = Color(0xFF14233A),
    inversePrimary = Brand.Blu,
    outline = Color(0xFF6D7E93),
    outlineVariant = Color(0xFF2E3C4E),
    error = Color(0xFFFFB59C),
)

private val AppTypography = Typography().let { base ->
    base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Tema dell'app: palette fissa del marchio, niente colori dinamici di sistema. */
@Composable
fun CantaCarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}

/**
 * Font dei titoli: Baloo 2 Bold (SIL OFL, licenza in `fonts/OFL-Baloo2.txt`), come CantaCard ma con
 * cifre, segni e lettere accentate, perché scrive anche il nome dell'auto.
 */
val TitleFont = FontFamily(Font(R.font.baloo2_bold, FontWeight.Bold))

/** Intestazione: blu pieno del marchio, più scuro col tema scuro. */
val headerColor: Color
    @Composable @ReadOnlyComposable
    get() = if (isSystemInDarkTheme()) Brand.BluScuro else Brand.Blu

/** Riquadri: bianchi sullo sfondo chiaro, più chiari dello sfondo nel tema scuro. Niente ombre. */
val cardColor: Color
    @Composable @ReadOnlyComposable
    get() = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest
