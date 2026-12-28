// androidx SQLiteDriver over sqlite-jdbc, to run the same code on the fallback.
package phase0.drivers;

import androidx.sqlite.SQLiteConnection;
import androidx.sqlite.SQLiteDriver;
import androidx.sqlite.SQLiteException;
import androidx.sqlite.SQLiteStatement;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class JdbcDriver implements SQLiteDriver {
    private static SQLiteException wrap(SQLException e) {
        return new SQLiteException("Error code: " + e.getErrorCode() + ", message: " + e.getMessage());
    }

    @Override public boolean hasConnectionPool() { return false; }

    @Override
    public SQLiteConnection open(String fileName) {
        try {
            // Left in auto-commit mode: BEGIN and COMMIT are run as SQL, which sqlite-jdbc allows
            Connection c = DriverManager.getConnection("jdbc:sqlite:" + fileName);
            return new Conn(c);
        } catch (SQLException e) {
            throw wrap(e);
        }
    }

    private static final class Conn implements SQLiteConnection {
        final Connection c;
        Conn(Connection c) { this.c = c; }

        /** sqlite-jdbc doesn't say: only BEGIN tells. */
        @Override
        public boolean inTransaction() {
            try (java.sql.Statement s = c.createStatement()) {
                s.execute("BEGIN");
                s.execute("ROLLBACK");
                return false;
            } catch (SQLException e) {
                return true;
            }
        }

        @Override
        public SQLiteStatement prepare(String sql) {
            try {
                return new Stmt(c.prepareStatement(sql));
            } catch (SQLException e) {
                throw wrap(e);
            }
        }

        @Override
        public void close() {
            try {
                c.close();
            } catch (SQLException e) {
                throw wrap(e);
            }
        }
    }

    private static final class Stmt implements SQLiteStatement {
        final PreparedStatement s;
        ResultSet rows;
        boolean run;
        boolean pending;
        Stmt(PreparedStatement s) { this.s = s; }

        private interface Call<T> { T run() throws SQLException; }

        private static <T> T q(Call<T> call) {
            try {
                return call.run();
            } catch (SQLException e) {
                throw wrap(e);
            }
        }

        @Override public void bindBlob(int i, byte[] v) { q(() -> { s.setBytes(i, v); return null; }); }
        @Override public void bindDouble(int i, double v) { q(() -> { s.setDouble(i, v); return null; }); }
        @Override public void bindLong(int i, long v) { q(() -> { s.setLong(i, v); return null; }); }
        @Override public void bindText(int i, String v) { q(() -> { s.setString(i, v); return null; }); }
        @Override public void bindNull(int i) { q(() -> { s.setObject(i, null); return null; }); }
        @Override public byte[] getBlob(int i) { return q(() -> rows.getBytes(i + 1)); }
        @Override public double getDouble(int i) { return q(() -> rows.getDouble(i + 1)); }
        @Override public long getLong(int i) { return q(() -> rows.getLong(i + 1)); }
        @Override public String getText(int i) { return q(() -> rows.getString(i + 1)); }
        @Override public boolean isNull(int i) { return q(() -> rows.getObject(i + 1) == null); }
        /** Column names are asked before the first step: sqlite-jdbc only knows them once it has run. */
        private void ensureRun() throws SQLException {
            if (!run) {
                run = true;
                if (s.execute()) rows = s.getResultSet();
                pending = true;
            }
        }
        @Override public int getColumnCount() {
            return q(() -> { ensureRun(); return rows == null ? 0 : rows.getMetaData().getColumnCount(); });
        }
        @Override public String getColumnName(int i) { return q(() -> { ensureRun(); return rows.getMetaData().getColumnName(i + 1); }); }
        @Override public int getColumnType(int i) {
            return q(() -> {
                Object o = rows.getObject(i + 1);
                if (o == null) return 5;
                if (o instanceof Integer || o instanceof Long) return 1;
                if (o instanceof Double) return 2;
                if (o instanceof byte[]) return 4;
                return 3;
            });
        }

        @Override
        public boolean step() {
            return q(() -> {
                ensureRun();
                pending = false;
                return rows != null && rows.next();
            });
        }

        @Override
        public void reset() {
            q(() -> {
                if (rows != null) rows.close();
                rows = null;
                run = false;
                return null;
            });
        }

        @Override public void clearBindings() { q(() -> { s.clearParameters(); return null; }); }
        @Override public void close() { q(() -> { s.close(); return null; }); }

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
