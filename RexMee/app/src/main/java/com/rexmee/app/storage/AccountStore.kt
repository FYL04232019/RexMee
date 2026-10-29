package com.rexmee.app.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.rexmee.app.core.AccountKind
import com.rexmee.app.core.AuthMode
import java.util.UUID

data class AccountRecord(
    val id: String,
    val kind: AccountKind,
    val name: String,
    val endpoint: String,
    val username: String,
    val authMode: AuthMode,
    val encryptedSecret: String,
    val createdAt: Long
)

class AccountStore(context: Context) : SQLiteOpenHelper(context, "rexmee.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE accounts (
                id TEXT PRIMARY KEY NOT NULL,
                kind TEXT NOT NULL,
                name TEXT NOT NULL,
                endpoint TEXT NOT NULL,
                username TEXT NOT NULL,
                auth_mode TEXT NOT NULL,
                encrypted_secret TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX idx_accounts_kind ON accounts(kind)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // No migrations in schema v1. Never erase user accounts as an upgrade shortcut.
        throw IllegalStateException("Explicit database migration required: $oldVersion -> $newVersion")
    }

    @Synchronized
    fun add(kind: AccountKind, name: String, endpoint: String, username: String,
            authMode: AuthMode, encryptedSecret: String): AccountRecord {
        require(name.trim().isNotEmpty() && name.length <= 100)
        val record = AccountRecord(UUID.randomUUID().toString(), kind, name.trim(), endpoint,
            username, authMode, encryptedSecret, System.currentTimeMillis())
        val values = ContentValues().apply {
            put("id", record.id); put("kind", record.kind.name); put("name", record.name)
            put("endpoint", record.endpoint); put("username", record.username)
            put("auth_mode", record.authMode.name); put("encrypted_secret", encryptedSecret)
            put("created_at", record.createdAt)
        }
        writableDatabase.insertOrThrow("accounts", null, values)
        return record
    }

    @Synchronized
    fun all(kind: AccountKind? = null): List<AccountRecord> {
        val selection = if (kind != null) "kind = ?" else null
        val arguments = kind?.let { arrayOf(it.name) }
        readableDatabase.query("accounts", null, selection, arguments, null, null, "created_at ASC")
            .use { cursor ->
                val result = mutableListOf<AccountRecord>()
                while (cursor.moveToNext()) {
                    fun field(col: String): String = cursor.getString(cursor.getColumnIndexOrThrow(col))
                    result += AccountRecord(
                        field("id"), AccountKind.valueOf(field("kind")), field("name"),
                        field("endpoint"), field("username"), AuthMode.valueOf(field("auth_mode")),
                        field("encrypted_secret"), cursor.getLong(cursor.getColumnIndexOrThrow("created_at"))
                    )
                }
                return result
            }
    }

    @Synchronized
    fun remove(id: String): Boolean = writableDatabase.delete("accounts", "id = ?", arrayOf(id)) == 1
}
