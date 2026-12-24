package com.flux.data.database

import com.flux.data.model.CalendarEventEntity
import com.flux.data.model.EventCompletionEntity
import com.flux.data.model.LegacyEventCompletionEntity

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.flux.data.model.Converter
import com.flux.data.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.time.LocalDate
import java.time.ZoneId

class CalendarMigrationTest {
    @Test
    fun migratesEventTablesAndRetainsUnmatchedHistory() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use { sql ->
                sql.execute("PRAGMA foreign_keys = ON")
                sql.execute("""
                    CREATE TABLE EventModel (
                        id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, description TEXT NOT NULL,
                        recurrence TEXT NOT NULL, startDateTime INTEGER NOT NULL, endDateTime INTEGER NOT NULL,
                        notificationOffset INTEGER NOT NULL, workspaceId TEXT NOT NULL
                    )
                """.trimIndent())
                sql.execute("""
                    CREATE TABLE EventInstanceModel (
                        eventId TEXT NOT NULL, workspaceId TEXT NOT NULL, instanceDate INTEGER NOT NULL,
                        PRIMARY KEY (eventId, instanceDate)
                    )
                """.trimIndent())
                val start = LocalDate.of(2026, 1, 31)
                val millis = start.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                connection.prepareStatement("INSERT INTO EventModel VALUES (?, ?, ?, ?, ?, ?, ?, ?)").use { insert ->
                    listOf("event", "Monthly", "Description", Converter().fromRecurrence(RecurrenceRule.Monthly),
                        millis, -1L, 900000L, "workspace").forEachIndexed { i, arg -> insert.setObject(i + 1, arg) }
                    insert.executeUpdate()
                }
                sql.execute("INSERT INTO EventInstanceModel VALUES ('event', 'workspace', ${start.toEpochDay()})")
                sql.execute("INSERT INTO EventInstanceModel VALUES ('event', 'workspace', ${start.plusDays(1).toEpochDay()})")
                sql.execute("INSERT INTO EventInstanceModel VALUES ('orphan', 'workspace', ${start.toEpochDay()})")

                MIGRATION_14_15.migrate(database(connection))

                sql.executeQuery("SELECT workspaceId, calendarData, isImported FROM CalendarEventEntity WHERE id = 'event'").use {
                    assertTrue(it.next())
                    assertEquals("workspace", it.getString(1))
                    assertTrue(it.getString(2).contains("BYMONTHDAY=-1"))
                    assertTrue(it.getString(2).contains("TRIGGER:-PT900S"))
                    assertEquals(0, it.getInt(3))
                }
                sql.executeQuery("SELECT occurrenceKey FROM EventCompletionEntity WHERE eventId = 'event'").use {
                    assertTrue(it.next())
                    assertEquals("T:" + millis / 1000, it.getString(1))
                    assertEquals(false, it.next())
                }
                sql.executeQuery("SELECT COUNT(*) FROM LegacyEventCompletionEntity").use {
                    assertTrue(it.next())
                    assertEquals(2, it.getInt(1))
                }
                sql.executeQuery("SELECT COUNT(*) FROM EventInstanceModel").use {
                    assertTrue(it.next())
                    assertEquals(3, it.getInt(1))
                }
            }
        }
    }

    private fun database(connection: Connection): SupportSQLiteDatabase = proxy { _, method, args ->
        val parameters = requireNotNull(args)
        val sql = parameters[0] as String
        when (method.name) {
            "execSQL" -> {
                connection.prepareStatement(sql).use { statement ->
                    (parameters.getOrNull(1) as? Array<*>)?.forEachIndexed { i, value ->
                        statement.setObject(i + 1, value)
                    }
                    statement.execute()
                }
                null
            }
            "query" -> {
                val statement = connection.createStatement()
                val rows = statement.executeQuery(sql)
                proxy<Cursor> { _, cursorMethod, cursorArgs ->
                    when (cursorMethod.name) {
                        "moveToNext" -> rows.next()
                        "getString" -> rows.getString((cursorArgs!![0] as Int) + 1)
                        "getLong" -> rows.getLong((cursorArgs!![0] as Int) + 1)
                        "close" -> {
                            rows.close()
                            statement.close()
                            null
                        }
                        else -> error("Unexpected cursor call: " + cursorMethod.name)
                    }
                }
            }
            else -> error("Unexpected database call: " + method.name)
        }
    }

    private inline fun <reified T> proxy(handler: InvocationHandler): T =
        T::class.java.cast(Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java), handler))
            ?: error("Could not create SQLite test adapter")
}
