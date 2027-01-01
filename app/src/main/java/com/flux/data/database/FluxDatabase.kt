package com.flux.data.database

import android.database.Cursor
import android.util.Log
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.flux.data.dao.CalendarEventDao
import com.flux.data.model.CalendarEventEntity
import com.flux.data.model.CalendarEventOverrideEntity
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.LegacyEventCompletionEntity
import com.flux.data.dao.EventDao
import com.flux.data.dao.EventInstanceDao
import com.flux.data.dao.HabitTimerDao
import com.flux.data.model.HabitTimerSession
import com.flux.data.dao.HabitInstanceDao
import com.flux.data.dao.HabitsDao
import com.flux.data.dao.JournalDao
import com.flux.data.dao.LabelDao
import com.flux.data.dao.NotesDao
import com.flux.data.dao.ProgressBoardDao
import com.flux.data.dao.SettingsDao
import com.flux.data.dao.TodoDao
import com.flux.data.dao.TodoInstanceDao
import com.flux.data.dao.WorkspaceDao
import com.flux.data.model.Converter
import com.flux.data.model.EventInstanceModel
import com.flux.data.model.EventModel
import com.flux.data.model.HabitInstanceModel
import com.flux.data.model.HabitModel
import com.flux.data.model.JournalModel
import com.flux.data.model.LabelModel
import com.flux.data.model.NotesModel
import com.flux.data.model.NoteFolder
import com.flux.data.model.ProgressBoardModel
import com.flux.data.model.SettingsModel
import com.flux.data.model.TodoInstance
import com.flux.data.model.TodoModel
import com.flux.data.model.WorkspaceModel
import com.flux.other.calendar.LegacyCalendarEvent
import com.flux.other.auth.PasswordHasher
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.serialization.json.Json
import java.time.ZoneId
import java.util.UUID

@Database(
    entities = [
        NoteFolder::class,
        EventModel::class,
        LabelModel::class,
        EventInstanceModel::class,
        SettingsModel::class,
        NotesModel::class,
        HabitModel::class,
        HabitInstanceModel::class,
        WorkspaceModel::class,
        TodoModel::class,
        JournalModel::class,
        ProgressBoardModel::class,
        TodoInstance::class,
        CalendarEventEntity::class,
        CalendarEventOverrideEntity::class,
        EventCompletionEntity::class,
        LegacyEventCompletionEntity::class,
        HabitTimerSession::class,
    ],
    version = 19,
    exportSchema = false
)
@TypeConverters(Converter::class)
abstract class FluxDatabase : RoomDatabase() {
    abstract val settingsDao: SettingsDao
    abstract val eventDao: EventDao
    abstract val calendarEventDao: CalendarEventDao
    abstract val notesDao: NotesDao
    abstract val workspaceDao: WorkspaceDao
    abstract val eventInstanceDao: EventInstanceDao
    abstract val habitDao: HabitsDao
    abstract val habitInstanceDao: HabitInstanceDao
    abstract val habitTimerDao: HabitTimerDao
    abstract val journalDao: JournalDao
    abstract val todoDao: TodoDao
    abstract val labelDao: LabelDao
    abstract val progressBoardDao: ProgressBoardDao
    abstract val todoInstanceDao: TodoInstanceDao
}

private fun SupportSQLiteDatabase.safeExec(sql: String) {
    try { execSQL(sql) } catch (_: Exception) {}
}

private fun SupportSQLiteDatabase.columnExists(table: String, column: String): Boolean {
    query("PRAGMA table_info($table)").use { cursor ->
        val nameIndex = cursor.getColumnIndex("name")
        while (cursor.moveToNext()) {
            if (cursor.getString(nameIndex).equals(column, ignoreCase = true)) return true
        }
    }
    return false
}

private fun SupportSQLiteDatabase.tableExists(table: String): Boolean {
    query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use {
        return it.moveToFirst()
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (!db.columnExists("SettingsModel", "fontNumber"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN fontNumber INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (!db.columnExists("NotesModel", "images"))
            db.safeExec("ALTER TABLE NotesModel ADD COLUMN images TEXT NOT NULL DEFAULT '[]'")
        if (!db.columnExists("HabitModel", "endDateTime"))
            db.safeExec("ALTER TABLE HabitModel ADD COLUMN endDateTime INTEGER NOT NULL DEFAULT -1")
        if (!db.columnExists("EventModel", "endDateTime"))
            db.safeExec("ALTER TABLE EventModel ADD COLUMN endDateTime INTEGER NOT NULL DEFAULT -1")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {

        // 1. WorkspaceModel selectedSpaces normalization
        if (!db.columnExists("WorkspaceModel", "selectedSpaces_new")) {
            db.safeExec("ALTER TABLE WorkspaceModel ADD COLUMN selectedSpaces_new TEXT NOT NULL DEFAULT ''")
        }

        val wsCursor = db.query("SELECT workspaceId, selectedSpaces FROM WorkspaceModel")
        while (wsCursor.moveToNext()) {
            val id = wsCursor.getString(0)
            val raw = wsCursor.getString(1) ?: ""
            val spaces = try {
                Json.decodeFromString<List<Int>>(raw).toMutableSet()
            } catch (_: Exception) {
                raw.splitToSequence(",").mapNotNull { it.trim().toIntOrNull() }.toMutableSet()
            }
            if (spaces.remove(4)) spaces.add(3)
            val normalized = spaces.map { if (it > 4) it - 1 else it }.toSet()
            db.safeExec("UPDATE WorkspaceModel SET selectedSpaces_new = '${normalized.joinToString(",")}' WHERE workspaceId = '$id'")
        }
        wsCursor.close()

        if (!db.tableExists("WorkspaceModel_new")) {
            db.safeExec("""
                CREATE TABLE WorkspaceModel_new (
                    workspaceId TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    description TEXT NOT NULL,
                    colorInd INTEGER NOT NULL,
                    cover TEXT NOT NULL,
                    icon INTEGER NOT NULL,
                    passKey TEXT NOT NULL,
                    isPinned INTEGER NOT NULL,
                    selectedSpaces TEXT NOT NULL
                )
            """)
            db.safeExec("""
                INSERT INTO WorkspaceModel_new
                SELECT workspaceId, title, description, colorInd, cover, icon, passKey, isPinned, selectedSpaces_new
                FROM WorkspaceModel
            """)
            db.safeExec("DROP TABLE WorkspaceModel")
            db.safeExec("ALTER TABLE WorkspaceModel_new RENAME TO WorkspaceModel")
        }

        // 2. SettingsModel columns
        if (!db.columnExists("SettingsModel", "storageRootUri"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN storageRootUri TEXT")
        if (!db.columnExists("SettingsModel", "startWithReadView"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN startWithReadView INTEGER NOT NULL DEFAULT 0")
        if (!db.columnExists("SettingsModel", "isLineNumbersVisible"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN isLineNumbersVisible INTEGER NOT NULL DEFAULT 0")
        if (!db.columnExists("SettingsModel", "isLintValid"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN isLintValid INTEGER NOT NULL DEFAULT 0")

        // 3. TodoItem ID migration
        val todoCursor = db.query("SELECT id, items FROM TodoModel")
        val gson = Gson()
        while (todoCursor.moveToNext()) {
            val todoId = todoCursor.getString(0)
            val itemsJson = todoCursor.getString(1)
            try {
                data class OldTodoItem(val value: String, val isChecked: Boolean)
                data class NewTodoItem(val id: String, val value: String, val isChecked: Boolean)
                val type = object : TypeToken<List<OldTodoItem>>() {}.type
                val oldItems: List<OldTodoItem> = gson.fromJson(itemsJson, type) ?: continue
                // Skip if already migrated (items already have id field)
                if (itemsJson.contains("\"id\"")) continue
                val newItems = oldItems.map { NewTodoItem(UUID.randomUUID().toString(), it.value, it.isChecked) }
                db.execSQL("UPDATE TodoModel SET items = ? WHERE id = ?", arrayOf(gson.toJson(newItems), todoId))
            } catch (_: Exception) {}
        }
        todoCursor.close()

        // 4. Journal + Notes table rebuild
        if (!db.tableExists("journalmodel_new")) {
            db.safeExec("""
                CREATE TABLE journalmodel_new (
                    journalId TEXT NOT NULL,
                    workspaceId TEXT NOT NULL,
                    text TEXT NOT NULL,
                    dateTime INTEGER NOT NULL,
                    PRIMARY KEY(journalId)
                )
            """)
            db.safeExec("INSERT INTO journalmodel_new SELECT journalId, workspaceId, text, dateTime FROM JournalModel")
            db.safeExec("DROP TABLE JournalModel")
            db.safeExec("ALTER TABLE journalmodel_new RENAME TO JournalModel")
        }

        if (!db.tableExists("NotesModel_new")) {
            db.safeExec("""
                CREATE TABLE NotesModel_new (
                    notesId TEXT NOT NULL,
                    workspaceId TEXT NOT NULL,
                    title TEXT NOT NULL,
                    description TEXT NOT NULL,
                    isPinned INTEGER NOT NULL,
                    labels TEXT NOT NULL,
                    lastEdited INTEGER NOT NULL,
                    PRIMARY KEY(notesId)
                )
            """)
            db.safeExec("""
                INSERT INTO NotesModel_new
                SELECT notesId, workspaceId, title, description, isPinned, labels, lastEdited
                FROM NotesModel
            """)
            db.safeExec("DROP TABLE NotesModel")
            db.safeExec("ALTER TABLE NotesModel_new RENAME TO NotesModel")
        }
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (!db.columnExists("SettingsModel", "backupFrequency"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN backupFrequency INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.safeExec("""
            CREATE TABLE IF NOT EXISTS `ProgressBoardModel` (
                `itemId` TEXT NOT NULL,
                `workspaceId` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `startDate` INTEGER NOT NULL,
                `endDate` INTEGER NOT NULL,
                `icon` INTEGER NOT NULL,
                `status` INTEGER NOT NULL,
                PRIMARY KEY(`itemId`)
            )
        """)
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (!db.columnExists("SettingsModel", "useSystemTimeFormat"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN useSystemTimeFormat INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {

        // ---------------------- HabitModel rebuild ----------------------
        if (!db.tableExists("HabitModel_new")) {

            db.safeExec("""
                CREATE TABLE HabitModel_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    description TEXT NOT NULL,
                    recurrence TEXT NOT NULL,
                    startDateTime INTEGER NOT NULL,
                    endDateTime INTEGER NOT NULL,
                    notificationOffset INTEGER NOT NULL,
                    workspaceId TEXT NOT NULL,
                    habitConfig TEXT NOT NULL
                )
            """)

            // Default HabitConfig → Simple
            val defaultConfig = """{"type":"Simple"}"""

            db.safeExec("""
                INSERT INTO HabitModel_new (
                    id, title, description, recurrence,
                    startDateTime, endDateTime,
                    notificationOffset, workspaceId, habitConfig
                )
                SELECT 
                    id, title, description, recurrence,
                    startDateTime, endDateTime,
                    notificationOffset, workspaceId,
                    '$defaultConfig'
                FROM HabitModel
            """)

            db.safeExec("DROP TABLE HabitModel")
            db.safeExec("ALTER TABLE HabitModel_new RENAME TO HabitModel")
        }

        if (!db.columnExists("HabitInstanceModel", "timeSpent"))
            db.safeExec("ALTER TABLE HabitInstanceModel ADD COLUMN timeSpent INTEGER NOT NULL DEFAULT 0")

        if (!db.columnExists("HabitInstanceModel", "isRunning"))
            db.safeExec("ALTER TABLE HabitInstanceModel ADD COLUMN isRunning INTEGER NOT NULL DEFAULT 0")

        if (!db.columnExists("HabitInstanceModel", "count"))
            db.safeExec("ALTER TABLE HabitInstanceModel ADD COLUMN count INTEGER NOT NULL DEFAULT 0")

        if (!db.tableExists("WorkspaceModel_new")) {
            db.safeExec("""
                CREATE TABLE WorkspaceModel_new (
                    workspaceId TEXT NOT NULL PRIMARY KEY,
                    title TEXT NOT NULL,
                    description TEXT NOT NULL,
                    colorInd INTEGER NOT NULL,
                    cover TEXT NOT NULL,
                    icon INTEGER NOT NULL,
                    passKey TEXT,
                    isPinned INTEGER NOT NULL,
                    selectedSpaces TEXT NOT NULL
                )
            """.trimIndent())

            db.safeExec("""
                INSERT INTO WorkspaceModel_new (
                    workspaceId, title, description, colorInd,
                    cover, icon, passKey, isPinned, selectedSpaces
                )
                SELECT 
                    workspaceId, title, description, colorInd,
                    cover, icon,
                    CASE WHEN passKey = '' THEN NULL ELSE passKey END,
                    isPinned, selectedSpaces
                FROM WorkspaceModel
            """.trimIndent())

            db.safeExec("DROP TABLE WorkspaceModel")
            db.safeExec("ALTER TABLE WorkspaceModel_new RENAME TO WorkspaceModel")
        }

        if (!db.columnExists("JournalModel", "labels"))
            db.safeExec("ALTER TABLE JournalModel ADD COLUMN labels TEXT NOT NULL DEFAULT '[]'")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {

        // 1. Create corrected TodoModel table with proper constraints
        db.safeExec("""
            CREATE TABLE TodoModel_new (
                id TEXT NOT NULL PRIMARY KEY,
                workspaceId TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL DEFAULT '',
                items TEXT NOT NULL DEFAULT '[]',
                startDateTime INTEGER NOT NULL DEFAULT ${System.currentTimeMillis()},
                recurrence TEXT NOT NULL DEFAULT '{"type":"NONE"}'
            )
        """.trimIndent())

        // 2. Copy existing data, coercing any nulls
        db.safeExec("""
            INSERT INTO TodoModel_new (id, workspaceId, title, items, startDateTime, recurrence)
                SELECT 
                    id,
                    COALESCE(workspaceId, ''),
                    COALESCE(title, ''),
                    COALESCE(items, '[]'),
                    ${System.currentTimeMillis()},   
                    '{"type":"NONE"}'                
                FROM TodoModel
        """.trimIndent())

        // 3. Swap tables
        db.safeExec("DROP TABLE TodoModel")
        db.safeExec("ALTER TABLE TodoModel_new RENAME TO TodoModel")

        // 4. Create TodoInstance table
        if (!db.tableExists("TodoInstance")) {
            db.safeExec("""
                CREATE TABLE TodoInstance (
                    id TEXT NOT NULL PRIMARY KEY,
                    todoId TEXT NOT NULL,
                    instanceDate INTEGER NOT NULL,
                    workspaceId TEXT NOT NULL,
                    items TEXT NOT NULL DEFAULT '[]',
                    FOREIGN KEY (todoId) REFERENCES TodoModel(id) ON DELETE CASCADE
                )
            """.trimIndent())
        }

        // 5. Create unique index on TodoInstance
        db.safeExec("""
            CREATE UNIQUE INDEX IF NOT EXISTS 
            index_TodoInstance_todoId_instanceDate
            ON TodoInstance(todoId, instanceDate)
        """.trimIndent())
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if (!db.columnExists("SettingsModel", "notesPreviewMode"))
            db.safeExec("ALTER TABLE SettingsModel ADD COLUMN notesPreviewMode INTEGER NOT NULL DEFAULT 1")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.safeExec(
            "CREATE INDEX IF NOT EXISTS `index_HabitModel_workspaceId` " +
                    "ON `HabitModel` (`workspaceId`)"
        )
        db.safeExec(
            "CREATE INDEX IF NOT EXISTS `index_HabitModel_endDateTime` " +
                    "ON `HabitModel` (`endDateTime`)"
        )
        db.safeExec(
            "CREATE INDEX IF NOT EXISTS `index_HabitInstanceModel_instanceDate` " +
                    "ON `HabitInstanceModel` (`instanceDate`)"
        )
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    private val OLD_TABLE = "WorkspaceModel"
    private val TMP_TABLE = "WorkspaceModel_new"

    override fun migrate(db: SupportSQLiteDatabase) {
        db.safeExec("ALTER TABLE NotesModel ADD COLUMN socialLinks TEXT NOT NULL DEFAULT '[]'")
        db.safeExec("ALTER TABLE JournalModel ADD COLUMN socialLinks TEXT NOT NULL DEFAULT '[]'")
        recreateTableWithHashedColumn(db)
        rehashExistingPasswords(db)
    }

    /** Step 1: recreate WorkspaceModel with passKeyHash instead of passKey, copying all rows as-is. */
    private fun recreateTableWithHashedColumn(db: SupportSQLiteDatabase) {
        db.safeExec(
            """
            CREATE TABLE IF NOT EXISTS `$TMP_TABLE` (
                `workspaceId` TEXT NOT NULL PRIMARY KEY,
                `title` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `colorInd` INTEGER NOT NULL,
                `cover` TEXT NOT NULL,
                `icon` INTEGER NOT NULL,
                `passKeyHash` TEXT,
                `isPinned` INTEGER NOT NULL,
                `selectedSpaces` TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.safeExec(
            """
            INSERT INTO `$TMP_TABLE`
                (`workspaceId`, `title`, `description`, `colorInd`, `cover`, `icon`, `passKeyHash`, `isPinned`, `selectedSpaces`)
            SELECT
                `workspaceId`, `title`, `description`, `colorInd`, `cover`, `icon`, `passKey`, `isPinned`, `selectedSpaces`
            FROM `$OLD_TABLE`
            """.trimIndent()
        )

        db.safeExec("DROP TABLE IF EXISTS `$OLD_TABLE`")
        db.safeExec("ALTER TABLE `$TMP_TABLE` RENAME TO `$OLD_TABLE`")
    }

    /**
     * Step 2: hash every non-blank plaintext passKeyHash value in place.
     * Row-level failures are isolated so one bad row can never crash the migration
     * or the app — this is a hard requirement, not an optimization.
     */
    private fun rehashExistingPasswords(db: SupportSQLiteDatabase) {
        var total = 0
        var migrated = 0
        var alreadyHashed = 0
        var failed = 0

        var cursor: Cursor? = null
        try {
            cursor = db.query(
                "SELECT `workspaceId`, `passKeyHash` FROM `$OLD_TABLE` " +
                        "WHERE `passKeyHash` IS NOT NULL AND TRIM(`passKeyHash`) != ''"
            )

            val idColumn = cursor.getColumnIndexOrThrow("workspaceId")
            val passColumn = cursor.getColumnIndexOrThrow("passKeyHash")

            while (cursor.moveToNext()) {
                total++
                val workspaceId = cursor.getString(idColumn)
                val currentValue = cursor.getString(passColumn)

                try {
                    if (PasswordHasher.isHashed(currentValue)) {
                        alreadyHashed++
                        continue
                    }

                    val hashed = PasswordHasher.hash(currentValue)

                    // Use safeExec-equivalent guarded update; bind values manually
                    // since safeExec (per your codebase) likely takes raw SQL only.
                    db.execSQL(
                        "UPDATE `$OLD_TABLE` SET `passKeyHash` = ? WHERE `workspaceId` = ?",
                        arrayOf(hashed, workspaceId)
                    )
                    migrated++
                } catch (rowError: Exception) {
                    failed++
                    Log.e(
                        "Migration_11_12",
                        "Failed to hash passkey for workspace $workspaceId, leaving value untouched",
                        rowError
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("Migration_11_12", "Critical error while iterating WorkspaceModel rows for hashing", e)
        } finally {
            cursor?.close()
            Log.i(
                "Migration_11_12",
                "Passkey hashing summary — total: $total, migrated: $migrated, " +
                        "alreadyHashed: $alreadyHashed, failed: $failed"
            )
        }
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {

        // -------------------------
        // TodoModel
        // -------------------------
        db.execSQL("""
            ALTER TABLE TodoModel
            ADD COLUMN `order` INTEGER NOT NULL DEFAULT 0
        """.trimIndent())

        db.query("""
            SELECT id
            FROM TodoModel
            ORDER BY startDateTime ASC
        """.trimIndent()).use { cursor ->
            var order = 0
            while (cursor.moveToNext()) {
                db.execSQL(
                    "UPDATE TodoModel SET `order` = ? WHERE id = ?",
                    arrayOf<Any>(order++, cursor.getString(0))
                )
            }
        }

        // -------------------------
        // HabitModel
        // -------------------------
        db.execSQL("""
            ALTER TABLE HabitModel
            ADD COLUMN `order` INTEGER NOT NULL DEFAULT 0
        """.trimIndent())

        db.query("""
            SELECT id
            FROM HabitModel
            ORDER BY startDateTime ASC
        """.trimIndent()).use { cursor ->
            var order = 0
            while (cursor.moveToNext()) {
                db.execSQL(
                    "UPDATE HabitModel SET `order` = ? WHERE id = ?",
                    arrayOf<Any>(order++, cursor.getString(0))
                )
            }
        }

        // -------------------------
        // NotesModel
        // -------------------------
        db.execSQL("""
            ALTER TABLE NotesModel
            ADD COLUMN `order` INTEGER NOT NULL DEFAULT 0
        """.trimIndent())

        db.query("""
            SELECT notesId
            FROM NotesModel
            ORDER BY lastEdited ASC
        """.trimIndent()).use { cursor ->
            var order = 0
            while (cursor.moveToNext()) {
                db.execSQL(
                    "UPDATE NotesModel SET `order` = ? WHERE notesId = ?",
                    arrayOf<Any>(order++, cursor.getString(0))
                )
            }
        }
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            ALTER TABLE SettingsModel
            ADD COLUMN defaultWorkspace TEXT DEFAULT NULL
            """.trimIndent()
        )
    }
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE CalendarEventEntity (
                id TEXT NOT NULL PRIMARY KEY, workspaceId TEXT NOT NULL,
                uid TEXT NOT NULL, title TEXT NOT NULL, calendarData TEXT NOT NULL,
                isImported INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX index_CalendarEventEntity_workspaceId_uid ON CalendarEventEntity (workspaceId, uid)")
        db.execSQL("""
            CREATE TABLE CalendarEventOverrideEntity (
                eventId TEXT NOT NULL, recurrenceId TEXT NOT NULL, calendarData TEXT NOT NULL,
                PRIMARY KEY (eventId, recurrenceId),
                FOREIGN KEY (eventId) REFERENCES CalendarEventEntity (id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE EventCompletionEntity (
                eventId TEXT NOT NULL, occurrenceKey TEXT NOT NULL,
                PRIMARY KEY (eventId, occurrenceKey),
                FOREIGN KEY (eventId) REFERENCES CalendarEventEntity (id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE LegacyEventCompletionEntity (
                eventId TEXT NOT NULL, workspaceId TEXT NOT NULL, instanceDate INTEGER NOT NULL,
                PRIMARY KEY (eventId, instanceDate)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX index_LegacyEventCompletionEntity_workspaceId ON LegacyEventCompletionEntity (workspaceId)")
        copyEvents(db)
    }
}

private fun copyEvents(db: SupportSQLiteDatabase) {
    val converter = Converter()
    val legacy = LegacyCalendarEvent(ZoneId.systemDefault())
    val events = mutableMapOf<String, EventModel>()
    val usedIds = mutableSetOf<Pair<String, String>>()
    db.query("""
        SELECT id, title, description, recurrence, startDateTime, endDateTime,
               notificationOffset, workspaceId
        FROM EventModel ORDER BY id
    """.trimIndent()).use { cursor ->
        while (cursor.moveToNext()) {
            val event = EventModel(
                id = cursor.getString(0), title = cursor.getString(1),
                description = cursor.getString(2), recurrence = converter.toRecurrence(cursor.getString(3)),
                startDateTime = cursor.getLong(4), endDateTime = cursor.getLong(5),
                notificationOffset = cursor.getLong(6), workspaceId = cursor.getString(7)
            )
            var uid = LegacyCalendarEvent.legacyUid(event.id)
            var suffix = 0
            while (!usedIds.add(event.workspaceId to uid)) {
                val key = event.id + ":" + suffix++
                uid = UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).toString() + "@flux"
            }
            val row = legacy.convert(event, uid)
            db.execSQL(
                "INSERT INTO CalendarEventEntity (id, workspaceId, uid, title, calendarData) VALUES (?, ?, ?, ?, ?)",
                arrayOf(row.id, row.workspaceId, row.uid, row.title, row.calendarData)
            )
            events[event.id] = event
        }
    }
    db.query("SELECT eventId, workspaceId, instanceDate FROM EventInstanceModel").use { cursor ->
        while (cursor.moveToNext()) {
            val id = cursor.getString(0)
            val workspaceId = cursor.getString(1)
            val date = cursor.getLong(2)
            val key = events[id]?.takeIf { it.workspaceId == workspaceId }
                ?.let { legacy.completionKey(it, date) }
            if (key == null) {
                db.execSQL(
                    "INSERT INTO LegacyEventCompletionEntity (eventId, workspaceId, instanceDate) VALUES (?, ?, ?)",
                    arrayOf<Any>(id, workspaceId, date)
                )
            } else {
                db.execSQL(
                    "INSERT OR IGNORE INTO EventCompletionEntity (eventId, occurrenceKey) VALUES (?, ?)",
                    arrayOf(id, key)
                )
            }
        }
    }
}
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_NotesModel_workspaceId_order` ON `NotesModel` (`workspaceId`, `order`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_JournalModel_workspaceId_dateTime` ON `JournalModel` (`workspaceId`, `dateTime`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_TodoModel_workspaceId_order` ON `TodoModel` (`workspaceId`, `order`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_TodoInstance_workspaceId_instanceDate` ON `TodoInstance` (`workspaceId`, `instanceDate`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_HabitModel_workspaceId_order` ON `HabitModel` (`workspaceId`, `order`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_HabitInstanceModel_workspaceId_instanceDate` ON `HabitInstanceModel` (`workspaceId`, `instanceDate`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_ProgressBoardModel_workspaceId` ON `ProgressBoardModel` (`workspaceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_LabelModel_workspaceId` ON `LabelModel` (`workspaceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_EventModel_workspaceId` ON `EventModel` (`workspaceId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_EventInstanceModel_workspaceId_instanceDate` ON `EventInstanceModel` (`workspaceId`, `instanceDate`)")
    }
}

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE HabitInstanceModel ADD COLUMN extraTimerMillis INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE HabitTimerSession (
                sessionId TEXT NOT NULL,
                habitId TEXT NOT NULL,
                instanceDate INTEGER NOT NULL,
                targetMillis INTEGER NOT NULL,
                accumulatedMillis INTEGER NOT NULL,
                startedElapsedMillis INTEGER,
                bootCount INTEGER NOT NULL,
                revision INTEGER NOT NULL,
                slot INTEGER NOT NULL PRIMARY KEY,
                FOREIGN KEY(habitId) REFERENCES HabitModel(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX index_HabitTimerSession_habitId ON HabitTimerSession(habitId)")
    }
}

val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE NotesModel ADD COLUMN folderId TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_NotesModel_workspaceId_folderId_order` ON `NotesModel` (`workspaceId`, `folderId`, `order`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `NoteFolder` (`id` TEXT NOT NULL, `workspaceId` TEXT NOT NULL, `parentId` TEXT, `name` TEXT NOT NULL, `order` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_NoteFolder_workspaceId_parentId_order` ON `NoteFolder` (`workspaceId`, `parentId`, `order`)")
    }
}
