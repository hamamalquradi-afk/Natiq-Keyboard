// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.getStringOrNull
import androidx.core.database.sqlite.transaction
import helium314.keyboard.latin.utils.GestureDataDao
import java.io.File

class Database internal constructor(context: Context, name: String = NAME) : SQLiteOpenHelper(context, name, null, VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(ClipboardDao.CREATE_TABLE)
        onUpgrade(db, 0, VERSION)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion <= 1) {
            db.execSQL(GestureDataDao.CREATE_TABLE)
        }
        if (oldVersion <= 2) {
            db.execSQL(ClipboardDao.ADD_FILE_COLUMN)
            db.execSQL(ClipboardDao.ADD_MIME_TYPE_COLUMN)
        }
        if (oldVersion < 6) db.execSQL(ClipboardDao.ADD_LAST_USED_COLUMN)
        if (oldVersion < 5) db.execSQL(ClipboardDao.ADD_CIPHER_COLUMN)
        if (oldVersion < 4) {
            db.execSQL(ClipboardDao.CREATE_FOLDERS)
            db.execSQL(ClipboardDao.ADD_FOLDER_COLUMN)
        }
        if (oldVersion < 7) db.execSQL(ClipboardDao.ADD_FOLDER_CIPHER_COLUMN)
        if (oldVersion < 9) db.execSQL("ALTER TABLE CLIPBOARD ADD COLUMN TITLE_CIPHER BLOB")
        if (oldVersion < 8) {
            db.execSQL(ClipboardDao.ADD_MEDIA_FINGERPRINT_COLUMN)
            db.execSQL(ClipboardDao.CREATE_MEDIA_FINGERPRINT_INDEX)
        }
    }

    companion object {
        private const val VERSION = 9
        const val NAME = "heliboard.db"
        private var instance: Database? = null
        @Synchronized fun getInstance(context: Context): Database {
            if (instance == null)
                instance = Database(context)
            return instance!!
        }

        // needs to be in sync with db version
        fun copyFromDb(file: File, context: Context) {
            if (!file.exists()) return
            val dao = checkNotNull(ClipboardDao.getInstance(context)) { "Clipboard history is unavailable" }
            copyFromDb(file, context, dao)
        }

        internal fun copyFromDb(file: File, context: Context, clipDao: ClipboardDao) {
            if (!file.exists()) return
            val otherDb = Database(context, file.name) // opens a private temporary copy
            val db = getInstance(context)

            try {
                val containsCiphertext = otherDb.readableDatabase.rawQuery(
                    "SELECT 1 FROM CLIPBOARD WHERE TEXT_CIPHER IS NOT NULL OR FILE LIKE 'natiq-media:%' UNION ALL SELECT 1 FROM CLIPBOARD_FOLDER WHERE NAME_CIPHER IS NOT NULL LIMIT 1", null,
                ).use { it.moveToFirst() }
                check(!containsCiphertext) { "Device-encrypted clipboard data cannot be imported from raw database backups" }
                try {
                    db.writableDatabase.transaction {
                        val folderMap = otherDb.readableDatabase.rawQuery(
                            "SELECT ID, NAME FROM CLIPBOARD_FOLDER", null,
                        ).use { cursor ->
                            buildMap {
                                while (cursor.moveToNext()) {
                                    val restored = requireNotNull(clipDao.ensureFolder(cursor.getString(1)))
                                    put(cursor.getLong(0), restored.id)
                                }
                            }
                        }
                        otherDb.readableDatabase.rawQuery("SELECT TIMESTAMP, PINNED, TEXT, FILE, MIME_TYPE, FOLDER_ID, LAST_USED FROM CLIPBOARD", null)
                            .use {
                                clipDao.clear()
                                while (it.moveToNext()) {
                                    clipDao.insertNewEntry(
                                        it.getLong(0),
                                        it.getInt(1) != 0,
                                        it.getStringOrNull(2),
                                        it.getStringOrNull(3),
                                        it.getStringOrNull(4)?.split("§"),
                                        null,
                                        if (it.isNull(5)) null else folderMap[it.getLong(5)],
                                        if (it.isNull(6)) null else it.getLong(6).takeIf { time -> time > 0 },
                                    )
                                }
                            }
                        db.writableDatabase.execSQL("DELETE FROM GESTURE_DATA")
                        otherDb.readableDatabase.rawQuery("SELECT TIMESTAMP, WORD, EXPORTED, SOURCE_ACTIVE, DATA FROM GESTURE_DATA", null)
                            .use { c ->
                                while (c.moveToNext()) {
                                    execSQL("INSERT INTO GESTURE_DATA (TIMESTAMP, WORD, EXPORTED, SOURCE_ACTIVE, DATA) " +
                                        "VALUES (${c.getLong(0)},?,${c.getInt(2)},${c.getInt(3)},?)", arrayOf(c.getString(1), c.getString(4)))
                                }
                            }
                    }
                } finally {
                    // The cache must follow the committed database, including after rollback.
                    clipDao.reloadAfterRestore()
                }
            } finally {
                otherDb.close()
                file.delete()
            }
        }
    }
}
