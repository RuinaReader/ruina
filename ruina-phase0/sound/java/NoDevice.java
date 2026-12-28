/** What libmpv does with no sound device, and when the sound server dies while playing. Sandbox only. */
public class NoDevice {
    public static void main(String[] args) throws Exception {
        if (new java.io.File("/dev/snd").exists()) throw new IllegalStateException("not in the sandbox");
        String file = System.getenv("HERE") + "/media/noise.wav";
        boolean kill = args.length > 0;
        for (String[] extra : kill ? new String[][]{{}} : new String[][]{{}, {"audio-fallback-to-null", "yes"}}) {
            try (Mpv m = Mpv.open(extra)) {
                m.logLevel("warn");
                m.observe("current-ao", Mpv.FMT_STRING);
                m.set("pause", "no");
                m.command("loadfile", file);
                long t0 = System.nanoTime();
                boolean killed = false, ended = false;
                double nextPrint = 0;
                while (System.nanoTime() - t0 < (kill ? 7e9 : 3e9)) {
                    Mpv.Event e = m.waitEvent(0.05);
                    double t = (System.nanoTime() - t0) / 1e9;
                    if (e.id() == Mpv.EV_END_FILE) { System.out.printf("  %.2f s END_FILE reason=%d %s%n", t, e.reason(), e.reason() == 4 ? Mpv.error(e.fileError()) : ""); ended = true; }
                    if (e.id() == Mpv.EV_PROPERTY) System.out.printf("  %.2f s current-ao=%s%n", t, e.value());
                    if (t >= nextPrint) {
                        nextPrint += 0.5;
                        if (!ended) System.out.printf("  %.2f s time-pos=%s pause=%s core-idle=%s%n", t, m.get("time-pos"), m.get("pause"), m.get("core-idle"));
                    }
                    if (kill && !killed && t > 2) {
                        killed = true;
                        new ProcessBuilder("pkill", "-x", "pipewire-pulse").start().waitFor();
                        new ProcessBuilder("pkill", "-x", "pipewire").start().waitFor();
                        System.out.println("  --- killed the private sound server");
                    }
                }
                System.out.println("  " + String.join("=", extra) + " log:");
                m.log.stream().distinct().limit(8).forEach(l -> System.out.println("    " + l));
            }
        }
    }
}
