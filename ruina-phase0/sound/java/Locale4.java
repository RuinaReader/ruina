import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.*;
import static java.lang.foreign.ValueLayout.*;

/** Question 4: does the JVM take over the system locale, does the fix cure it, does it stay cured. */
public class Locale4 {
    static final int LC_CTYPE = 0, LC_NUMERIC = 1, LC_MESSAGES = 5;

    static String state() {
        try {
            var h = Linker.nativeLinker().downcallHandle(Linker.nativeLinker().defaultLookup().find("localeconv").orElseThrow(), FunctionDescriptor.of(ADDRESS));
            MemorySegment point = ((MemorySegment) h.invokeExact()).reinterpret(96).get(ADDRESS, 0);
            return "LC_NUMERIC=" + Mpv.setlocale(LC_NUMERIC, null) + " decimal '" + point.reinterpret(8).getString(0) + "' LC_CTYPE=" + Mpv.setlocale(LC_CTYPE, null);
        } catch (Throwable t) { throw new RuntimeException(t); }
    }

    static String tryCreate() {
        Mpv m = Mpv.createRaw();
        if (m == null) return "mpv_create -> NULL";
        m.close();
        return "mpv_create ok";
    }

    public static void main(String[] args) throws Exception {
        boolean nofix = Boolean.getBoolean("nofix");
        System.out.println("  at start of main: " + state() + " | java user.language=" + System.getProperty("user.language") + " String.format(1.5)=" + String.format("%.1f", 1.5));
        Mpv.load();
        if (args.length == 0) {
            System.out.println("  " + (nofix ? "without fix: " : "with setlocale(LC_NUMERIC,\"C\"): ") + tryCreate() + " | after: " + state() + " String.format(1.5)=" + String.format("%.1f", 1.5));
            return;
        }
        // "stays cured": set once, then do the things a desktop app does
        Mpv.setlocale(LC_NUMERIC, "C");
        System.setProperty("nofix", "true");
        System.out.println("  set once: " + state());
        switch (args[0]) {
            case "jvm" -> {
                var threads = new java.util.ArrayList<Thread>();
                for (int i = 0; i < 50; i++) { var t = new Thread(() -> String.format("%.2f %tc", Math.random(), new java.util.Date())); t.start(); threads.add(t); }
                for (var t : threads) t.join();
                java.text.NumberFormat.getInstance().format(1234.5);
                java.text.Collator.getInstance().compare("а", "б");
                java.net.InetAddress.getByName("localhost");
                new ProcessBuilder("true").start().waitFor();
                System.out.println("  after threads, formatting, processes: " + state() + " | " + tryCreate());
                System.setProperty("java.awt.headless", "true");
                var img = new java.awt.image.BufferedImage(200, 50, java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g = img.createGraphics(); g.drawString("text", 5, 20); g.dispose();
                System.out.println("  after headless AWT and fonts: " + state() + " | " + tryCreate());
            }
            case "awt" -> {
                java.awt.Toolkit t = java.awt.Toolkit.getDefaultToolkit();
                System.out.println("  after AWT toolkit " + t.getClass().getSimpleName() + " (no window) screen " + t.getScreenSize().width + ": " + state() + " | " + tryCreate());
                java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
                System.out.println("  after fonts: " + state() + " | " + tryCreate());
                javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName());
                new javax.swing.JLabel("x").getPreferredSize();
                System.out.println("  after system look and feel " + javax.swing.UIManager.getLookAndFeel().getName() + ": " + state() + " | " + tryCreate());
                new javax.swing.JFileChooser();
                if (args.length > 1) {
                    javax.swing.UIManager.setLookAndFeel("com.sun.java.swing.plaf.gtk.GTKLookAndFeel");
                    new javax.swing.JButton("x").getPreferredSize();
                    System.out.println("  after GTK look and feel alone: " + state() + " | " + tryCreate());
                    Mpv.setlocale(LC_NUMERIC, "C");
                    var d = new java.awt.FileDialog((java.awt.Frame) null); d.addNotify(); d.dispose();
                    System.out.println("  fix set again, then a java.awt.FileDialog peer (not shown): " + state() + " | " + tryCreate());
                }
                System.out.println("  after creating a JFileChooser (not shown): " + state() + " | " + tryCreate());
            }
            case "gtk" -> {
                var lib = SymbolLookup.libraryLookup("libgtk-3.so.0", Arena.global());
                MethodHandle init = Linker.nativeLinker().downcallHandle(lib.find("gtk_init_check").orElseThrow(), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
                try {
                    if (args.length > 1) {
                        var disable = Linker.nativeLinker().downcallHandle(lib.find("gtk_disable_setlocale").orElseThrow(), FunctionDescriptor.ofVoid());
                        disable.invokeExact();
                        System.out.println("  gtk_disable_setlocale() first");
                    }
                    int ok = (int) init.invokeExact(MemorySegment.NULL, MemorySegment.NULL);
                    System.out.println("  after gtk_init_check=" + ok + ": " + state() + " | " + tryCreate());
                } catch (Throwable x) { throw new RuntimeException(x); }
            }
            case "live" -> {
                // the locale changes back while a player exists
                try (Mpv m = Mpv.open("ao", "null")) {
                    m.load(System.getenv("HERE") + "/media/book.m4b", true);
                    Mpv.setlocale(LC_NUMERIC, "");
                    System.out.println("  player open, then setlocale(LC_NUMERIC,\"\"): " + state());
                    System.out.println("    set speed 1.5 -> " + m.set("speed", "1.5") + " reads " + m.get("speed") + " (as double " + m.getDouble("speed") + ")");
                    System.out.println("    seek 44.5 -> " + m.command("seek", "44.5", "absolute+exact"));
                    m.await(5, Mpv.EV_PLAYBACK_RESTART);
                    System.out.println("    time-pos string " + m.get("time-pos") + " chapter " + m.get("chapter") + " duration " + m.get("duration"));
                    System.out.println("    as numbers instead of text: speed " + m.setDouble("speed", 1.5) + " -> " + m.getDouble("speed")
                            + ", time-pos " + m.setDouble("time-pos", 44.5));
                    m.await(5, Mpv.EV_PLAYBACK_RESTART);
                    System.out.println("    then time-pos " + m.getDouble("time-pos"));
                    System.out.println("    a second player now: " + tryCreate());
                }
            }
        }
    }
}
