package app.nuage.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nuage.data.Place
import app.nuage.net.Http
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/** Une image du radar (RainViewer) : heure et chemin de ses tuiles. */
private data class Frame(val time: Long, val path: String)

/**
 * Tuiles de carte : mémoire (les plus récentes), disque pour le fond OpenStreetMap (14 jours, comme le
 * demande sa charte d'usage), au plus 6 téléchargements à la fois.
 */
private object Tiles {
    private val memory = object : LruCache<String, ImageBitmap>(160) {}
    /**
     * Une file d'attente par service : le fond de carte n'attend pas les dizaines d'images de pluie, et un refus de
     * RainViewer (500 tuiles/min par adresse IP) ne le bloque pas. Un service qui refuse est laissé tranquille une minute.
     */
    private class Source { val gate = Semaphore(4); @Volatile var pausedUntil = 0L }
    private val map = Source()
    private val rain = Source()

    /** [diskKey] : nom gardé sur le téléphone (fond de carte) ; [wanted] : la tuile est-elle encore à l'écran quand son tour arrive ? */
    suspend fun load(context: Context, url: String, diskKey: String?, wanted: () -> Boolean): ImageBitmap? = withContext(Dispatchers.IO) {
        val from = if (diskKey != null) map else rain
        memory.get(url)?.let { return@withContext it }
        val file = diskKey?.let { File(File(context.cacheDir, "tiles").apply { mkdirs() }, "$it.png") }
        if (file != null && file.exists() && System.currentTimeMillis() - file.lastModified() < 14L * 86_400_000) {
            BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.let { memory.put(url, it); return@withContext it }
        }
        val bytes = from.gate.withPermit {
            if (System.currentTimeMillis() < from.pausedUntil || !wanted()) return@withPermit null
            runCatching {
                Http.client.newCall(Request.Builder().url(url).header("User-Agent", Http.userAgent).build()).execute().use { r ->
                    if (r.code == 429) from.pausedUntil = System.currentTimeMillis() + 60_000
                    if (r.isSuccessful) r.body.bytes() else null
                }
            }.getOrNull()
        } // Pas de réseau : une carte un peu ancienne vaut mieux que pas de carte
            ?: return@withContext file?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() ?: return@withContext null
        // Écrite à côté puis renommée : jamais de tuile à moitié enregistrée
        if (file != null) runCatching { File(file.path + ".tmp").let { it.writeBytes(bytes); it.renameTo(file) } }
        memory.put(url, bmp)
        bmp
    }
}

// Projection Web Mercator, coordonnées normalisées (0..1 sur toute la Terre)
private fun mercX(lon: Double) = (lon + 180.0) / 360.0
private fun mercY(lat: Double): Double {
    val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
    return (1.0 - ln(tan(r) + 1.0 / kotlin.math.cos(r)) / PI) / 2.0
}

private const val MIN_ZOOM = 3.0
private const val MAX_ZOOM = 10.0
/** RainViewer ne fournit plus ses tuiles gratuites au-delà du niveau 7 : on agrandit celles-ci. */
private const val RADAR_MAX_LEVEL = 7

/** Radar de pluie : carte OpenStreetMap adoucie (assombrie en mode sombre), pluie des 2 dernières heures (RainViewer), animée. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadarScreen(place: Place) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    var frames by remember { mutableStateOf<List<Frame>>(emptyList()) }
    var host by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var index by remember { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var cx by rememberSaveable { mutableDoubleStateOf(mercX(place.lon)) }
    var cy by rememberSaveable { mutableDoubleStateOf(mercY(place.lat)) }
    var zoom by rememberSaveable { mutableDoubleStateOf(7.0) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    // La vue est gardée (rotation, passage par un autre onglet) ; si le lieu change ou si la position est trouvée, la carte suit
    var atLat by rememberSaveable { mutableDoubleStateOf(place.lat) }
    var atLon by rememberSaveable { mutableDoubleStateOf(place.lon) }
    LaunchedEffect(place.lat, place.lon) {
        if (kotlin.math.abs(place.lat - atLat) + kotlin.math.abs(place.lon - atLon) > 0.05) {
            cx = mercX(place.lon); cy = mercY(place.lat); atLat = place.lat; atLon = place.lon
        }
    }
    val bitmaps = remember { mutableStateMapOf<String, ImageBitmap>() }
    val requested = remember { HashSet<String>() }

    // Liste des images radar disponibles
    LaunchedEffect(attempt) {
        error = null
        runCatching {
            val o = JSONObject(Http.get("https://api.rainviewer.com/public/weather-maps.json"))
            host = o.getString("host")
            val radar = o.getJSONObject("radar")
            val list = mutableListOf<Frame>()
            listOf("past", "nowcast").forEach { k ->
                val a = radar.optJSONArray(k) ?: return@forEach
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { list += Frame(it.getLong("time"), it.getString("path")) }
            }
            // Une image toutes les 20 min (au lieu de 10) : deux fois moins de tuiles à télécharger
            val sorted = list.sortedBy { it.time }
            sorted.indices.filter { (sorted.lastIndex - it) % 2 == 0 }.map { sorted[it] }
        }.onSuccess { frames = it; index = (it.size - 1).coerceAtLeast(0) }
            .onFailure { error = "Radar indisponible : vérifie ta connexion." }
    }
    // Animation : une image toutes les 0,6 s, pause sur la plus récente
    LaunchedEffect(playing, frames) {
        while (playing && frames.size > 1) {
            delay(if (index == frames.lastIndex) 1500 else 600)
            index = (index + 1) % frames.size
        }
    }

    val tilePx = 256.0 * density
    val level = zoom.roundToInt().coerceIn(MIN_ZOOM.toInt(), MAX_ZOOM.toInt())
    val radarLevel = minOf(level, RADAR_MAX_LEVEL)

    /** Tuiles visibles d'un niveau : (x, y, position à l'écran, taille à l'écran). */
    fun visible(z: Int): List<Triple<Pair<Int, Int>, Offset, Float>> {
        if (viewport == IntSize.Zero) return emptyList()
        val n = 2.0.pow(z)
        val size = (tilePx * 2.0.pow(zoom - z)).toFloat()
        val world = size * n
        val left = cx * world - viewport.width / 2.0
        val top = cy * world - viewport.height / 2.0
        val x0 = floor(left / size).toInt()
        val y0 = floor(top / size).toInt()
        val x1 = floor((left + viewport.width) / size).toInt()
        val y1 = floor((top + viewport.height) / size).toInt()
        val out = mutableListOf<Triple<Pair<Int, Int>, Offset, Float>>()
        for (ty in y0..y1) {
            if (ty < 0 || ty >= n) continue
            for (tx in x0..x1) {
                val wx = ((tx % n.toInt()) + n.toInt()) % n.toInt()
                out += Triple(wx to ty, Offset((tx * size - left).toFloat(), (ty * size - top).toFloat()), size)
            }
        }
        return out
    }

    fun osmUrl(z: Int, x: Int, y: Int) = "https://tile.openstreetmap.org/$z/$x/$y.png"
    fun radarUrl(f: Frame, z: Int, x: Int, y: Int) = "$host${f.path}/256/$z/$x/$y/2/1_1.png"

    val base = visible(level)
    val radar = visible(radarLevel)
    // Téléchargement des tuiles manquantes : le fond, puis l'image affichée et la plus récente, puis les autres
    val needed = buildList {
        base.forEach { (t, _, _) -> add(osmUrl(level, t.first, t.second) to "osm_${level}_${t.first}_${t.second}") }
        if (host.isNotBlank() && frames.isNotEmpty()) {
            val order = (listOf(index.coerceIn(0, frames.lastIndex), frames.lastIndex) + frames.indices.reversed()).distinct()
            order.forEach { i -> radar.forEach { (t, _, _) -> add(radarUrl(frames[i], radarLevel, t.first, t.second) to null) } }
        }
    }
    // Tuiles manquantes (refus temporaire, réseau) : nouvel essai toutes les 8 s
    var retry by remember { mutableIntStateOf(0) }
    val neededNow by androidx.compose.runtime.rememberUpdatedState(needed)
    LaunchedEffect(Unit) {
        while (true) {
            delay(8_000)
            if (neededNow.any { it.first !in bitmaps }) retry++
        }
    }
    LaunchedEffect(needed.map { it.first }.toSet(), retry) {
        needed.filter { it.first !in requested }.forEach { (url, disk) ->
            requested += url
            scope.launch {
                val bmp = Tiles.load(context, url, disk) { neededNow.any { it.first == url } }
                if (bmp != null) bitmaps[url] = bmp else requested -= url
            }
        }
        // Mémoire bornée : on oublie ce qui n'est plus à l'écran
        if (bitmaps.size > 200) {
            val keep = needed.map { it.first }.toSet()
            bitmaps.keys.filter { it !in keep }.forEach { bitmaps.remove(it); requested.remove(it) }
        }
    }

    // Fond désaturé (et assombri en mode sombre) : la pluie ressort mieux
    val c = MaterialTheme.colorScheme
    val dark = isDark()
    val soft = remember(dark) {
        ColorFilter.colorMatrix(ColorMatrix().apply {
            setToSaturation(if (dark) 0.25f else 0.10f)
            if (dark) timesAssign(ColorMatrix(floatArrayOf(0.42f, 0f, 0f, 0f, 0f, 0f, 0.46f, 0f, 0f, 0f, 0f, 0f, 0.56f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        })
    }
    // Sur la carte claire, la bruine beige se perdait : couleurs du radar plus vives et plus foncées (légende comprise)
    val vivid = remember(dark) {
        if (dark) null else ColorMatrix().apply {
            setToSaturation(1.7f)
            for (row in 0..2) for (col in 0..2) this[row, col] *= 0.78f
            this[3, 3] = 1.35f
        }
    }
    val rainFilter = remember(vivid) { vivid?.let { ColorFilter.colorMatrix(it) } }
    val low = LocalBottomPad.current
    val card = Modifier.padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth()

    Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF0B1018) else Color(0xFFE4E4E8))) {
        Canvas(Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewport = it }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val world0 = tilePx * 2.0.pow(zoom)
                    // Point sous les doigts avant le zoom
                    val px = cx + (centroid.x - size.width / 2.0) / world0
                    val py = cy + (centroid.y - size.height / 2.0) / world0
                    val newZoom = (zoom + ln(zoomChange.toDouble()) / ln(2.0)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    val world1 = tilePx * 2.0.pow(newZoom)
                    // Ce point reste sous les doigts, puis on suit le glissement
                    cx = (px - (centroid.x - size.width / 2.0) / world1 - pan.x / world1).let { ((it % 1.0) + 1.0) % 1.0 }
                    cy = (py - (centroid.y - size.height / 2.0) / world1 - pan.y / world1).coerceIn(0.0, 1.0)
                    zoom = newZoom
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { zoom = (zoom + 1).coerceIn(MIN_ZOOM, MAX_ZOOM) })
            }) {
            base.forEach { (t, off, s) ->
                val at = IntOffset(off.x.roundToInt(), off.y.roundToInt())
                val whole = bitmaps[osmUrl(level, t.first, t.second)]
                if (whole != null) drawImage(whole, IntOffset.Zero, IntSize(whole.width, whole.height), at,
                    IntSize(s.roundToInt() + 1, s.roundToInt() + 1), colorFilter = soft, filterQuality = FilterQuality.Medium)
                else {
                    // Pas encore arrivée : en attendant, le morceau de la carte d'un niveau voisin déjà chargé
                    val up = (1..4).firstOrNull { level - it >= 0 && bitmaps[osmUrl(level - it, t.first shr it, t.second shr it)] != null }
                    if (up != null) bitmaps[osmUrl(level - up, t.first shr up, t.second shr up)]?.let {
                        val part = it.width shr up
                        val mask = (1 shl up) - 1
                        drawImage(it, IntOffset((t.first and mask) * part, (t.second and mask) * part), IntSize(part, part), at,
                            IntSize(s.roundToInt() + 1, s.roundToInt() + 1), colorFilter = soft, filterQuality = FilterQuality.Medium)
                    } else for (i in 0..3) bitmaps[osmUrl(level + 1, t.first * 2 + i % 2, t.second * 2 + i / 2)]?.let {
                        drawImage(it, IntOffset.Zero, IntSize(it.width, it.height),
                            IntOffset((off.x + i % 2 * s / 2).roundToInt(), (off.y + i / 2 * s / 2).roundToInt()),
                            IntSize((s / 2).roundToInt() + 1, (s / 2).roundToInt() + 1), colorFilter = soft, filterQuality = FilterQuality.Medium)
                    }
                }
            }
            val frame = frames.getOrNull(index)
            if (frame != null) radar.forEach { (t, off, s) ->
                // Image pas encore arrivée : on garde la plus proche déjà chargée, pour éviter le clignotement
                val img = bitmaps[radarUrl(frame, radarLevel, t.first, t.second)]
                    ?: frames.indices.sortedBy { kotlin.math.abs(it - index) }.firstNotNullOfOrNull { bitmaps[radarUrl(frames[it], radarLevel, t.first, t.second)] }
                img?.let {
                    drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset(off.x.roundToInt(), off.y.roundToInt()),
                        IntSize(s.roundToInt() + 1, s.roundToInt() + 1), alpha = 0.85f, colorFilter = rainFilter, filterQuality = FilterQuality.Low)
                }
            }
            // Le lieu
            val world = tilePx * 2.0.pow(zoom)
            var dx = (mercX(place.lon) - cx)
            if (dx > 0.5) dx -= 1.0 else if (dx < -0.5) dx += 1.0
            val p = Offset((size.width / 2 + dx * world).toFloat(), (size.height / 2 + (mercY(place.lat) - cy) * world).toFloat())
            drawCircle(Color(0x553D86DA), 22.dp.toPx(), p)
            drawCircle(Color.White, 8.dp.toPx(), p)
            drawCircle(Color(0xFF3D86DA), 6.dp.toPx(), p)
        }

        // Le lieu regardé
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp).glass(null, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Radar de pluie", lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
            Text(place.name, color = c.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        // Zoom et recentrage
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MapButton(Icons.Rounded.Add, "Zoomer") { zoom = (floor(zoom) + 1).coerceIn(MIN_ZOOM, MAX_ZOOM) }
            MapButton(Icons.Rounded.Remove, "Dézoomer") { zoom = (kotlin.math.ceil(zoom) - 1).coerceIn(MIN_ZOOM, MAX_ZOOM) }
            MapButton(Icons.Rounded.MyLocation, "Recentrer") { cx = mercX(place.lon); cy = mercY(place.lat); zoom = 7.0 }
        }

        // Frise : lecture, heure de l'image, sources
        Column(card.align(Alignment.BottomCenter).padding(bottom = low - 14.dp).glass(null, RoundedCornerShape(26.dp)).padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
            when {
                error != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(error!!, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f).padding(start = 6.dp, end = 10.dp))
                    TextButton(onClick = { attempt++ }) { Text("Réessayer") }
                }
                frames.isEmpty() -> Row(Modifier.heightIn(min = 48.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = c.primary, strokeWidth = 2.dp)
                    Text("Chargement du radar…", fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp))
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(c.primary).clickable(role = Role.Button) { playing = !playing }, contentAlignment = Alignment.Center) {
                        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Lecture", Modifier.size(28.dp), tint = c.onPrimary)
                    }
                    val f = frames[index.coerceIn(0, frames.lastIndex)]
                    val t = Instant.ofEpochSecond(f.time).atZone(ZoneId.systemDefault())
                    val ago = ((System.currentTimeMillis() / 1000 - f.time) / 60).toInt()
                    Column(Modifier.padding(start = 12.dp, end = 8.dp).width(88.dp)) {
                        Text(t.format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                        Text(when { ago < 0 -> "prévision"; index == frames.lastIndex -> "dernière image"; else -> "il y a $ago min" }, color = c.onSurfaceVariant, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
                    }
                    val slider = remember(frames.size) {
                        SliderState(index.toFloat(), steps = (frames.size - 2).coerceAtLeast(0), trackRange = 0f..frames.lastIndex.coerceAtLeast(1).toFloat())
                    }
                    LaunchedEffect(slider, index) { slider.value = index.toFloat() }
                    Slider(slider, onValueChange = { playing = false; index = it.roundToInt().coerceIn(0, frames.lastIndex) },
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Heure de l'image" },
                        thumb = { Box(Modifier.size(24.dp).shadow(4.dp, CircleShape).background(Color.White, CircleShape)) },
                        track = {
                            val at = if (frames.size > 1) index.toFloat() / frames.lastIndex else 1f
                            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(c.surfaceContainerHighest)) {
                                Box(Modifier.fillMaxWidth(at.coerceIn(0f, 1f)).height(5.dp).background(c.primary))
                            }
                        })
                }
            }
            // Légende (couleurs du radar : beige = bruine, bleus = pluie, jaune puis rouge = très forte pluie, grêle)
            Row(Modifier.padding(start = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Faible", color = c.onSurfaceVariant, fontSize = 12.sp, lineHeight = 15.sp)
                Box(Modifier.padding(horizontal = 8.dp).weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFE8D9A8), Color(0xFF88DDEE),
                        Color(0xFF1BAEE2), Color(0xFF00639A), Color(0xFFFFE600), Color(0xFFFF3B30)).map { k -> if (vivid == null) k else tinted(k, vivid) })))
                Text("Très forte", color = c.onSurfaceVariant, fontSize = 12.sp, lineHeight = 15.sp)
            }
            Text("Carte © contributeurs OpenStreetMap · radar RainViewer",
                color = c.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 5.dp))
        }
    }
}

/** La couleur [k] passée par le même filtre que les images du radar. */
private fun tinted(k: Color, m: ColorMatrix): Color {
    fun row(r: Int) = (m[r, 0] * k.red + m[r, 1] * k.green + m[r, 2] * k.blue).coerceIn(0f, 1f)
    return Color(row(0), row(1), row(2))
}

/** Bouton rond flottant sur la carte. */
@Composable
private fun MapButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).glass(null, CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(24.dp))
    }
}
