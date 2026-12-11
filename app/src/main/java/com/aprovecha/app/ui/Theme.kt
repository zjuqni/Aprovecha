package com.aprovecha.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aprovecha.app.R

private val Light = lightColorScheme(
    primary = Color(0xFFA63829), onPrimary = Color(0xFFFFFBF6),
    primaryContainer = Color(0xFFF9DDD4), onPrimaryContainer = Color(0xFF61291D),
    secondary = Color(0xFF3F5544), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2EBCF), onSecondaryContainer = Color(0xFF26392F),
    tertiary = Color(0xFF80501C), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF9E1AC), onTertiaryContainer = Color(0xFF4E351A),
    background = Color(0xFFFBF6EA), onBackground = Color(0xFF253048),
    surface = Color(0xFFFFFCF3), onSurface = Color(0xFF253048), onSurfaceVariant = Color(0xFF575964),
    surfaceContainerLowest = Color(0xFFFFFEFB), surfaceContainerLow = Color(0xFFF7EFDE),
    surfaceContainer = Color(0xFFF3E9D5), surfaceContainerHigh = Color(0xFFEEE1CA),
    surfaceContainerHighest = Color(0xFFEDE0C8),
    error = Color(0xFF972B3A), errorContainer = Color(0xFFFFE4E5), onErrorContainer = Color(0xFF711F2A),
    outline = Color(0xFF7D7164), outlineVariant = Color(0xFFDCD0BC),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFFB4A0), onPrimary = Color(0xFF591E15),
    primaryContainer = Color(0xFF5F2E28), onPrimaryContainer = Color(0xFFFFDAD0),
    secondary = Color(0xFFB9CEA9), onSecondary = Color(0xFF253625),
    secondaryContainer = Color(0xFF364838), onSecondaryContainer = Color(0xFFDEEBCF),
    tertiary = Color(0xFFF6C481), onTertiary = Color(0xFF462C13),
    tertiaryContainer = Color(0xFF4F3B29), onTertiaryContainer = Color(0xFFFFDFAB),
    background = Color(0xFF1B202A), onBackground = Color(0xFFF6EDDC),
    surface = Color(0xFF242A36), onSurface = Color(0xFFF6EDDC), onSurfaceVariant = Color(0xFFCAC5BE),
    surfaceContainerLowest = Color(0xFF151A22), surfaceContainerLow = Color(0xFF202632),
    surfaceContainer = Color(0xFF2B303C), surfaceContainerHigh = Color(0xFF363944),
    surfaceContainerHighest = Color(0xFF3E414C),
    error = Color(0xFFFFB5BD), errorContainer = Color(0xFF602C38), onErrorContainer = Color(0xFFFFDBDF),
    outline = Color(0xFF9B9389), outlineVariant = Color(0xFF494B54),
)

private val MarketTitle = FontFamily(Font(R.font.fraunces_display))
private val StandardType = Typography()
private val AprovechaType = StandardType.copy(
    displaySmall = StandardType.displaySmall.copy(fontFamily = MarketTitle, fontSize = 42.sp, lineHeight = 43.sp,
        letterSpacing = (-1.3).sp),
    headlineLarge = StandardType.headlineLarge.copy(fontFamily = MarketTitle, fontSize = 33.sp,
        lineHeight = 37.sp, letterSpacing = (-0.8).sp),
    headlineMedium = StandardType.headlineMedium.copy(fontFamily = MarketTitle, fontSize = 27.sp, lineHeight = 31.sp),
    headlineSmall = StandardType.headlineSmall.copy(fontFamily = MarketTitle, fontSize = 21.sp, lineHeight = 25.sp),
    titleLarge = StandardType.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = StandardType.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private val AprovechaShapes = Shapes(
    small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun AprovechaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AprovechaType, shapes = AprovechaShapes, content = content)
}
