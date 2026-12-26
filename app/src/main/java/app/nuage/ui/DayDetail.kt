package app.nuage.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nuage.data.DayWeather
import app.nuage.data.Forecast
import app.nuage.data.HourWeather
import app.nuage.data.Moon
import app.nuage.data.Place
import app.nuage.data.Texts
import app.nuage.data.Units
import app.nuage.data.WeatherCodes
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Ce que montre le graphique du détail d'un jour (une mesure à la fois). */
private enum class Metric(val label: String) { TEMP("Température"), RAIN("Pluie"), WIND("Vent"), UV("UV"), HUMIDITY("Humidité") }

/** Détail d'un jour : choix du jour, résumé, graphique heure par heure, lune et soleil. */
@Composable
fun DayDetailSheet(place: Place, f: Forecast, initial: LocalDate, onDismiss: () -> Unit) {
    var date by rememberSaveable { mutableStateOf(initial.toString()) }
    val day = f.daily.firstOrNull { it.date.toString() == date } ?: f.daily.first()
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(onDismiss, title = { Text(day.date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale)).replaceFirstChar { it.uppercase() }) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DaySelector(f, day.date) { date = it.toString() }
            DayHeader(place, f, day)
            var metric by rememberSaveable { mutableStateOf(Metric.TEMP) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric.entries.forEach { m -> FilterChip(m == metric, { metric = m }, { Text(m.label) }) }
            }
            val hours = f.hourly.filter { it.time.toLocalDate() == day.date }
            if (hours.size >= 2) HourChart(f, hours, metric, day.date == f.current.time.toLocalDate())
            DayFacts(place, f, day)
        }
    })
}

/** Les jours en pastilles : le jour choisi est plein. */
@Composable
private fun DaySelector(f: Forecast, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val c = MaterialTheme.colorScheme
    val today = f.current.time.toLocalDate()
    val locale = LocalConfiguration.current.locales[0]
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { state.scrollToItem((f.daily.indexOfFirst { it.date == selected } - 2).coerceAtLeast(0)) }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(f.daily.size) { i ->
            val d = f.daily[i].date
            val on = d == selected
            val fg = if (on) c.onPrimary else c.onSurface
            Column(Modifier.widthIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(if (on) c.primary else c.surfaceContainerLowest)
                .selectable(on, role = Role.Tab) { onSelect(d) }.padding(horizontal = 6.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (d == today) "Auj." else d.dayOfWeek.getDisplayName(JTextStyle.SHORT, locale).replaceFirstChar { it.uppercase() },
                    color = if (on) fg else c.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1)
                Text("${d.dayOfMonth}", color = fg, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Le temps du jour, sur le ciel qui va avec. */
@Composable
private fun DayHeader(place: Place, f: Forecast, d: DayWeather) {
    val isToday = d.date == f.current.time.toLocalDate()
    val mood = SkyMood(WeatherCodes.kind(d.code), SkyMood.Phase.DAY, d.code)
    val white = Color.White
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))) {
        Box(Modifier.matchParentSize()) { SkyBackground(mood, animated = false) }
        Box(Modifier.matchParentSize().background(skyVeil(mood)))
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.weather(d.code), 52.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(place.name, color = white, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(WeatherCodes.label(d.code), color = white, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Max. ${Units.temp(d.max)}  Min. ${Units.temp(d.min)}", color = white, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(Texts.day(f, d.date, from = if (isToday) f.current.time else null), color = white, fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

/** Valeur affichée d'une heure pour une mesure (dans l'unité choisie). */
private fun value(h: HourWeather, m: Metric): Double = when (m) {
    Metric.TEMP -> Units.tempValue(h.temperature)
    Metric.RAIN -> if (Units.settings.precip == Units.Precip.IN) h.precipitation / 25.4 else h.precipitation
    Metric.WIND -> Units.windValue(h.windSpeed)
    Metric.UV -> h.uvIndex
    Metric.HUMIDITY -> h.humidity.toDouble()
}

/** Seconde courbe, plus discrète : ressenti pour la température, rafales pour le vent. */
private fun secondary(h: HourWeather, m: Metric): Double? = when (m) {
    Metric.TEMP -> Units.tempValue(h.feelsLike)
    Metric.WIND -> Units.windValue(h.windGusts)
    else -> null
}

private fun describe(h: HourWeather, m: Metric): String = "${h.time.hour} h · " + when (m) {
    Metric.TEMP -> "${Units.temp(h.temperature)}, ressenti ${Units.temp(h.feelsLike)}"
    Metric.RAIN -> "${Units.precip(h.precipitation)} · risque ${h.precipProbability} %"
    Metric.WIND -> "${Units.wind(h.windSpeed)}, rafales ${Units.wind(h.windGusts)}"
    Metric.UV -> "indice UV ${h.uvIndex.roundToInt()}"
    Metric.HUMIDITY -> "${h.humidity} %"
}

/**
 * Graphique de la journée : une mesure, en ligne (température, vent, humidité) ou en barres (pluie, UV),
 * une seule échelle. Toucher ou glisser le doigt pour lire la valeur d'une heure.
 */
@Composable
private fun HourChart(f: Forecast, hours: List<HourWeather>, metric: Metric, isToday: Boolean) {
    val nowIndex = if (isToday) hours.indexOfFirst { it.time.hour == f.current.time.hour } else -1
    var selected by remember(hours, metric) {
        mutableIntStateOf(if (nowIndex >= 0) nowIndex else hours.indices.maxBy { value(hours[it], metric) })
    }
    val measurer = rememberTextMeasurer()
    val c = MaterialTheme.colorScheme
    val dark = isDark()
    val ink = c.onSurface
    val dim = c.onSurfaceVariant
    val color = when (metric) {
        Metric.TEMP -> ink
        Metric.RAIN -> if (dark) Color(0xFF5AB4FF) else Color(0xFF0A6CE0)
        Metric.WIND -> if (dark) Color(0xFF5FE0D0) else Color(0xFF0E8C8A)
        Metric.UV -> if (dark) Color(0xFFF7D64A) else Color(0xFFB07F00)
        Metric.HUMIDITY -> if (dark) Color(0xFF8FB8FF) else Color(0xFF4A5FC9)
    }
    val bars = metric == Metric.RAIN || metric == Metric.UV
    val values = hours.map { value(it, metric) }
    val second = hours.map { secondary(it, metric) }
    val all = values + second.filterNotNull()
    // Échelle : à partir de 0 pour les barres et le vent, sinon autour des valeurs, arrondie à des pas lisibles
    val step = when (metric) {
        Metric.TEMP -> 5.0
        Metric.RAIN -> if (Units.settings.precip == Units.Precip.IN) 0.02 else 0.5
        Metric.WIND -> 10.0
        Metric.UV -> 2.0
        Metric.HUMIDITY -> 25.0
    }
    val lo = if (metric == Metric.TEMP) floor(all.min() / step) * step else 0.0
    val hi = when (metric) {
        Metric.HUMIDITY -> 100.0
        else -> (ceil(all.max() / step) * step).coerceAtLeast(lo + step * 2)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surfaceContainerLowest).padding(16.dp)) {
        Text(describe(hours[selected], metric), fontWeight = FontWeight.SemiBold)
        val legend = when (metric) { Metric.TEMP -> "Ressenti" to "Température"; Metric.WIND -> "Rafales" to "Vent"; else -> null }
        if (legend != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Box(Modifier.size(width = 14.dp, height = 2.dp).background(color))
            Text("  ${legend.second}    ", color = dim, fontSize = 13.sp, lineHeight = 17.sp)
            Box(Modifier.size(width = 14.dp, height = 2.dp).background(color.copy(alpha = 0.45f)))
            Text("  ${legend.first}", color = dim, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.height(10.dp))
        val labelStyle = TextStyle(color = dim, fontSize = 11.sp)
        Canvas(Modifier.fillMaxWidth().height(190.dp)
            .pointerInput(hours, metric) {
                detectTapGestures { p -> selected = ((p.x / (size.width - 44.dp.toPx())) * hours.size).toInt().coerceIn(0, hours.lastIndex) }
            }
            .pointerInput(hours, metric) {
                detectHorizontalDragGestures { change, _ ->
                    selected = ((change.position.x / (size.width - 44.dp.toPx())) * hours.size).toInt().coerceIn(0, hours.lastIndex)
                }
            }) {
            val axisW = 44.dp.toPx()
            val bottomH = 18.dp.toPx()
            val w = size.width - axisW
            val h = size.height - bottomH
            val cell = w / hours.size
            fun y(v: Double) = (h - ((v - lo) / (hi - lo)) * h).toFloat().coerceIn(0f, h)
            fun x(i: Int) = cell * i + cell / 2
            // Grille et graduations (à droite)
            val ticks = generateSequence(lo) { it + step }.takeWhile { it <= hi + 1e-9 }.toList()
            val every = ((ticks.size + 3) / 4).coerceAtLeast(1)
            ticks.forEachIndexed { i, t ->
                if (i % every != 0 && i != ticks.lastIndex) return@forEachIndexed
                drawLine(ink.copy(alpha = 0.10f), Offset(0f, y(t)), Offset(w, y(t)), 1f)
                val label = when (metric) {
                    Metric.TEMP -> "${t.roundToInt()}°"
                    Metric.RAIN -> if (Units.settings.precip == Units.Precip.IN) "%.2f".format(t) else "%.1f".format(t)
                    Metric.HUMIDITY -> "${t.roundToInt()} %"
                    else -> "${t.roundToInt()}"
                }
                drawText(measurer, label, Offset(w + 6.dp.toPx(), (y(t) - 7.dp.toPx()).coerceIn(0f, h - 12.dp.toPx())), labelStyle)
            }
            // Heures en bas
            listOf(0, 6, 12, 18).forEach { hr ->
                val i = hours.indexOfFirst { it.time.hour == hr }
                if (i >= 0) drawText(measurer, "$hr h", Offset((x(i) - 8.dp.toPx()).coerceAtLeast(0f), h + 3.dp.toPx()), labelStyle)
            }
            // Maintenant
            if (nowIndex >= 0) {
                val xn = x(nowIndex)
                drawLine(ink.copy(alpha = 0.35f), Offset(xn, 0f), Offset(xn, h), 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            }
            if (bars) {
                values.forEachIndexed { i, v ->
                    if (v <= 0) return@forEachIndexed
                    val top = y(v).coerceAtMost(h - 3f)
                    val bw = (cell - 3f).coerceAtLeast(2f)
                    drawRoundRect(color.copy(alpha = if (i == selected) 1f else 0.6f), Offset(x(i) - bw / 2, top), Size(bw, h - top),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()))
                }
            } else {
                fun path(vs: List<Double>): Path = Path().apply {
                    vs.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) }
                }
                if (second.all { it != null }) {
                    drawPath(path(second.map { it!! }), color.copy(alpha = 0.45f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                }
                // Température : couleur selon la valeur (froid en bas, chaud en haut)
                val tone = { k: Color -> if (dark) k else lerp(k, Color.Black, .28f) }
                val brush = if (metric == Metric.TEMP) {
                    val cel = { v: Double -> if (Units.settings.temp == Units.Temp.F) (v - 32) * 5 / 9 else v }
                    Brush.verticalGradient(listOf(tone(tempColor(cel(hi))), tone(tempColor(cel(lo)))), startY = 0f, endY = h)
                } else Brush.verticalGradient(listOf(color, color))
                drawPath(path(values), brush, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
            // Heure choisie
            val xs = x(selected)
            drawLine(ink.copy(alpha = 0.6f), Offset(xs, 0f), Offset(xs, h), 1.5f)
            if (!bars) {
                drawCircle(c.surfaceContainerLowest, 7.dp.toPx(), Offset(xs, y(values[selected])))
                drawCircle(c.primary, 5.dp.toPx(), Offset(xs, y(values[selected])))
            }
        }
    }
}

@Composable
private fun DayFacts(place: Place, f: Forecast, d: DayWeather) {
    val zone = runCatching { ZoneId.of(f.timezone) }.getOrDefault(ZoneId.systemDefault())
    val hm = DateTimeFormatter.ofPattern("HH:mm")
    val moon = Moon.phase(d.date.atTime(12, 0).atZone(zone).toInstant())
    val moonTimes = Moon.times(d.date, place.lat, place.lon, zone)
    val facts = listOf(
        "Lever du soleil" to (d.sunrise?.format(hm) ?: "—"),
        "Coucher du soleil" to (d.sunset?.format(hm) ?: "—"),
        "Pluie" to Units.precip(d.precipitation),
        "Risque de pluie" to "${d.precipProbability} %",
        "Vent max." to Units.wind(d.windMax),
        "Rafales" to Units.wind(d.gustsMax),
        "Indice UV max." to "${d.uvMax.roundToInt()}",
        "Neige" to (if (d.snowfall > 0) Units.snow(d.snowfall) else "—"),
        "Lune" to moon.name,
        "Éclairée" to "${(moon.fraction * 100).roundToInt()} %",
        "Lever de la lune" to (moonTimes.rise?.format(hm) ?: if (moonTimes.alwaysUp) "visible toute la nuit" else "—"),
        "Coucher de la lune" to (moonTimes.set?.format(hm) ?: "—"),
    )
    val c = MaterialTheme.colorScheme
    Grouped(Modifier.clip(RoundedCornerShape(22.dp)).background(c.surfaceContainerLowest)) {
        facts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                row.forEach { (k, v) ->
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 10.dp)) {
                        Text(k, color = c.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
                        Text(v, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
