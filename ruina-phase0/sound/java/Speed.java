import java.util.*;

/** Question 1: real speed, pitch, position reports, pause, end of file. */
public class Speed {
    public static void main(String[] args) throws Exception {
        String here = System.getenv("HERE");
        System.out.println("libmpv client API " + Mpv.apiVersion() + " from " + Mpv.loadedName);
        for (String file : new String[]{"sine.wav", "sine.mp3"}) {
            for (double speed : new double[]{1.0, 1.5, 2.0}) {
                // real time: ao=null behaves like a device that takes samples at real speed
                try (Mpv m = Mpv.open("ao", "null", "speed", "" + speed)) {
                    m.observe("time-pos", Mpv.FMT_DOUBLE);
                    m.load(here + "/media/" + file, false);
                    pump(m, 0.5, null);
                    double p0 = m.getDouble("time-pos"); long t0 = System.nanoTime();
                    List<double[]> reports = new ArrayList<>();
                    pump(m, 6, reports);
                    double p1 = m.getDouble("time-pos"); long t1 = System.nanoTime();
                    double real = (p1 - p0) / ((t1 - t0) / 1e9);
                    double maxStep = 0, maxWallStep = 0;
                    for (int i = 1; i < reports.size(); i++) {
                        maxStep = Math.max(maxStep, reports.get(i)[1] - reports.get(i - 1)[1]);
                        maxWallStep = Math.max(maxWallStep, reports.get(i)[0] - reports.get(i - 1)[0]);
                    }
                    System.out.printf("%-9s speed %.1f: measured %.4f (error %+.2f%%); time-pos events %.0f/s, largest step %.0f ms media / %.0f ms wall; ao=%s%n",
                            file, speed, real, (real / speed - 1) * 100, reports.size() / 6.0, maxStep * 1000, maxWallStep * 1000, m.get("current-ao"));
                }
                // pitch: decode to a file and measure the main frequency
                String out = here + "/out/speed_" + file + "_" + speed + ".wav";
                try (Mpv m = Mpv.open("ao", "pcm", "ao-pcm-file", out, "audio-format", "s16",
                        "audio-samplerate", "48000", "audio-channels", "mono", "speed", "" + speed)) {
                    String filters = m.get("audio-pitch-correction");
                    m.set("pause", "no");
                    m.command("loadfile", here + "/media/" + file);
                    Mpv.Event e = m.await(60, Mpv.EV_END_FILE);
                    System.out.printf("          end event: reason=%d (0=eof) pitch-correction=%s%n", e.reason(), filters);
                }
                Wav w = Wav.read(out);
                System.out.printf("          pcm output %.3f s (expected %.3f), main frequency %.2f Hz (source 440)%n",
                        w.seconds(), 30 / speed, w.frequency());
            }
        }
        // control: without pitch correction the pitch must change, or the measurement says nothing
        String out = here + "/out/nocorrection.wav";
        try (Mpv m = Mpv.open("ao", "pcm", "ao-pcm-file", out, "audio-format", "s16", "audio-samplerate", "48000",
                "audio-channels", "mono", "speed", "1.5", "audio-pitch-correction", "no")) {
            m.command("loadfile", here + "/media/sine.wav");
            m.await(60, Mpv.EV_END_FILE);
        }
        System.out.printf("control (pitch correction off, 1.5x): %.2f Hz%n", Wav.read(out).frequency());

        // speed changed while playing, pause and resume
        try (Mpv m = Mpv.open("ao", "null")) {
            m.observe("pause", Mpv.FMT_FLAG);
            m.load(here + "/media/sine.wav", false);
            pump(m, 1, null);
            long t = System.nanoTime();
            m.set("pause", "yes");
            double atPause = m.getDouble("time-pos");
            pump(m, 1.5, null);
            double later = m.getDouble("time-pos");
            System.out.printf("pause: position %.3f at pause, %.3f 1.5 s later (drift %.0f ms), core-idle=%s%n",
                    atPause, later, (later - atPause) * 1000, m.get("core-idle"));
            m.set("pause", "no");
            pump(m, 1.0, null);
            System.out.printf("resume: position %.3f after 1.0 s (advanced %.0f ms)%n", m.getDouble("time-pos"), (m.getDouble("time-pos") - later) * 1000);
            m.set("speed", "2.0");
            pump(m, 0.5, null);
            double p0 = m.getDouble("time-pos"); long t0 = System.nanoTime();
            pump(m, 3, null);
            System.out.printf("speed set to 2.0 while playing: measured %.3f%n", (m.getDouble("time-pos") - p0) / ((System.nanoTime() - t0) / 1e9));
        }
        // end of file in real time, with and without keep-open
        for (String keep : new String[]{"no", "yes"}) {
            try (Mpv m = Mpv.open("ao", "null", "keep-open", keep)) {
                m.observe("eof-reached", Mpv.FMT_FLAG);
                m.load(here + "/media/sine.wav", false);
                long t0 = System.nanoTime();
                m.command("seek", "28", "absolute+exact");
                StringBuilder sb = new StringBuilder("keep-open=" + keep + ":");
                while (System.nanoTime() - t0 < 4e9) {
                    Mpv.Event e = m.waitEvent(0.1);
                    if (e.id() == Mpv.EV_END_FILE) sb.append(String.format(" END_FILE reason=%d after %.2fs", e.reason(), (System.nanoTime() - t0) / 1e9));
                    if (e.id() == Mpv.EV_PROPERTY && Boolean.TRUE.equals(e.value())) sb.append(String.format(" eof-reached=true after %.2fs", (System.nanoTime() - t0) / 1e9));
                }
                System.out.println(sb + "; time-pos afterwards=" + m.get("time-pos") + " idle-active=" + m.get("idle-active"));
            }
        }
    }

    static void pump(Mpv m, double seconds, List<double[]> reports) {
        long end = System.nanoTime() + (long) (seconds * 1e9);
        while (System.nanoTime() < end) {
            Mpv.Event e = m.waitEvent(Math.max(0, (end - System.nanoTime()) / 1e9));
            if (reports != null && e.id() == Mpv.EV_PROPERTY && "time-pos".equals(e.name()) && e.value() != null)
                reports.add(new double[]{System.nanoTime() / 1e9, (Double) e.value()});
        }
    }
}
