import java.io.File;

/** Question 1: how exact is opening at, and seeking to, a position. The truth is mpv's own straight play-through. */
public class Seek {
    static final String HERE = System.getenv("HERE");

    static Mpv pcm(String out, int rate, String... extra) {
        Mpv m = Mpv.open("ao", "pcm", "ao-pcm-file", out, "audio-format", "s16",
                "audio-samplerate", "" + rate, "audio-channels", "mono");
        m.options(extra);   // ignored options would throw
        return m;
    }

    public static void main(String[] args) throws Exception {
        double[] shortTargets = {0.5, 7.3337, 33.3, 61.25, 99.9, 118.0};
        double[] longTargets = {61.7, 250.2, 650.5, 1234.567, 1850.3, 2050.9};
        for (String file : args.length > 0 ? args : new String[]{"noise.wav", "noise.flac", "noise_cbr.mp3", "noise_vbr.mp3", "noise.m4a",
                "noise.aac", "noise.ogg", "noise.opus", "long_vbr.mp3", "long_vbr_noxing.mp3"}) {
            boolean isLong = file.startsWith("long");
            int rate = isLong ? 44100 : 48000;
            String path = HERE + "/media/" + file, refPath = HERE + "/out/ref.wav", out = HERE + "/out/seek.wav";
            double duration;
            try (Mpv m = pcm(refPath, rate)) {
                m.command("loadfile", path);
                m.await(5, Mpv.EV_FILE_LOADED);
                duration = m.getDouble("duration");
                m.await(120, Mpv.EV_END_FILE);
            }
            Wav ref = Wav.read(refPath);
            System.out.printf("%n%s: duration reported %.3f s, decoded %.3f s (difference %+.0f ms)%n",
                    file, duration, ref.seconds(), (duration - ref.seconds()) * 1000);
            for (String how : new String[]{"open-at", "seek"}) {
                StringBuilder sb = new StringBuilder(String.format("  %-8s", how));
                double worst = 0, worstPos = 0, worstLatency = 0, warmup = 0;
                for (double t : isLong ? longTargets : shortTargets) {
                    new File(out).delete();
                    double reported, latency;
                    try (Mpv m = how.equals("open-at") ? pcm(out, rate, "start", "" + t) : pcm(out, rate)) {
                        long t0;
                        if (how.equals("open-at")) {
                            t0 = System.nanoTime();
                            m.load(path, true);
                        } else {
                            m.load(path, true);
                            t0 = System.nanoTime();
                            m.command("seek", "" + t, "absolute+exact");
                            m.await(30, Mpv.EV_PLAYBACK_RESTART);
                        }
                        latency = (System.nanoTime() - t0) / 1e6;
                        reported = m.getDouble("time-pos");
                        m.set("end", "" + (t + 1));   // only after loading: with "end" set while paused, ao=pcm ends at once
                        m.set("pause", "no");
                        m.await(30, Mpv.EV_END_FILE);
                    }
                    Wav w = Wav.read(out);
                    int from = 14400, len = 4096;   // 0.3 s in: MP3 needs a moment to decode correctly after a seek
                    long expected = Math.round(t * rate) + from;
                    long[] f = Wav.find(ref.s(), w.s(), from, len, expected, rate * 2);
                    if (f[0] < 0 || f[1] < 800) f = Wav.find(ref.s(), w.s(), from, len, expected, rate * 150L);
                    if (f[0] < 0) { sb.append(String.format(" %.1f:NOTFOUND", t)); continue; }
                    long at = f[0] - from;
                    int bad = 0;   // last sample that still differs from the straight play-through
                    for (int i = 0; i < from && at + i < ref.s().length && i < w.s().length; i++)
                        if (Math.abs(w.s()[i] - ref.s()[(int) at + i]) > 0.01f) bad = i + 1;
                    warmup = Math.max(warmup, bad * 1000.0 / rate);
                    double actual = (double) at / rate, err = (actual - t) * 1000;
                    if (Math.abs(err) > Math.abs(worst)) worst = err;
                    double posErr = (reported - actual) * 1000;
                    if (Math.abs(posErr) > Math.abs(worstPos)) worstPos = posErr;
                    worstLatency = Math.max(worstLatency, latency);
                    sb.append(String.format(" %.1f:%+.1f%s", t, err, f[1] < 800 ? "(corr " + f[1] / 1000.0 + ")" : ""));
                }
                System.out.println(sb + String.format("  ms | worst %+.1f ms, reported time-pos off the real place by up to %+.1f ms, slowest %.0f ms",
                        worst, worstPos, worstLatency) + String.format(", first %.0f ms differ from the straight play", warmup));
            }
        }
    }
}
