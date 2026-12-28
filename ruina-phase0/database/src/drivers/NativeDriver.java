// androidx SQLiteDriver over any libsqlite3 .so, through FFM. Used to run the same code on the SQLite of Android 6
// (built from AOSP's source). Text goes in as UTF-16, as Android binds it, and comes out as UTF-8 with its length.
package phase0.drivers;

import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteDriver;
import androidx.sqlite.SQLiteStatement;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class NativeDriver implements SQLiteDriver {
    private static final ValueLayout.OfInt I = ValueLayout.JAVA_INT;
    private static final ValueLayout.OfLong L = ValueLayout.JAVA_LONG;
    private static final java.lang.foreign.AddressLayout P = ValueLayout.ADDRESS;

    private final MethodHandle open, close, prepare, step, reset, clear, fin, bindBlob, bindText16, bindInt64,
            bindDouble, bindNull, colCount, colName, colType, colInt64, colDouble, colText, colBlob, colBytes,
            errmsg, autocommit, libversion;

    public NativeDriver(String library) {
        SymbolLookup lib = SymbolLookup.libraryLookup(java.nio.file.Path.of(library), Arena.global());
        open = h(lib, "sqlite3_open_v2", FunctionDescriptor.of(I, P, P, I, P));
        close = h(lib, "sqlite3_close", FunctionDescriptor.of(I, P));
        prepare = h(lib, "sqlite3_prepare_v2", FunctionDescriptor.of(I, P, P, I, P, P));
        step = h(lib, "sqlite3_step", FunctionDescriptor.of(I, P));
        reset = h(lib, "sqlite3_reset", FunctionDescriptor.of(I, P));
        clear = h(lib, "sqlite3_clear_bindings", FunctionDescriptor.of(I, P));
        fin = h(lib, "sqlite3_finalize", FunctionDescriptor.of(I, P));
        bindBlob = h(lib, "sqlite3_bind_blob", FunctionDescriptor.of(I, P, I, P, I, L));
        bindText16 = h(lib, "sqlite3_bind_text16", FunctionDescriptor.of(I, P, I, P, I, L));
        bindInt64 = h(lib, "sqlite3_bind_int64", FunctionDescriptor.of(I, P, I, L));
        bindDouble = h(lib, "sqlite3_bind_double", FunctionDescriptor.of(I, P, I, ValueLayout.JAVA_DOUBLE));
        bindNull = h(lib, "sqlite3_bind_null", FunctionDescriptor.of(I, P, I));
        colCount = h(lib, "sqlite3_column_count", FunctionDescriptor.of(I, P));
        colName = h(lib, "sqlite3_column_name", FunctionDescriptor.of(P, P, I));
        colType = h(lib, "sqlite3_column_type", FunctionDescriptor.of(I, P, I));
        colInt64 = h(lib, "sqlite3_column_int64", FunctionDescriptor.of(L, P, I));
        colDouble = h(lib, "sqlite3_column_double", FunctionDescriptor.of(ValueLayout.JAVA_DOUBLE, P, I));
        colText = h(lib, "sqlite3_column_text", FunctionDescriptor.of(P, P, I));
        colBlob = h(lib, "sqlite3_column_blob", FunctionDescriptor.of(P, P, I));
        colBytes = h(lib, "sqlite3_column_bytes", FunctionDescriptor.of(I, P, I));
        errmsg = h(lib, "sqlite3_errmsg", FunctionDescriptor.of(P, P));
        autocommit = h(lib, "sqlite3_get_autocommit", FunctionDescriptor.of(I, P));
        libversion = h(lib, "sqlite3_libversion", FunctionDescriptor.of(P));
    }

    private static MethodHandle h(SymbolLookup lib, String name, FunctionDescriptor d) {
        return Linker.nativeLinker().downcallHandle(lib.find(name).orElseThrow(), d);
    }

    private static <T> T sneaky(Call<T> call) {
        try {
            return call.run();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private interface Call<T> { T run() throws Throwable; }

    private static String cString(MemorySegment p) {
        return p.reinterpret(Long.MAX_VALUE).getString(0);
    }

    public String version() {
        return sneaky(() -> cString((MemorySegment) libversion.invoke()));
    }

    @Override
    public boolean hasConnectionPool() {
        return false;
    }

    @Override
    public SQLiteConnection open(String fileName) {
        return sneaky(() -> {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment out = arena.allocate(P);
                int rc = (int) open.invoke(arena.allocateFrom(fileName), out, 0x2 | 0x4, MemorySegment.NULL);
                Connection c = new Connection(out.get(P, 0));
                if (rc != 0) throw c.error(rc);
                return c;
            }
        });
    }

    private final class Connection implements SQLiteConnection {
        private final MemorySegment db;

        Connection(MemorySegment db) {
            this.db = db;
        }

        androidx.sqlite.SQLiteException error(int rc) {
            String message = sneaky(() -> cString((MemorySegment) errmsg.invoke(db)));
            return new androidx.sqlite.SQLiteException("Error code: " + rc + ", message: " + message);
        }

        @Override
        public boolean inTransaction() {
            return sneaky(() -> (int) autocommit.invoke(db) == 0);
        }

        @Override
        public SQLiteStatement prepare(String sql) {
            return sneaky(() -> {
                try (Arena arena = Arena.ofConfined()) {
                    MemorySegment out = arena.allocate(P);
                    int rc = (int) prepare.invoke(db, arena.allocateFrom(sql), -1, out, MemorySegment.NULL);
                    if (rc != 0) throw error(rc);
                    return new Statement(this, out.get(P, 0));
                }
            });
        }

        @Override
        public void close() {
            sneaky(() -> (int) close.invoke(db));
        }
    }

    private final class Statement implements SQLiteStatement {
        private final Connection c;
        private final MemorySegment s;
        private boolean closed;

        Statement(Connection c, MemorySegment s) {
            this.c = c;
            this.s = s;
        }

        private void check(int rc) {
            if (rc != 0) throw c.error(rc);
        }

        private static final long TRANSIENT = -1;

        @Override
        public void bindBlob(int i, byte[] v) {
            sneaky(() -> {
                try (Arena arena = Arena.ofConfined()) {
                    MemorySegment m = arena.allocate(Math.max(1, v.length));
                    MemorySegment.copy(v, 0, m, ValueLayout.JAVA_BYTE, 0, v.length);
                    check((int) bindBlob.invoke(s, i, m, v.length, TRANSIENT));
                    return null;
                }
            });
        }

        @Override
        public void bindText(int i, String v) {
            sneaky(() -> {
                try (Arena arena = Arena.ofConfined()) {
                    byte[] bytes = v.getBytes(ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                            ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16BE);
                    MemorySegment m = arena.allocate(bytes.length + 2, 2);
                    MemorySegment.copy(bytes, 0, m, ValueLayout.JAVA_BYTE, 0, bytes.length);
                    check((int) bindText16.invoke(s, i, m, bytes.length, TRANSIENT));
                    return null;
                }
            });
        }

        @Override public void bindLong(int i, long v) { sneaky(() -> { check((int) bindInt64.invoke(s, i, v)); return null; }); }
        @Override public void bindDouble(int i, double v) { sneaky(() -> { check((int) bindDouble.invoke(s, i, v)); return null; }); }
        @Override public void bindNull(int i) { sneaky(() -> { check((int) bindNull.invoke(s, i)); return null; }); }

        private byte[] bytes(MethodHandle pointer, int i) {
            return sneaky(() -> {
                MemorySegment p = (MemorySegment) pointer.invoke(s, i);
                int n = (int) colBytes.invoke(s, i);
                return n == 0 ? new byte[0] : p.reinterpret(n).toArray(ValueLayout.JAVA_BYTE);
            });
        }

        @Override public byte[] getBlob(int i) { return bytes(colBlob, i); }
        @Override public String getText(int i) { return new String(bytes(colText, i), StandardCharsets.UTF_8); }
        @Override public long getLong(int i) { return sneaky(() -> (long) colInt64.invoke(s, i)); }
        @Override public double getDouble(int i) { return sneaky(() -> (double) colDouble.invoke(s, i)); }
        @Override public boolean isNull(int i) { return getColumnType(i) == 5; }
        @Override public int getColumnCount() { return sneaky(() -> (int) colCount.invoke(s)); }
        @Override public String getColumnName(int i) { return sneaky(() -> cString((MemorySegment) colName.invoke(s, i))); }
        @Override public int getColumnType(int i) { return sneaky(() -> (int) colType.invoke(s, i)); }

        @Override
        public boolean step() {
            return sneaky(() -> {
                int rc = (int) step.invoke(s);
                if (rc == 100) return true;
                if (rc == 101) return false;
                throw c.error(rc);
            });
        }

        @Override public void reset() { sneaky(() -> (int) reset.invoke(s)); }
        @Override public void clearBindings() { sneaky(() -> (int) clear.invoke(s)); }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                sneaky(() -> (int) fin.invoke(s));
            }
        }

        // The default methods of the interface
        @Override public void bindFloat(int i, float v) { bindDouble(i, v); }
        @Override public void bindInt(int i, int v) { bindLong(i, v); }
        @Override public void bindBoolean(int i, boolean v) { bindLong(i, v ? 1 : 0); }
        @Override public float getFloat(int i) { return (float) getDouble(i); }
        @Override public int getInt(int i) { return (int) getLong(i); }
        @Override public boolean getBoolean(int i) { return getLong(i) != 0; }
        @Override public java.util.List<String> getColumnNames() {
            java.util.List<String> names = new java.util.ArrayList<>();
            for (int i = 0; i < getColumnCount(); i++) names.add(getColumnName(i));
            return names;
        }
    }
}
