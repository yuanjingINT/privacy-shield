package org.tuxai.shield.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF136B4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA8F2D2),
    onPrimaryContainer = Color(0xFF002116),
    secondary = Color(0xFF4C6358),
    secondaryContainer = Color(0xFFCEE9D9),
    onSecondaryContainer = Color(0xFF092016),
    surface = Color(0xFFFBFDF8),
    surfaceVariant = Color(0xFFDCE5DC),
    onSurface = Color(0xFF191C1A),
    onSurfaceVariant = Color(0xFF404943),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8CD5B7),
    onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF005138),
    onPrimaryContainer = Color(0xFFA8F2D2),
    secondary = Color(0xFFB3CCBD),
    secondaryContainer = Color(0xFF344D41),
    onSecondaryContainer = Color(0xFFCEE9D9),
    surface = Color(0xFF101512),
    surfaceVariant = Color(0xFF404943),
    onSurface = Color(0xFFE1E3DE),
    onSurfaceVariant = Color(0xFFC0C9C1),
)

@Composable
fun ShieldTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content,
    )
}
