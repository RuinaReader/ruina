import java.util.*;

/** Question 8: what SSIP rate -100..100 really does, by measured duration; volume; voice lists. */
public class Rates {
    public static void main(String[] args) throws Exception {
        String text = "The old library stood at the end of a narrow street where few people ever walked. "
                + "Its windows were tall and dusty and the door made a long sound whenever somebody opened it. "
                + "Inside, thousands of books waited quietly for a reader who had enough time to sit down with them.";
        try (var s = new Ssip(System.getenv("SOCK"), "rates"); var mon = new Monitor()) {
            s.ok("SET self LANGUAGE en");
            s.ok("SET self PRIORITY message");
            System.out.println("rate  seconds  speed-up against rate 0");
            var d = new LinkedHashMap<Integer, Double>();
            for (int rate : new int[]{0, -100, -75, -50, -25, -10, 10, 25, 40, 50, 60, 75, 90, 100}) {
                s.ok("SET self RATE " + rate);
                long id = s.speak(text);
                var b = s.await(id, 701, 10);
                var e = s.await(id, 702, 90);
                Thread.sleep(300);
                var sounds = mon.sounds(b.nanos() - 100_000_000L, System.nanoTime(), 3000);
                d.put(rate, (sounds.getLast()[1] - sounds.getFirst()[0]) / 48000.0);
                System.out.printf("%4d  %6.2f   %.3f%n", rate, d.get(rate), d.get(0) / d.get(rate));
            }
            System.out.println("SET RATE 150 -> " + s.code("SET self RATE 150"));
            s.ok("SET self RATE 0");
            System.out.println("\nvolume  loudest sample");
            for (int v : new int[]{100, 50, 0, -50, -90, -100}) {
                s.ok("SET self VOLUME " + v);
                long t0 = System.nanoTime();
                long id = s.speak("The first sentence is short and plain.");
                s.await(id, 702, 20);
                Thread.sleep(300);
                int max = 0;
                for (short x : mon.copy(mon.index(t0), mon.size())) max = Math.max(max, Math.abs(x));
                System.out.println(v + "  " + max);
            }
            s.ok("SET self VOLUME 100");
            long t0 = System.nanoTime();
            var all = s.send("LIST SYNTHESIS_VOICES");
            double allMs = (System.nanoTime() - t0) / 1e6;
            t0 = System.nanoTime();
            var de = s.send("LIST SYNTHESIS_VOICES de");
            System.out.printf("%nall voices: %d lines in %.0f ms; 'LIST SYNTHESIS_VOICES de': %d lines in %.0f ms%n", all.size() - 1, allMs, de.size() - 1, (System.nanoTime() - t0) / 1e6);
            System.out.println("with variant 'none' (one per language or accent): " + all.stream().filter(l -> l.endsWith("\tnone")).count());
            for (String lang : new String[]{"en", "ru", "de", "xx"}) {
                s.code("SET self LANGUAGE " + lang);
                System.out.println("LANGUAGE " + lang + " -> voice " + s.send("GET VOICE_TYPE").get(0));
            }
        }
    }
}
