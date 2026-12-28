import java.util.*;

/** Question 6: the gap between sentences, "after the end event" against "one queued ahead"; do all report their end. */
public class Flow {
    static final class Sentence { long id, sent, begin = -1, end = -1; int endType; }

    static double ms(long nanos) { return nanos / 1e6; }

    static String stats(List<Double> v) {
        if (v.isEmpty()) return "-";
        var s = v.stream().sorted().toList();
        return String.format("median %.0f, mean %.0f, p95 %.0f, max %.0f, min %.0f ms (n=%d)", s.get(s.size() / 2),
                v.stream().mapToDouble(d -> d).average().orElse(0), s.get((int) (s.size() * 0.95)), s.getLast(), s.getFirst(), s.size());
    }

    static List<Sentence> run(Ssip s, List<String> texts, boolean ahead) {
        List<Sentence> all = new ArrayList<>();
        Map<Long, Sentence> byId = new HashMap<>();
        int next = 0, done = 0, finished = 0;
        java.util.function.IntConsumer send = i -> {
            var x = new Sentence();
            x.sent = System.nanoTime();
            x.id = s.speak(texts.get(i));
            all.add(x);
            byId.put(x.id, x);
        };
        send.accept(next++);
        while (finished < texts.size()) {
            var e = s.next(15);
            if (e == null) { System.out.println("  TIMEOUT: no event for 15 s after " + finished + " finished"); break; }
            var x = byId.get(e.msg());
            if (x == null) continue;
            if (e.type() == 701) {
                x.begin = e.nanos();
                if (ahead && next < texts.size() && next == all.indexOf(x) + 1) send.accept(next++);
            } else if (e.type() == 702 || e.type() == 703) {
                x.end = e.nanos();
                x.endType = e.type();
                finished++;
                if (next < texts.size() && next == finished) send.accept(next++);   // nothing queued: send now
            }
        }
        return all;
    }

    static void report(Monitor mon, List<Sentence> r, long t0, int expected, boolean show) throws Exception {
        Thread.sleep(400);
        List<Double> eventGap = new ArrayList<>(), audioGap = new ArrayList<>(), beginLead = new ArrayList<>(), endTail = new ArrayList<>(), startLatency = new ArrayList<>();
        int ends = 0, cancels = 0, begins = 0;
        for (var x : r) { if (x.begin > 0) begins++; if (x.endType == 702) ends++; if (x.endType == 703) cancels++; }
        for (int i = 0; i < r.size(); i++) {
            var a = r.get(i);
            if (a.begin < 0 || a.end < 0) continue;
            // the sound belonging to this sentence
            long from = i == 0 ? t0 : (r.get(i - 1).begin + r.get(i - 1).end) / 2, to = i + 1 < r.size() ? (r.get(i + 1).begin + r.get(i + 1).end) / 2 : a.end + 400_000_000L;
            var own = mon.sounds((a.begin + a.end) / 2, a.end + 150_000_000L, 2000);
            if (!own.isEmpty()) endTail.add(ms(a.end - mon.nanos(own.getLast()[1])));
            if (i + 1 < r.size() && r.get(i + 1).begin > 0) {
                var b = r.get(i + 1);
                eventGap.add(ms(b.begin - a.end));
                // longest silence between the middles of the two sentences
                var sounds = mon.sounds((a.begin + a.end) / 2, (b.begin + b.end) / 2, 30);
                int longest = 0;
                for (int k = 1; k < sounds.size(); k++) longest = Math.max(longest, sounds.get(k)[0] - sounds.get(k - 1)[1]);
                if (longest > 0) audioGap.add(longest * 1000.0 / Monitor.RATE);
            }
        }
        System.out.printf("  sentences %d of %d, BEGIN %d, END %d, CANCEL %d, total %.1f s%n", r.size(), expected, begins, ends, cancels,
                (r.getLast().end - t0) / 1e9);
        System.out.println("  event END(n) -> BEGIN(n+1): " + stats(eventGap));
        System.out.println("  SILENCE at the sink between sentences: " + stats(audioGap));
        System.out.println("  end event after the last sound: " + stats(endTail));
    }

    public static void main(String[] args) throws Exception {
        boolean many = args.length > 0;
        try (var s = new Ssip(System.getenv("SOCK"), "flow"); var mon = new Monitor()) {
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            List<String> texts = new ArrayList<>();
            if (many) {
                s.ok("SET self RATE 40");
                for (int i = 1; i <= 200; i++) texts.add("This is sentence number " + i);
            } else {
                texts.addAll(List.of("The first sentence is short and plain.", "The second sentence follows it closely.", "The third sentence ends this little test."));
            }
            for (boolean ahead : new boolean[]{false, true}) {
                System.out.println((ahead ? "one sentence queued ahead" : "next one sent only after the end event") + " (priority message, rate " + (many ? 40 : 0) + "):");
                // several rounds of three, for a fair number of gaps
                for (int round = 0; round < (many ? 1 : 1); round++) {
                    List<String> t = new ArrayList<>();
                    for (int k = 0; k < (many ? 1 : 5); k++) t.addAll(texts);
                    long t0 = System.nanoTime();
                    var r = run(s, many ? texts : t.subList(0, 3), ahead);
                    report(mon, r, t0, many ? 200 : 3, !many);
                    if (!many) {
                        System.out.println("  15 sentences in a row:");
                        t0 = System.nanoTime();
                        report(mon, run(s, t, ahead), t0, 15, false);
                        if (ahead) mon.writeWav(System.getenv("HERE") + "/out/three-queued.wav", mon.index(t0), mon.index(System.nanoTime()));
                    }
                    Thread.sleep(500);
                }
            }
            if (!many) {
                // what the default priority does with a queue
                s.ok("SET self PRIORITY text");
                long a = s.speak(texts.get(0)), b = s.speak(texts.get(1));
                var got = new ArrayList<String>();
                for (Ssip.Event e; (e = s.next(5)) != null; ) got.add((e.msg() == a ? "A" : "B") + " " + e.type());
                System.out.println("priority text, two messages queued at once: " + got + "   (701 begin, 702 end, 703 canceled)");
            }
        }
    }
}
