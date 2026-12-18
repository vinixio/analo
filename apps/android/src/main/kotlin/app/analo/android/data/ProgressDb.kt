package app.analo.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ProfileId
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.ProgressKey
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ProgressStore

/**
 * Transactional playback progress, one row per profile and content. Holds no URLs, titles or secrets.
 * Callers serialize access through [ProgressService]; each write is a single atomic upsert.
 */
class ProgressDb(context: Context) : SQLiteOpenHelper(context, "progress.db", null, 1), ProgressStore {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE progress(
                profile TEXT NOT NULL, content TEXT NOT NULL,
                position INTEGER NOT NULL, max_position INTEGER NOT NULL, duration INTEGER,
                status INTEGER NOT NULL, last_played INTEGER NOT NULL, hidden INTEGER NOT NULL,
                PRIMARY KEY(profile, content))""",
        )
        db.execSQL("CREATE INDEX progress_recent ON progress(profile, last_played DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun get(key: ProgressKey): PlaybackProgress? =
        readableDatabase.query("progress", null, "profile=? AND content=?", arrayOf(key.profile.value, key.content.value), null, null, null)
            .use { c -> if (c.moveToFirst()) c.toProgress() else null }

    override fun put(progress: PlaybackProgress) {
        val values = ContentValues().apply {
            put("profile", progress.key.profile.value)
            put("content", progress.key.content.value)
            put("position", progress.positionMs)
            put("max_position", progress.maxPositionMs)
            if (progress.durationMs == null) putNull("duration") else put("duration", progress.durationMs)
            put("status", if (progress.status == ProgressStatus.Completed) 1 else 0)
            put("last_played", progress.lastPlayedAt)
            put("hidden", if (progress.hidden) 1 else 0)
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("progress", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun listForProfile(profile: ProfileId): List<PlaybackProgress> =
        readableDatabase.query("progress", null, "profile=?", arrayOf(profile.value), null, null, "last_played DESC").use { c ->
            buildList { while (c.moveToNext()) add(c.toProgress()) }
        }

    private fun android.database.Cursor.toProgress() = PlaybackProgress(
        key = ProgressKey(ProfileId(getString(getColumnIndexOrThrow("profile"))), ContentId(getString(getColumnIndexOrThrow("content")))),
        positionMs = getLong(getColumnIndexOrThrow("position")),
        maxPositionMs = getLong(getColumnIndexOrThrow("max_position")),
        durationMs = getColumnIndexOrThrow("duration").let { if (isNull(it)) null else getLong(it) },
        status = if (getInt(getColumnIndexOrThrow("status")) == 1) ProgressStatus.Completed else ProgressStatus.InProgress,
        lastPlayedAt = getLong(getColumnIndexOrThrow("last_played")),
        hidden = getInt(getColumnIndexOrThrow("hidden")) == 1,
    )
}
