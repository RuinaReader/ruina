package android.database;

/** Java, so that getString gives Kotlin a platform type, as Android's does. */
public interface Cursor extends java.io.Closeable {
    boolean moveToFirst();
    boolean moveToNext();
    boolean isNull(int columnIndex);
    String getString(int columnIndex);
    long getLong(int columnIndex);
    int getInt(int columnIndex);
    byte[] getBlob(int columnIndex);
    int getColumnIndexOrThrow(String columnName);
    @Override void close();
}
