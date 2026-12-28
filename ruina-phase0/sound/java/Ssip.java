import java.io.*;
import java.net.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

/** Throwaway SSIP client: replies and events read by one thread. */
public final class Ssip implements AutoCloseable {
    /** type: 701 begin, 702 end, 703 canceled, 704 paused, 705 resumed, 700 index mark. */
    public record Event(int type, long msg, long nanos, String mark) {}

    static final long START = System.nanoTime();
    private final SocketChannel channel;
    private final OutputStream out;
    private final BlockingQueue<List<String>> replies = new LinkedBlockingQueue<>();
    public final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
    public volatile boolean closed;

    public Ssip(String socket, String name) throws IOException {
        channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        channel.connect(UnixDomainSocketAddress.of(Path.of(socket)));
        out = Channels.newOutputStream(channel);
        var in = new BufferedReader(new InputStreamReader(Channels.newInputStream(channel), StandardCharsets.UTF_8));
        var reader = new Thread(() -> {
            try {
                List<String> block = new ArrayList<>();
                for (String line; (line = in.readLine()) != null; ) {
                    if (Boolean.getBoolean("trace")) System.out.printf("      < %8.0f %s%n", (System.nanoTime() - START) / 1e6, line);
                    block.add(line);
                    if (line.length() >= 4 && line.charAt(3) == ' ') {
                        long now = System.nanoTime();
                        if (line.startsWith("7")) {
                            int type = Integer.parseInt(line.substring(0, 3));
                            events.add(new Event(type, Long.parseLong(block.get(0).substring(4)), now, type == 700 ? block.get(2).substring(4) : null));
                        } else replies.add(block);
                        block = new ArrayList<>();
                    }
                }
            } catch (IOException ignored) {}
            closed = true;
            replies.add(List.of("999 CONNECTION CLOSED"));
            events.add(new Event(999, -1, System.nanoTime(), null));
        });
        reader.setDaemon(true);
        reader.start();
        ok("SET self CLIENT_NAME phase0:" + name + ":main");
        ok("SET self NOTIFICATION ALL on");
    }

    private synchronized void write(String s) throws IOException {
        if (Boolean.getBoolean("trace")) System.out.printf("      > %8.0f %s%n", (System.nanoTime() - START) / 1e6, s.strip());
        out.write(s.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** The whole reply; the last line starts with the code. */
    public synchronized List<String> send(String command) {
        try {
            write(command + "\r\n");
            List<String> r = replies.poll(20, TimeUnit.SECONDS);
            if (r == null) throw new IllegalStateException("no reply to " + command);
            return r;
        } catch (IOException | InterruptedException e) { throw new IllegalStateException(e); }
    }

    public String code(String command) {
        var r = send(command);
        return r.get(r.size() - 1);
    }

    public void ok(String command) {
        String c = code(command);
        if (!c.startsWith("2")) throw new IllegalStateException(command + " -> " + c);
    }

    /** Data lines of a LIST or GET reply. */
    public List<String> list(String command) {
        var r = send(command);
        return r.subList(0, r.size() - 1).stream().map(l -> l.substring(4)).toList();
    }

    /** Queues a text; returns the message id, or -1. */
    public synchronized long speak(String text) {
        String c = code("SPEAK");
        if (!c.startsWith("230")) throw new IllegalStateException("SPEAK -> " + c);
        StringBuilder data = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (line.startsWith(".")) data.append('.');
            data.append(line).append("\r\n");
        }
        var r = send(data + ".");
        String last = r.get(r.size() - 1);
        return last.startsWith("225") ? Long.parseLong(r.get(0).substring(4)) : -1;
    }

    public Event next(double seconds) {
        try { return events.poll((long) (seconds * 1000), TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { throw new IllegalStateException(e); }
    }

    /** Next event of this type for this message; other events are dropped. */
    public Event await(long msg, int type, double seconds) {
        long end = System.nanoTime() + (long) (seconds * 1e9);
        while (System.nanoTime() < end) {
            Event e = next(Math.max(0.001, (end - System.nanoTime()) / 1e9));
            if (e != null && e.type() == type && e.msg() == msg) return e;
        }
        return null;
    }

    @Override public void close() throws IOException { channel.close(); }
}
