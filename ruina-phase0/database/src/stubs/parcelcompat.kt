@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.core.os
object ParcelCompat {
    fun <T> readParcelable(p: android.os.Parcel, l: ClassLoader?, c: Class<T>): T? = null
    fun <T> readSerializable(p: android.os.Parcel, l: ClassLoader?, c: Class<T>): T? = null
}
