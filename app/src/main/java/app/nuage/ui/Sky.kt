package app.nuage.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.cos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import app.nuage.data.Forecast
import app.nuage.data.WeatherCodes
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Ambiance du ciel : moment de la journée et temps qu'il fait. */
data class SkyMood(
    val kind: WeatherCodes.Kind, val phase: Phase,
    /** Code précis (bruine légère ou forte, averses, grêle…) : chaque temps a son dessin. */
    val code: Int = usualCode(kind),
    /** Vent fort ou rafales : nuages rapides, pluie penchée, souffles de vent. */
    val windy: Boolean = false,
) {
    enum class Phase { DAY, GOLDEN, NIGHT }

    /** 0 = faible, 1 = normal, 2 = fort. */
    val level: Int get() = when (code) {
        51, 56, 61, 66, 71, 77, 80, 85 -> 0
        55, 57, 65, 67, 75, 82, 86, 99 -> 2
        else -> 1
    }
    val hail: Boolean get() = code == 96 || code == 99
    val rime: Boolean get() = code == 48

    companion object {
        private fun usualCode(k: WeatherCodes.Kind) = when (k) {
            WeatherCodes.Kind.CLEAR -> 0; WeatherCodes.Kind.PARTLY -> 2; WeatherCodes.Kind.CLOUDY -> 3; WeatherCodes.Kind.FOG -> 45
            WeatherCodes.Kind.DRIZZLE -> 53; WeatherCodes.Kind.RAIN -> 63; WeatherCodes.Kind.FREEZING -> 66; WeatherCodes.Kind.SNOW -> 73
            WeatherCodes.Kind.SHOWERS -> 81; WeatherCodes.Kind.STORM -> 95
        }
    }
}

fun moodOf(f: Forecast?): SkyMood {
    if (f == null) return SkyMood(WeatherCodes.Kind.CLOUDY, SkyMood.Phase.DAY)
    val c = f.current
    val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
    fun near(t: LocalDateTime?) = t != null && abs(java.time.Duration.between(t, c.time).toMinutes()) <= 50
    val phase = when {
        near(today?.sunrise) || near(today?.sunset) -> SkyMood.Phase.GOLDEN
        c.isDay -> SkyMood.Phase.DAY
        else -> SkyMood.Phase.NIGHT
    }
    return SkyMood(WeatherCodes.kind(c.code), phase, c.code, windy = c.windGusts >= 60 || c.windSpeed >= 40)
}

/** Dégradé du ciel (haut → bas) : une teinte par temps, pour ne pas confondre bruine et pluie, brouillard et ciel couvert… */
fun skyGradient(m: SkyMood): List<Color> {
    val k = m.kind
    val clear = k == WeatherCodes.Kind.CLEAR || k == WeatherCodes.Kind.PARTLY
    if (k == WeatherCodes.Kind.STORM) return if (m.hail) sky(0xFF25303F, 0xFF3A4A5E, 0xFF1A2430) else sky(0xFF2C2A3E, 0xFF3D3852, 0xFF1A1824)
    if (m.phase == SkyMood.Phase.NIGHT) return when (k) {
        WeatherCodes.Kind.CLEAR, WeatherCodes.Kind.PARTLY -> sky(0xFF0B1230, 0xFF1A2550, 0xFF2B3466)
        WeatherCodes.Kind.SHOWERS -> sky(0xFF101A35, 0xFF1D2B4C, 0xFF1A233D)
        WeatherCodes.Kind.FOG -> if (m.rime) sky(0xFF26343F, 0xFF3A4C5A, 0xFF2B3B47) else sky(0xFF2B3136, 0xFF3E454B, 0xFF2D3338)
        WeatherCodes.Kind.DRIZZLE -> sky(0xFF262E37, 0xFF36404A, 0xFF242B33)
        WeatherCodes.Kind.RAIN -> if (m.level == 2) sky(0xFF0B1019, 0xFF151D2A, 0xFF0A0E15) else sky(0xFF121A27, 0xFF1D2838, 0xFF10161F)
        WeatherCodes.Kind.FREEZING -> sky(0xFF102A35, 0xFF1D4250, 0xFF15303B)
        WeatherCodes.Kind.SNOW -> sky(0xFF222D43, 0xFF36445E, 0xFF2E3A50)
        else -> sky(0xFF1C2330, 0xFF2A3342, 0xFF151A23)
    }
    val day = when (k) {
        WeatherCodes.Kind.CLEAR -> sky(0xFF1F63C2, 0xFF3D86DA, 0xFF6FAFEC)
        WeatherCodes.Kind.PARTLY -> if (m.code == 1) sky(0xFF2668BE, 0xFF458BD8, 0xFF78B2EA) else sky(0xFF2E6CB5, 0xFF4F8FD3, 0xFF80B4E6)
        WeatherCodes.Kind.FOG -> if (m.rime) sky(0xFF7B95AA, 0xFF97AEC0, 0xFFB4C5D2) else sky(0xFF878F95, 0xFF9DA4A8, 0xFFB3B8BA)
        // Bruine : clair et voilé ; pluie : ardoise, de plus en plus sombre
        WeatherCodes.Kind.DRIZZLE -> sky(0xFF72838F, 0xFF8B9BA5, 0xFFA5B1B7)
        WeatherCodes.Kind.RAIN -> when (m.level) {
            0 -> sky(0xFF4A5D75, 0xFF5E738A, 0xFF74879B)
            1 -> sky(0xFF3B4D65, 0xFF4D617A, 0xFF62768D)
            else -> sky(0xFF283547, 0xFF37475C, 0xFF48596F)
        }
        WeatherCodes.Kind.SHOWERS -> sky(0xFF37608F, 0xFF5B82AC, 0xFF8DA9C2)
        WeatherCodes.Kind.FREEZING -> sky(0xFF36647A, 0xFF56899C, 0xFF87B2BF)
        WeatherCodes.Kind.SNOW -> sky(0xFF6B829E, 0xFF879DB6, 0xFFB4C3D3)
        else -> sky(0xFF55687F, 0xFF71849A, 0xFF8A9BAE)
    }
    if (m.phase == SkyMood.Phase.DAY) return day
    val glow = if (clear) sky(0xFF3B4E8C, 0xFFB0679A, 0xFFF2A066) else sky(0xFF4A5470, 0xFF8C7484, 0xFFB99382)
    // Lever ou coucher sous un ciel gris : la lueur se mêle à la teinte de ce temps
    return if (clear) glow else glow.zip(day) { g, d -> lerp(d, g, 0.6f) }
}

private fun sky(vararg c: Long) = c.map { Color(it) }

/**
 * Voile sombre des cartes posées sur ce ciel : juste assez épais pour qu'un texte blanc reste net même sur la partie
 * la plus claire (neige, plein soleil), presque transparent la nuit.
 */
fun skyVeil(m: SkyMood): Color {
    val tint = Color(0xFF0A1A2E)
    val lightest = skyGradient(m).maxBy { it.luminance() }
    var a = 0.20f
    while (a < 0.70f && lerp(lightest, tint, a).luminance() > 0.135f) a += 0.02f
    return tint.copy(alpha = a)
}

/**
 * Ciel animé : nuages qui dérivent, pluie, neige, étoiles, éclairs. Rien n'est calculé quand
 * l'écran n'est pas affiché (les animations Compose s'arrêtent avec lui).
 */
@Composable
fun SkyBackground(mood: SkyMood, modifier: Modifier = Modifier, animated: Boolean = true) {
    val colors = skyGradient(mood)
    // Ciel figé (cartes de la liste des villes) : aucune animation, aucun calcul en continu
    val t = remember { mutableFloatStateOf(0.35f) }
    if (animated) LaunchedEffect(mood) {
        // Le rythme suit le temps qu'il fait : fluide pour la pluie et la neige, plus lent pour des nuages
        // qui dérivent (l'œil ne voit pas la différence, le téléphone chauffe bien moins)
        val step = 1000L / skyFps(mood)
        while (true) {
            t.floatValue = withFrameMillis { (it % 60_000L) / 60_000f }
            delay((step - 8).coerceAtLeast(1))
        }
    }
    // Positions des particules tirées une seule fois
    val seeds = remember { List(160) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(colors))) {
        Canvas(Modifier.fillMaxSize().clipToBounds()) { skyLayers(mood, seeds, t.floatValue, cloudStrength = 0.45f) }
    }
}

/** Images par seconde utiles pour ce temps : fluide pour ce qui tombe ou souffle, lent pour ce qui dérive. */
internal fun skyFps(m: SkyMood, falling: Int = 30, drifting: Int = 15, still: Int = drifting): Int = when (m.kind) {
    WeatherCodes.Kind.RAIN, WeatherCodes.Kind.SHOWERS, WeatherCodes.Kind.FREEZING, WeatherCodes.Kind.STORM,
    WeatherCodes.Kind.DRIZZLE, WeatherCodes.Kind.SNOW -> falling
    else -> if (m.windy) falling else if (m.kind == WeatherCodes.Kind.CLEAR) still else drifting
}

/**
 * Couches du ciel (étoiles, soleil, nuages, pluie…) par-dessus le dégradé. Partagées avec le
 * fond d'écran. [sun] : position du soleil (sinon un halo fixe en haut à droite) ;
 * [rainCount] : nombre de gouttes (selon l'intensité de la pluie) ; [behind] : dessiné entre les étoiles et les nuages
 * (la lune) ; [cloudStrength] : nuages plus discrets derrière du texte.
 */
internal fun DrawScope.skyLayers(
    mood: SkyMood, seeds: List<Triple<Float, Float, Float>>, t: Float,
    sun: Offset? = null, rainCount: Int? = null, starsFrac: Float = 0.6f, cloudStrength: Float = 1f,
    behind: DrawScope.() -> Unit = {},
) {
    val k = mood.kind
    val night = mood.phase == SkyMood.Phase.NIGHT
    // Unité de dessin : 1 sur un écran de 1080 points de large
    val u = (minOf(size.width, size.height) / 1080f).coerceIn(0.45f, 1.6f)
    val slant = if (mood.windy) 0.34f else if (k == WeatherCodes.Kind.SHOWERS || k == WeatherCodes.Kind.STORM) 0.16f else 0.06f
    if (night) when (k) {
        WeatherCodes.Kind.CLEAR -> stars(seeds, t, starsFrac, 90, u)
        WeatherCodes.Kind.PARTLY -> stars(seeds, t, starsFrac, if (mood.code == 1) 70 else 45, u)
        WeatherCodes.Kind.SHOWERS -> stars(seeds, t, starsFrac, 16, u)
        else -> Unit
    } else {
        val shine = when (k) {
            WeatherCodes.Kind.CLEAR -> 1f
            WeatherCodes.Kind.PARTLY -> if (mood.code == 1) 0.95f else 0.75f
            WeatherCodes.Kind.SHOWERS -> 0.55f
            WeatherCodes.Kind.FOG -> 0.35f
            else -> 0f
        }
        if (sun != null) { if (shine > 0f) sunDisk(sun, t, golden = mood.phase == SkyMood.Phase.GOLDEN, shine) }
        else if (k == WeatherCodes.Kind.CLEAR || mood.code == 1) sunGlow(t)
        // Averses : le soleil perce, un arc-en-ciel pâle en face de lui
        if (k == WeatherCodes.Kind.SHOWERS && mood.level < 2 && sun != null) rainbow(sun)
    }
    behind()
    cloudLayer(mood, t, night, cloudStrength)
    when (k) {
        WeatherCodes.Kind.FOG -> { mist(t, 0.22f); if (mood.rime) frost(seeds, t, u, all = true) }
        // Bruine : un voile de gouttelettes minuscules et lentes, rien à voir avec les traits de la pluie
        WeatherCodes.Kind.DRIZZLE -> { mist(t, 0.13f); drizzle(seeds, t, 70 + mood.level * 45, slant, u) }
        WeatherCodes.Kind.RAIN -> rain(seeds, t, rainCount ?: (50 + mood.level * 45), 0.026f + mood.level * 0.012f, 1.9f + mood.level * 0.6f, slant, u)
        WeatherCodes.Kind.SHOWERS -> rain(seeds, t, rainCount ?: (45 + mood.level * 40), 0.034f, 2.3f, slant, u)
        WeatherCodes.Kind.FREEZING -> {
            if (mood.code <= 57) drizzle(seeds, t, 75 + mood.level * 40, slant, u) else rain(seeds, t, 45 + mood.level * 20, 0.018f, 2f, slant, u, Color(0xFFE4F8FF))
            frost(seeds, t, u, all = false)
        }
        WeatherCodes.Kind.STORM -> {
            stormGlow(t)
            rain(seeds, t, (rainCount ?: 110).coerceAtLeast(70), 0.044f, 2.6f, slant, u)
            if (mood.hail) hail(seeds, t, u)
            lightning(t, u)
        }
        WeatherCodes.Kind.SNOW -> snow(seeds, t, mood, u)
        else -> if (mood.windy) wind(seeds, t, u)
    }
}

/** Soleil à sa place dans le ciel : halo large, puis disque doux ([shine] : 1 = net, moins = voilé). */
private fun DrawScope.sunDisk(c: Offset, t: Float, golden: Boolean, shine: Float) {
    val pulse = 1f + 0.03f * sin(t * 2 * PI.toFloat() * 6)
    val glow = if (golden) Color(0xFFFFC27A) else Color(0xFFFFF3C4)
    val r = size.width * 0.6f * pulse
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.45f * shine), glow.copy(alpha = 0f)), center = c, radius = r), radius = r, center = c)
    val d = size.width * 0.075f
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f * shine), glow.copy(alpha = 0.8f * shine), glow.copy(alpha = 0f)),
        center = c, radius = d * 1.6f), radius = d * 1.6f, center = c)
}

private fun DrawScope.stars(seeds: List<Triple<Float, Float, Float>>, t: Float, frac: Float, count: Int, u: Float) {
    seeds.take(count).forEachIndexed { i, (x, y, s) ->
        val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin((t * 40 + i) * 2 * PI.toFloat() * (0.3f + s)))
        drawCircle(Color.White.copy(alpha = 0.62f * twinkle), radius = (1.4f + s * 2.2f) * u, center = Offset(x * size.width, y * size.height * frac))
    }
}

private fun DrawScope.sunGlow(t: Float) {
    val pulse = 1f + 0.04f * sin(t * 2 * PI.toFloat() * 6)
    val c = Offset(size.width * 0.82f, size.height * 0.08f)
    drawCircle(Brush.radialGradient(listOf(Color(0x66FFF3C4), Color(0x00FFF3C4)), center = c, radius = size.width * 0.55f * pulse),
        radius = size.width * 0.55f * pulse, center = c)
}

private val RAINBOW = sky(0xFFE5484D, 0xFFF59A3C, 0xFFF7E05A, 0xFF5CC46B, 0xFF4B9DE8, 0xFF7C62D6)

private fun DrawScope.rainbow(sun: Offset) {
    val c = Offset(if (sun.x < size.width / 2) size.width * 0.80f else size.width * 0.20f, size.height * 0.72f)
    val band = size.width * 0.020f
    RAINBOW.forEachIndexed { i, col ->
        val r = size.width * 0.80f - i * band
        // Pâle, et qui se fond vers le bas
        drawCircle(Brush.verticalGradient(listOf(col.copy(alpha = 0.26f), col.copy(alpha = 0f)), startY = c.y - r, endY = c.y), radius = r, center = c,
            style = androidx.compose.ui.graphics.drawscope.Stroke(band * 1.1f))
    }
}

/** Dégradés déjà préparés, centrés sur zéro : on déplace le dessin au lieu de les refaire à chaque image. */
private val soft = object : LinkedHashMap<Triple<Int, Int, Int>, Brush>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Triple<Int, Int, Int>, Brush>) = size > 24
}

/** Nappe floue aplatie : le dégradé est écrasé avec elle, donc il s'efface bien jusqu'au bord (pas d'ovale visible). */
private fun DrawScope.blur(center: Offset, radius: Float, ratio: Float, tint: Color, alpha: Float) {
    val r = radius.toInt().coerceAtLeast(1)
    val brush = synchronized(soft) { soft.getOrPut(Triple(r, tint.toArgb(), (alpha * 100).toInt())) {
        Brush.radialGradient(0f to tint.copy(alpha = alpha), 0.5f to tint.copy(alpha = alpha * 0.45f), 1f to tint.copy(alpha = 0f), center = Offset.Zero, radius = r.toFloat())
    } }
    withTransform({ translate(center.x, center.y); scale(1f, ratio, pivot = Offset.Zero) }) { drawCircle(brush, radius = r.toFloat(), center = Offset.Zero) }
}

/** Beaucoup de traits de même couleur, envoyés en une seule fois (au lieu d'un dessin par trait). */
private class Strokes(max: Int) {
    private val pts = FloatArray(max * 4)
    private var n = 0
    fun add(x0: Float, y0: Float, x1: Float, y1: Float) {
        if (n + 4 > pts.size) return
        pts[n++] = x0; pts[n++] = y0; pts[n++] = x1; pts[n++] = y1
    }
    fun draw(scope: DrawScope, color: Color, width: Float) {
        if (n == 0) return
        val p = strokePaint
        p.color = color.toArgb(); p.strokeWidth = width
        scope.drawIntoCanvas { it.nativeCanvas.drawLines(pts, 0, n, p) }
    }
}
private val strokePaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE } }

/** Un nuage : hauteur (part de l'écran), largeur (part de la largeur), départ, vitesse (tours par minute, entière : pas de saut), forme. */
private class Cloud(val y: Float, val w: Float, val start: Float, val speed: Int, val shape: Int)

private val FEW = listOf(Cloud(0.17f, 0.46f, 0.55f, 1, 0), Cloud(0.31f, 0.34f, 0.15f, 1, 1))
private val SOME = listOf(Cloud(0.12f, 0.58f, 0.30f, 1, 0), Cloud(0.21f, 0.42f, 0.74f, 2, 1), Cloud(0.31f, 0.66f, 0.52f, 1, 2),
    Cloud(0.42f, 0.38f, 0.12f, 2, 0), Cloud(0.55f, 0.50f, 0.86f, 1, 1))
private val HEAVY = listOf(Cloud(0.02f, 1.15f, 0.25f, 1, 0), Cloud(0.04f, 1.05f, 0.62f, 1, 2), Cloud(0.07f, 1.10f, 0.93f, 1, 1),
    Cloud(0.13f, 0.95f, 0.45f, 1, 1), Cloud(0.15f, 0.90f, 0.10f, 1, 0), Cloud(0.17f, 0.85f, 0.78f, 2, 2))
private val COVER = HEAVY + listOf(Cloud(0.26f, 1.00f, 0.32f, 1, 0), Cloud(0.29f, 0.95f, 0.70f, 1, 2), Cloud(0.40f, 1.10f, 0.05f, 1, 1), Cloud(0.44f, 0.90f, 0.52f, 1, 0))

private fun DrawScope.cloudLayer(mood: SkyMood, t: Float, night: Boolean, strength: Float) {
    val (clouds, alpha, tint) = when (mood.kind) {
        WeatherCodes.Kind.PARTLY -> if (mood.code == 1) Triple(FEW, 0.60f, Color.White) else Triple(SOME, 0.72f, Color.White)
        WeatherCodes.Kind.CLOUDY -> Triple(COVER, 0.42f, Color(0xFFCAD3DE))
        WeatherCodes.Kind.SHOWERS -> Triple(SOME, 0.80f, Color(0xFF8E9FB4))
        WeatherCodes.Kind.RAIN -> Triple(HEAVY, 0.60f, if (mood.level == 2) Color(0xFF3F4E62) else Color(0xFF6F8197))
        WeatherCodes.Kind.FREEZING -> Triple(HEAVY, 0.50f, Color(0xFF9CC3D0))
        WeatherCodes.Kind.SNOW -> Triple(HEAVY, 0.50f, Color(0xFFDCE5EE))
        WeatherCodes.Kind.STORM -> Triple(HEAVY, 0.75f, if (mood.hail) Color(0xFF4A5B70) else Color(0xFF57506F))
        else -> return
    }
    val golden = mood.phase == SkyMood.Phase.GOLDEN
    val shown = when {
        night -> lerp(tint, Color(0xFF1E2A44), 0.62f)
        golden -> lerp(tint, Color(0xFFF2B79A), 0.45f)
        else -> tint
    }
    val filter = ColorFilter.tint(shown, BlendMode.Modulate)
    // Écran large (tablette, carte d'une ville) : des nuages à l'échelle de la hauteur
    val base = minOf(size.width, size.height * 0.9f)
    clouds.forEach { c ->
        val w = base * c.w; val h = w / 2
        val x = ((c.start + t * c.speed * (if (mood.windy) 4 else 1)) % 1f) * (size.width + w) - w
        drawImage(CloudShapes.all[c.shape], dstOffset = IntOffset(x.toInt(), (size.height * c.y - h * 0.25f).toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
            alpha = (alpha * strength).coerceAtMost(1f), colorFilter = filter)
    }
}

/** Trois formes de nuage dessinées une seule fois (1 Mo), puis seulement déplacées et teintées. */
private object CloudShapes {
    private const val W = 384
    private const val H = 192
    val all: List<ImageBitmap> by lazy { listOf(11, 23, 42).map(::make) }

    private fun make(seed: Int): ImageBitmap {
        val r = Random(seed)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL) }
        // Une base allongée, et des boules plus hautes vers le milieu
        canvas.drawRoundRect(44f, 112f, W - 44f, 160f, 24f, 24f, p)
        repeat(9) { i ->
            val f = (i + 0.5f) / 9f
            val hump = sin(f * PI.toFloat())
            val rad = 20f + 30f * hump + r.nextFloat() * 10f
            canvas.drawCircle(50f + f * (W - 100f) + r.nextFloat() * 12f, 134f - rad * 0.55f - hump * 18f * r.nextFloat(), rad, p)
        }
        // Dessous plus sombre
        val shade = Paint().apply {
            shader = android.graphics.LinearGradient(0f, 40f, 0f, 170f, android.graphics.Color.WHITE, 0xFFB4BECC.toInt(), android.graphics.Shader.TileMode.CLAMP)
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
        }
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), shade)
        // Non modifiable : envoyé une seule fois à la carte graphique, pas à chaque image
        return bmp.copy(Bitmap.Config.ARGB_8888, false).also { bmp.recycle() }.asImageBitmap()
    }
}

/** Pluie : des traits, plus longs, plus épais et plus nombreux quand elle est forte. */
private fun DrawScope.rain(seeds: List<Triple<Float, Float, Float>>, t: Float, count: Int, length: Float, stroke: Float, slant: Float, u: Float,
    tint: Color = Color(0xFFCFE3FF)) {
    val len = size.height * length
    // Gouttes regroupées en 3 niveaux de transparence : 3 dessins au lieu d'un par goutte
    // (même rendu, beaucoup moins de travail par image)
    val groups = List(3) { Strokes(count) }
    val span = size.width + size.height * slant
    seeds.take(count).forEach { (x, y, s) ->
        // Vitesse entière : pas de saut quand la minute recommence
        val speed = 20 + (s * 10).toInt()
        val yy = ((y + t * speed) % 1f) * (size.height + len) - len
        val xx = x * span - yy * slant
        groups[(s * 3).toInt().coerceIn(0, 2)].add(xx, yy, xx - len * slant, yy + len)
    }
    groups.forEachIndexed { i, g -> g.draw(this, tint.copy(alpha = 0.62f * (0.5f + (i + 0.5f) / 3f * 0.5f)), stroke * u * (0.8f + i * 0.2f)) }
}

/** Bruine : une poussière de gouttelettes qui descend doucement. */
private fun DrawScope.drizzle(seeds: List<Triple<Float, Float, Float>>, t: Float, count: Int, slant: Float, u: Float) {
    val groups = List(2) { Strokes(count) }
    val span = size.width + size.height * slant
    // Deux gouttelettes par tirage : un voile fin et serré
    seeds.take(count).forEach { (x, y, s) ->
        for (n in 0..1) {
            val yy = ((y + n * 0.47f + t * (5 + (s * 4).toInt() + n)) % 1f) * size.height
            val xx = (x * span * (1 + n * 0.37f)) % span - yy * slant
            val len = (if (n == 0) 15f else 9f) * u
            groups[n].add(xx, yy, xx - len * slant, yy + len)
        }
    }
    groups[0].draw(this, Color.White.copy(alpha = 0.80f), 4.2f * u)
    groups[1].draw(this, Color.White.copy(alpha = 0.55f), 3.2f * u)
}

/** Neige : petits flocons au loin, gros et doux devant ; grains de neige : petits et vifs. */
private fun DrawScope.snow(seeds: List<Triple<Float, Float, Float>>, t: Float, mood: SkyMood, u: Float) {
    val grains = mood.code == 77
    val count = if (grains) 130 else 50 + mood.level * 50
    val drift = if (mood.windy) 0.35f else 0f
    seeds.take(count).forEachIndexed { i, (x, y, s) ->
        val speed = if (grains) 9 + (s * 4).toInt() else 3 + (s * 3).toInt()
        val f = (y + t * speed) % 1f
        val sway = if (grains) 0f else sin((t * 30 + i) * 2 * PI.toFloat() * 0.2f) * 16f * u
        val xx = ((x + f * drift) % 1f) * size.width + sway
        val r = if (grains) 3.6f * u else (2.5f + s * s * (6f + mood.level * 2.5f)) * u
        drawCircle(Color.White.copy(alpha = if (grains) 0.8f else 0.90f - 0.35f * s * s), radius = r, center = Offset(xx, f * size.height))
    }
}

/** Grêle : des billes blanches qui tombent vite. */
private fun DrawScope.hail(seeds: List<Triple<Float, Float, Float>>, t: Float, u: Float) {
    seeds.takeLast(44).forEach { (x, y, s) ->
        val f = (y + t * (24 + (s * 10).toInt())) % 1f
        val c = Offset(((x - f * 0.10f) + 1f) % 1f * size.width, f * size.height)
        val r = (5f + s * 6f) * u
        drawCircle(Color(0xFFB9CADB).copy(alpha = 0.9f), radius = r, center = c)
        drawCircle(Color.White, radius = r * 0.62f, center = Offset(c.x - r * 0.22f, c.y - r * 0.22f))
    }
}

/** Cristaux de givre qui scintillent : sur les bords de l'écran (verglas), ou partout dans la brume (brouillard givrant). */
private fun DrawScope.frost(seeds: List<Triple<Float, Float, Float>>, t: Float, u: Float, all: Boolean) {
    seeds.takeLast(if (all) 26 else 40).forEachIndexed { i, (x, y, s) ->
        val c = if (all) Offset(x * size.width, y * size.height) else {
            // Le long des quatre bords, plus serré en haut et en bas
            val inset = s * s * size.width * 0.13f
            when (i % 4) {
                0 -> Offset(x * size.width, inset)
                1 -> Offset(x * size.width, size.height - inset)
                2 -> Offset(inset, y * size.height)
                else -> Offset(size.width - inset, y * size.height)
            }
        }
        val r = (if (all) 9f + s * 13f else 20f + (1 - s) * 34f) * u
        val shine = 0.40f + 0.35f * sin((t * 24 + i * 0.37f) * 2 * PI.toFloat())
        val pts = Strokes(18)
        for (b in 0 until 6) {
            val a = b * PI.toFloat() / 3 + s
            val dx = cos(a); val dy = sin(a)
            pts.add(c.x, c.y, c.x + dx * r, c.y + dy * r)
            // Deux petites barbes par branche
            for (side in intArrayOf(-1, 1)) {
                val e = a + side * PI.toFloat() / 3
                val mx = c.x + dx * r * 0.58f; val my = c.y + dy * r * 0.58f
                pts.add(mx, my, mx + cos(e) * r * 0.30f, my + sin(e) * r * 0.30f)
            }
        }
        pts.draw(this, Color(0xFFEAFBFF).copy(alpha = shine.coerceIn(0.1f, 0.8f)), 1.8f * u)
    }
}

/** Vent : de longs souffles clairs qui filent et ondulent. */
private fun DrawScope.wind(seeds: List<Triple<Float, Float, Float>>, t: Float, u: Float) {
    seeds.take(9).forEachIndexed { i, (x, _, s) ->
        val len = size.width * (0.35f + 0.35f * s)
        val x0 = ((x + t * (9 + (s * 6).toInt())) % 1f) * (size.width + len * 2) - len
        val y0 = size.height * (0.12f + i * 0.085f)
        val path = Path().apply {
            moveTo(x0 - len, y0)
            cubicTo(x0 - len * 0.6f, y0 - 26 * u, x0 - len * 0.35f, y0 + 26 * u, x0, y0 - 6 * u)
        }
        drawPath(path, Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.60f)), startX = x0 - len, endX = x0),
            style = androidx.compose.ui.graphics.drawscope.Stroke(4f * u, cap = StrokeCap.Round))
    }
}

/** Brouillard : longues nappes horizontales qui glissent lentement, à plusieurs hauteurs. */
private fun DrawScope.mist(t: Float, alpha: Float) {
    listOf(0.12f to 0.4f, 0.30f to 0.6f, 0.48f to -0.4f, 0.64f to 0.5f, 0.80f to -0.3f, 0.92f to 0.35f).forEachIndexed { i, (y, speed) ->
        val w = size.width * 1.8f
        val x = (((t * speed * 3f) + i * 0.27f) % 1f + 1f) % 1f * (size.width + w) - w
        val cy = size.height * y
        val h = size.height * 0.16f
        blur(Offset(x + w / 2, cy), w / 2, h / w, Color.White, alpha)
    }
}

/** Orage : une lueur violette qui couve dans les nuages, visible même quand le ciel est figé. */
private fun DrawScope.stormGlow(t: Float) {
    val a = 0.20f + 0.08f * sin(t * 2 * PI.toFloat() * 11)
    blur(Offset(size.width * 0.30f, size.height * 0.20f), size.width * 0.55f, 0.55f, Color(0xFFB9A6FF), a)
}

private fun DrawScope.lightning(t: Float, u: Float) {
    // Un éclair bref toutes les ~12 s, jamais deux fois le même
    val n = (t * 5f).toInt()
    val phase = (t * 5f) % 1f
    if (phase !in 0.10f..0.14f && phase !in 0.155f..0.165f) return
    drawRect(Color.White.copy(alpha = 0.16f))
    val r = Random(n * 31 + 5)
    var p = Offset(size.width * (0.2f + 0.6f * r.nextFloat()), size.height * 0.16f)
    val path = Path().apply { moveTo(p.x, p.y) }
    repeat(9) { i ->
        p = Offset(p.x + (r.nextFloat() - 0.5f) * size.width * 0.16f, p.y + size.height * (0.03f + 0.02f * r.nextFloat()))
        path.lineTo(p.x, p.y)
        if (i == 3 || i == 5) {
            val q = Offset(p.x + (r.nextFloat() - 0.5f) * size.width * 0.30f, p.y + size.height * 0.06f)
            path.lineTo(q.x, q.y); path.moveTo(p.x, p.y)
        }
    }
    val round = StrokeCap.Round
    drawPath(path, Color(0xFFBBAAFF).copy(alpha = 0.35f), style = androidx.compose.ui.graphics.drawscope.Stroke(16f * u, cap = round))
    drawPath(path, Color.White.copy(alpha = 0.95f), style = androidx.compose.ui.graphics.drawscope.Stroke(4.5f * u, cap = round))
}
