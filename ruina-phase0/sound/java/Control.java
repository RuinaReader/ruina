import java.util.*;

/** Question 7: time until silence after stop, pause and resume. Plus odd texts. */
public class Control {
    static double sec(long a, long b) { return (b - a) / 1e9; }

    static double heard(Monitor m, long from, long to) {
        double t = 0;
        for (var x : m.sounds(from, to, 400)) t += (x[1] - x[0]) / 48000.0;
        return t;
    }

    static List<String> drain(Ssip s, double quiet) {
        var r = new ArrayList<String>();
        long t0 = System.nanoTime();
        for (Ssip.Event e; (e = s.next(quiet)) != null; )
            r.add(e.type() + "#" + e.msg() + String.format("@%.2f", sec(t0, e.nanos())));
        return r;
    }

    public static void main(String[] args) throws Exception {
        try (var s = new Ssip(System.getenv("SOCK"), "control"); var mon = new Monitor()) {
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            String longText = "this is one long sentence without any full stop that keeps going on and on so that there is plenty of time to stop it or to pause it right in the middle of what it is saying and then to see what happens";
            var random = new Random(3);
            for (String command : new String[]{"STOP self", "CANCEL self"}) {
                List<Double> silent = new ArrayList<>();
                for (int i = 0; i < 20; i++) {
                    long id = s.speak(longText);
                    s.await(id, 701, 10);
                    Thread.sleep(700 + random.nextInt(1500));
                    long t = System.nanoTime();
                    s.ok(command);
                    s.await(id, 703, 5);
                    Thread.sleep(500);
                    var sounds = mon.sounds(t - 200_000_000L, System.nanoTime(), 100);
                    silent.add(sounds.isEmpty() ? 0 : Math.max(0, (mon.nanos(sounds.getLast()[1]) - t) / 1e6));
                    s.events.clear();
                }
                System.out.println(command + " -> last sound at the sink: " + Flow.stats(silent));
            }

            // the whole sentence, for comparison
            long t0 = System.nanoTime();
            long id = s.speak(longText);
            s.await(id, 702, 30);
            Thread.sleep(400);
            double full = heard(mon, t0, System.nanoTime());
            System.out.printf("%npause: the long sentence alone gives %.2f s of sound%n", full);
            var variants = new LinkedHashMap<String, String>();
            variants.put("one long sentence", longText);
            variants.put("three sentences in one message", "The first sentence is short and plain. The second sentence follows it closely. The third sentence ends this little test.");
            for (var v : variants.entrySet()) {
                long start = System.nanoTime();
                id = s.speak(v.getValue());
                s.await(id, 701, 10);
                Thread.sleep(3200);
                long t = System.nanoTime();
                var reply = s.code("PAUSE self");
                var events = drain(s, 6);
                var sounds = mon.sounds(start, System.nanoTime(), 100);
                double until = sounds.isEmpty() ? 0 : (mon.nanos(sounds.getLast()[1]) - t) / 1e9;
                long r = System.nanoTime();
                var reply2 = s.code("RESUME self");
                var after = drain(s, 6);
                System.out.printf("  %s: PAUSE at ~3.2 s -> '%s', silence %.2f s later, events %s%n      RESUME -> '%s', events %s, then %.2f s of sound%n",
                        v.getKey(), reply, until, events, reply2, after, heard(mon, r, System.nanoTime()));
                s.code("CANCEL self");
                drain(s, 1);
            }

            System.out.println("\nodd texts (does each report an end?):");
            var odd = new LinkedHashMap<String, String>();
            odd.put("empty", ""); odd.put("spaces", "   "); odd.put("dots", "..."); odd.put("a single dot line", "."); odd.put("stars", "* * *");
            odd.put("dash", "—"); odd.put("quote marks", "“”"); odd.put("emoji", "😀"); odd.put("markup", "<b>bold</b> & <i>"); odd.put("two lines", "first line\n.second line");
            odd.put("Russian, language en", "Привет, мир"); odd.put("Chinese", "你好世界"); odd.put("control chars", "a\u0001b\u00adc\u200bd");
            odd.put("2000 words", "word ".repeat(2000));
            for (var o : odd.entrySet()) {
                long sentAt = System.nanoTime();
                id = s.speak(o.getValue());
                String result = id < 0 ? "refused" : null;
                if (result == null) {
                    var events = new ArrayList<Integer>();
                    double wait = o.getKey().startsWith("2000") ? 3 : 8;
                    for (Ssip.Event e; (e = s.next(wait)) != null; ) {
                        if (e.msg() != id) continue;
                        events.add(e.type());
                        if (e.type() == 702 || e.type() == 703) break;
                    }
                    result = "events " + events + String.format(" in %.2f s", sec(sentAt, System.nanoTime()));
                    if (o.getKey().startsWith("2000")) { s.ok("STOP self"); result += " (stopped by us: " + drain(s, 2) + ")"; }
                    else if (!events.contains(702)) s.code("CANCEL self");
                }
                System.out.println("  " + o.getKey() + ": " + result);
            }
            System.out.println("language 'xx' -> " + s.code("SET self LANGUAGE xx") + "; voice 'NoSuchVoice' -> " + s.code("SET self SYNTHESIS_VOICE NoSuchVoice"));
            for (String what : new String[]{"after a bad language", "after a bad voice"}) {
                id = s.speak(what);
                System.out.println("  speaking " + what + ": end " + (s.await(id, 702, 10) != null));
            }
        }
    }
}
