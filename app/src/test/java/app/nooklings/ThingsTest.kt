package app.nooklings

import app.nooklings.data.Media
import app.nooklings.domain.At
import app.nooklings.domain.Rest
import app.nooklings.domain.Thing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThingsTest {
    @Test fun everythingStandsAtHome() {
        for (t in Thing.entries) t.settle(t.home.u, t.home.v).let {
            assertEquals(t.name, t.home.u, it.u, .001f); assertEquals(t.name, t.home.v, it.v, .001f)
        }
    }

    @Test fun nothingHangsInTheAir() {
        for (t in Thing.entries) for (i in 0..20) for (k in 0..20) {
            val a = t.settle(i / 20f, k / 20f)
            assertTrue("$t $a", a.u - t.w / 2 >= -.001f && a.u + t.w / 2 <= 1.001f)
            assertTrue("$t $a", when (t.rest) {
                Rest.FLOOR -> a.v in Thing.FLOOR..1f
                Rest.WALL -> a.v in .1f..Thing.WALL_END
                Rest.TOP -> a.v >= Thing.FLOOR || Thing.TOPS.any { (l, r, y) -> a.v == y && a.u - t.w / 2 >= l - .001f && a.u + t.w / 2 <= r + .001f }
            })
            assertEquals("settled things stay put", a, t.settle(a.u, a.v))
        }
    }

    @Test fun aCupGoesToTheNearestTop() {
        assertEquals(.327f, Thing.CUP.settle(.2f, .3f).v); assertEquals(.2f, Thing.CUP.settle(.85f, .18f).v)
        assertEquals(.8f, Thing.CUP.settle(.5f, .8f).v)
    }

    @Test fun placesAreWrittenAndRead() {
        val m = mapOf(Thing.CUP to Thing.CUP.settle(.2f, .3f), Thing.RUG to Thing.RUG.settle(.5f, .8f))
        assertEquals(m, Thing.read(Thing.write(m)))
        assertEquals(emptyMap<Thing, At>(), Thing.read(null)); assertEquals(emptyMap<Thing, At>(), Thing.read("SOFA:0.1:0.2,CUP:x:1,CUP:NaN:0.3,junk"))
    }

    @Test fun aSharedFileKeepsAPlainExtension() {
        assertEquals("ogg", Media.extension("voice.OGG")); assertEquals("opus", Media.extension("PTT-20261220-WA0001.opus"))
        assertEquals("audio", Media.extension("a.b/../x")); assertEquals("audio", Media.extension(null)); assertEquals("audio", Media.extension("noname"))
    }
}
