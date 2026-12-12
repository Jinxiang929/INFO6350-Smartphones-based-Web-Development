package com.example.oneconnect.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF2449C1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4EAFF),
    onPrimaryContainer = Color(0xFF152C78),
    secondary = Color(0xFF495877),
    secondaryContainer = Color(0xFFE8EDF9),
    onSecondaryContainer = Color(0xFF243557),
    tertiaryContainer = Color(0xFFDDF5E8),
    onTertiaryContainer = Color(0xFF135333),
    background = Color(0xFFF3F6FC),
    onBackground = Color(0xFF17243A),
    surface = Color.White,
    onSurface = Color(0xFF17243A),
    surfaceVariant = Color(0xFFE9EEF8),
    onSurfaceVariant = Color(0xFF4A5871),
    surfaceContainer = Color(0xFFEFF3FB),
    surfaceContainerHigh = Color(0xFFE7EDF8),
    outline = Color(0xFF687893),
    outlineVariant = Color(0xFFD5DFEF),
    error = Color(0xFFAE263C),
    errorContainer = Color(0xFFFCE7EA),
    onErrorContainer = Color(0xFF78162A)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB6C6FF),
    onPrimary = Color(0xFF10255F),
    primaryContainer = Color(0xFF233775),
    onPrimaryContainer = Color(0xFFE5EBFF),
    secondary = Color(0xFFBFC9E4),
    secondaryContainer = Color(0xFF2B3953),
    onSecondaryContainer = Color(0xFFE1E9FB),
    tertiaryContainer = Color(0xFF153C2C),
    onTertiaryContainer = Color(0xFFA7EAC5),
    background = Color(0xFF111927),
    onBackground = Color(0xFFE6EEFC),
    surface = Color(0xFF192437),
    onSurface = Color(0xFFE6EEFC),
    surfaceVariant = Color(0xFF25334C),
    onSurfaceVariant = Color(0xFFBDCAE1),
    surfaceContainer = Color(0xFF1F2B41),
    surfaceContainerHigh = Color(0xFF26344D),
    outline = Color(0xFF98AAD0),
    outlineVariant = Color(0xFF3B4B69),
    error = Color(0xFFFFB3BF),
    errorContainer = Color(0xFF582534),
    onErrorContainer = Color(0xFFFFD9E0)
)

private val AppTypography = Typography.copy(
    headlineMedium = Typography.headlineMedium.copy(
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.7).sp
    ),
    headlineSmall = Typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = Typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = Typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OneConnectTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background, content = content)
    }
}
