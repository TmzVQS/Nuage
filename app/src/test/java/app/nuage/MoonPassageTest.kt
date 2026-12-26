package app.nuage

import app.nuage.data.Moon
import app.nuage.data.WeatherCodes
import app.nuage.ui.SkyMood
import app.nuage.ui.skyGradient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MoonPassageTest {
    private val paris = ZoneId.of("Europe/Paris")

    /** La course suit les heures de lever et de coucher déjà affichées dans l'appli, pendant tout un mois. */
    @Test fun suitLeLeverEtLeCoucher() {
        var checked = 0
        for (i in 0..29) {
            val day = LocalDate.of(2026, 12, 1).plusDays(i.toLong())
            val rise = Moon.times(day, 48.85, 2.35, paris).rise?.atZone(paris)?.toInstant() ?: continue
            assertNull("$day avant le lever", Moon.passage(rise.minusSeconds(1200), 48.85, 2.35))
            assertTrue("$day au lever", Moon.passage(rise.plusSeconds(1200), 48.85, 2.35)!! < 0.08f)
            val set = (0..1).mapNotNull { Moon.times(day.plusDays(it.toLong()), 48.85, 2.35, paris).set?.atZone(paris)?.toInstant() }.first { it > rise }
            assertTrue("$day au coucher", Moon.passage(set.minusSeconds(1200), 48.85, 2.35)!! > 0.92f)
            assertNull("$day après le coucher", Moon.passage(set.plusSeconds(1200), 48.85, 2.35))
            assertEquals(0.5f, Moon.passage(rise.plusSeconds((set.epochSecond - rise.epochSecond) / 2), 48.85, 2.35)!!, 0.02f)
            checked++
        }
        assertTrue(checked >= 28)
    }

    @Test fun avanceSansReculer() {
        var t = Instant.parse("2026-12-24T17:00:00Z"); var last = -1f
        repeat(200) {
            val p = Moon.passage(t, 48.85, 2.35)
            if (p != null && last >= 0f && p < last) assertTrue(p < 0.05f)
            last = p ?: -1f; t = t.plusSeconds(600)
        }
    }

    @Test fun presDuPole() { for (h in 0..700 step 7) Moon.passage(Instant.parse("2026-12-01T00:00:00Z").plusSeconds(h * 3600L), 78.2, 15.6)?.let { assertTrue(it in 0f..1f) } }

    @Test fun chaqueTempsASaTeinte() {
        fun g(code: Int, p: SkyMood.Phase) = skyGradient(SkyMood(WeatherCodes.kind(code), p, code))
        for (p in listOf(SkyMood.Phase.DAY, SkyMood.Phase.NIGHT)) {
            val groups = listOf(0, 3, 45, 48, 53, 63, 65, 66, 73, 81, 95, 96)
            assertEquals("$p", groups.size, groups.map { g(it, p) }.toSet().size)
        }
        assertNotNull(g(1234, SkyMood.Phase.DAY))
    }
}
