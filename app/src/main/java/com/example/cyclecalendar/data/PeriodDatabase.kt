package com.example.cyclecalendar.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

class LocalDateConverter {
    @TypeConverter
    fun fromLocalDate(value: LocalDate?): String? {
        return value?.toString()
    }

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? {
        return value?.let { LocalDate.parse(it) }
    }
}

// Таблица периодов (диапазон с датой начала и датой окончания)
@Entity(tableName = "periods")
data class PeriodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startDate: LocalDate,
    val endDate: LocalDate?
)

// Таблица отметок половых актов (по дням)
@Entity(tableName = "intercourse_days")
data class IntercourseDay(
    @PrimaryKey val date: LocalDate
)

// Таблица заметок по дням
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val date: LocalDate,
    val text: String
)

// Таблица локальных настроек
@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Dao
interface PeriodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(period: PeriodEntity): Long

    @Update
    suspend fun update(period: PeriodEntity)

    @Delete
    suspend fun delete(period: PeriodEntity)

    @Query("DELETE FROM periods WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM periods")
    suspend fun deleteAll()

    @Query("SELECT * FROM periods ORDER BY startDate ASC")
    fun observeAll(): Flow<List<PeriodEntity>>

    @Query("SELECT * FROM periods ORDER BY startDate ASC")
    suspend fun getAllSync(): List<PeriodEntity>
}

@Dao
interface IntercourseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(intercourseDay: IntercourseDay)

    @Delete
    suspend fun delete(intercourseDay: IntercourseDay)

    @Query("SELECT * FROM intercourse_days WHERE date = :date LIMIT 1")
    suspend fun get(date: LocalDate): IntercourseDay?

    @Query("SELECT * FROM intercourse_days ORDER BY date ASC")
    fun observeAll(): Flow<List<IntercourseDay>>
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY date ASC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: NoteEntity)

    @Query("DELETE FROM notes WHERE date = :date")
    suspend fun deleteByDate(date: LocalDate)
}

@Dao
interface SettingsDao {
    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun getSetting(key: String): Flow<String?>

    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun getSettingSync(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setSetting(setting: SettingEntity)
}

// Миграция 1 -> 2
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE period_days ADD COLUMN intercourse INTEGER NOT NULL DEFAULT 0")
    }
}

// Миграция 2 -> 3
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
    }
}

// Миграция 3 -> 4: переход с подневных записей на диапазоны периодов и отдельную таблицу половых актов
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `periods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `startDate` TEXT NOT NULL, `endDate` TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `intercourse_days` (`date` TEXT NOT NULL PRIMARY KEY)")

        db.execSQL("INSERT OR REPLACE INTO `intercourse_days` (`date`) SELECT `date` FROM `period_days` WHERE `intercourse` = 1")

        val cursor = db.query("SELECT `date` FROM `period_days` ORDER BY `date` ASC")
        val dates = mutableListOf<LocalDate>()
        while (cursor.moveToNext()) {
            val dateStr = cursor.getString(0)
            if (!dateStr.isNullOrEmpty()) {
                try {
                    dates.add(LocalDate.parse(dateStr))
                } catch (_: Exception) {}
            }
        }
        cursor.close()

        if (dates.isNotEmpty()) {
            var rangeStart = dates[0]
            var rangeEnd = dates[0]

            for (i in 1 until dates.size) {
                val current = dates[i]
                if (current == rangeEnd.plusDays(1)) {
                    rangeEnd = current
                } else {
                    db.execSQL(
                        "INSERT INTO `periods` (`startDate`, `endDate`) VALUES ('$rangeStart', '$rangeEnd')"
                    )
                    rangeStart = current
                    rangeEnd = current
                }
            }
            db.execSQL(
                "INSERT INTO `periods` (`startDate`, `endDate`) VALUES ('$rangeStart', '$rangeEnd')"
            )
        }

        db.execSQL("DROP TABLE IF EXISTS `period_days`")
    }
}

// Миграция 4 -> 5: таблица заметок
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `notes` (`date` TEXT NOT NULL, `text` TEXT NOT NULL, PRIMARY KEY(`date`))"
        )
    }
}

@Database(
    entities = [PeriodEntity::class, IntercourseDay::class, NoteEntity::class, SettingEntity::class],
    version = 5,
    exportSchema = false
)
@TypeConverters(LocalDateConverter::class)
abstract class PeriodDatabase : RoomDatabase() {
    abstract fun periodDao(): PeriodDao
    abstract fun intercourseDao(): IntercourseDao
    abstract fun noteDao(): NoteDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        @Volatile
        private var INSTANCE: PeriodDatabase? = null

        fun build(context: Context): PeriodDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PeriodDatabase::class.java,
                    "period_calendar.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build().also { INSTANCE = it }
            }
        }
    }
}

