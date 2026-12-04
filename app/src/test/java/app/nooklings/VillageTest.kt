package app.nooklings

import app.nooklings.bridge.VillageProvider
import app.nooklings.data.HOUR
import app.nooklings.data.Jar
import app.nooklings.data.Opening
import app.nooklings.data.Settings
import app.nooklings.domain.Catch
import app.nooklings.domain.Gift
import app.nooklings.domain.Place
import app.nooklings.domain.Tag
import app.nooklings.domain.Wx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class VillageTest {
    private val utc = ZoneOffset.UTC
    private val t0 = LocalDate.of(2026, 7, 1).atStartOfDay(utc).toInstant().toEpochMilli()

    @Test fun snapshotSpeaksTheVillageProtocol() {
        val jars = listOf(
            Jar(1, Tag.TEA, kind = Catch.SOUND, label = "Grandma's kettle", at = t0 + 10 * HOUR, sound = "a.m4a"),
            Jar(2, Tag.PEOPLE, kind = Catch.MEMO, label = "A secret talk", at = t0 + 30 * HOUR, note = "the words"),
            Jar(3, Tag.QUIET, tag2 = Tag.WARM, kind = Catch.BREW, label = "Jam", at = t0 + 34 * HOUR),
        )
        val opens = listOf(Opening(1, 1, t0 + 35 * HOUR))
        val now = t0 + 36 * HOUR
        val o = VillageProvider.snapshot(jars, opens, t0, now, ru = false, zone = utc)
        assertEquals("nooklings", o.getString("app"))
        val pets = o.getJSONArray("pets")
        // the cat and the dormouse from the start, the bullfinch came with the voices
        assertEquals(3, pets.length())
        val bySp = (0 until pets.length()).map { pets.getJSONObject(it) }.associateBy { it.getString("species") }
        assertEquals(setOf("cat", "dormouse", "bullfinch"), bySp.keys)
        assertTrue(bySp.values.all { it.getInt("stage") == 3 && it.getInt("slot") in 0..2 })
        assertEquals("Cat", bySp["cat"]!!.getString("name"))
        assertEquals(6, o.getJSONArray("species").length())
        val days = o.getJSONArray("days")
        assertEquals(2, days.length())
        assertEquals(2, days.getJSONObject(1).getInt("n"))
        val events = o.getJSONArray("events")
        assertEquals(4, events.length())
        assertEquals("A jar of Tea and food for the cat", events.getJSONObject(0).getString("en"))
        assertEquals("Jam of Quiet and Warmth for the dormouse and the cat", events.getJSONObject(2).getString("en"))
        val text = o.toString()
        assertFalse(text.contains("secret") || text.contains("kettle") || text.contains("words") || text.contains("m4a"))
    }

    @Test fun aHungryLodgerDozesAndTheFullWalk() {
        val jars = (0 until 31).map { Jar(it + 1L, Tag.TEA, kind = Catch.SOUND, label = "", at = t0 + it * HOUR) }
        val o = VillageProvider.snapshot(jars, emptyList(), t0, t0 + 40 * HOUR, ru = true, zone = utc)
        val pets = o.getJSONArray("pets")
        val bySp = (0 until pets.length()).map { pets.getJSONObject(it) }.associateBy { it.getString("species") }
        assertEquals(4, bySp["cat"]!!.getInt("stage"))
        assertEquals(0, bySp["cat"]!!.getInt("slot"))
        assertEquals(0, bySp["cat"]!!.getInt("frame"))
        assertEquals(3, bySp["dormouse"]!!.getInt("frame"))   // 40 hours without quiet: asleep in the scarf
        assertEquals("Соня", bySp["dormouse"]!!.getString("name"))
    }

    @Test fun aBackupComesBackWhole() {
        val jars = listOf(
            Jar(5, Tag.SKY, kind = Catch.LIGHT, label = "Rain", at = t0, wx = Wx.RAIN, temp = -3, place = "Town", color = 0x123456, photo = "p.jpg", rare = true),
            Jar(9, Tag.HANDS, tag2 = Tag.NEW, kind = Catch.MEMO, label = "Mended", at = t0 + HOUR, note = "a sock", steps = 12),
        )
        val opens = listOf(Opening(2, 9, t0 + 2 * HOUR), Opening(3, 77, t0 + 3 * HOUR))
        val s = Settings(onboarded = true, started = t0 - HOUR, dream = "CAT:1", dreamAt = t0, gifts = setOf(Gift.RUG, Gift.LEAF), place = Place("Town", "Region", 1.5, 2.5))
        val back = VillageProvider.decode(VillageProvider.encode(jars, opens, s).toString())
        assertNotNull(back)
        assertEquals(jars, back!!.jars)
        assertEquals(listOf(opens[0]), back.openings)      // an opening of a jar that isn't there is dropped
        val after = back.settings(Settings(stepBase = 40))
        assertEquals(t0 - HOUR, after.started); assertEquals("CAT:1", after.dream); assertEquals(setOf(Gift.RUG, Gift.LEAF), after.gifts)
        assertEquals(40, after.stepBase); assertTrue(after.onboarded); assertEquals("Town", after.place!!.name)
    }

    @Test fun onlyABackupOfThisPantryIsLoaded() {
        assertNull(VillageProvider.decode("not json"))
        assertNull(VillageProvider.decode("""{"app":"nightnest","format":1,"jars":[]}"""))
        assertNull(VillageProvider.decode("""{"app":"nooklings","format":99,"jars":[]}"""))
        val sneaky = """{"app":"nooklings","format":1,"jars":[{"id":1,"tag":"TEA","kind":"SOUND","label":"","at":1,"sound":"../../x"}]}"""
        assertNull(VillageProvider.decode(sneaky)!!.jars.single().sound)
    }
}
