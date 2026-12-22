package com.sihasmart

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

@Entity data class Med(@PrimaryKey(autoGenerate = true) val id: Int = 0, val name: String, val dose: String, val time: String)

// type: WATER, STEPS, MED, MEAL, PERIOD. For PERIOD: date = start, amount = end day (0 = ongoing)
@Entity data class Record(@PrimaryKey(autoGenerate = true) val id: Int = 0, val type: String,
    val date: Long = LocalDate.now().toEpochDay(), val amount: Long = 0, val note: String = "")

@Dao interface AppDao {
    @Query("SELECT * FROM Med ORDER BY time") fun meds(): Flow<List<Med>>
    @Query("SELECT * FROM Record ORDER BY date DESC, id DESC") fun records(): Flow<List<Record>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(r: Record)
    @Insert suspend fun add(m: Med)
    @Delete suspend fun delete(m: Med)
    @Query("DELETE FROM Record WHERE type = :type AND date = :date AND note = :note")
    suspend fun remove(type: String, date: Long, note: String)
}

@Database(entities = [Med::class, Record::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): AppDao
    companion object {
        @Volatile private var db: Db? = null
        fun get(c: Context) = db ?: synchronized(this) {
            db ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "siha.db").build().also { db = it }
        }
    }
}

private val Context.store by preferencesDataStore("settings")
val defaults = mapOf("name" to "", "age" to "", "weight" to "", "height" to "",
    "waterGoal" to "2000", "stepGoal" to "8000",
    "breakfast" to "07:30", "lunch" to "13:00", "dinner" to "19:30",
    "waterTimes" to "09:00,11:00,13:00,15:00,17:00", "activityTime" to "18:00",
    "medOn" to "true", "waterOn" to "true", "mealOn" to "true", "periodOn" to "true", "activityOn" to "true")

fun Context.settings(): Flow<Map<String, String>> =
    store.data.map { p -> defaults + p.asMap().map { it.key.name to it.value.toString() } }

suspend fun Context.put(values: Map<String, String>) {
    store.edit { p -> values.forEach { p[stringPreferencesKey(it.key)] = it.value } }
}

// Average of recent cycle lengths; 28 days if there is not enough history
fun cycleLength(periods: List<Record>): Long {
    val gaps = periods.map { it.date }.sortedDescending().zipWithNext { a, b -> a - b }
        .filter { it in 15..60 }.take(6)
    return if (gaps.isEmpty()) 28 else gaps.average().toLong()
}
fun nextPeriod(periods: List<Record>): LocalDate? =
    periods.maxByOrNull { it.date }?.let { LocalDate.ofEpochDay(it.date + cycleLength(periods)) }
