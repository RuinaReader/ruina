import java.io.*;
import java.util.*;

/** Records what arrives at the null sink, each sample placed on the clock of System.nanoTime(). */
public final class Monitor implements AutoCloseable {
    public static final int RATE = 48000;
    private final Process p;
    private short[] data = new short[RATE * 60];
    private int size;
    // one entry per chunk read: how many samples there were after it, and when it arrived
    private final List<long[]> marks = new ArrayList<>();

    public Monitor() throws Exception {
        p = new ProcessBuilder("parec", "--raw", "--format=s16le", "--rate=" + RATE, "--channels=1",
                "--latency-msec=10", "--process-time-msec=5", "-d", "phase0_null.monitor").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var t = new Thread(() -> {
            byte[] b = new byte[4096];
            int odd = -1;
            try (var in = p.getInputStream()) {
                for (int n; (n = in.read(b)) > 0; ) {
                    long now = System.nanoTime();
                    synchronized (this) {
                        for (int i = 0; i < n; i++) {
                            if (odd < 0) { odd = b[i] & 0xff; continue; }
                            if (size == data.length) data = Arrays.copyOf(data, size * 2);
                            data[size++] = (short) (odd | (b[i] << 8));
                            odd = -1;
                        }
                        marks.add(new long[]{size, now});
                    }
                }
            } catch (IOException ignored) {}
        });
        t.setDaemon(true);
        t.start();
        Thread.sleep(500);
    }

    public synchronized long nanos(int index) {
        int lo = 0, hi = marks.size() - 1;
        while (lo < hi) { int mid = (lo + hi) / 2; if (marks.get(mid)[0] <= index) lo = mid + 1; else hi = mid; }
        return marks.get(lo)[1] - (marks.get(lo)[0] - index) * 1_000_000_000L / RATE;
    }

    public synchronized int index(long nanos) {
        if (marks.isEmpty()) return 0;
        int lo = 0, hi = marks.size() - 1;
        while (lo < hi) { int mid = (lo + hi) / 2; if (marks.get(mid)[1] < nanos) lo = mid + 1; else hi = mid; }
        return (int) Math.max(0, Math.min(size, marks.get(lo)[0] - (marks.get(lo)[1] - nanos) * RATE / 1_000_000_000L));
    }
    public synchronized short[] copy(int from, int to) { return Arrays.copyOfRange(data, from, Math.max(from, Math.min(to, size))); }
    public synchronized int size() { return size; }

    static final int LOUD = 100;   // of 32768: speech is thousands, the null sink's silence is 0

    /** Stretches of sound between the two times, joined over pauses shorter than joinMillis. {start, end} as sample indexes. */
    public List<int[]> sounds(long from, long to, int joinMillis) {
        int a = index(from), b = index(to);
        short[] s = copy(a, b);
        List<int[]> r = new ArrayList<>();
        for (int i = 0; i < s.length; i++) {
            if (Math.abs(s[i]) < LOUD) continue;
            if (!r.isEmpty() && a + i - r.getLast()[1] < joinMillis * RATE / 1000) r.getLast()[1] = a + i + 1;
            else r.add(new int[]{a + i, a + i + 1});
        }
        return r;
    }

    public void writeWav(String path, int from, int to) throws IOException {
        short[] s = copy(from, to);
        var bb = java.nio.ByteBuffer.allocate(44 + s.length * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes()).putInt(36 + s.length * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(s.length * 2);
        for (short v : s) bb.putShort(v);
        java.nio.file.Files.write(java.nio.file.Path.of(path), bb.array());
    }

    @Override public void close() { p.destroy(); }
}
