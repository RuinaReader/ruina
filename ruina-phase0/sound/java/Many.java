import java.util.*;

/** Question 6: 200 sentences, or 50 stopped ones: how long between them, and does each report how it ended. */
public class Many {
    static final class S { long id, begin = -1, end = -1; int endType; }

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        int n = Integer.parseInt(args[1]);
        try (var s = new Ssip(System.getenv("SOCK"), "many"); var mon = mode.startsWith("ahead") || mode.equals("after") ? new Monitor() : null) {
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            s.ok("SET self RATE 40");
            if (System.getenv("MUTE") != null) s.ok("SET self VOLUME -100");
            if (mode.equals("stop")) stopTest(s, n);
            else flow(s, mon, n, mode.equals("ahead"));
        }
    }

    static void flow(Ssip s, Monitor mon, int n, boolean ahead) throws Exception {
        Map<Long, S> byId = new LinkedHashMap<>();
        List<S> all = new ArrayList<>();
        java.util.function.Consumer<String> send = text -> { var x = new S(); x.id = s.speak(text); all.add(x); byId.put(x.id, x); };
        int finished = 0, timeouts = 0, sent = 0, extra = 0;
        long t0 = System.nanoTime();
        send.accept("This is sentence number " + ++sent);
        while (finished < n) {
            var e = s.next(10);
            if (e == null) {   // watchdog: the end never came
                timeouts++;
                s.ok("CANCEL self");
                Thread.sleep(200);
                s.events.clear();
                finished = sent;
                if (sent < n) send.accept("This is sentence number " + ++sent);
                continue;
            }
            var x = byId.get(e.msg());
            if (x == null) { extra++; continue; }
            if (e.type() == 701) {
                x.begin = e.nanos();
                if (ahead && sent < n && x == all.getLast()) send.accept("This is sentence number " + ++sent);
            } else if (e.type() == 702 || e.type() == 703) {
                if (x.end >= 0) extra++;
                x.end = e.nanos();
                x.endType = e.type();
                finished++;
                if (sent < n && sent == finished) send.accept("This is sentence number " + ++sent);
            }
        }
        Thread.sleep(500);
        List<Double> eventGap = new ArrayList<>(), silence = new ArrayList<>();
        for (int i = 0; i + 1 < all.size(); i++) {
            S a = all.get(i), b = all.get(i + 1);
            if (a.endType != 702 || b.endType != 702) continue;
            eventGap.add((b.begin - a.end) / 1e6);
            if (mon == null) continue;
            var sounds = mon.sounds((a.begin + a.end) / 2, (b.begin + b.end) / 2, 30);
            double longest = 0;
            for (int k = 1; k < sounds.size(); k++) longest = Math.max(longest, (sounds.get(k)[0] - sounds.get(k - 1)[1]) * 1000.0 / Monitor.RATE);
            if (longest > 0) silence.add(longest);
        }
        System.out.printf("  %s: sent %d, BEGIN %d, END %d, CANCELED %d, no report %d, duplicate/unknown events %d, watchdog fired %d times, total %.1f s%n",
                ahead ? "one queued ahead " : "after the end    ", all.size(), all.stream().filter(x -> x.begin >= 0).count(),
                all.stream().filter(x -> x.endType == 702).count(), all.stream().filter(x -> x.endType == 703).count(),
                all.stream().filter(x -> x.endType == 0).count(), extra, timeouts, (System.nanoTime() - t0) / 1e9);
        System.out.println("     event END(n) -> BEGIN(n+1): " + Flow.stats(eventGap));
        if (mon != null) System.out.println("     silence between sentences:  " + Flow.stats(silence));
    }

    static void stopTest(Ssip s, int n) throws Exception {
        var random = new Random(7);
        int canceled = 0, ended = 0, none = 0, beforeBegin = 0, queuedCanceled = 0, queuedNone = 0;
        List<Double> reply = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            long id = s.speak("This sentence is going to be stopped somewhere along the way, number " + i);
            boolean withQueued = i % 5 == 4;
            long queued = withQueued ? s.speak("The one waiting behind it") : -1;
            int wait = i % 5 == 0 ? 0 : random.nextInt(1200);   // 0: before it has even begun
            var began = false;
            long until = System.nanoTime() + wait * 1_000_000L;
            while (System.nanoTime() < until) {
                var e = s.next(Math.max(0.001, (until - System.nanoTime()) / 1e9));
                if (e != null && e.msg() == id && e.type() == 701) began = true;
            }
            if (!began) beforeBegin++;
            long t = System.nanoTime();
            s.ok(withQueued ? "CANCEL self" : "STOP self");
            Integer mine = null, other = null;
            while ((mine == null || withQueued && other == null)) {
                var e = s.next(3);
                if (e == null) break;
                if (e.type() == 702 || e.type() == 703) {
                    if (e.msg() == id) { mine = e.type(); reply.add((e.nanos() - t) / 1e6); }
                    if (e.msg() == queued) other = e.type();
                }
            }
            if (mine == null) none++; else if (mine == 703) canceled++; else ended++;
            if (withQueued) { if (other != null && other == 703) queuedCanceled++; else queuedNone++; }
        }
        System.out.printf("  %d sentences stopped (%d of them before BEGIN arrived): CANCELED %d, END %d, no report %d; queued ones cancelled with them: %d, without any report: %d%n",
                n, beforeBegin, canceled, ended, none, queuedCanceled, queuedNone);
        System.out.println("  STOP/CANCEL -> CANCELED event: " + Flow.stats(reply));
    }
}
