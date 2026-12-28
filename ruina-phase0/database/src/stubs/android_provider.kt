@file:Suppress("unused", "UNUSED_PARAMETER")
package android.provider
interface BaseColumns { companion object { const val _ID = "_id" } }
object DocumentsContract {
    fun getTreeDocumentId(u: android.net.Uri): String = ""
    fun buildDocumentUriUsingTree(u: android.net.Uri, id: String): android.net.Uri = u
}
