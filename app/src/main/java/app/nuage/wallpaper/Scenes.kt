package app.nuage.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.nuage.data.Forecast
import app.nuage.data.Moon
import app.nuage.data.WeatherCodes
import app.nuage.ui.SkyMood
import app.nuage.ui.moodOf
import app.nuage.ui.skyFps
import app.nuage.ui.skyGradient
import app.nuage.ui.skyLayers
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Le temps qu'il fait à cet instant, tiré des prévisions heure par heure déjà téléchargées. */
data class WeatherNow(
    val mood: SkyMood,
    /** Pluie de l'heure (mm). */
    val precipitation: Double,
    /** Avancée de la journée (0 = lever, 1 = coucher), null la nuit. */
    val dayProgress: Float?,
    /** Course de la lune (0 = lever, 1 = coucher), null quand elle est sous l'horizon. */
    val moonProgress: Float? = null,
)

/**
 * Météo de l'heure en cours : les prévisions couvrent plusieurs jours heure par heure, donc le
 * fond d'écran suit le temps même sans nouvelle requête (hors ligne, ou entre deux mises à jour).
 */
fun weatherNow(f: Forecast, at: Instant = Instant.now(), lat: Double? = null, lon: Double? = null): WeatherNow {
    val zone = runCatching { ZoneId.of(f.timezone) }.getOrDefault(ZoneId.systemDefault())
    val local = LocalDateTime.ofInstant(at, zone)
    // Même calcul que le widget et l'appli (temps, jour ou nuit, lueur du matin et du soir)
    val now = f.at(at)
    val today = f.daily.firstOrNull { it.date == local.toLocalDate() }
    val rise = today?.sunrise
    val set = today?.sunset
    val progress = if (rise != null && set != null && local.isAfter(rise) && local.isBefore(set)) {
        (Duration.between(rise, local).seconds.toDouble() / Duration.between(rise, set).seconds).toFloat()
    } else null
    // Seulement quand on la dessine : la nuit, et dans la lueur du soir ou du matin une fois le soleil couché
    val moon = if (lat != null && lon != null && progress == null) Moon.passage(at, lat, lon) else null
    return WeatherNow(moodOf(now), now.current.precipitation, progress, moon)
}

/** Le ciel animé de Nuage, en plein écran. */
class WeatherScene {
    private val seeds = List(160) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) }
    private val scope = CanvasDrawScope()

    /** Dégradé du ciel, refait seulement quand le temps change. */
    private var shown: Pair<SkyMood, Brush>? = null
    private fun backdrop(m: SkyMood): Brush = shown?.takeIf { it.first == m }?.second ?: Brush.verticalGradient(skyGradient(m)).also { shown = m to it }

    /**
     * Images par seconde utiles pour ce temps : la pluie et la neige ont besoin de fluidité ; les
     * nuages et la brume avancent lentement (12 suffisent) ; un ciel dégagé ne fait que scintiller.
     */
    fun fps(now: WeatherNow?): Int = skyFps(now?.mood ?: SkyMood(WeatherCodes.Kind.CLOUDY, SkyMood.Phase.DAY), falling = 24, drifting = 12, still = 8)

    fun draw(canvas: android.graphics.Canvas, w: Float, h: Float, now: WeatherNow?, t: Float, moon: Bitmap?) {
        val mood = now?.mood ?: SkyMood(WeatherCodes.Kind.CLOUDY, SkyMood.Phase.DAY)
        val k = mood.kind
        scope.draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(w, h)) {
            drawRect(backdrop(mood))
            // Le soleil suit sa course : bas à l'est le matin, haut à midi, bas à l'ouest le soir
            fun course(p: Float) = Offset(w * (0.12f + 0.76f * p), h * (0.30f - 0.20f * sin(PI.toFloat() * p)))
            val sun = now?.dayProgress?.let(::course)
            val rain = now?.precipitation?.let { (25 + it * 35).toInt().coerceIn(25, 150) }
            skyLayers(mood, seeds, t, sun = sun, rainCount = rain, starsFrac = 0.55f) {
                // La lune fait pareil la nuit, de son vrai lever à son vrai coucher et dans sa vraie phase ; les nuages passent devant
                val veil = when (k) {
                    WeatherCodes.Kind.CLEAR -> 0.97f
                    WeatherCodes.Kind.PARTLY -> 0.92f
                    WeatherCodes.Kind.SHOWERS -> 0.65f
                    WeatherCodes.Kind.CLOUDY -> 0.35f
                    WeatherCodes.Kind.FOG -> 0.25f
                    else -> 0f
                } * if (mood.phase == SkyMood.Phase.GOLDEN) 0.6f else 1f
                val c = now?.moonProgress?.let(::course)
                if (c != null && moon != null && veil > 0f) {
                    val r = w * 0.085f
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFDDE6FF).copy(alpha = 0.22f * veil), Color.Transparent), center = c, radius = r * 3.4f), radius = r * 3.4f, center = c)
                    drawImage(moon.asImageBitmap(), dstOffset = IntOffset((c.x - r).toInt(), (c.y - r).toInt()), dstSize = IntSize((2 * r).toInt(), (2 * r).toInt()), alpha = veil)
                }
            }
        }
    }
}

/**
 * La Terre ou la Lune sur fond d'étoiles. Écran verrouillé : vue rapprochée en bas de l'écran ;
 * écran d'accueil : l'astre en entier (le passage de l'un à l'autre est animé au déverrouillage).
 */
class SpaceScene(private val context: Context) {

    private val stars = Random(7).let { r -> List(150) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Centre (x, y) et diamètre de l'astre pour [progress] (0 = écran verrouillé, 1 = accueil). */
    fun geometry(moon: Boolean, w: Float, h: Float, progress: Float): Triple<Float, Float, Float> {
        val e = progress * progress * (3 - 2 * progress)
        val lockD = w * if (moon) 1.45f else 1.6f
        val lockCy = h * (if (moon) 0.56f else 0.52f) + lockD / 2
        val homeD = w * if (moon) 0.72f else 0.9f
        val homeCy = h * 0.47f
        return Triple(w / 2, lockCy + (homeCy - lockCy) * e, lockD + (homeD - lockD) * e)
    }

    /** Taille de l'image à calculer : celle de la vue rapprochée, plafonnée (temps de calcul). */
    fun renderSize(moon: Boolean, w: Int, h: Int): Int =
        geometry(moon, w.toFloat(), h.toFloat(), 0f).third.toInt().coerceIn(256, if (moon) 1100 else 1300)

    fun draw(
        canvas: android.graphics.Canvas, w: Float, h: Float, progress: Float, body: Bitmap?, moon: Boolean,
        /** Position de l'utilisateur sur la Terre affichée (x, y entre -1 et 1), si visible. */
        here: Pair<Double, Double>?,
    ) {
        canvas.drawColor(android.graphics.Color.BLACK)
        stars.forEach { (x, y, s) ->
            starPaint.alpha = (60 + s * 150).toInt()
            canvas.drawCircle(x * w, y * h, 0.8f + s * 1.6f, starPaint)
        }
        val (cx, cy, d) = geometry(moon, w, h, progress)
        val r = d / 2
        if (!moon) {
            // Atmosphère : halo bleu autour de la Terre
            haloPaint.shader = RadialGradient(cx, cy, r * 1.09f, intArrayOf(0x00000000, 0x664A8CFF, 0x00000000),
                floatArrayOf(0.86f, 0.925f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r * 1.09f, haloPaint)
        }
        if (body != null) {
            canvas.drawBitmap(body, Rect(0, 0, body.width, body.height), RectF(cx - r, cy - r, cx + r, cy + r), bmpPaint)
        }
        if (here != null && body != null) {
            val px = cx + (here.first * r).toFloat()
            val py = cy - (here.second * r).toFloat()
            val u = w / 1080f
            dotPaint.shader = RadialGradient(px, py, 26 * u, intArrayOf(0x8834C759.toInt(), 0x0034C759), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(px, py, 26 * u, dotPaint)
            dotPaint.shader = null
            dotPaint.color = android.graphics.Color.WHITE
            canvas.drawCircle(px, py, 9 * u, dotPaint)
            dotPaint.color = 0xFF34C759.toInt()
            canvas.drawCircle(px, py, 6.5f * u, dotPaint)
        }
    }
}
