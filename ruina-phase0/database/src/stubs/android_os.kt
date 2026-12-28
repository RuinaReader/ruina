@file:Suppress("unused", "UNUSED_PARAMETER")
package android.os
class Parcel {
    fun readInt() = 0; fun readLong() = 0L; fun readString(): String? = null; fun readByte(): Byte = 0
    fun writeInt(v: Int) {}; fun writeLong(v: Long) {}; fun writeString(v: String?) {}; fun writeByte(v: Byte) {}
    fun createByteArray(): ByteArray? = null; fun writeByteArray(v: ByteArray?) {}
    fun <T> createTypedArrayList(c: Parcelable.Creator<T>): ArrayList<T>? = null
    fun <T : Parcelable> writeTypedList(v: List<T>?) {}
    fun <T : Parcelable> writeParcelable(v: T?, flags: Int) {}
    fun readSerializable(): java.io.Serializable? = null; fun writeSerializable(v: java.io.Serializable?) {}
    fun <T : Parcelable> readParcelable(l: ClassLoader?): T? = null
}
interface Parcelable {
    fun describeContents(): Int
    fun writeToParcel(dest: Parcel, flags: Int)
    interface Creator<T> { fun createFromParcel(source: Parcel): T; fun newArray(size: Int): Array<T?> }
}
object Build { object VERSION { @JvmField val SDK_INT = 34 }; object VERSION_CODES { const val TIRAMISU = 33; const val N = 24; const val R = 30; const val O = 26; const val Q = 29 } }
