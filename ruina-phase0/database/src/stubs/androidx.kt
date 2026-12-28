@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.documentfile.provider
class DocumentFile(val uri: android.net.Uri) {
    fun exists() = false; val isFile = false; val isDirectory = false
    fun findFile(name: String): DocumentFile? = null
    fun createFile(type: String, name: String?): DocumentFile? = null
    fun createDirectory(name: String): DocumentFile? = null
    fun delete() = false; fun canWrite() = false; val name: String? = null; fun length() = 0L
    fun listFiles(): Array<DocumentFile> = emptyArray()
    fun lastModified() = 0L; fun canRead() = false
    companion object {
        fun fromSingleUri(c: android.content.Context, u: android.net.Uri): DocumentFile? = null
        fun fromTreeUri(c: android.content.Context, u: android.net.Uri): DocumentFile? = null
    }
}
