package com.alphaplus.vpn.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.alphaplus.vpn.model.Profile
import com.alphaplus.vpn.model.Protocol

class DbHelper(context: Context) :
    SQLiteOpenHelper(context, "alphaplus.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE profiles (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "remark TEXT NOT NULL," +
                "protocol TEXT NOT NULL," +
                "uri TEXT NOT NULL UNIQUE," +
                "meta TEXT NOT NULL DEFAULT '{}'," +
                "host TEXT NOT NULL DEFAULT ''," +
                "port INTEGER NOT NULL DEFAULT 0," +
                "country TEXT NOT NULL DEFAULT ''," +
                "latency INTEGER NOT NULL DEFAULT -1," +
                "isFree INTEGER NOT NULL DEFAULT 0," +
                "lastTest INTEGER NOT NULL DEFAULT 0," +
                "createdAt INTEGER NOT NULL DEFAULT 0)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS profiles")
        onCreate(db)
    }
}

class Database(context: Context) {

    private val helper = DbHelper(context.applicationContext)

    companion object {
        @Volatile private var instance: Database? = null
        fun get(context: Context): Database =
            instance ?: synchronized(this) {
                instance ?: Database(context.applicationContext).also { instance = it }
            }
    }

    private fun rowToProfile(c: android.database.Cursor): Profile {
        val idIdx = c.getColumnIndexOrThrow("id")
        return Profile(
            id = c.getLong(idIdx),
            remark = c.getString(c.getColumnIndexOrThrow("remark")),
            protocol = Protocol.fromId(c.getString(c.getColumnIndexOrThrow("protocol"))),
            uri = c.getString(c.getColumnIndexOrThrow("uri")),
            meta = c.getString(c.getColumnIndexOrThrow("meta")),
            host = c.getString(c.getColumnIndexOrThrow("host")),
            port = c.getInt(c.getColumnIndexOrThrow("port")),
            country = c.getString(c.getColumnIndexOrThrow("country")),
            latencyMs = c.getInt(c.getColumnIndexOrThrow("latency")),
            isFree = c.getInt(c.getColumnIndexOrThrow("isFree")) == 1,
            lastTest = c.getLong(c.getColumnIndexOrThrow("lastTest")),
            createdAt = c.getLong(c.getColumnIndexOrThrow("createdAt"))
        )
    }

    /** @return id of inserted row, or -1 when the uri already exists. */
    fun insert(p: Profile): Long {
        val db = helper.writableDatabase
        val cv = ContentValues().apply {
            put("remark", p.remark)
            put("protocol", p.protocol.id)
            put("uri", p.uri)
            put("meta", p.meta)
            put("host", p.host)
            put("port", p.port)
            put("country", p.country)
            put("latency", p.latencyMs)
            put("isFree", if (p.isFree) 1 else 0)
            put("lastTest", p.lastTest)
            put("createdAt", p.createdAt)
        }
        return db.insertWithOnConflict("profiles", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    /** @return Pair(added, duplicated). */
    fun insertAll(list: List<Profile>, isFree: Boolean = false): Pair<Int, Int> {
        var added = 0; var dup = 0
        for (p in list) {
            val id = insert(p.copy(isFree = isFree))
            if (id > 0) added++ else dup++
        }
        return Pair(added, dup)
    }

    fun getAll(): List<Profile> {
        val db = helper.readableDatabase
        val out = mutableListOf<Profile>()
        db.rawQuery("SELECT * FROM profiles ORDER BY latency ASC, id DESC", null).use { c ->
            while (c.moveToNext()) out.add(rowToProfile(c))
        }
        return out
    }

    fun get(id: Long): Profile? {
        val db = helper.readableDatabase
        return db.rawQuery("SELECT * FROM profiles WHERE id=?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) rowToProfile(c) else null
        }
    }

    fun getUris(): Set<String> {
        val db = helper.readableDatabase
        val out = mutableSetOf<String>()
        db.rawQuery("SELECT uri FROM profiles", null).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        return out
    }

    fun delete(id: Long) {
        helper.writableDatabase.delete("profiles", "id=?", arrayOf(id.toString()))
    }

    /** Deletes every stored config (manual + free). */
    fun deleteAll() {
        helper.writableDatabase.delete("profiles", null, null)
    }

    fun updateLatency(id: Long, ms: Int) {
        val cv = ContentValues().apply { put("latency", ms); put("lastTest", System.currentTimeMillis()) }
        helper.writableDatabase.update("profiles", cv, "id=?", arrayOf(id.toString()))
    }

    fun clearFree() {
        helper.writableDatabase.delete("profiles", "isFree=1", null)
    }

    fun pruneFreeOlderThan(maxAgeMs: Long, keepId: Long) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        helper.writableDatabase.delete(
            "profiles",
            "isFree=1 AND createdAt < ? AND id <> ?",
            arrayOf(cutoff.toString(), keepId.toString())
        )
    }

    fun count(): Int {
        val db = helper.readableDatabase
        return db.rawQuery("SELECT COUNT(*) FROM profiles", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }
}
