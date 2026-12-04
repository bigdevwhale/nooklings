package app.nooklings.bridge

import android.annotation.SuppressLint
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.room.withTransaction
import app.nooklings.AppContainer
import app.nooklings.BuildConfig
import app.nooklings.NooklingsApp
import app.nooklings.data.Files
import app.nooklings.data.Jar
import app.nooklings.data.Opening
import app.nooklings.data.Settings
import app.nooklings.domain.Catch
import app.nooklings.domain.Gift
import app.nooklings.domain.House
import app.nooklings.domain.Lodger
import app.nooklings.domain.Pet
import app.nooklings.domain.Place
import app.nooklings.domain.Tag
import app.nooklings.domain.Wx
import app.nooklings.ru
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The bridge to Lingvale, the village where the pets of all the -ling apps live together.
 *
 * Lingvale asks through ContentResolver.call() and nobody else gets an answer: the caller must be Lingvale signed
 * with its release key (a debug or demo build also answers a Lingvale built with the same debug key).
 * Protocol v2, the same in every -ling app:
 *  - "hello"    → {v}
 *  - "snapshot" → {json}: the lodgers, the six kinds, the jars by day, the last week's jars (never their words, sounds or photos)
 *  - "art"      → {bytes}: one picture from res/drawable-nodpi (pet_*, room_*)
 *  - "backup"   (extras {fd}: a file open for writing) → {ok, name}: writes the whole pantry as a zip
 *  - "restore"  (extras {fd}: a file open for reading) → {ok, error}: loads such a zip in place of the pantry;
 *    error is "newer" for a zip from a newer Nooklings, "bad" when it isn't one
 * Only "restore" changes anything here, and Lingvale asks the player before it calls it.
 */
class VillageProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        if (!trusted(ctx)) throw SecurityException("Only Lingvale may ask")
        return when (method) {
            "hello" -> Bundle().apply { putInt("v", VERSION) }
            "snapshot" -> Bundle().apply { putString("json", snapshot(ctx).toString()) }
            "art" -> art(ctx, arg)
            "backup" -> backup(ctx, extras)
            "restore" -> restore(ctx, extras)
            else -> null
        }
    }

    private fun snapshot(ctx: Context): JSONObject = runBlocking {
        val c = container(ctx)
        val s = c.settings.now()
        snapshot(c.jars.list(), c.jars.openingList(), s.started, System.currentTimeMillis(), ctx.ru)
    }

    @Suppress("DEPRECATION")
    private fun fd(extras: Bundle?): ParcelFileDescriptor? = extras?.getParcelable("fd")

    private fun backup(ctx: Context, extras: Bundle?): Bundle {
        val fd = fd(extras) ?: return Bundle().apply { putBoolean("ok", false) }
        val ok = runCatching {
            val c = container(ctx)
            val (jars, opens, s) = runBlocking { Triple(c.jars.list(), c.jars.openingList(), c.settings.now()) }
            ZipOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(fd)).use { z ->
                z.putNextEntry(ZipEntry(MANIFEST)); z.write(encode(jars, opens, s).toString().toByteArray()); z.closeEntry()
                for (j in jars) {
                    j.photo?.let { put(z, "photos/$it", Files.photo(ctx, it)) }
                    j.sound?.let { put(z, "sounds/$it", Files.sound(ctx, it)) }
                }
            }
        }.onFailure { runCatching { fd.close() } }.isSuccess
        return Bundle().apply { putBoolean("ok", ok); putString("name", "nooklings.zip") }
    }

    private fun put(z: ZipOutputStream, name: String, f: File) {
        if (!f.isFile) return
        z.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
    }

    private fun restore(ctx: Context, extras: Bundle?): Bundle {
        val fd = fd(extras) ?: return failed("bad")
        val tmp = File(ctx.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var manifest: String? = null
            ZipInputStream(ParcelFileDescriptor.AutoCloseInputStream(fd)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    when {
                        e.name == MANIFEST -> manifest = z.readBytes().toString(Charsets.UTF_8)
                        FILE.matches(e.name) -> File(tmp, e.name).apply { parentFile?.mkdirs() }.outputStream().use { z.copyTo(it) }
                    }
                }
            }
            val pantry = decode(manifest ?: return failed("bad")) ?: return failed(if (newer(manifest!!)) "newer" else "bad")
            val c = container(ctx)
            runBlocking {
                c.db.withTransaction {
                    c.jars.clearOpenings(); c.jars.clearJars()
                    c.jars.insertAll(pantry.jars); c.jars.insertOpenings(pantry.openings)
                }
                for (dir in listOf(Files.photos(ctx), Files.sounds(ctx))) dir.listFiles()?.forEach { it.delete() }
                File(tmp, "photos").listFiles()?.forEach { it.copyTo(Files.photo(ctx, it.name), overwrite = true) }
                File(tmp, "sounds").listFiles()?.forEach { it.copyTo(Files.sound(ctx, it.name), overwrite = true) }
                c.settings.update { pantry.settings(it) }
            }
            return Bundle().apply { putBoolean("ok", true) }
        } catch (e: Exception) {
            runCatching { fd.close() }
            return failed("bad")
        } finally {
            tmp.deleteRecursively()
        }
    }

    private fun failed(error: String) = Bundle().apply { putBoolean("ok", false); putString("error", error) }

    private fun trusted(ctx: Context): Boolean {
        val pkg = callingPackage ?: return false
        if (pkg != HUB && !pkg.startsWith("$HUB.")) return false
        val pm = ctx.packageManager
        if (HUB_CERTS.any { pm.hasSigningCertificate(pkg, it, PackageManager.CERT_INPUT_SHA256) }) return true
        return BuildConfig.DEBUG && pm.checkSignatures(pkg, ctx.packageName) == PackageManager.SIGNATURE_MATCH
    }

    @SuppressLint("DiscouragedApi")
    private fun art(ctx: Context, name: String?): Bundle? {
        if (name == null || !ART.matches(name)) return null
        val id = ctx.resources.getIdentifier(name, "drawable", ctx.packageName)
        if (id == 0) return null
        return Bundle().apply { putByteArray("bytes", ctx.resources.openRawResource(id).use { it.readBytes() }) }
    }

    /** The provider can be asked before the application has finished starting; wait for it a little. */
    private fun container(ctx: Context): AppContainer {
        repeat(100) {
            runCatching { return (ctx.applicationContext as NooklingsApp).container }
            Thread.sleep(30)
        }
        error("not ready")
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    /** What a backup holds besides the files: the jars, the openings and the household's own settings. */
    data class Pantry(
        val jars: List<Jar>, val openings: List<Opening>,
        val started: Long, val dream: String?, val dreamAt: Long, val gifts: Set<Gift>, val place: Place?,
    ) {
        /** The settings after loading: the household moves in, the phone's own things (the step counter, the weather) stay. */
        fun settings(s: Settings) = s.copy(onboarded = true, started = started, dream = dream, dreamAt = dreamAt, gifts = gifts,
            place = place ?: s.place, outside = if (place != null && place != s.place) null else s.outside)
    }

    companion object {
        const val VERSION = 2
        /** The backup's own format; a newer one is refused with "newer". */
        const val FORMAT = 1
        const val HUB = "app.lingvale"
        const val MANIFEST = "nooklings.json"
        /** SHA-256 of Lingvale's certificates: our release key (GitHub) and the key Google Play signs it with. */
        private val HUB_CERTS = listOf(
            hex("CEF40A1786896D829CFA53115693AC9A53FC0349EAB84BAF64EFA648592D1ABF"),
            hex("6C264B7D86407B8DD761F54A065D5EE47815209358E9A7D448737E0AE1535752"),
        )
        private val ART = Regex("""pet_[a-z]+_[0-5]|room_(day|night)""")
        /** The only files a backup may put back: a photo or a sound by its plain name, nothing outside those folders. */
        private val FILE = Regex("""(photos|sounds)/[A-Za-z0-9._-]+""")
        private const val DAY = 86_400_000L
        /** Jars of its own kind that make a lodger "master" of the village. */
        const val MASTER = 30
        private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        private val NAME = mapOf(
            Pet.CAT to ("Кот" to "Cat"), Pet.DORMOUSE to ("Соня" to "Dormouse"), Pet.MOTH to ("Моль" to "Moth"),
            Pet.BULLFINCH to ("Снегирь" to "Bullfinch"), Pet.HEDGEHOG to ("Ёжик" to "Hedgehog"), Pet.RACCOON to ("Енотик" to "Raccoon"),
        )
        /** For whom a jar is: «для кота», "for the cat". */
        private val FOR = mapOf(
            Pet.CAT to ("кота" to "the cat"), Pet.DORMOUSE to ("сони" to "the dormouse"), Pet.MOTH to ("моли" to "the moth"),
            Pet.BULLFINCH to ("снегиря" to "the bullfinch"), Pet.HEDGEHOG to ("ёжика" to "the hedgehog"), Pet.RACCOON to ("енотика" to "the raccoon"),
        )
        private val ABOUT = mapOf(
            Pet.CAT to ("Живёт на печке, ест тепло и чай" to "Lives on the stove; eats warmth and tea"),
            Pet.DORMOUSE to ("Живёт в чашке, ест тишину" to "Lives in a teacup; eats quiet"),
            Pet.MOTH to ("Живёт у лампы, в очках, ест новое" to "Lives by the lamp, in glasses; eats something new"),
            Pet.BULLFINCH to ("Живёт на подоконнике, ест голоса" to "Lives on the windowsill; eats voices"),
            Pet.HEDGEHOG to ("Живёт в валенке, ест погоду и прогулки" to "Lives in a felt boot; eats weather and walks"),
            Pet.RACCOON to ("Живёт в корзинке с пряжей, ест сделанное руками" to "Lives in the yarn basket; eats things made by hand"),
        )
        private val TAG = mapOf(
            Tag.SKY to ("Погода" to "Weather"), Tag.WALK to ("Прогулка" to "Walk"), Tag.TEA to ("Чай и еда" to "Tea and food"),
            Tag.WARM to ("Тепло" to "Warmth"), Tag.QUIET to ("Тишина" to "Quiet"), Tag.NEW to ("Новое" to "Something new"),
            Tag.PEOPLE to ("Люди" to "People"), Tag.HANDS to ("Руками" to "By hand"),
        )

        private fun species(p: Pet) = p.name.lowercase()
        private fun hexColor(c: Int) = "#%06X".format(c and 0xFFFFFF)
        private fun epochDay(t: Long, zone: ZoneId) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toEpochDay()

        /** The picture in the village: 3 asleep in a scarf when hungry, else 0 awake. */
        fun frame(l: Lodger) = if (l.cold) 3 else 0

        /**
         * Everything Lingvale shows of the room: the lodgers who live here (the three fullest walk in the village),
         * all six kinds, the jars by day and the last week's jars and openings, named by their kind only:
         * the words written on a jar, its sound and its photo stay here.
         */
        fun snapshot(jars: List<Jar>, opens: List<Opening>, started: Long, now: Long, ru: Boolean, zone: ZoneId = ZoneId.systemDefault()): JSONObject {
            val lodgers = House.lodgers(jars, opens, started, now, zone)
            val team = lodgers.values.sortedWith(compareByDescending<Lodger> { it.food }.thenBy { it.pet.ordinal }).take(3).map { it.pet }
            val petsJson = JSONArray()
            for (l in lodgers.values) {
                val eaten = jars.count { j -> j.at <= now && j.tags.any { it.pet == l.pet } }
                val (nameRu, nameEn) = NAME.getValue(l.pet)
                petsJson.put(JSONObject()
                    .put("id", l.pet.ordinal + 1L).put("species", species(l.pet)).put("name", if (ru) nameRu else nameEn)
                    .put("stage", if (eaten >= MASTER) 4 else 3).put("progress", (eaten.toDouble() / MASTER).coerceAtMost(1.0))
                    .put("slot", team.indexOf(l.pet)).put("shiny", false).put("frame", frame(l))
                    .put("found", l.since).put("hatched", l.since))
            }
            val speciesJson = JSONArray()
            for (p in Pet.entries) {
                val (ru1, en1) = NAME.getValue(p); val (aRu, aEn) = ABOUT.getValue(p)
                speciesJson.put(JSONObject().put("id", species(p)).put("ru", ru1).put("en", en1).put("color", hexColor(p.eats.first().color))
                    .put("aboutRu", aRu).put("aboutEn", aEn).put("rare", false))
            }
            val today = epochDay(now, zone)
            val perDay = jars.filter { it.at <= now }.groupingBy { epochDay(it.at, zone) }.eachCount().toSortedMap()
            val daysJson = JSONArray()
            perDay.forEach { (d, n) -> if (d > today - 400) daysJson.put(JSONObject().put("d", d).put("n", n).put("min", 0)) }
            val week = now - 7 * DAY
            val byId = jars.associateBy { it.id }
            val events = jars.filter { it.at in week..now }.map { j ->
                val kinds = j.tags.map { TAG.getValue(it) }
                val pets = j.tags.map { it.pet }.distinct().map { FOR.getValue(it) }
                val what = if (j.kind == Catch.BREW) "Варенье" to "Jam" else "Банка" to "A jar"
                Triple(j.at,
                    "${what.first} «${kinds.joinToString("» и «") { it.first }}» для ${pets.joinToString(" и ") { it.first }}",
                    "${what.second} of ${kinds.joinToString(" and ") { it.second }} for ${pets.joinToString(" and ") { it.second }}")
            } + opens.filter { it.at in week..now }.mapNotNull { o ->
                val j = byId[o.jar] ?: return@mapNotNull null
                val (kRu, kEn) = TAG.getValue(j.tag)
                Triple(o.at, "Открыли банку «$kRu», все собрались у печки", "Opened a jar of $kEn; everyone gathered by the stove")
            }
            val eventsJson = JSONArray()
            for ((at, r, e) in events.sortedBy { it.first }) eventsJson.put(JSONObject().put("at", at).put("min", 0).put("ru", r).put("en", e))
            val hour = Instant.ofEpochMilli(now).atZone(zone).hour
            return JSONObject()
                .put("v", VERSION).put("app", "nooklings").put("version", BuildConfig.VERSION_NAME)
                .put("ru", ru).put("scene", if (hour in 7..18) "room_day" else "room_night")
                .put("pets", petsJson).put("species", speciesJson).put("days", daysJson).put("events", eventsJson)
        }

        fun encode(jars: List<Jar>, opens: List<Opening>, s: Settings): JSONObject {
            val js = JSONArray()
            for (j in jars) js.put(JSONObject()
                .put("id", j.id).put("tag", j.tag.name).put("tag2", j.tag2?.name ?: JSONObject.NULL).put("kind", j.kind.name)
                .put("label", j.label).put("at", j.at).put("wx", j.wx?.name ?: JSONObject.NULL).put("temp", j.temp ?: JSONObject.NULL)
                .put("place", j.place).put("color", j.color).put("photo", j.photo ?: JSONObject.NULL).put("sound", j.sound ?: JSONObject.NULL)
                .put("steps", j.steps).put("rare", j.rare).put("note", j.note))
            val os = JSONArray()
            for (o in opens) os.put(JSONObject().put("id", o.id).put("jar", o.jar).put("at", o.at))
            val place = s.place?.let { JSONObject().put("name", it.name).put("region", it.region).put("lat", it.lat).put("lon", it.lon) }
            return JSONObject()
                .put("app", "nooklings").put("format", FORMAT).put("version", BuildConfig.VERSION_NAME)
                .put("started", s.started).put("dream", s.dream ?: JSONObject.NULL).put("dreamAt", s.dreamAt)
                .put("gifts", JSONArray(s.gifts.map { it.name }.sorted())).put("place", place ?: JSONObject.NULL)
                .put("jars", js).put("openings", os)
        }

        private fun newer(text: String) = runCatching { JSONObject(text).let { it.optString("app") == "nooklings" && it.optInt("format") > FORMAT } }.getOrDefault(false)

        /** A backup read back, or null when the text isn't one this version can load. */
        fun decode(text: String): Pantry? = runCatching {
            val o = JSONObject(text)
            if (o.optString("app") != "nooklings" || o.optInt("format") !in 1..FORMAT) return null
            fun JSONObject.str(k: String) = if (isNull(k)) null else optString(k)
            val js = o.getJSONArray("jars")
            val jars = (0 until js.length()).map { js.getJSONObject(it) }.map { j ->
                Jar(id = j.getLong("id"), tag = Tag.valueOf(j.getString("tag")), tag2 = j.str("tag2")?.let(Tag::valueOf),
                    kind = Catch.valueOf(j.getString("kind")), label = j.optString("label"), at = j.getLong("at"),
                    wx = j.str("wx")?.let(Wx::valueOf), temp = if (j.isNull("temp")) null else j.getInt("temp"), place = j.optString("place"),
                    color = j.optInt("color"), photo = j.str("photo")?.takeIf { FILE.matches("photos/$it") },
                    sound = j.str("sound")?.takeIf { FILE.matches("sounds/$it") }, steps = j.optInt("steps"), rare = j.optBoolean("rare"),
                    note = j.optString("note"))
            }
            val ids = jars.map { it.id }.toSet()
            val os = o.optJSONArray("openings") ?: JSONArray()
            val opens = (0 until os.length()).map { os.getJSONObject(it) }
                .map { Opening(it.getLong("id"), it.getLong("jar"), it.getLong("at")) }.filter { it.jar in ids }
            val gs = o.optJSONArray("gifts") ?: JSONArray()
            val gifts = (0 until gs.length()).mapNotNull { i -> Gift.entries.firstOrNull { it.name == gs.optString(i) } }.toSet()
            val place = o.optJSONObject("place")?.let { Place(it.optString("name"), it.optString("region"), it.getDouble("lat"), it.getDouble("lon")) }
            Pantry(jars, opens, o.optLong("started"), o.str("dream"), o.optLong("dreamAt"), gifts, place)
        }.getOrNull()
    }
}
