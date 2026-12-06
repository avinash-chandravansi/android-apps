package com.pulse.card.tommy.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter fun p(v: Priority) = v.name
    @TypeConverter fun p(v: String) = Priority.valueOf(v)
    @TypeConverter fun s(v: Source) = v.name
    @TypeConverter fun s2(v: String) = Source.valueOf(v)
    @TypeConverter fun a(v: ActionType) = v.name
    @TypeConverter fun a2(v: String) = ActionType.valueOf(v)
}

data class AppCount(val appName: String, val pkg: String, val n: Int, val muted: Int)
data class DayCount(val day: Long, val total: Int, val passed: Int)
data class HourCount(val h: Int, val n: Int)
data class PriorityCount(val priority: Priority, val n: Int)

@Dao
interface AlertDao {
    @Insert suspend fun insert(a: AlertEntity): Long
    @Query("SELECT * FROM alerts WHERE id = :id") suspend fun get(id: Long): AlertEntity?
    @Query("SELECT * FROM alerts WHERE pkg = :pkg AND title = :title ORDER BY time DESC LIMIT 1") suspend fun latestFrom(pkg: String, title: String): AlertEntity?
    @Query("SELECT * FROM alerts WHERE pkg = :pkg ORDER BY time DESC LIMIT 1") suspend fun latestOf(pkg: String): AlertEntity?
    /** The agent dismissed it as noise: counts as kept quiet, with its reason. */
    @Query("UPDATE alerts SET passed = 0, source = 'AGENT', reason = :why WHERE id = (SELECT id FROM alerts WHERE pkg = :pkg AND title = :title ORDER BY time DESC LIMIT 1)") suspend fun markQuiet(pkg: String, title: String, why: String)

    @Query("SELECT * FROM alerts WHERE archived = :archived ORDER BY time DESC LIMIT 500")
    fun observe(archived: Boolean): Flow<List<AlertEntity>>
    @Query("SELECT * FROM alerts ORDER BY time DESC LIMIT :n") fun latest(n: Int): Flow<List<AlertEntity>>
    @Query("SELECT * FROM alerts WHERE time >= :since ORDER BY time DESC") suspend fun since(since: Long): List<AlertEntity>
    @Query("SELECT DISTINCT pkg FROM alerts WHERE time >= :since") suspend fun packagesSince(since: Long): List<String>

    @Query("SELECT COUNT(*) FROM alerts WHERE time >= :since") fun total(since: Long): Flow<Int>
    @Query("SELECT COUNT(*) FROM alerts WHERE time >= :since AND passed = :passed") fun count(since: Long, passed: Boolean): Flow<Int>
    @Query("SELECT priority, COUNT(*) AS n FROM alerts WHERE time >= :since GROUP BY priority") fun byPriority(since: Long): Flow<List<PriorityCount>>

    @Query("""SELECT appName, pkg, COUNT(*) AS n, SUM(CASE WHEN passed = 0 THEN 1 ELSE 0 END) AS muted
              FROM alerts WHERE time >= :since GROUP BY pkg ORDER BY n DESC LIMIT :limit""")
    fun topApps(since: Long, limit: Int): Flow<List<AppCount>>

    @Query("""SELECT (time + :tz) / 86400000 AS day, COUNT(*) AS total,
              SUM(CASE WHEN passed = 1 THEN 1 ELSE 0 END) AS passed
              FROM alerts WHERE time >= :since GROUP BY day ORDER BY day""")
    fun perDay(since: Long, tz: Long): Flow<List<DayCount>>

    @Query("""SELECT CAST(strftime('%H', (time + :tz) / 1000, 'unixepoch') AS INTEGER) AS h, COUNT(*) AS n
              FROM alerts WHERE time >= :since GROUP BY h ORDER BY h""")
    fun perHour(since: Long, tz: Long): Flow<List<HourCount>>

    @Query("SELECT * FROM alerts WHERE passed = 0 AND digested = 0 AND priority != 'SILENT' ORDER BY time DESC")
    suspend fun undigested(): List<AlertEntity>
    @Query("UPDATE alerts SET digested = 1 WHERE id IN (:ids)") suspend fun markDigested(ids: List<Long>)

    @Query("SELECT * FROM alerts WHERE snoozedUntil > 0 AND snoozedUntil <= :now") suspend fun dueSnoozes(now: Long): List<AlertEntity>
    @Query("UPDATE alerts SET snoozedUntil = :until WHERE id = :id") suspend fun snooze(id: Long, until: Long)

    @Query("UPDATE alerts SET archived = :v WHERE id = :id") suspend fun archive(id: Long, v: Boolean)
    @Query("UPDATE alerts SET priority = :p, source = 'MEMORY', reason = 'You relabelled this.' WHERE id = :id") suspend fun setPriority(id: Long, p: Priority)
    @Query("DELETE FROM alerts WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM alerts") suspend fun clear()
    @Query("DELETE FROM alerts WHERE time < :before") suspend fun prune(before: Long)
    @Query("DELETE FROM alerts WHERE pkg = :pkg") suspend fun deleteByPkg(pkg: String)
}

@Dao
interface ActionDao {
    @Insert suspend fun insert(a: ActionEntity)
    @Query("SELECT * FROM actions WHERE done = :done ORDER BY time DESC LIMIT 200") fun observe(done: Boolean): Flow<List<ActionEntity>>
    @Query("SELECT COUNT(*) FROM actions WHERE done = 0") fun pending(): Flow<Int>
    @Query("SELECT * FROM actions WHERE done = 0 ORDER BY time DESC LIMIT 12") suspend fun pendingNow(): List<ActionEntity>
    @Query("UPDATE actions SET done = :v WHERE id = :id") suspend fun setDone(id: Long, v: Boolean)
    @Query("DELETE FROM actions WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM actions WHERE done = 1") suspend fun clearDone()
    @Query("DELETE FROM actions WHERE appName = :app") suspend fun deleteByApp(app: String)
    @Query("SELECT COUNT(*) FROM actions WHERE type = :t AND payload = :payload AND time > :since") suspend fun dup(t: ActionType, payload: String, since: Long): Int
    /** One open item per kind and sender: a newer one replaces the older (four missed calls from one person is one thing to do). */
    @Query("DELETE FROM actions WHERE done = 0 AND type = :t AND title = :title") suspend fun dropOpen(t: ActionType, title: String)
    /** You dealt with the notification (opened it, swiped it, or read it in the app): its follow-ups are done. */
    @Query("UPDATE actions SET done = 1 WHERE done = 0 AND alertId IN (SELECT id FROM alerts WHERE pkg = :pkg AND title = :title)") suspend fun doneFor(pkg: String, title: String)
    @Query("UPDATE actions SET done = 1 WHERE done = 0 AND type = :t AND time < :before") suspend fun expire(t: ActionType, before: Long)
    @Query("UPDATE actions SET done = 1 WHERE done = 0") suspend fun doneAll()
    /** Older open copies of the same thing (same kind and title) go: only the latest stays. */
    @Query("DELETE FROM actions WHERE done = 0 AND id NOT IN (SELECT MAX(id) FROM actions WHERE done = 0 GROUP BY type, title)") suspend fun dedupeOpen()
    @Query("DELETE FROM actions WHERE done = 1 AND time < :before") suspend fun pruneDone(before: Long)
}

@Dao
interface MemoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(m: MemoryEntity)
    @Query("SELECT * FROM memory WHERE pkg = :pkg AND `key` = :key") suspend fun get(pkg: String, key: String): MemoryEntity?
    @Query("SELECT * FROM memory ORDER BY updated DESC") fun observe(): Flow<List<MemoryEntity>>
    @Query("DELETE FROM memory WHERE pkg = :pkg AND `key` = :key") suspend fun delete(pkg: String, key: String)
    @Query("DELETE FROM memory") suspend fun clear()
}

@Database(entities = [AlertEntity::class, ActionEntity::class, MemoryEntity::class], version = 2, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AlertDatabase : RoomDatabase() {
    abstract fun dao(): AlertDao
    abstract fun actions(): ActionDao
    abstract fun memory(): MemoryDao
    companion object {
        fun create(c: Context) = Room.databaseBuilder(c, AlertDatabase::class.java, "tommy.db")
            .fallbackToDestructiveMigration().build()
    }
}
