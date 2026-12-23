package com.snapvault.app.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A failed migration crashes the app on launch for everyone who updates, so check it with real SQLite. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppDatabaseMigrationTest {
    @Test fun libraryFromViora111SurvivesUpdate() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val file = context.getDatabasePath("snapvault.db")
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            // Schema version 2, as shipped up to Viora 1.1.1.
            db.execSQL(
                "CREATE TABLE downloads (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, " +
                    "sourceUrl TEXT NOT NULL, sourceSite TEXT NOT NULL, kind TEXT NOT NULL, status TEXT NOT NULL, " +
                    "formatLabel TEXT NOT NULL, fileName TEXT NOT NULL, partPath TEXT, localUri TEXT, " +
                    "totalBytes INTEGER NOT NULL, downloadedBytes INTEGER NOT NULL, speedBytesPerSec REAL NOT NULL, " +
                    "errorMessage TEXT, isHls INTEGER NOT NULL, requestHeaders TEXT NOT NULL, engineSelector TEXT, " +
                    "convertMp3 INTEGER NOT NULL DEFAULT 0, createdAt INTEGER NOT NULL, finishedAt INTEGER)"
            )
            fun insert(title: String, url: String, selector: String?) = db.execSQL(
                "INSERT INTO downloads (title, sourceUrl, sourceSite, kind, status, formatLabel, fileName, localUri, " +
                    "totalBytes, downloadedBytes, speedBytesPerSec, isHls, requestHeaders, engineSelector, createdAt) " +
                    "VALUES (?, ?, 'Site', 'VIDEO', 'COMPLETED', '720p', 'a.mp4', 'content://media/1', 10, 10, 0, 0, '{}', ?, 1)",
                arrayOf(title, url, selector)
            )
            insert("engine", "https://example.com/watch/1", "best")
            insert("direct", "https://cdn.example.com/file.mp4", null)
            db.version = 2
        }

        val rows = AppDatabase.get(context).downloadDao().observeAll().first().associateBy { it.title }

        assertEquals(setOf("engine", "direct"), rows.keys)
        assertEquals(DownloadStatus.COMPLETED, rows.getValue("engine").status)
        assertEquals("content://media/1", rows.getValue("engine").localUri)
        // Only engine downloads stored a page address; a direct file URL is not a page to reopen.
        assertEquals("https://example.com/watch/1", rows.getValue("engine").originalPageUrl)
        assertNull(rows.getValue("direct").originalPageUrl)
    }
}
