import java.io.File;
import java.nio.file.*;
import java.util.Arrays;

/** Question 2: chapters, tags, duration without playing, cover. */
public class Chapters {
    static final String HERE = System.getenv("HERE");

    static void dump(Mpv m) {
        System.out.println("  duration=" + m.get("duration") + " media-title=" + m.get("media-title"));
        System.out.println("  metadata=" + m.get("metadata"));
        System.out.println("  by-key: title=" + m.get("metadata/by-key/title") + " | artist=" + m.get("metadata/by-key/artist")
                + " | album=" + m.get("metadata/by-key/album") + " | track=" + m.get("metadata/by-key/track")
                + " | ARTIST(upper)=" + m.get("metadata/by-key/ARTIST"));
        String n = m.get("chapter-list/count");
        System.out.println("  chapters=" + n);
        for (int i = 0; n != null && i < Integer.parseInt(n); i++)
            System.out.println("    " + i + " at " + m.getDouble("chapter-list/" + i + "/time") + "  '" + m.get("chapter-list/" + i + "/title") + "'");
        System.out.println("  track-list=" + m.get("track-list"));
    }

    public static void main(String[] args) throws Exception {
        String[] files = {"book.m4b", "cover.mp3", "noise.ogg", "noise.opus", "noise.flac", "noise.wav", "sine.mp3"};
        // probe without playing: paused, no audio device at all
        try (Mpv m = Mpv.open("ao", "null", "pause", "yes")) {
            for (String f : files) {
                long t0 = System.nanoTime();
                Mpv.Event e = m.load(HERE + "/media/" + f, true);
                System.out.printf("%n%s (probe took %.1f ms, time-pos %s, audio-pts %s)%n", f, (System.nanoTime() - t0) / 1e6, m.get("time-pos"), m.get("audio-pts"));
                dump(m);
                m.command("stop");
                m.await(5, Mpv.EV_END_FILE);
            }
            // cheaper: stop at "file loaded", before any decoding
            long t0 = System.nanoTime();
            int count = 200;
            for (int i = 0; i < count; i++) {
                m.command("loadfile", HERE + "/media/book.m4b");
                if (m.await(5, Mpv.EV_FILE_LOADED) == null) throw new AssertionError("no FILE_LOADED");
                if (m.get("duration") == null || !"3".equals(m.get("chapter-list/count"))) throw new AssertionError("incomplete at FILE_LOADED " + i);
                m.command("stop");
                m.await(5, Mpv.EV_END_FILE);
            }
            System.out.printf("%n%d probes, reading duration and chapters at FILE_LOADED: %.1f ms each%n", count, (System.nanoTime() - t0) / 1e6 / count);
        }
        // chapter navigation and the change event while playing
        System.out.println("\nchapter navigation");
        try (Mpv m = Mpv.open("ao", "null")) {
            m.observe("chapter", Mpv.FMT_INT64);
            m.load(HERE + "/media/book.m4b", true);
            m.set("chapter", "1");
            m.await(5, Mpv.EV_PLAYBACK_RESTART);
            System.out.println("  set chapter=1 -> time-pos " + m.get("time-pos") + " chapter " + m.get("chapter"));
            m.command("seek", "44.5", "absolute+exact");
            m.await(5, Mpv.EV_PLAYBACK_RESTART);
            m.set("pause", "no");
            long end = System.nanoTime() + 2_500_000_000L, t0 = System.nanoTime();
            while (System.nanoTime() < end) {
                Mpv.Event e = m.waitEvent(0.05);
                if (e.id() == Mpv.EV_PROPERTY && "chapter".equals(e.name()))
                    System.out.printf("  event chapter=%s after %.2f s of playing from 44.5 (boundary 45.5), time-pos %s%n", e.value(), (System.nanoTime() - t0) / 1e9, m.get("time-pos"));
            }
        }
        // cover: which way gets the picture out of libmpv
        System.out.println("\ncover extraction");
        byte[] original = Files.readAllBytes(Path.of(HERE + "/media/cover.jpg"));
        for (String f : new String[]{"book.m4b", "cover.mp3"}) {
            String path = HERE + "/media/" + f;
            // a) the normal (null video output) screenshot of the cover track
            for (String vo : new String[]{"null"}) {
                File shot = new File(HERE + "/out/cover_" + f + ".png");
                shot.delete();
                try (Mpv m = Mpv.open("ao", "null", "pause", "yes", "vo", vo, "vid", "auto", "audio-display", "embedded-first")) {
                    m.load(path, true);
                    Thread.sleep(200);
                    int r = m.command("screenshot-to-file", shot.getPath(), "video");
                    System.out.println("  " + f + " screenshot with vo=" + vo + ": " + (r < 0 ? Mpv.error(r) : "ok") + " exists=" + shot.exists() + " bytes=" + shot.length()
                            + " current-vo=" + m.get("current-vo") + " size=" + m.get("width") + "x" + m.get("height"));
                }
            }
            // b) encoding mode: write the single picture to a file
            File out = new File(HERE + "/out/enc_" + f + ".png");
            out.delete();
            try (Mpv m = Mpv.open("o", out.getPath(), "of", "image2", "ovc", "png", "ofopts", "update=1", "vid", "auto",
                    "aid", "no", "audio-display", "embedded-first", "frames", "1", "idle", "no", "pause", "no")) {
                m.command("loadfile", path);
                m.await(10, Mpv.EV_END_FILE, Mpv.EV_SHUTDOWN);
            } catch (Exception e) {
                System.out.println("  encoding mode failed: " + e.getMessage());
            }
            System.out.println("  " + f + " encoding mode: exists=" + out.exists() + " bytes=" + out.length());
        }
    }
}
