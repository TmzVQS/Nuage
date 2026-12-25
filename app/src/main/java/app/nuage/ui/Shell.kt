package app.nuage.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* La barre d'onglets flottante (téléphone), la colonne de gauche (grand écran), et le verre dépoli qui va avec. */

enum class Tab(val label: String, val icon: ImageVector) {
    WEATHER("Météo", Icons.Rounded.Cloud), PLACES("Villes", Icons.Rounded.LocationCity),
    SETTINGS("Réglages", Icons.Rounded.Settings), RADAR("Radar", Icons.Rounded.Map),
}

private val canBlur = android.os.Build.VERSION.SDK_INT >= 31

/** Ce qui se voit à travers le verre. */
fun Modifier.glassSource(layer: GraphicsLayer): Modifier = if (!canBlur) this else drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/**
 * Verre dépoli : le contenu derrière, flouté (Android 12 et plus), sous un voile de la couleur des cartes.
 * [source] null : voile uni, sans flou. C'est le cas sur le ciel animé et le radar, où flouter chaque image userait la batterie.
 */
@Composable
fun Modifier.glass(source: GraphicsLayer?, shape: Shape): Modifier {
    val dark = isDark()
    val veil = if (dark) Color(0xFF28282B) else Color.White
    val layer = source.takeIf { canBlur }
    val blur = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return shadow(14.dp, shape, ambientColor = Color.Black.copy(.35f), spotColor = Color.Black.copy(.35f)).clip(shape)
        .onGloballyPositioned { at = it.positionInRoot() }
        .drawBehind {
            if (layer != null) {
                val r = 18.dp.toPx()
                blur.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                blur.record { translate(-at.x, -at.y) { drawLayer(layer) } }
                drawRect(if (dark) Color.Black else Color.White); drawLayer(blur)
            }
            drawRect(veil.copy(alpha = if (layer != null) .82f else .98f))
        }
        .border(.5.dp, if (dark) Color.White.copy(alpha = .14f) else Color.Black.copy(alpha = .06f), shape)
}

@Composable
private fun RowScope.TabItem(t: Tab, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val alone = t == Tab.RADAR
    val bg by animateColorAsState(when { !on -> Color.Transparent; alone -> c.primary; else -> Color(0xFF767680).copy(alpha = if (isDark()) .30f else .13f) }, label = "onglet")
    val fg = when { !on -> c.onSurface; alone -> c.onPrimary; else -> c.primary }
    Box(Modifier.weight(1f).fillMaxHeight().press(src).clip(RoundedCornerShape(50)).background(bg)
        .selectable(on, src, null, role = Role.Tab, onClick = onClick), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(t.icon, null, Modifier.size(24.dp), tint = fg)
            BasicText(t.label, maxLines = 1, softWrap = false, style = TextStyle(color = fg, fontWeight = FontWeight.SemiBold),
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = .5.sp), modifier = Modifier.height(15.dp))
        }
    }
}

/** Barre flottante : trois onglets dans une capsule, le radar à part. */
@Composable
fun FloatingTabs(tab: Tab, source: GraphicsLayer?, modifier: Modifier = Modifier, onTab: (Tab) -> Unit) {
    Row(modifier.padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth().height(62.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f).fillMaxHeight().glass(source, RoundedCornerShape(50)).padding(4.dp)) {
            Tab.entries.filter { it != Tab.RADAR }.forEach { t -> TabItem(t, tab == t) { onTab(t) } }
        }
        Row(Modifier.width(76.dp).fillMaxHeight().glass(source, RoundedCornerShape(50)).padding(4.dp)) { TabItem(Tab.RADAR, tab == Tab.RADAR) { onTab(Tab.RADAR) } }
    }
}

/** Grand écran (tablette, pliant ouvert) : les onglets dans une colonne à gauche. */
@Composable
fun SideTabs(tab: Tab, onTab: (Tab) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxHeight().width(232.dp).background(c.surfaceContainerLow).statusBarsPadding().padding(horizontal = 12.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Nuage", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
        Tab.entries.forEach { t ->
            val on = tab == t
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) c.surfaceContainerHigh else Color.Transparent)
                .selectable(on, role = Role.Tab) { onTab(t) }.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(t.icon, null, Modifier.size(23.dp), tint = c.primary); Spacer(Modifier.width(12.dp))
                Text(t.label, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
            }
        }
    }
}
