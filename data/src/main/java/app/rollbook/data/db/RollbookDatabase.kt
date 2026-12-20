package app.rollbook.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import java.time.Instant
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter fun instantToMillis(i: Instant?): Long? = i?.toEpochMilli()
    @TypeConverter fun millisToInstant(ms: Long?): Instant? = ms?.let(Instant::ofEpochMilli)

    /** Shutter lists are stored as "1.0,0.5,0.25"; a plain string beats a join table for a short fixed list. */
    @TypeConverter fun doublesToString(list: List<Double>?): String? = list?.joinToString(",")
    @TypeConverter fun stringToDoubles(s: String?): List<Double>? =
        s?.takeIf { it.isNotBlank() }?.split(',')?.map { it.trim().toDouble() }
}

@Dao
interface GearDao {
    @Query("SELECT * FROM camera ORDER BY name") fun cameras(): Flow<List<CameraEntity>>
    @Query("SELECT * FROM lens ORDER BY focalLengthMm, name") fun lenses(): Flow<List<LensEntity>>
    @Query("SELECT * FROM camera WHERE id = :id") suspend fun camera(id: Long): CameraEntity?
    @Query("SELECT * FROM lens WHERE id = :id") suspend fun lens(id: Long): LensEntity?
    @Query("SELECT * FROM lens WHERE id IN (:ids)") suspend fun lenses(ids: List<Long>): List<LensEntity>
    @Insert suspend fun insert(camera: CameraEntity): Long
    @Insert suspend fun insert(lens: LensEntity): Long
}

@Dao
interface StockDao {
    @Query("SELECT * FROM film_stock ORDER BY maker, name") fun all(): Flow<List<FilmStockEntity>>
    @Query("SELECT * FROM film_stock WHERE id = :id") suspend fun byId(id: String): FilmStockEntity?
    @Query("SELECT COUNT(*) FROM film_stock WHERE builtIn = 1") suspend fun builtInCount(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(stocks: List<FilmStockEntity>)
}

/** Logged frames per roll, for the Library. */
data class FrameCount(val rollId: Long, val logged: Int)

@Dao
interface RollDao {
    @Query("SELECT * FROM roll ORDER BY number DESC") fun all(): Flow<List<RollEntity>>
    @Query("SELECT * FROM roll WHERE id = :id") fun observe(id: Long): Flow<RollEntity?>
    @Query("SELECT * FROM roll WHERE id = :id") suspend fun byId(id: Long): RollEntity?
    @Query("SELECT MAX(number) FROM roll") suspend fun maxNumber(): Int?
    @Insert suspend fun insert(roll: RollEntity): Long
    @Update suspend fun update(roll: RollEntity)

    @Query("SELECT * FROM frame WHERE rollId = :rollId ORDER BY number") fun frames(rollId: Long): Flow<List<FrameEntity>>
    @Query("SELECT * FROM frame WHERE rollId = :rollId ORDER BY number") suspend fun framesNow(rollId: Long): List<FrameEntity>
    @Query("SELECT rollId, COUNT(*) AS logged FROM frame GROUP BY rollId") fun frameCounts(): Flow<List<FrameCount>>
    @Query("SELECT MAX(number) FROM frame WHERE rollId = :rollId") suspend fun lastFrameNumber(rollId: Long): Int?
    @Insert suspend fun insert(frame: FrameEntity): Long
    @Update suspend fun update(frame: FrameEntity)
    @Delete suspend fun delete(frame: FrameEntity)

    /**
     * "Camera says 17?": shift every frame from [fromNumber] on by [by]. Done highest-first when moving up
     * (and lowest-first when moving down) so the unique (rollId, number) index never collides mid-way.
     */
    @Transaction
    suspend fun shiftFrames(rollId: Long, fromNumber: Int, by: Int) {
        val moving = framesNow(rollId).filter { it.number >= fromNumber }
        val ordered = if (by > 0) moving.sortedByDescending { it.number } else moving.sortedBy { it.number }
        ordered.forEach { update(it.copy(number = it.number + by)) }
    }
}

@Database(
    entities = [CameraEntity::class, LensEntity::class, FilmStockEntity::class, RollEntity::class, FrameEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class RollbookDatabase : RoomDatabase() {
    abstract fun gear(): GearDao
    abstract fun stocks(): StockDao
    abstract fun rolls(): RollDao

    companion object {
        fun create(context: Context): RollbookDatabase =
            Room.databaseBuilder(context, RollbookDatabase::class.java, "rollbook.db").build()
    }
}
