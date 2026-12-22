package app.analo.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.analo.domain.catalog.ContentId
import app.analo.domain.epg.EpgGuide
import app.analo.domain.epg.Program

/**
 * Local copy of the XMLTV guide. A whole import replaces the previous one in one transaction, so readers never see a
 * half-written guide. Holds schedules only (no URLs or credentials); callers filter by profile on read.
 */
class EpgStore(context: Context) : SQLiteOpenHelper(context, "epg.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE programs(channel TEXT NOT NULL, start INTEGER NOT NULL, stop INTEGER NOT NULL, title TEXT NOT NULL, descr TEXT)")
        db.execSQL("CREATE INDEX programs_channel ON programs(channel, start)")
        db.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY, v INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun replaceAll(guide: EpgGuide, nowMs: Long): Int {
        val db = writableDatabase
        var count = 0
        db.beginTransaction()
        try {
            db.delete("programs", null, null)
            val stmt = db.compileStatement("INSERT INTO programs(channel,start,stop,title,descr) VALUES(?,?,?,?,?)")
            for ((channel, list) in guide.byChannel) for (p in list) {
                stmt.clearBindings()
                stmt.bindString(1, channel.value); stmt.bindLong(2, p.start); stmt.bindLong(3, p.end); stmt.bindString(4, p.title)
                p.description?.let { stmt.bindString(5, it) }
                stmt.executeInsert(); count++
            }
            db.insertWithOnConflict("meta", null, ContentValues().apply { put("k", "updated"); put("v", nowMs) }, SQLiteDatabase.CONFLICT_REPLACE)
            db.insertWithOnConflict("meta", null, ContentValues().apply { put("k", "count"); put("v", count) }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return count
    }

    @Synchronized
    fun clear() {
        val db = writableDatabase
        db.delete("programs", null, null); db.delete("meta", null, null)
    }

    private fun meta(key: String): Long? = readableDatabase.rawQuery("SELECT v FROM meta WHERE k=?", arrayOf(key)).use { if (it.moveToFirst()) it.getLong(0) else null }
    fun updatedAt(): Long? = meta("updated")
    fun programCount(): Int = meta("count")?.toInt() ?: 0

    /** Programs of [channels] overlapping [fromMs, toMs). Channels without data are simply absent. */
    @Synchronized
    fun read(channels: Collection<ContentId>, fromMs: Long, toMs: Long): EpgGuide {
        if (channels.isEmpty()) return EpgGuide.Empty
        val out = HashMap<ContentId, MutableList<Program>>()
        val db = readableDatabase
        // SQLite caps bound variables, so channels are queried in chunks.
        for (chunk in channels.distinct().chunked(400)) {
            val marks = chunk.joinToString(",") { "?" }
            val args = chunk.map { it.value } + listOf(fromMs.toString(), toMs.toString())
            db.rawQuery("SELECT channel,start,stop,title,descr FROM programs WHERE channel IN ($marks) AND stop > ? AND start < ? ORDER BY channel,start", args.toTypedArray()).use { c ->
                while (c.moveToNext()) {
                    val id = ContentId(c.getString(0))
                    out.getOrPut(id) { ArrayList() }.add(Program(id, c.getString(3), c.getLong(1), c.getLong(2), c.getString(4)))
                }
            }
        }
        return EpgGuide(out)
    }
}
