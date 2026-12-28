import java.util.*;

/** Question 9: what a client gets when parts are missing. */
public class Missing {
    static void say(String socket) {
        try (var s = new Ssip(socket, "missing")) {
            System.out.println("  connected; modules " + s.list("LIST OUTPUT_MODULES") + ", current " + s.send("GET OUTPUT_MODULE"));
            var v = s.send("LIST SYNTHESIS_VOICES");
            System.out.println("  voices: " + (v.size() - 1) + "; last line '" + v.getLast() + "'" + (v.size() < 4 ? " " + v : ""));
            s.ok("SET self LANGUAGE en");
            System.out.println("  SPEAK: id " + s.speak("A short test sentence."));
            var events = new ArrayList<String>();
            long t0 = System.nanoTime();
            for (Ssip.Event e; (e = s.next(12)) != null; ) {
                events.add(e.type() + String.format("@%.2fs", (e.nanos() - t0) / 1e9));
                if (e.type() == 702 || e.type() == 703) break;
            }
            System.out.println("  events: " + events);
        } catch (Exception e) {
            System.out.println("  " + e.getClass().getName() + ": " + e.getMessage());
        }
    }

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "say";
        if (mode.equals("kill")) {
            try (var s = new Ssip(System.getenv("SOCK"), "kill")) {
                long id = s.speak("one long sentence that is still being spoken when the server goes away without a word");
                s.await(id, 701, 10);
                Thread.sleep(800);
                new ProcessBuilder("pkill", "-KILL", "-f", "^speech-dispatcher -s").start().waitFor();
                var e = s.next(8);
                System.out.println("  server killed: next event " + (e == null ? "none" : e.type() == 999 ? "connection closed" : e.type()) + ", closed=" + s.closed);
                try { s.speak("x"); } catch (Exception x) { System.out.println("  next SPEAK: " + x.getClass().getSimpleName() + ": " + x.getMessage()); }
            }
        } else say(mode.equals("say") ? System.getenv("SOCK") : mode);
    }
}
