import java.util.*;

/** No recorder attached: only how long BEGIN -> END takes for sentences whose sound is about 2.3 s long. */
public class Ends {
    public static void main(String[] args) throws Exception {
        try (var s = new Ssip(System.getenv("SOCK"), "ends")) {
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            var out = new StringBuilder("  BEGIN->END seconds:");
            for (int i = 0; i < 8; i++) {
                long id = s.speak("The first sentence is short and plain.");
                var b = s.await(id, 701, 15);
                var e = b == null ? null : s.await(id, 702, 20);
                out.append(e == null ? " NO-END" : String.format(" %.2f", (e.nanos() - b.nanos()) / 1e9));
                if (e == null) break;
            }
            System.out.println(out);
        }
    }
}
