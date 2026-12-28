import java.net.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Can a file in the audiobook folder make mpv open another file or go to the network? Listener on the sandbox's own loopback. */
public class Playlist {
    static final String HERE = System.getenv("HERE");
    public static void main(String[] args) throws Exception {
        var hits = new AtomicInteger();
        var server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        var t = new Thread(() -> { try { while (true) { var s = server.accept(); hits.incrementAndGet(); s.close(); } } catch (Exception ignored) {} });
        t.setDaemon(true); t.start();
        String url = "http://127.0.0.1:" + server.getLocalPort() + "/x.mp3";
        Path dir = Path.of(HERE, "out", "playlist"); Files.createDirectories(dir);
        Files.writeString(dir.resolve("net.mp3"), "#EXTM3U\n" + url + "\n");
        Files.writeString(dir.resolve("local.mp3"), "#EXTM3U\n" + HERE + "/media/sine.wav\n");
        Files.writeString(dir.resolve("hls.m4b"), "#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\n" + url + "\n#EXT-X-ENDLIST\n");
        Files.writeString(dir.resolve("concat.mp3"), "ffconcat version 1.0\nfile '" + url + "'\n");
        Files.writeString(dir.resolve("redirect.m4a"), "[playlist]\nFile1=" + url + "\nNumberOfEntries=1\n");
        String[][] configs = {{}, {"access-references", "no"}, {"access-references", "no", "demuxer", "lavf"},
                {"access-references", "no", "load-unsafe-playlists", "no", "demuxer-lavf-o", "protocol_whitelist=[file]"}};
        for (String[] config : configs) {
            System.out.println("options: " + (config.length == 0 ? "(app options only)" : String.join(" ", config)));
            for (String f : new String[]{"net.mp3", "local.mp3", "hls.m4b", "concat.mp3", "redirect.m4a"}) {
                int before = hits.get();
                String opened = "nothing", end = "";
                try (Mpv m = Mpv.open("ao", "null")) {
                    for (int i = 0; i + 1 < config.length; i += 2) if (m.set(config[i], config[i + 1]) < 0) end += " [option " + config[i] + " refused]";
                    m.command("loadfile", dir.resolve(f).toString());
                    long until = System.nanoTime() + 2_000_000_000L;
                    while (System.nanoTime() < until) {
                        Mpv.Event e = m.waitEvent(0.05);
                        if (e.id() == Mpv.EV_FILE_LOADED) opened = m.get("path");
                        if (e.id() == Mpv.EV_END_FILE) { end += " end=" + e.reason() + (e.reason() == 4 ? "(" + Mpv.error(e.fileError()) + ")" : ""); if (e.reason() != 5) break; }
                    }
                }
                System.out.printf("  %-13s network connections=%d played=%s%s%n", f, hits.get() - before, opened.replace(HERE, "…"), end);
            }
        }
    }
}
