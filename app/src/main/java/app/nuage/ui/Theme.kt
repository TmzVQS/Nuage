package app.nuage.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.NuageApp

/** Clair ou sombre, selon le réglage Apparence (par défaut : comme le téléphone). */
@Composable
fun NuageTheme(content: @Composable () -> Unit) {
    val theme by (LocalContext.current.applicationContext as NuageApp).store.theme.collectAsStateWithLifecycle()
    val dark = when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) NuageDark else NuageLight, typography = NuageType) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, LocalTextStyle provides NuageType.bodyLarge, content = content)
    }
}

/** Icônes du haut et du bas de l'écran (heure, batterie) : claires sur un ciel ou un fond noir, sombres sur un fond clair. */
@Composable
fun SystemBars(onDark: Boolean = isDark()) {
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        WindowCompat.getInsetsController((view.context as Activity).window, view).apply {
            isAppearanceLightStatusBars = !onDark
            isAppearanceLightNavigationBars = !onDark
        }
    }
}
