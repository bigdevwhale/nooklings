package app.nooklings

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.nooklings.bridge.VillageProvider
import app.nooklings.data.Backup
import app.nooklings.data.Files
import app.nooklings.data.Jar
import app.nooklings.data.NookDb
import app.nooklings.data.Opening
import app.nooklings.domain.At
import app.nooklings.domain.Catch
import app.nooklings.domain.Gift
import app.nooklings.domain.Tag
import app.nooklings.domain.Thing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Moving to another phone (#5): the whole pantry goes into one file and comes out the same. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val app = ApplicationProvider.getApplicationContext<NooklingsApp>()
    private val c get() = app.container
    private val sound = ByteArray(5000) { (it * 7).toByte() }
    private val video = ByteArray(70_000) { (it * 13).toByte() }

    private suspend fun fill() {
        c.seeding.first { !it }    // the demo build fills its pantry at the start
        c.jars.clearOpenings(); c.jars.clearJars()
        Files.sound(app, "s.ogg").writeBytes(sound); Files.video(app, "v.mp4").writeBytes(video); Files.photo(app, "f.jpg").writeBytes(byteArrayOf(1, 2, 3))
        c.jars.insertAll(listOf(
            Jar(1, Tag.PEOPLE, kind = Catch.SOUND, label = "Мамин голос", at = 1000, sound = "s.ogg"),
            Jar(2, Tag.WARM, kind = Catch.VIDEO, label = "Окно", at = 2000, photo = "f.jpg", video = "v.mp4"),
        ))
        c.jars.insertOpenings(listOf(Opening(1, 2, 3000)))
        c.settings.update { it.copy(onboarded = true, started = 500, gifts = setOf(Gift.RUG), spots = mapOf(Thing.CUP to Thing.CUP.settle(.2f, .3f))) }
    }

    private fun copy() = ByteArrayOutputStream().also { runBlocking { Backup.write(app, c, it) } }.toByteArray()

    @Test fun thePantryMovesWhole() = runBlocking {
        fill()
        val jars = c.jars.list(); val zip = copy()
        // the other phone: something else lives there
        c.jars.clearOpenings(); c.jars.clearJars()
        for (d in Files.DIRS) File(app.filesDir, d).listFiles()?.forEach { it.delete() }
        c.jars.insert(Jar(9, Tag.TEA, kind = Catch.SOUND, label = "Старая", at = 1, sound = "old.m4a"))
        Files.sound(app, "old.m4a").writeBytes(sound)
        c.settings.update { it.copy(gifts = emptySet(), spots = emptyMap(), stepBase = 77) }

        val read = Backup.read(app, zip.inputStream())
        assertEquals("nothing changes before the answer", 1, c.jars.count())
        Backup.apply(app, c, read)
        assertEquals(jars, c.jars.list()); assertEquals(listOf(Opening(1, 2, 3000)), c.jars.openingList())
        assertArrayEquals(sound, Files.sound(app, "s.ogg").readBytes()); assertArrayEquals(video, Files.video(app, "v.mp4").readBytes())
        assertFalse(Files.sound(app, "old.m4a").exists())
        val s = c.settings.now()
        assertEquals(setOf(Gift.RUG), s.gifts); assertEquals(.327f, s.spots[Thing.CUP]!!.v); assertEquals(77L, s.stepBase)
        assertFalse(File(app.cacheDir, "restore").exists())
        // tidying up afterwards takes nothing that belongs to a jar
        c.tidy(System.currentTimeMillis() + 10_000_000)
        assertTrue(Files.video(app, "v.mp4").exists() && Files.sound(app, "s.ogg").exists() && Files.photo(app, "f.jpg").exists())
    }

    private fun refused(bytes: ByteArray, newer: Boolean = false) {
        try { Backup.read(app, bytes.inputStream()); fail("read") } catch (e: Backup.NotACopy) { assertEquals(newer, e.newer) }
    }

    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, t) in files) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }.toByteArray()

    @Test fun aSpoiltOrForeignFileChangesNothing() = runBlocking {
        fill()
        val z = copy()
        Backup.check(z.inputStream(), 2)
        for (bad in listOf(z.copyOf(z.size / 2), z.copyOf().also { it[z.size / 2] = (it[z.size / 2] + 1).toByte() }))
            try { Backup.check(bad.inputStream(), 2); fail("checked") } catch (_: java.io.IOException) { }
        refused(z.copyOf().also { it[z.size / 2] = (it[z.size / 2] + 1).toByte() })
        refused(z.copyOf(z.size / 2)); refused("просто текст".toByteArray()); refused(ByteArray(0))
        refused(zip("folio.json" to "{}")); refused(zip("nooklings.json" to """{"app":"nooklings","format":99,"jars":[]}"""), newer = true)
        assertEquals(2, c.jars.count()); assertTrue(Files.video(app, "v.mp4").exists())
    }

    @Test fun aFileCannotLandOutsideItsFolder() = runBlocking {
        fill()
        val m = VillageProvider.encode(c.jars.list(), emptyList(), c.settings.now()).toString()
        val read = Backup.read(app, zip("nooklings.json" to m, "sounds/../../evil" to "x", "videos/.." to "x", "databases/x.db" to "x", "sounds/ok.ogg" to "x").inputStream())
        assertEquals(listOf("ok.ogg"), read.dir.walk().filter { it.isFile }.map { it.name }.toList())
        read.drop()
    }

    /** A copy Lingvale made with 1.4.0 had no videos, places or date. */
    @Test fun anOlderCopyStillLoads() = runBlocking {
        fill()
        val o = JSONObject(VillageProvider.encode(listOf(c.jars.list()[0]), emptyList(), c.settings.now()).toString())
        o.put("format", 1); o.remove("spots"); o.remove("savedAt"); o.getJSONArray("jars").getJSONObject(0).remove("video")
        val p = VillageProvider.decode(o.toString())!!
        assertEquals("Мамин голос", p.jars.single().label); assertEquals(emptyMap<Thing, At>(), p.spots); assertEquals(0L, p.savedAt)
    }

    /** Jars rolled in 1.4.0 are still there after the update. */
    @Test fun theOldPantryOpens() {
        val f = app.getDatabasePath("old.db").also { it.parentFile!!.mkdirs() }
        val schema = JSONObject(File("schemas/app.nooklings.data.NookDb/2.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            val es = schema.getJSONArray("entities")
            for (i in 0 until es.length()) es.getJSONObject(i).let { e ->
                val t = e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", t))
                e.optJSONArray("indices")?.let { x -> for (k in 0 until x.length()) db.execSQL(x.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", t)) }
            }
            val q = schema.getJSONArray("setupQueries"); for (i in 0 until q.length()) db.execSQL(q.getString(i))
            db.execSQL("INSERT INTO jars(id,tag,kind,label,at,place,color,sound,steps,rare,note) VALUES(4,'TEA','SOUND','Чайник',10,'',0,'a.m4a',0,0,'')")
            db.version = 2
        }
        val db = NookDb.create(app, "old.db")
        runBlocking { assertEquals(listOf(Jar(4, Tag.TEA, kind = Catch.SOUND, label = "Чайник", at = 10, sound = "a.m4a")), db.jars().list()) }
        db.close()
    }
}
