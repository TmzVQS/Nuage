package app.nuage

import app.nuage.data.CurrentWeather
import app.nuage.data.DayWeather
import app.nuage.data.Forecast
import app.nuage.data.HourWeather
import app.nuage.data.WeatherCodes
import app.nuage.ui.SkyMood
import app.nuage.ui.moodOf
import app.nuage.wallpaper.weatherNow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Le widget, l'appli et le fond d'écran montrent le même temps, même quand le relevé a vieilli. */
class ForecastNowTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val day = LocalDate.of(2026, 12, 16)

    /** Relevé de 9 h sous la pluie ; grand soleil prévu à partir de 11 h. */
    private val f = Forecast(
        CurrentWeather(day.atTime(9, 0), 6.0, 4.0, 90, true, 1.2, 63, 1005.0, 20.0, 200, 40.0, 0.0),
        (0..23).map { h -> HourWeather(day.atTime(h, 0), h.toDouble(), 0, if (h < 11) 1.0 else 0.0, if (h < 11) 63 else 0, 10.0, 20.0, h in 8..17, 0.0) },
        listOf(DayWeather(day, 63, 12.0, 4.0, 5.0, 90, 0.0, day.atTime(8, 10), day.atTime(17, 0), 2.0, 20.0, 40.0)),
        emptyList(), "Europe/Paris", 0L,
    )

    private fun at(h: Int, m: Int): Instant = day.atTime(h, m).atZone(zone).toInstant()

    @Test fun widgetEtFondDEcranToujoursDAccord() {
        for (h in 9..23) for (m in listOf(0, 7, 29, 59)) {
            assertEquals("$h:$m", weatherNow(f, at(h, m)).mood, moodOf(f.at(at(h, m))))
        }
    }

    @Test fun laPluieDuMatinNeResteAffichee() {
        assertEquals(WeatherCodes.Kind.RAIN, moodOf(f.at(at(9, 30))).kind)
        val now = f.at(at(14, 10))
        assertEquals(SkyMood(WeatherCodes.Kind.CLEAR, SkyMood.Phase.DAY), moodOf(now))
        assertEquals(14.0, now.current.temperature, 0.0)
        assertEquals(0.0, now.current.precipitation, 0.0)
    }

    @Test fun laNuitTombeSansMiseAJour() =
        assertEquals(SkyMood.Phase.NIGHT, moodOf(f.at(at(21, 0))).phase)

    @Test fun horsDesPrevisionsConnuesRienNEstInvente() =
        assertSame(f, f.at(day.plusDays(20).atTime(12, 0).atZone(zone).toInstant()))
}
