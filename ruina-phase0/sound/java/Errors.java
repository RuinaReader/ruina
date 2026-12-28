import java.nio.file.*;
import java.util.*;

/** Question 5: missing and damaged files, missing library, no sound device, 200 open/close cycles. */
public class Errors {
    static final String HERE = System.getenv("HERE");

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "files";
        switch (mode) {
            case "files" -> files();
            case "nolib" -> {
                try { Mpv.load("libmpv-not-there.so.2", "libmpv-not-there.so.1"); }
                catch (UnsatisfiedLinkError e) { System.out.println("missing libmpv -> " + e.getClass().getName() + ": " + e.getMessage()); }
                System.out.println("the program goes on");
            }
            case "cycles-handle" -> cycles(false);
            case "cycles-create" -> cycles(true);
        }
    }

    static void report(Mpv m, String name, String path) {
        m.log.clear();
        long t0 = System.nanoTime();
        m.set("pause", "no");
        int r = m.command("loadfile", path);
        String result = "loadfile=" + r;
        boolean loaded = false;
        Mpv.Event e;
        double last = Double.NaN;
        long end = System.nanoTime() + 4_000_000_000L;
        while (System.nanoTime() < end) {
            e = m.waitEvent(0.05);
            if (e.id() == Mpv.EV_FILE_LOADED) { loaded = true; result += " FILE_LOADED duration=" + m.get("duration"); }
            double p = m.getDouble("time-pos");
            if (!Double.isNaN(p)) last = p;
            if (e.id() == Mpv.EV_END_FILE) {
                result += String.format(" END_FILE reason=%d%s after %.0f ms, last time-pos %.2f", e.reason(),
                        e.reason() == 4 ? " error=" + e.fileError() + " '" + Mpv.error(e.fileError()) + "'" : "", (System.nanoTime() - t0) / 1e6, last);
                break;
            }
        }
        System.out.println(String.format("  %-26s %s", name, result));
        m.log.stream().filter(l -> l.contains("error:") || l.contains("warn:") || l.contains("fatal:")).distinct().limit(3).forEach(l -> System.out.println("        log " + l));
        m.command("stop");
        m.await(0.3, Mpv.EV_END_FILE);
    }

    static void files() throws Exception {
        Path odd = Path.of(HERE, "out", "Папка с пробелом", "Глава №1 'тест' \"x\".mp3");
        Files.createDirectories(odd.getParent());
        Files.copy(Path.of(HERE, "media", "sine.mp3"), odd, StandardCopyOption.REPLACE_EXISTING);
        Path locked = Path.of(HERE, "out", "locked.mp3");
        Files.deleteIfExists(locked);
        Files.copy(Path.of(HERE, "media", "sine.mp3"), locked);
        locked.toFile().setReadable(false, false);
        try (Mpv m = Mpv.open("ao", "null", "speed", "100")) {   // fast, so that truncated files reach their end
            m.logLevel("warn");
            report(m, "good file", HERE + "/media/sine.mp3");
            report(m, "missing file", HERE + "/media/no-such-file.mp3");
            report(m, "a folder", HERE + "/media");
            report(m, "no permission", locked.toString());
            for (String f : new String[]{"empty.mp3", "garbage.mp3", "garbage.m4b", "text.m4b", "cover.jpg", "truncated_noindex.m4a",
                    "truncated_faststart.m4a", "truncated.mp3", "holed.mp3"}) report(m, f, HERE + "/media/" + f);
            report(m, "cyrillic+quotes path", odd.toString());
            report(m, "good file after all that", HERE + "/media/sine.mp3");
        }
        System.out.println("\nbefore loading anything: seek -> " + seekIdle());
    }

    static String seekIdle() {
        try (Mpv m = Mpv.open("ao", "null")) {
            int r = m.command("seek", "5", "absolute");
            return r + " '" + Mpv.error(r) + "', time-pos=" + m.get("time-pos") + ", speed with value 0 -> " + Mpv.error(m.set("speed", "0"))
                    + ", speed 200 -> " + Mpv.error(m.set("speed", "200"));
        }
    }

    static long status(String key) throws Exception {
        for (String l : Files.readAllLines(Path.of("/proc/self/status")))
            if (l.startsWith(key + ":")) return Long.parseLong(l.replaceAll("\\D", ""));
        return -1;
    }

    static long fds() throws Exception {
        try (var s = Files.list(Path.of("/proc/self/fd"))) { return s.count(); }
    }

    static void sample(int i) throws Exception {
        System.gc();
        Thread.sleep(200);
        System.out.printf("  after %3d: RSS %6d KiB, threads %3d, open files %3d%n", i, status("VmRSS"), status("Threads"), fds());
    }

    static void cycle(Mpv m, int i) {
        String[] files = {"book.m4b", "sine.mp3", "noise.opus", "noise.flac", "cover.mp3"};
        String f = HERE + "/media/" + files[i % files.length];
        Mpv.Event e = m.load(f, false);
        if (e == null || e.id() != Mpv.EV_PLAYBACK_RESTART) throw new AssertionError("cycle " + i + " " + f);
        m.command("seek", "10", "absolute+exact");
        m.await(5, Mpv.EV_PLAYBACK_RESTART);
        m.command("stop");
        if (m.await(5, Mpv.EV_END_FILE) == null) throw new AssertionError("no end " + i);
    }

    static void cycles(boolean newHandle) throws Exception {
        int total = newHandle ? 200 : 200;
        System.out.println(newHandle ? "200 x mpv_create, load, seek, stop, mpv_terminate_destroy" : "one player, 200 x load, seek, stop");
        sample(0);
        long t0 = System.nanoTime();
        Mpv one = newHandle ? null : Mpv.open("ao", "null");
        for (int i = 1; i <= total; i++) {
            if (newHandle) try (Mpv m = Mpv.open("ao", "null")) { cycle(m, i); }
            else cycle(one, i);
            if (i == 1 || i == 10 || i % 40 == 0) sample(i);
        }
        System.out.printf("  %.0f ms per cycle%n", (System.nanoTime() - t0) / 1e6 / total);
        if (one != null) { one.close(); sample(total); }
        // a second round tells growth from warming up
        for (int i = 1; i <= 200; i++) {
            if (newHandle) try (Mpv m = Mpv.open("ao", "null")) { cycle(m, i); }
            else { if (i == 1) one = Mpv.open("ao", "null"); cycle(one, i); }
            if (i % 100 == 0) sample(total + i);
        }
        if (!newHandle) { one.close(); sample(400); }
    }
}
