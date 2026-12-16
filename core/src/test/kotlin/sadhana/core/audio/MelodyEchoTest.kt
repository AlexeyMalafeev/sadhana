package sadhana.core.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MelodyEchoTest {
    @Test fun onlyTheMelodyRepeatsAfterThreeQuartersOfABeat() {
        val echo = MelodyEcho(400)
        val melody = Bus(256)
        val guitar = Bus(256)
        val b = Bus(256)
        guitar.l[0] = 1f
        melody.l[12] = 1f
        echo.mix(b, melody, 256, guitar)
        assertEquals(.32f, b.sl[12])
        b.clear(256)
        melody.clear(256)
        echo.mix(b, melody, 256)
        assertEquals(300 + 12 - 256, b.l.indexOfFirst { it != 0f })
        assertTrue(b.sr[56] > 0f)
    }

    @Test fun soloFluteIgnoresTablaEvenAfterTheDrumEntrance() {
        val o = MusicOptions(memory = true)
        val solo = createMusic(MusicPreset.BANSURI_SOLO, 16000, 42, o)
        val withSwitch = createMusic(MusicPreset.BANSURI_SOLO, 16000, 42, o.copy(tabla = true))
        val a = Bus(256)
        val b = Bus(256)
        repeat(16000 * 120 / 256) {
            a.clear(256)
            b.clear(256)
            solo.render(a, 256)
            withSwitch.render(b, 256)
            assertContentEquals(a.l, b.l)
            assertContentEquals(a.r, b.r)
            assertContentEquals(a.sl, b.sl)
            assertContentEquals(a.sr, b.sr)
        }
    }

    @Test fun freeOpeningAndLegacyLeadStayIntact() {
        for (memory in listOf(false, true)) {
            val plain = MusicOptions(memory = memory, melodyEcho = false)
            fun player(o: MusicOptions) = createMusic(MusicPreset.BANSURI, 16000, 42, o).apply { restPercussion(true) }
            val players = listOf(player(plain), player(plain.copy(tabla = true, meteredFlute = false)),
                player(plain.copy(tabla = true)), player(MusicOptions(memory = memory)))
            val buses = players.map { Bus(256) }
            var changed = false
            var echoed = false
            for (pos in 0 until 16000 * 95 step 256) {
                for (i in players.indices) {
                    buses[i].clear(256)
                    players[i].render(buses[i], 256)
                }
                val original = buses.first().l
                assertContentEquals(original, buses[1].l)
                if (pos < 16000 * 60) assertContentEquals(original, buses[2].l)
                else if (!original.contentEquals(buses[2].l)) changed = true
                if (pos < 16000 * 9) assertContentEquals(original, buses[3].l)
                else if (!original.contentEquals(buses[3].l)) echoed = true
            }
            assertTrue(changed && echoed)
        }
    }
}
