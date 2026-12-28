import java.util.*;

/** End events at volume -100: how late, how often never, and whether STOP recovers. args[0]: optional check script. */
public class Muted {
    public static void main(String[] args) throws Exception {
        try (var s = new Ssip(System.getenv("SOCK"), "muted")) {
            s.ok("SET self VOLUME -100");
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            System.out.println("  volume " + s.list("GET VOLUME") + "; a sentence of about 2.3 s of sound, waiting up to 30 s for its end:");
            for (int i = 0; i < 6; i++) {
                long id = s.speak("The first sentence is short and plain.");
                if (i == 0 && args.length > 0) {   // where did the stream go, while it is open
                    Thread.sleep(400);
                    new ProcessBuilder("bash", args[0]).inheritIO().start().waitFor();
                }
                var b = s.await(id, 701, 12);
                if (b == null) { System.out.println("    #" + i + " no BEGIN within 12 s"); s.ok("CANCEL self"); continue; }
                var e = s.await(id, 702, 30);
                if (e != null) System.out.printf("    #%d END %.2f s after BEGIN%n", i, (e.nanos() - b.nanos()) / 1e9);
                else {
                    long t = System.nanoTime();
                    s.ok("STOP self");
                    var c = s.await(id, 703, 10);
                    var late = c == null ? s.await(id, 702, 1) : null;
                    System.out.printf("    #%d no END within 30 s; STOP self -> %s%n", i,
                            c != null ? String.format("CANCELED after %.0f ms", (c.nanos() - t) / 1e6) : late != null ? "END" : "no event either");
                }
            }
        }
    }
}
