import java.util.*;

/** First contact: prove where the sound goes, then list what there is. */
public class Hello {
    static String sh(String... c) throws Exception {
        var p = new ProcessBuilder(c).redirectErrorStream(true).start();
        return new String(p.getInputStream().readAllBytes()).strip();
    }

    public static void main(String[] args) throws Exception {
        try (var s = new Ssip(System.getenv("SOCK"), "hello"); var mon = new Monitor()) {
            System.out.println("sinks:\n  " + sh("pactl", "list", "short", "sinks"));
            System.out.println("/dev/snd exists: " + new java.io.File("/dev/snd").exists());
            long t0 = System.nanoTime();
            long id = s.speak("This is the first test sentence.");
            s.await(id, 701, 10);
            Thread.sleep(300);
            System.out.println("while speaking, sink inputs (id sink ...):\n  " + sh("pactl", "list", "short", "sink-inputs"));
            var names = sh("pactl", "list", "sink-inputs").lines().filter(l -> l.contains("application.name") || l.strip().startsWith("Sink:") || l.contains("process.binary")).toList();
            names.forEach(l -> System.out.println("  " + l.strip()));
            var end = s.await(id, 702, 20);
            Thread.sleep(300);
            var sounds = mon.sounds(t0, System.nanoTime(), 2000);
            System.out.println("end event: " + (end != null) + "; heard by the null sink: " + sounds.stream().map(x -> String.format("%.2f s", (x[1] - x[0]) / 48000.0)).toList());
            System.out.println("\noutput modules: " + s.list("LIST OUTPUT_MODULES"));
            System.out.println("current module: " + s.list("GET OUTPUT_MODULE"));
            System.out.println("voice types: " + s.list("LIST VOICES"));
            var voices = s.list("LIST SYNTHESIS_VOICES");
            var langs = new TreeSet<String>();
            for (var v : voices) langs.add(v.split("\t")[1]);
            System.out.println(voices.size() + " synthesis voices, " + langs.size() + " languages: " + String.join(" ", langs));
            System.out.println("first lines (name<TAB>language<TAB>variant):");
            voices.stream().limit(8).forEach(v -> System.out.println("  " + v.replace("\t", " | ")));
            voices.stream().filter(v -> v.matches("(?i).*\\t(ru|de|en-US|en-GB)\\t.*")).limit(8).forEach(v -> System.out.println("  " + v.replace("\t", " | ")));
            for (String g : new String[]{"GET RATE", "GET VOLUME", "GET VOICE_TYPE"}) System.out.println(g + " -> " + s.send(g));
        }
    }
}
