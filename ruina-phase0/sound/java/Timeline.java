import java.util.*;

/** Events and sound side by side, to see what "end" really means. args: queued ahead (true/false) */
public class Timeline {
    public static void main(String[] args) throws Exception {
        boolean ahead = Boolean.parseBoolean(args[0]);
        try (var s = new Ssip(System.getenv("SOCK"), "timeline"); var mon = new Monitor()) {
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            List<String> t = new ArrayList<>();
            for (int k = 0; k < 2; k++) t.addAll(List.of("The first sentence is short and plain.", "The second sentence follows it closely.", "The third sentence ends this little test."));
            long t0 = System.nanoTime();
            var r = Flow.run(s, t, ahead);
            Thread.sleep(2000);
            System.out.println("queued ahead=" + ahead + " (ms since start)");
            for (var x : r) System.out.printf("  sentence sent %6.0f  BEGIN %6.0f  END %6.0f%n", (x.sent - t0) / 1e6, (x.begin - t0) / 1e6, (x.end - t0) / 1e6);
            System.out.println("  sound at the sink (pauses under 120 ms joined):");
            for (var x : mon.sounds(t0, System.nanoTime(), 120))
                System.out.printf("    %6.0f - %6.0f  (%.0f ms)%n", (mon.nanos(x[0]) - t0) / 1e6, (mon.nanos(x[1]) - t0) / 1e6, (x[1] - x[0]) / 48.0);
            mon.writeWav(System.getenv("HERE") + "/out/timeline-" + ahead + ".wav", mon.index(t0), mon.index(System.nanoTime()));
        }
    }
}
