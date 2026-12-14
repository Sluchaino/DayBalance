package com.example.daybalance.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.entity.ProgressionConfigEntity
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.local.entity.WeightEntryEntity
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.water.WaterGoalStreak
import com.example.daybalance.domain.water.calculateWaterGoalStreak
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppDatabaseMigrationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrationFromVersion1KeepsDataAndCreatesNewTables() = runTest {
        createVersion1DatabaseWithFoodEvent()

        val database = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
            )
            .allowMainThreadQueries()
            .build()
        try {
            val foodEvents = database.foodEventDao().getEventsBetween(0, Long.MAX_VALUE)
            assertEquals(1, foodEvents.size)
            assertEquals(FoodEventType.MAIN, foodEvents.single().eventType)
            assertEquals(FOOD_TIME, foodEvents.single().occurredAt)

            val waterId = database.waterEntryDao().insert(
                WaterEntryEntity(
                    inputType = WaterInputType.ML,
                    quantity = 100,
                    unitVolumeMl = 1,
                    totalVolumeMl = 100,
                    occurredAt = WATER_TIME,
                    createdAt = WATER_TIME,
                    zoneId = java.time.ZoneId.systemDefault().id,
                    accountingEpochDay = java.time.Instant.ofEpochMilli(WATER_TIME).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                ),
            )

            assertTrue(waterId > 0)
            assertEquals(
                100L,
                database.waterEntryDao().getTotalVolumeMlBetween(WATER_TIME - 1, WATER_TIME + 1),
            )
            assertEquals(
                1,
                database.foodEventDao().getEventsBetween(0, Long.MAX_VALUE).size,
            )

            val goalChange = database.dailyWaterGoalDao().setGoal(GOAL_DAY, 1_000)
            assertEquals(GOAL_DAY, goalChange?.effectiveDateEpochDay)
            assertEquals(
                1_000L,
                database.dailyWaterGoalDao().getEffectiveGoal(GOAL_DAY)?.goalMl,
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun migration2To3KeepsWaterAndCreatesGoalTable() = runTest {
        createVersion2DatabaseWithWaterEntry()

        val database = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(
                150L,
                database.waterEntryDao()
                    .getTotalVolumeMlBetween(WATER_TIME - 1, WATER_TIME + 1),
            )

            val goalChange = database.dailyWaterGoalDao().setGoal(GOAL_DAY, 1_000)
            assertTrue(goalChange!!.appliedImmediately)
            assertEquals(
                1_000L,
                database.dailyWaterGoalDao().getEffectiveGoal(GOAL_DAY)?.goalMl,
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun migration3To4KeepsGoalsAndCreatesProgressionTable() = runTest {
        createVersion3DatabaseWithGoalAndWaterEntry()

        val database = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            .addMigrations(AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(
                250L,
                database.waterEntryDao()
                    .getTotalVolumeMlBetween(WATER_TIME - 1, WATER_TIME + 1),
            )
            assertEquals(
                1_200L,
                database.dailyWaterGoalDao().getEffectiveGoal(GOAL_DAY)?.goalMl,
            )

            database.dailyWaterGoalDao().upsertConfig(
                ProgressionConfigEntity(
                    effectiveFromEpochDay = GOAL_DAY,
                    baseGoalMl = 1_200,
                    stepMl = 250,
                    periodDays = 7,
                    maxGoalMl = 2_000,
                ),
            )
            assertEquals(
                250L,
                database.dailyWaterGoalDao()
                    .getEffectiveConfig(GOAL_DAY)
                    ?.stepMl,
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFrom4KeepsAccountingDaysGoalsAndStreakAfterZoneChange() = runTest {
        createVersion3DatabaseWithGoalAndWaterEntry()
        val originalZone = TimeZone.getDefault()
        val firstDay = LocalDate.of(2026, 11, 17).toEpochDay()
        val secondDay = firstDay + 1
        val firstTime = Instant.parse("2026-11-16T22:30:00Z").toEpochMilli()
        val secondTime = Instant.parse("2026-11-17T22:30:00Z").toEpochMilli()
        SQLiteDatabase.openDatabase(context.getDatabasePath(DB_NAME).path, null, SQLiteDatabase.OPEN_READWRITE)
            .use { sqlite ->
                sqlite.execSQL(
                    "CREATE TABLE progression_configs (effective_from_epoch_day INTEGER NOT NULL PRIMARY KEY, " +
                        "base_goal_ml INTEGER NOT NULL, step_ml INTEGER NOT NULL, period_days INTEGER NOT NULL, " +
                        "max_goal_ml INTEGER NOT NULL)",
                )
                sqlite.execSQL("DELETE FROM water_entries")
                sqlite.execSQL("DELETE FROM daily_water_goals")
                sqlite.execSQL("INSERT INTO daily_water_goals VALUES ($firstDay, 500), ($secondDay, 600)")
                sqlite.execSQL(
                    "INSERT INTO water_entries VALUES " +
                        "(51, 'GLASS', 2, 250, 500, $firstTime, $firstTime), " +
                        "(52, 'SIP', 30, 20, 600, $secondTime, $secondTime)",
                )
                sqlite.version = 4
            }

        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
        try {
            val database = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                .addMigrations(AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7).build()
            try {
                val water = WaterRepository(database.waterEntryDao())
                val goals = WaterGoalRepository(database.dailyWaterGoalDao())
                // Force the migration in Moscow before the simulated travel.
                assertEquals(500L, water.observeDailyTotalMl(firstDay).first())
                TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

                val history = water.observeEntries(firstDay, secondDay + 1).first()
                assertEquals(listOf(51L, 52L), history.map { it.id })
                assertEquals(listOf(firstDay, secondDay), history.map { it.accountingEpochDay })
                assertEquals(listOf(firstTime, secondTime), history.map { it.occurredAt })
                assertEquals(listOf("Europe/Moscow", "Europe/Moscow"), history.map { it.zoneId })
                assertEquals(listOf(250, 20), history.map { it.unitVolumeMl })
                assertEquals(500L, goals.observeHistoricalGoalMl(firstDay).first())
                assertEquals(600L, water.observeDailyTotalMl(secondDay).first())
                assertEquals(
                    WaterGoalStreak(2, 2),
                    calculateWaterGoalStreak(
                        history,
                        goals.observeHistoricalGoals(firstDay..secondDay).first(),
                        secondDay + 1,
                        0,
                    ),
                )
            } finally {
                database.close()
            }
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }

    @Test
    fun migrationFrom5PreservesFoodEventsUsingZoneAtMigrationTime() = runTest {
        createVersion3DatabaseWithGoalAndWaterEntry()
        val beforeMidnight = Instant.parse("2026-12-31T20:59:59Z").toEpochMilli()
        val midnight = beforeMidnight + 1_000
        val createdAt = midnight + 60_000
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("Expected a version 3 fixture")

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    AppDatabase.MIGRATION_3_4.migrate(db)
                    AppDatabase.MIGRATION_4_5.migrate(db)
                }
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            helper.writableDatabase.execSQL(
                "INSERT INTO food_events VALUES " +
                    "(51, 'MAIN', $beforeMidnight, $createdAt), (52, 'SNACK', $midnight, $createdAt)",
            )
        }

        val originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
        try {
            val day = LocalDate.of(2026, 12, 31).toEpochDay()
            fun open() = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                .addMigrations(AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
                .build()
            val atMigration = open()
            try {
                assertEquals(51L, atMigration.foodEventDao().observeEventsForDay(day).first().single().id)
            } finally {
                atMigration.close()
            }
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val database = open()
            try {
                val dao = database.foodEventDao()
                val main = dao.observeEventsForDay(day).first().single()
                val snack = dao.observeEventsForDay(day + 1).first().single()
                assertEquals(listOf(51L, 52L), listOf(main.id, snack.id))
                assertEquals(listOf(FoodEventType.MAIN, FoodEventType.SNACK), listOf(main.eventType, snack.eventType))
                assertEquals(listOf(beforeMidnight, midnight), listOf(main.occurredAt, snack.occurredAt))
                assertEquals(listOf(createdAt, createdAt), listOf(main.createdAt, snack.createdAt))
                assertEquals(listOf(day, day + 1), listOf(main.accountingEpochDay, snack.accountingEpochDay))
                assertEquals(listOf("Europe/Moscow", "Europe/Moscow"), listOf(main.zoneId, snack.zoneId))
                assertEquals(1_200L, database.dailyWaterGoalDao().getEffectiveGoal(GOAL_DAY)?.goalMl)
            } finally {
                database.close()
            }
        } finally {
            TimeZone.setDefault(originalZone)
        }
    }

    @Test
    fun migrationFrom6CreatesWeightAndPreservesWaterFoodGoalsAndSettings() = runTest {
        createVersion3DatabaseWithGoalAndWaterEntry()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("Expected a version 3 fixture")

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    AppDatabase.MIGRATION_3_4.migrate(db)
                    AppDatabase.MIGRATION_4_5.migrate(db)
                    AppDatabase.MIGRATION_5_6.migrate(db)
                }
            })
            .build()
        val tables = listOf("water_entries", "food_events", "daily_water_goals", "progression_configs", "water_settings")
        fun snapshot(db: SupportSQLiteDatabase) = tables.associateWith { table ->
            db.query("SELECT * FROM $table").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(List(cursor.columnCount) { cursor.getString(it) })
                }
            }
        }
        val before = FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO food_events VALUES (51, 'SNACK', $FOOD_TIME, $FOOD_TIME, $GOAL_DAY, 'UTC')")
            db.execSQL("INSERT INTO progression_configs VALUES ($GOAL_DAY, 1200, 100, 7, 1800)")
            db.execSQL("INSERT INTO water_settings VALUES (1, 350, 20, 'GOAL', NULL, $GOAL_DAY)")
            snapshot(db)
        }

        val database = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            .addMigrations(AppDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        try {
            val db = database.openHelper.writableDatabase
            assertEquals(7, db.version)
            assertEquals(before, snapshot(db))
            val weights = database.weightEntryDao()
            val entry = WeightEntryEntity(weightGrams = 78_500, measurementDate = GOAL_DAY, occurredAt = FOOD_TIME)
            weights.saveForDate(entry)
            val first = checkNotNull(weights.observeDay(GOAL_DAY).first())
            weights.saveForDate(entry.copy(weightGrams = 79_100, occurredAt = WATER_TIME))
            assertEquals(listOf(first.copy(weightGrams = 79_100)), weights.observeSummary(GOAL_DAY).first())
        } finally {
            database.close()
        }
    }

    private fun createVersion1DatabaseWithFoodEvent() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            createFoodEventsTable(database)
            val values = ContentValues().apply {
                put("event_type", FoodEventType.MAIN.name)
                put("occurred_at", FOOD_TIME)
                put("created_at", FOOD_TIME)
            }
            database.insertOrThrow("food_events", null, values)
            database.version = 1
        }
    }

    private fun createVersion2DatabaseWithWaterEntry() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            createFoodEventsTable(database)
            database.execSQL(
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
            database.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_water_entries_occurred_at`
                ON `water_entries` (`occurred_at`)
                """.trimIndent(),
            )
            val values = ContentValues().apply {
                put("input_type", WaterInputType.ML.name)
                put("quantity", 150L)
                put("unit_volume_ml", 1)
                put("total_volume_ml", 150L)
                put("occurred_at", WATER_TIME)
                put("created_at", WATER_TIME)
            }
            database.insertOrThrow("water_entries", null, values)
            database.version = 2
        }
    }

    private fun createVersion3DatabaseWithGoalAndWaterEntry() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            createFoodEventsTable(database)
            database.execSQL(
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
            database.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_water_entries_occurred_at`
                ON `water_entries` (`occurred_at`)
                """.trimIndent(),
            )
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `daily_water_goals` (
                    `effective_date_epoch_day` INTEGER NOT NULL,
                    `goal_ml` INTEGER NOT NULL,
                    PRIMARY KEY(`effective_date_epoch_day`)
                )
                """.trimIndent(),
            )
            val waterValues = ContentValues().apply {
                put("input_type", WaterInputType.ML.name)
                put("quantity", 250L)
                put("unit_volume_ml", 1)
                put("total_volume_ml", 250L)
                put("occurred_at", WATER_TIME)
                put("created_at", WATER_TIME)
            }
            database.insertOrThrow("water_entries", null, waterValues)
            val goalValues = ContentValues().apply {
                put("effective_date_epoch_day", GOAL_DAY)
                put("goal_ml", 1_200L)
            }
            database.insertOrThrow("daily_water_goals", null, goalValues)
            database.version = 3
        }
    }

    private fun createFoodEventsTable(database: SQLiteDatabase) {
        database.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `food_events` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `event_type` TEXT NOT NULL,
                `occurred_at` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        database.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_food_events_occurred_at`
            ON `food_events` (`occurred_at`)
            """.trimIndent(),
        )
    }

    private companion object {
        const val DB_NAME = "app_database_migration_test.db"
        const val FOOD_TIME = 1_000_000L
        const val WATER_TIME = 2_000_000L
        const val GOAL_DAY = 20_000L
    }
}
