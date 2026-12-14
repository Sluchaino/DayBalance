package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.daybalance.data.local.dao.DailyWaterGoalDao
import com.example.daybalance.data.local.dao.FoodEventDao
import com.example.daybalance.data.local.dao.WaterEntryDao
import com.example.daybalance.data.local.dao.WeightEntryDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.data.local.entity.ProgressionConfigEntity
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.data.local.entity.WeightEntryEntity
import java.time.Instant
import java.time.ZoneId

@Database(
    entities = [
        FoodEventEntity::class,
        WaterEntryEntity::class,
        DailyWaterGoalEntity::class,
        ProgressionConfigEntity::class,
        WaterSettingsEntity::class,
        WeightEntryEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
@TypeConverters(FoodEventTypeConverter::class, WaterInputTypeConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun foodEventDao(): FoodEventDao

    abstract fun waterEntryDao(): WaterEntryDao

    abstract fun dailyWaterGoalDao(): DailyWaterGoalDao

    abstract fun weightEntryDao(): WeightEntryDao

    companion object {
        private const val DATABASE_NAME = "daybalance.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `water_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `input_type` TEXT NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `unit_volume_ml` INTEGER NOT NULL,
                        `total_volume_ml` INTEGER NOT NULL,
                        `occurred_at` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_water_entries_occurred_at`
                    ON `water_entries` (`occurred_at`)
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_water_goals` (
                        `effective_date_epoch_day` INTEGER NOT NULL,
                        `goal_ml` INTEGER NOT NULL,
                        PRIMARY KEY(`effective_date_epoch_day`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `progression_configs` (
                        `effective_from_epoch_day` INTEGER NOT NULL,
                        `base_goal_ml` INTEGER NOT NULL,
                        `step_ml` INTEGER NOT NULL,
                        `period_days` INTEGER NOT NULL,
                        `max_goal_ml` INTEGER NOT NULL,
                        PRIMARY KEY(`effective_from_epoch_day`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val zone = ZoneId.systemDefault()
                db.execSQL("ALTER TABLE water_entries ADD COLUMN accounting_epoch_day INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE water_entries ADD COLUMN zone_id TEXT NOT NULL DEFAULT 'UTC'")
                db.query("SELECT id, occurred_at FROM water_entries").use { rows ->
                    db.compileStatement(
                        "UPDATE water_entries SET accounting_epoch_day = ?, zone_id = ? WHERE id = ?",
                    ).use { update ->
                        while (rows.moveToNext()) {
                            val day = Instant.ofEpochMilli(rows.getLong(1)).atZone(zone).toLocalDate()
                            update.bindLong(1, day.toEpochDay())
                            update.bindString(2, zone.id)
                            update.bindLong(3, rows.getLong(0))
                            update.executeUpdateDelete()
                        }
                    }
                }
                db.execSQL(
                    "CREATE INDEX index_water_entries_accounting_epoch_day ON water_entries (accounting_epoch_day)",
                )
                db.execSQL(
                    """
                    CREATE TABLE water_settings (
                        id INTEGER NOT NULL PRIMARY KEY,
                        glassVolumeMl INTEGER NOT NULL,
                        sipVolumeMl INTEGER NOT NULL,
                        mode TEXT,
                        observationFirstDay INTEGER,
                        reconciledThroughDay INTEGER
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val zone = ZoneId.systemDefault()
                db.execSQL("ALTER TABLE food_events ADD COLUMN accounting_epoch_day INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE food_events ADD COLUMN zone_id TEXT NOT NULL DEFAULT 'UTC'")
                db.query("SELECT id, occurred_at FROM food_events").use { rows ->
                    db.compileStatement(
                        "UPDATE food_events SET accounting_epoch_day = ?, zone_id = ? WHERE id = ?",
                    ).use { update ->
                        while (rows.moveToNext()) {
                            val date = Instant.ofEpochMilli(rows.getLong(1)).atZone(zone).toLocalDate()
                            update.bindLong(1, date.toEpochDay())
                            update.bindString(2, zone.id)
                            update.bindLong(3, rows.getLong(0))
                            update.executeUpdateDelete()
                        }
                    }
                }
                db.execSQL(
                    "CREATE INDEX index_food_events_accounting_epoch_day_occurred_at " +
                        "ON food_events (accounting_epoch_day, occurred_at)",
                )
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE weight_entries (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        weightGrams INTEGER NOT NULL,
                        measurementDate INTEGER NOT NULL,
                        occurredAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX index_weight_entries_measurementDate ON weight_entries (measurementDate)")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
