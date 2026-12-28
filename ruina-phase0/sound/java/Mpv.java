// Throwaway FFM binding of libmpv for phase 0. Loaded at run time from the system.
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.util.*;

import static java.lang.foreign.ValueLayout.*;

public final class Mpv implements AutoCloseable {
    public static final int EV_NONE = 0, EV_SHUTDOWN = 1, EV_LOG = 2, EV_START_FILE = 6, EV_END_FILE = 7,
            EV_FILE_LOADED = 8, EV_SEEK = 20, EV_PLAYBACK_RESTART = 21, EV_PROPERTY = 22;
    public static final int FMT_STRING = 1, FMT_FLAG = 3, FMT_INT64 = 4, FMT_DOUBLE = 5;

    static final Linker LINKER = Linker.nativeLinker();
    static final Arena LIB = Arena.global();
    static MethodHandle apiVersion, create, initialize, destroy, setOption, command, getString, setString,
            getProperty, free, waitEvent, errorString, observe, requestLog;
    public static String loadedName;

    /** glibc: LC_CTYPE 0, LC_NUMERIC 1. The locale test switches the fix off with -Dnofix=true. */
    public static String setlocale(int category, String value) {
        try (Arena a = Arena.ofConfined()) {
            MethodHandle h = LINKER.downcallHandle(LINKER.defaultLookup().find("setlocale").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS));
            MemorySegment v = value == null ? MemorySegment.NULL : a.allocateFrom(value);
            MemorySegment r = (MemorySegment) h.invokeExact(category, v);
            return r.equals(MemorySegment.NULL) ? null : r.reinterpret(4096).getString(0);
        } catch (Throwable t) { throw rethrow(t); }
    }

    /** Throws if no usable libmpv is installed. The names are tried in order. */
    public static synchronized void load(String... names) {
        if (create != null) return;
        if (names.length == 0) names = new String[]{"libmpv.so.2", "libmpv.so.1"};
        SymbolLookup lib = null;
        List<String> tried = new ArrayList<>();
        for (String n : names) {
            try {
                lib = SymbolLookup.libraryLookup(n, LIB);
                loadedName = n;
                break;
            } catch (IllegalArgumentException e) {
                tried.add(e.getMessage());
            }
        }
        if (lib == null) throw new UnsatisfiedLinkError("libmpv not found: " + tried);
        apiVersion = fn(lib, "mpv_client_api_version", FunctionDescriptor.of(JAVA_LONG));
        initialize = fn(lib, "mpv_initialize", FunctionDescriptor.of(JAVA_INT, ADDRESS));
        destroy = fn(lib, "mpv_terminate_destroy", FunctionDescriptor.ofVoid(ADDRESS));
        setOption = fn(lib, "mpv_set_option_string", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        command = fn(lib, "mpv_command", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
        getString = fn(lib, "mpv_get_property_string", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
        setString = fn(lib, "mpv_set_property_string", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        getProperty = fn(lib, "mpv_get_property", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS));
        free = fn(lib, "mpv_free", FunctionDescriptor.ofVoid(ADDRESS));
        waitEvent = fn(lib, "mpv_wait_event", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_DOUBLE));
        errorString = fn(lib, "mpv_error_string", FunctionDescriptor.of(ADDRESS, JAVA_INT));
        observe = fn(lib, "mpv_observe_property", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, JAVA_INT));
        requestLog = fn(lib, "mpv_request_log_messages", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
        create = fn(lib, "mpv_create", FunctionDescriptor.of(ADDRESS));
    }

    private static MethodHandle fn(SymbolLookup lib, String name, FunctionDescriptor d) {
        return LINKER.downcallHandle(lib.find(name).orElseThrow(() -> new UnsatisfiedLinkError("symbol " + name)), d);
    }

    public static String apiVersion() {
        try {
            load();
            long v = (long) apiVersion.invokeExact();
            return (v >> 16) + "." + (v & 0xffff);
        } catch (Throwable t) { throw rethrow(t); }
    }

    public MemorySegment ctx;
    public final List<String> log = new ArrayList<>();

    private Mpv(MemorySegment ctx) { this.ctx = ctx; }

    /** null when mpv_create returns NULL. */
    public static Mpv createRaw() {
        try {
            load();
            if (!Boolean.getBoolean("nofix")) setlocale(1, "C");
            MemorySegment c = (MemorySegment) create.invokeExact();
            return c.equals(MemorySegment.NULL) ? null : new Mpv(c);
        } catch (Throwable t) { throw rethrow(t); }
    }

    /** What the app would set. Extra options override; pairs of name, value. */
    public static final String[] APP_OPTIONS = {
            "config", "no", "load-scripts", "no", "osc", "no", "input-default-bindings", "no",
            "input-vo-keyboard", "no", "terminal", "no", "ytdl", "no",
            "vid", "no", "audio-display", "no", "sid", "no", "force-window", "no",
            "idle", "yes", "keep-open", "no", "hr-seek", "yes",
            // without this a playlist named *.mp3 makes mpv open whatever it lists, the network included
            "access-references", "no"
    };

    /** clipboard-backends: without this mpv connects to the display to watch the clipboard. */
    public static final String[] OPTIONAL = {
            "clipboard-backends", "", "resume-playback", "no", "cover-art-auto", "no", "audio-file-auto", "no",
            "sub-auto", "no", "load-console", "no", "load-stats-overlay", "no", "load-auto-profiles", "no",
            "load-select", "no", "load-commands", "no", "load-context-menu", "no", "load-positioning", "no"
    };

    public static Mpv open(String... extra) {
        Mpv m = createRaw();
        if (m == null) throw new IllegalStateException("mpv_create returned NULL");
        m.options(APP_OPTIONS);
        // newer switches: ignored where this libmpv doesn't know them
        for (int i = 0; i < OPTIONAL.length; i += 2) m.option(OPTIONAL[i], OPTIONAL[i + 1]);
        m.options(extra);
        m.init();
        return m;
    }

    public void options(String... pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            int r = option(pairs[i], pairs[i + 1]);
            if (r < 0) throw new IllegalStateException("option " + pairs[i] + "=" + pairs[i + 1] + ": " + error(r));
        }
    }

    public int option(String name, String value) {
        try (Arena a = Arena.ofConfined()) {
            return (int) setOption.invokeExact(ctx, a.allocateFrom(name), a.allocateFrom(value));
        } catch (Throwable t) { throw rethrow(t); }
    }

    public void init() {
        try {
            int r = (int) initialize.invokeExact(ctx);
            if (r < 0) throw new IllegalStateException("mpv_initialize: " + error(r));
        } catch (Throwable t) { throw rethrow(t); }
    }

    public static String error(int code) {
        try {
            return ((MemorySegment) errorString.invokeExact(code)).reinterpret(1000).getString(0);
        } catch (Throwable t) { throw rethrow(t); }
    }

    public int command(String... args) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment argv = a.allocate(ADDRESS, args.length + 1);
            for (int i = 0; i < args.length; i++) argv.setAtIndex(ADDRESS, i, a.allocateFrom(args[i]));
            argv.setAtIndex(ADDRESS, args.length, MemorySegment.NULL);
            return (int) command.invokeExact(ctx, argv);
        } catch (Throwable t) { throw rethrow(t); }
    }

    public String get(String name) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment s = (MemorySegment) getString.invokeExact(ctx, a.allocateFrom(name));
            if (s.equals(MemorySegment.NULL)) return null;
            String r = s.reinterpret(1 << 20).getString(0);
            free.invokeExact(s);
            return r;
        } catch (Throwable t) { throw rethrow(t); }
    }

    /** NaN when the property is not available. */
    public double getDouble(String name) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment out = a.allocate(JAVA_DOUBLE);
            int r = (int) getProperty.invokeExact(ctx, a.allocateFrom(name), FMT_DOUBLE, out);
            return r < 0 ? Double.NaN : out.get(JAVA_DOUBLE, 0);
        } catch (Throwable t) { throw rethrow(t); }
    }

    public int set(String name, String value) {
        try (Arena a = Arena.ofConfined()) {
            return (int) setString.invokeExact(ctx, a.allocateFrom(name), a.allocateFrom(value));
        } catch (Throwable t) { throw rethrow(t); }
    }

    /** Sets a number as a number: no text, so no locale can spoil it. */
    public int setDouble(String name, double value) {
        try (Arena a = Arena.ofConfined()) {
            MethodHandle h = LINKER.downcallHandle(SymbolLookup.libraryLookup(loadedName, LIB).find("mpv_set_property").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS));
            MemorySegment v = a.allocateFrom(JAVA_DOUBLE, value);
            return (int) h.invokeExact(ctx, a.allocateFrom(name), FMT_DOUBLE, v);
        } catch (Throwable t) { throw rethrow(t); }
    }

    public void observe(String name, int format) {
        try (Arena a = Arena.ofConfined()) {
            int r = (int) observe.invokeExact(ctx, 0L, a.allocateFrom(name), format);
            if (r < 0) throw new IllegalStateException(error(r));
        } catch (Throwable t) { throw rethrow(t); }
    }

    public void logLevel(String level) {
        try (Arena a = Arena.ofConfined()) {
            int r = (int) requestLog.invokeExact(ctx, a.allocateFrom(level));
            if (r < 0) throw new IllegalStateException(error(r));
        } catch (Throwable t) { throw rethrow(t); }
    }

    /** reason: 0 eof, 2 stop, 3 quit, 4 error, 5 redirect. */
    public record Event(int id, int error, int reason, int fileError, String name, Object value) {}

    public Event waitEvent(double timeoutSeconds) {
        try {
            MemorySegment e = ((MemorySegment) waitEvent.invokeExact(ctx, timeoutSeconds)).reinterpret(24);
            int id = e.get(JAVA_INT, 0), err = e.get(JAVA_INT, 4);
            MemorySegment data = e.get(ADDRESS, 16);
            int reason = -1, fileError = 0;
            String name = null;
            Object value = null;
            if (id == EV_END_FILE) {
                MemorySegment d = data.reinterpret(8);
                reason = d.get(JAVA_INT, 0);
                fileError = d.get(JAVA_INT, 4);
            } else if (id == EV_PROPERTY) {
                MemorySegment d = data.reinterpret(24);
                name = str(d.get(ADDRESS, 0));
                int fmt = d.get(JAVA_INT, 8);
                MemorySegment p = d.get(ADDRESS, 16);
                if (fmt == FMT_DOUBLE) value = p.reinterpret(8).get(JAVA_DOUBLE, 0);
                else if (fmt == FMT_FLAG) value = p.reinterpret(4).get(JAVA_INT, 0) != 0;
                else if (fmt == FMT_INT64) value = p.reinterpret(8).get(JAVA_LONG, 0);
                else if (fmt == FMT_STRING) value = str(p.reinterpret(8).get(ADDRESS, 0));
            } else if (id == EV_LOG) {
                MemorySegment d = data.reinterpret(32);
                name = str(d.get(ADDRESS, 0));
                value = str(d.get(ADDRESS, 8)) + ": " + str(d.get(ADDRESS, 16)).strip();
                log.add("[" + name + "] " + value);
            }
            return new Event(id, err, reason, fileError, name, value);
        } catch (Throwable t) { throw rethrow(t); }
    }

    private static String str(MemorySegment s) {
        return s.reinterpret(1 << 16).getString(0);
    }

    /** Waits for one of the given events; null on timeout. */
    public Event await(double seconds, int... ids) {
        long end = System.nanoTime() + (long) (seconds * 1e9);
        while (System.nanoTime() < end) {
            Event e = waitEvent(Math.max(0, (end - System.nanoTime()) / 1e9));
            for (int id : ids) if (e.id() == id) return e;
        }
        return null;
    }

    /** loadfile, then wait until playback is ready (true) or the file ended with an error (false). */
    public Event load(String path, boolean paused) {
        set("pause", paused ? "yes" : "no");
        int r = command("loadfile", path);
        if (r < 0) throw new IllegalStateException("loadfile: " + error(r));
        return await(20, EV_PLAYBACK_RESTART, EV_END_FILE);
    }

    @Override public void close() {
        if (ctx == null) return;
        try {
            destroy.invokeExact(ctx);
        } catch (Throwable t) { throw rethrow(t); }
        ctx = null;
    }

    static RuntimeException rethrow(Throwable t) {
        if (t instanceof Error e) throw e;
        if (t instanceof RuntimeException e) throw e;
        return new RuntimeException(t);
    }
}
