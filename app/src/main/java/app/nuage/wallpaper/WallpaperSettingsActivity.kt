package app.nuage.wallpaper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.nuage.NuageApp
import app.nuage.ui.LocalBottomPad
import app.nuage.ui.NuageTheme
import app.nuage.ui.SubPage
import app.nuage.ui.SystemBars
import app.nuage.ui.WallpaperSection

/** Ouvert depuis le sélecteur de fonds d'écran d'Android (« Paramètres »). */
class WallpaperSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = (application as NuageApp).store
        setContent {
            NuageTheme {
                SystemBars()
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
                    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp
                    CompositionLocalProvider(LocalBottomPad provides low) {
                        Box(Modifier.widthIn(max = 720.dp)) { SubPage("Fond d'écran", onBack = ::finish) { WallpaperSection(store) } }
                    }
                }
            }
        }
    }
}
