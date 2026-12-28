import java.util.*;
import java.util.concurrent.atomic.*;
import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder;
import org.freedesktop.dbus.interfaces.DBusInterface;
import org.freedesktop.dbus.interfaces.Properties;
import org.freedesktop.dbus.types.Variant;

/** A silent MPRIS player that exists for a few seconds; busctl reads it back and presses its buttons. */
public class Mpris {
    static final String NAME = "org.mpris.MediaPlayer2.ruinaphase0test", PATH = "/org/mpris/MediaPlayer2", PLAYER = "org.mpris.MediaPlayer2.Player";

    @DBusInterfaceName("org.mpris.MediaPlayer2")
    public interface Root extends DBusInterface { void Raise(); void Quit(); }

    @DBusInterfaceName("org.mpris.MediaPlayer2.Player")
    public interface Player extends DBusInterface { void PlayPause(); void Next(); void Previous(); void Play(); void Pause(); void Stop(); void Seek(long offset); }

    public static class Impl implements Root, Player, Properties {
        final DBusConnection bus;
        final AtomicInteger reads = new AtomicInteger();
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        volatile String status = "Paused";

        Impl(DBusConnection bus) { this.bus = bus; }

        Map<String, Variant<?>> props(String iface) {
            var m = new LinkedHashMap<String, Variant<?>>();
            if (iface.equals(PLAYER)) {
                var meta = new LinkedHashMap<String, Variant<?>>();
                meta.put("mpris:trackid", new Variant<>(new DBusPath("/org/eu/nl/syu/ruina/track/1")));
                meta.put("mpris:length", new Variant<>(60_000_000L));
                meta.put("xesam:title", new Variant<>("Глава 2: Середина"));
                meta.put("xesam:artist", new Variant<>(new String[]{"Phase Zero Narrator"}, "as"));
                meta.put("mpris:artUrl", new Variant<>("file://" + System.getProperty("user.dir") + "/media/cover.jpg"));
                m.put("PlaybackStatus", new Variant<>(status));
                m.put("Metadata", new Variant<>(meta, "a{sv}"));
                m.put("Position", new Variant<>(20_000_000L));
                for (String d : new String[]{"Rate", "MinimumRate", "MaximumRate", "Volume"}) m.put(d, new Variant<>(1.0));
                for (String b : new String[]{"CanGoNext", "CanGoPrevious", "CanPlay", "CanPause", "CanSeek", "CanControl"}) m.put(b, new Variant<>(true));
            } else {
                m.put("Identity", new Variant<>("Ruina phase 0 test"));
                for (String b : new String[]{"CanQuit", "CanRaise", "HasTrackList"}) m.put(b, new Variant<>(false));
                m.put("SupportedUriSchemes", new Variant<>(new String[0], "as"));
                m.put("SupportedMimeTypes", new Variant<>(new String[0], "as"));
            }
            return m;
        }

        @SuppressWarnings("unchecked")
        @Override public <A> A Get(String iface, String name) { reads.incrementAndGet(); return (A) props(iface).get(name); }
        @Override public <A> void Set(String iface, String name, A value) {}
        @Override public Map<String, Variant<?>> GetAll(String iface) { reads.incrementAndGet(); return props(iface); }

        void changed(String newStatus) {
            status = newStatus;
            try {
                bus.sendMessage(new Properties.PropertiesChanged(PATH, PLAYER, Map.of("PlaybackStatus", new Variant<>(status)), List.of()));
            } catch (Exception e) { throw new RuntimeException(e); }
        }

        @Override public void PlayPause() { calls.add("PlayPause"); changed(status.equals("Playing") ? "Paused" : "Playing"); }
        @Override public void Next() { calls.add("Next"); }
        @Override public void Previous() { calls.add("Previous"); }
        @Override public void Play() { calls.add("Play"); changed("Playing"); }
        @Override public void Pause() { calls.add("Pause"); changed("Paused"); }
        @Override public void Stop() { calls.add("Stop"); changed("Stopped"); }
        @Override public void Seek(long offset) { calls.add("Seek " + offset); }
        @Override public void Raise() {}
        @Override public void Quit() {}
        @Override public String getObjectPath() { return PATH; }
    }

    static void sh(String... c) throws Exception {
        var p = new ProcessBuilder(c).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes()).strip();
        p.waitFor();
        System.out.println("$ " + String.join(" ", c).replace(NAME, "$NAME") + "\n  " + (out.length() > 500 ? out.substring(0, 500) + " …" : out).replace("\n", "\n  "));
    }

    public static void main(String[] args) throws Exception {
        long t0 = System.nanoTime();
        try (DBusConnection bus = DBusConnectionBuilder.forSessionBus().build()) {
            var player = new Impl(bus);
            bus.exportObject(PATH, player);
            bus.requestBusName(NAME);
            System.out.printf("registered %s after %.0f ms%n", NAME, (System.nanoTime() - t0) / 1e6);
            Thread.sleep(1500);
            System.out.println("property reads by others on this desktop before we asked anything: " + player.reads.get());
            sh("bash", "-c", "busctl --user list --no-pager | grep -c " + NAME);
            sh("busctl", "--user", "get-property", NAME, PATH, "org.mpris.MediaPlayer2", "Identity");
            sh("busctl", "--user", "get-property", NAME, PATH, PLAYER, "PlaybackStatus");
            sh("busctl", "--user", "get-property", NAME, PATH, PLAYER, "Metadata");
            sh("busctl", "--user", "call", NAME, PATH, PLAYER, "PlayPause");
            sh("busctl", "--user", "get-property", NAME, PATH, PLAYER, "PlaybackStatus");
            sh("busctl", "--user", "call", NAME, PATH, PLAYER, "Next");
            sh("busctl", "--user", "call", NAME, PATH, PLAYER, "Seek", "x", "5000000");
            System.out.println("methods received: " + player.calls);
            bus.releaseBusName(NAME);
            sh("bash", "-c", "busctl --user list --no-pager | grep -c " + NAME + "; true");
        }
        try {
            DBusConnectionBuilder.forAddress("unix:path=/nonexistent").build();
        } catch (Exception e) {
            System.out.println("without a bus: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        System.exit(0);
    }
}
