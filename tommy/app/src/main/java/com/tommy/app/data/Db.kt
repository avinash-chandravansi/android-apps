package com.tommy.app.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter fun p(v: Priority) = v.name
    @TypeConverter fun p(v: String) = Priority.valueOf(v)
    @TypeConverter fun s(v: Source) = v.name
    @TypeConverter fun s(v: String) = Source.valueOf(v)
}

data class AppCount(val appName: String, val pkg: String, val n: Int)
data class DayCount(val day: Long, val total: Int, val passed: Int)

@Dao
interface AlertDao {
    @Insert suspend fun insert(a: AlertEntity): Long

    @Query("SELECT * FROM alerts WHERE archived = :archived ORDER BY time DESC LIMIT 500")
    fun observe(archived: Boolean): Flow<List<AlertEntity>>

    @Query("SELECT * FROM alerts ORDER BY time DESC LIMIT :n")
    fun latest(n: Int): Flow<List<AlertEntity>>

    @Query("SELECT COUNT(*) FROM alerts WHERE time >= :since")
    fun total(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM alerts WHERE time >= :since AND passed = :passed")
    fun count(since: Long, passed: Boolean): Flow<Int>

    @Query("""SELECT appName, pkg, COUNT(*) AS n FROM alerts WHERE time >= :since
              GROUP BY pkg ORDER BY n DESC LIMIT 6""")
    fun topApps(since: Long): Flow<List<AppCount>>

    /** Per local-day totals; day = epoch-day computed with the supplied tz offset. */
    @Query("""SELECT (time + :tzOffset) / 86400000 AS day, COUNT(*) AS total,
              SUM(CASE WHEN passed = 1 THEN 1 ELSE 0 END) AS passed
              FROM alerts WHERE time >= :since GROUP BY day ORDER BY day""")
    fun perDay(since: Long, tzOffset: Long): Flow<List<DayCount>>

    @Query("""SELECT CAST(strftime('%H', (time + :tzOffset) / 1000, 'unixepoch') AS INTEGER) AS h
              FROM alerts WHERE time >= :since GROUP BY h ORDER BY COUNT(*) DESC LIMIT 1""")
    fun busiestHour(since: Long, tzOffset: Long): Flow<Int?>

    @Query("UPDATE alerts SET archived = :v WHERE id = :id") suspend fun archive(id: Long, v: Boolean)
    @Query("UPDATE alerts SET priority = :p WHERE id = :id") suspend fun setPriority(id: Long, p: Priority)
    @Query("DELETE FROM alerts WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM alerts") suspend fun clear()
    @Query("DELETE FROM alerts WHERE time < :before") suspend fun prune(before: Long)
}

@Database(entities = [AlertEntity::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AlertDatabase : RoomDatabase() {
    abstract fun dao(): AlertDao
    companion object {
        fun create(c: Context) = Room.databaseBuilder(c, AlertDatabase::class.java, "tommy.db").build()
    }
}
