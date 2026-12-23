package app.nooklings.data

import android.content.Context
import androidx.room.withTransaction
import app.nooklings.AppContainer
import app.nooklings.bridge.VillageProvider
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The whole pantry in one file and back: the jars with their sounds, photos and videos, the openings, the gifts, the
 * dream, the town and where the things stand. Lingvale moves the pantry with the same file.
 */
object Backup {
    /** A copy read from a file and laid out in [dir]; nothing in the app has changed yet. */
    class Copy(val pantry: VillageProvider.Pantry, val dir: File) {
        fun drop() { dir.deleteRecursively() }
    }

    /** The file isn't a copy of a pantry, or ([newer]) was made by a newer Nooklings. */
    class NotACopy(val newer: Boolean) : Exception()

    /** Returns how many jars went in. */
    suspend fun write(ctx: Context, c: AppContainer, to: OutputStream): Int {
        val jars = c.jars.list()
        val opens = c.jars.openingList()
        val s = c.settings.now()
        ZipOutputStream(to).use { z ->
            z.putNextEntry(ZipEntry(VillageProvider.MANIFEST))
            z.write(VillageProvider.encode(jars, opens, s).toString().toByteArray()); z.closeEntry()
            for (j in jars) for ((dir, name) in Files.of(j)) {
                val f = File(File(ctx.filesDir, dir), name)
                if (!f.isFile) continue
                // packed already, so they go in as they are. Not by setLevel(): on a real phone a level changed on the way spoils the zip
                val crc = CRC32()
                val size = f.inputStream().use { i -> val b = ByteArray(64 * 1024); var n = 0L; while (true) { val k = i.read(b); if (k < 0) break; crc.update(b, 0, k); n += k }; n }
                z.putNextEntry(ZipEntry("$dir/$name").apply { method = ZipEntry.STORED; this.size = size; compressedSize = size; this.crc = crc.value })
                f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        return jars.size
    }

    /** Reads a written copy from end to end; anything lost or spoilt on the way throws. */
    fun check(from: InputStream, jars: Int) = ZipInputStream(from).use { z ->
        var found = -1
        val buf = ByteArray(64 * 1024)
        while (true) {
            val e = z.nextEntry ?: break
            if (e.name == VillageProvider.MANIFEST) found = VillageProvider.decode(z.readBytes().toString(Charsets.UTF_8))?.jars?.size ?: -1
            else while (z.read(buf) >= 0) Unit
        }
        if (found != jars) throw java.io.IOException("a copy of $found jars instead of $jars")
    }

    /** Unpacks a copy beside the pantry and checks it; throws [NotACopy] for anything else. */
    fun read(ctx: Context, from: InputStream): Copy {
        val dir = File(ctx.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var manifest: String? = null
            ZipInputStream(from).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    when {
                        e.name == VillageProvider.MANIFEST -> manifest = z.readBytes().toString(Charsets.UTF_8)
                        VillageProvider.FILE.matches(e.name) -> File(dir, e.name).apply { parentFile?.mkdirs() }.outputStream().use { z.copyTo(it) }
                    }
                }
            }
            val text = manifest ?: throw NotACopy(false)
            return Copy(VillageProvider.decode(text) ?: throw NotACopy(VillageProvider.newer(text)), dir)
        } catch (e: Exception) {
            dir.deleteRecursively()
            // cut short or spoilt on the way
            throw if (e is java.util.zip.ZipException || e is java.io.EOFException) NotACopy(false) else e
        }
    }

    /**
     * Puts a copy in place of the pantry. The files come first and the old ones go last, so if the phone runs out of
     * room on the way, the pantry stays as it was.
     */
    suspend fun apply(ctx: Context, c: AppContainer, copy: Copy) {
        try {
            for (name in Files.DIRS) for (f in File(copy.dir, name).listFiles().orEmpty()) {
                val to = File(File(ctx.filesDir, name).apply { mkdirs() }, f.name)
                if (!f.renameTo(to)) f.copyTo(to, overwrite = true)
            }
            c.db.withTransaction {
                c.jars.clearOpenings(); c.jars.clearJars()
                c.jars.insertAll(copy.pantry.jars); c.jars.insertOpenings(copy.pantry.openings)
            }
            c.settings.update { copy.pantry.settings(it) }
            c.landed.value = null
            val keep = copy.pantry.jars.flatMap { Files.of(it) }.toSet()
            for (name in Files.DIRS) for (f in File(ctx.filesDir, name).listFiles().orEmpty()) if (name to f.name !in keep) f.delete()
        } finally {
            copy.drop()
        }
    }
}
