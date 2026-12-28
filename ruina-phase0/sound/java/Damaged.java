/** How much sound really comes out of a damaged file, against the duration mpv reports. */
public class Damaged {
    public static void main(String[] args) throws Exception {
        String here = System.getenv("HERE");
        for (String f : new String[]{"truncated.mp3", "truncated_faststart.m4a", "holed.mp3"}) {
            String out = here + "/out/damaged.wav";
            String duration; Mpv.Event e;
            try (Mpv m = Seek.pcm(out, 48000)) {
                m.command("loadfile", here + "/media/" + f);
                m.await(5, Mpv.EV_FILE_LOADED);
                duration = m.get("duration");
                e = m.await(60, Mpv.EV_END_FILE);
            }
            System.out.printf("  %-24s reported duration %s s, sound that came out %.1f s, END_FILE reason=%d%n", f, duration, Wav.read(out).seconds(), e.reason());
        }
        new java.io.File(here + "/out/damaged.wav").delete();
    }
}
