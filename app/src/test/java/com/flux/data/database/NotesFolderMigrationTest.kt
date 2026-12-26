package com.flux.data.database

import androidx.sqlite.db.SupportSQLiteDatabase
import com.flux.data.model.NotesModel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.sql.DriverManager

class NotesFolderMigrationTest {
    @Test
    fun migrationKeepsExistingNotesAtTheRoot() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("CREATE TABLE NotesModel (notesId TEXT PRIMARY KEY, workspaceId TEXT NOT NULL, `order` INTEGER NOT NULL, title TEXT NOT NULL)")
                statement.execute("INSERT INTO NotesModel VALUES ('note', 'workspace', 7, 'Existing')")
                val database = Proxy.newProxyInstance(
                    SupportSQLiteDatabase::class.java.classLoader,
                    arrayOf(SupportSQLiteDatabase::class.java)
                ) { _, method, args ->
                    check(method.name == "execSQL")
                    statement.execute(args!![0] as String)
                    null
                } as SupportSQLiteDatabase

                MIGRATION_16_17.migrate(database)

                statement.executeQuery("SELECT workspaceId, `order`, title, folderId FROM NotesModel").use { rows ->
                    assertTrue(rows.next())
                    assertEquals("workspace", rows.getString(1))
                    assertEquals(7, rows.getInt(2))
                    assertEquals("Existing", rows.getString(3))
                    assertNull(rows.getString(4))
                }
                statement.execute("INSERT INTO NoteFolder VALUES ('parent', 'workspace', NULL, 'Parent', 0)")
                statement.execute("INSERT INTO NoteFolder VALUES ('child', 'workspace', 'parent', 'Child', 0)")
                statement.execute("UPDATE NotesModel SET folderId = 'child' WHERE notesId = 'note'")
                statement.executeQuery("SELECT folderId FROM NotesModel WHERE notesId = 'note'").use { rows ->
                    assertTrue(rows.next())
                    assertEquals("child", rows.getString(1))
                }
            }
        }
    }

    @Test
    fun olderBackupWithoutFoldersStillDecodesAtRoot() {
        val backup = Json.decodeFromString(FluxBackup.serializer(),
            """{"notes":[{"notesId":"note","workspaceId":"workspace","title":"Existing"}]}""")
        assertTrue(backup.noteFolders.isEmpty())
        assertEquals(1, backup.notes.size)
        assertNull(backup.notes.single().folderId)
    }
}
