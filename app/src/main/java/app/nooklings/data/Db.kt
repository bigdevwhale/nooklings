package app.nooklings.data

import android.content.Context
import androidx.room.Dao
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JarDao {
    @Query("SELECT * FROM jars ORDER BY at")
    fun all(): Flow<List<Jar>>

    @Query("SELECT * FROM jars ORDER BY at")
    suspend fun list(): List<Jar>

    @Query("SELECT * FROM jars WHERE id = :id")
    suspend fun get(id: Long): Jar?

    @Insert
    suspend fun insert(j: Jar): Long

    @Insert
    suspend fun insertAll(j: List<Jar>)

    @Update
    suspend fun update(j: Jar)

    @Delete
    suspend fun delete(j: Jar)

    @Query("SELECT COUNT(*) FROM jars")
    suspend fun count(): Int

    @Query("SELECT * FROM openings ORDER BY at")
    fun openings(): Flow<List<Opening>>

    @Query("SELECT * FROM openings ORDER BY at")
    suspend fun openingList(): List<Opening>

    @Insert
    suspend fun open(o: Opening): Long

    @Query("DELETE FROM openings WHERE jar = :id")
    suspend fun forgetOpenings(id: Long)

    @Insert
    suspend fun insertOpenings(o: List<Opening>)

    @Query("DELETE FROM jars")
    suspend fun clearJars()

    @Query("DELETE FROM openings")
    suspend fun clearOpenings()
}

@Database(entities = [Jar::class, Opening::class], version = 3, exportSchema = true, autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)])
abstract class NookDb : RoomDatabase() {
    abstract fun jars(): JarDao

    companion object {
        fun create(context: Context, name: String = "nooklings.db"): NookDb = Room.databaseBuilder(context, NookDb::class.java, name).build()
    }
}
