import java.io.*;
import java.net.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Question 3: no video window, and nothing of the user's mpv setup is read.
 *  Fake X11 and Wayland sockets count every attempt to reach a display; nothing is ever shown. */
public class Window {
    static final String HERE = System.getenv("HERE");
    static final AtomicInteger x11 = new AtomicInteger(), wayland = new AtomicInteger();

    static void listen(Path p, AtomicInteger n) throws IOException {
        Files.createDirectories(p.getParent());
        Files.deleteIfExists(p);
        var s = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        s.bind(UnixDomainSocketAddress.of(p));
        var t = new Thread(() -> {
            try { while (true) { var c = s.accept(); n.incrementAndGet(); c.close(); } } catch (IOException ignored) {}
        });
        t.setDaemon(true);
        t.start();
    }

    static List<String> threads() throws IOException {
        var r = new TreeSet<String>();
        try (var d = Files.newDirectoryStream(Path.of("/proc/self/task"))) {
            for (var t : d) try {
                String n = Files.readString(t.resolve("comm")).strip();
                if (n.contains("/") || n.startsWith("lua") || n.startsWith("js ") || n.equals("vo")) r.add(n);
            } catch (IOException ignored) {}
        }
        return new ArrayList<>(r);
    }

    static void attempt(String label, String file, String... options) throws Exception {
        int x = x11.get(), w = wayland.get();
        Mpv m = Mpv.createRaw();
        m.options(options);
        m.init();
        m.logLevel("v");
        m.set("pause", "no");
        m.command("loadfile", HERE + "/media/" + file);
        long end = System.nanoTime() + 1_500_000_000L;
        while (System.nanoTime() < end) m.waitEvent(0.1);
        System.out.printf("%-34s %-10s display connections: x11=%d wayland=%d | vid=%s current-vo=%s vo-configured=%s pos=%s speed=%s volume=%s | threads=%s%n",
                label, file, x11.get() - x, wayland.get() - w, m.get("vid"), m.get("current-vo"), m.get("vo-configured"),
                m.get("time-pos"), m.get("speed"), m.get("volume"), threads());
        var voLines = m.log.stream().filter(l -> l.startsWith("[vo/") || l.contains("Error opening/initializing the selected video_out")).limit(4).toList();
        voLines.forEach(l -> System.out.println("      " + l));
        m.close();
    }

    public static void main(String[] args) throws Exception {
        listen(Path.of("/run/private/wayland-7"), wayland);
        listen(Path.of("/tmp/.X11-unix/X7"), x11);
        System.out.println("DISPLAY=" + System.getenv("DISPLAY") + " WAYLAND_DISPLAY=" + System.getenv("WAYLAND_DISPLAY") + " HOME=" + System.getenv("HOME"));
        if (args.length > 0 && args[0].equals("make-watch-later")) {
            // what the user's own mpv would leave behind after "quit and remember position"
            try (Mpv m = Mpv.open("ao", "null", "config", "yes")) {
                m.load(HERE + "/media/book.m4b", true);
                m.command("seek", "33", "absolute+exact");
                m.await(5, Mpv.EV_PLAYBACK_RESTART);
                System.out.println("write-watch-later-config: " + m.command("write-watch-later-config") + " at " + m.get("time-pos"));
            }
            return;
        }
        System.out.println("\n-- libmpv as it comes (only ao=null): does it want a window for a cover?");
        attempt("libmpv defaults", "book.m4b", "ao", "null");
        attempt("libmpv defaults", "cover.mp3", "ao", "null");
        attempt("libmpv defaults", "noise.ogg", "ao", "null");
        attempt("vid=no only", "book.m4b", "ao", "null", "vid", "no");
        attempt("audio-display=no only", "cover.mp3", "ao", "null", "audio-display", "no");
        attempt("positive control: force-window", "sine.wav", "ao", "null", "force-window", "yes");
        System.out.println("\n-- the app's options");
        List<String> app = new ArrayList<>(List.of(Mpv.APP_OPTIONS));
        app.add("ao"); app.add("null");
        for (String f : new String[]{"book.m4b", "cover.mp3", "noise.ogg"}) attempt("app options", f, app.toArray(String[]::new));
        List<String> hard = new ArrayList<>(app);
        hard.addAll(List.of(Mpv.OPTIONAL));
        for (String f : new String[]{"book.m4b", "cover.mp3", "noise.ogg"}) attempt("app options + hardening", f, hard.toArray(String[]::new));
        System.out.println("marker written by the user's script so far: " + Files.exists(Path.of(HERE, "out/script-ran")));
        System.out.println("\n-- control: what reading the user's setup would look like");
        attempt("config=yes load-scripts=yes", "book.m4b", "ao", "null", "vid", "no", "config", "yes", "load-scripts", "yes");
        System.out.println("marker written by the user's script: " + Files.exists(Path.of(HERE, "out/script-ran")));
    }
}
