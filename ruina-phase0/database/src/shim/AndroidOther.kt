// Empty stand-ins so that the app's model classes compile. Nothing here does anything.
@file:Suppress("unused", "UNUSED_PARAMETER")
@file:JvmName("AndroidOtherKt")
package android.content

import androidx.sqlite.SQLiteDriver
import java.io.File

/** Carries what the desktop needs to open a database. */
open class Context(val directory: File, val driver: SQLiteDriver, val journalMode: String = "TRUNCATE", val locale: String = "en_US") {
    val contentResolver: ContentResolver = ContentResolver()
    val filesDir: File get() = directory
    fun getDir(name: String, mode: Int): File = File(directory, name)
    fun getString(id: Int, vararg args: Any?): String = "string $id"
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = SharedPreferences()
    val applicationContext: Context get() = this
    companion object { const val MODE_PRIVATE = 0 }
}

class ContentResolver {
    fun openInputStream(u: android.net.Uri): java.io.InputStream? = null
    fun openOutputStream(u: android.net.Uri): java.io.OutputStream? = null
}
class SharedPreferences { fun getString(key: String, def: String?): String? = def }

class ContentValues() {
    constructor(size: Int) : this()
    val map = LinkedHashMap<String, Any?>()
    fun put(key: String, value: String?) { map[key] = value }
    fun put(key: String, value: Int?) { map[key] = value }
    fun put(key: String, value: Long?) { map[key] = value }
    fun put(key: String, value: Boolean?) { map[key] = value }
    fun put(key: String, value: ByteArray?) { map[key] = value }
    fun putNull(key: String) { map[key] = null }
}
