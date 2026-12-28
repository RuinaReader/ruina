import java.util.*;
public class PulseStop {
    public static void main(String[] args) throws Exception {
        try (var s = new Ssip(System.getenv("SOCK"), "pulsestop"); var mon = new Monitor()) {
            s.ok("SET self LANGUAGE en");
            List<Double> silent = new ArrayList<>();
            var random = new Random(3);
            int reported = 0;
            for (int i = 0; i < 20; i++) {
                long id = s.speak("this is one long sentence without any full stop that keeps going on and on so that there is plenty of time to stop it");
                s.await(id, 701, 10);
                Thread.sleep(700 + random.nextInt(1500));
                long t = System.nanoTime();
                s.ok("STOP self");
                if (s.await(id, 703, 5) != null) reported++;
                Thread.sleep(600);
                var x = mon.sounds(t - 200_000_000L, System.nanoTime(), 100);
                silent.add(x.isEmpty() ? 0 : Math.max(0, (mon.nanos(x.getLast()[1]) - t) / 1e6));
                s.events.clear();
            }
            System.out.println("STOP -> last sound at the sink: " + Flow.stats(silent) + "; CANCELED reported " + reported + " of 20");
        }
    }
}
