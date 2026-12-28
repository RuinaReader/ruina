import java.io.*;
import java.nio.*;
import java.nio.file.*;

/** Mono samples of a 16 bit PCM WAV, and the analysis the tests need. */
public record Wav(int rate, float[] s) {
    public static Wav read(String path) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(Path.of(path))).order(ByteOrder.LITTLE_ENDIAN);
        int pos = 12, rate = 0, ch = 0, bits = 0;
        while (pos + 8 <= b.limit()) {
            int id = b.getInt(pos), len = b.getInt(pos + 4);
            if (id == 0x20746d66) { ch = b.getShort(pos + 10); rate = b.getInt(pos + 12); bits = b.getShort(pos + 22); }
            if (id == 0x61746164) {
                if (bits != 16) throw new IOException("bits " + bits);
                if (len <= 0 || pos + 8 + len > b.limit()) len = b.limit() - pos - 8;
                float[] s = new float[len / 2 / ch];
                for (int i = 0; i < s.length; i++) s[i] = b.getShort(pos + 8 + i * 2 * ch) / 32768f;
                return new Wav(rate, s);
            }
            pos += 8 + len + (len & 1);
        }
        throw new IOException("no data in " + path);
    }

    public double seconds() { return (double) s.length / rate; }

    /** Main frequency from positive zero crossings, in blocks of one second; median. */
    public double frequency() {
        var f = new java.util.ArrayList<Double>();
        for (int start = rate / 2; start + rate <= s.length - rate / 2; start += rate) {
            double first = -1, last = -1; int n = 0;
            for (int i = start + 1; i < start + rate; i++)
                if (s[i - 1] < 0 && s[i] >= 0) {
                    double t = i - 1 + s[i - 1] / (double) (s[i - 1] - s[i]);
                    if (first < 0) first = t; else n++;
                    last = t;
                }
            if (n > 0) f.add(n / ((last - first) / rate));
        }
        java.util.Collections.sort(f);
        return f.isEmpty() ? 0 : f.get(f.size() / 2);
    }

    /** Where the block s[from, from+len) lies in ref, searched around 'expected' (+- range samples). */
    public static long[] find(float[] ref, float[] s, int from, int len, long expected, long range) {
        double best = -2; long at = -1;
        double ns = 0;
        for (int i = 0; i < len; i++) ns += s[from + i] * s[from + i];
        long lo = Math.max(0, expected - range), hi = Math.min(ref.length - len, expected + range);
        for (long o = lo; o <= hi; o++) {
            double dot = 0; int oi = (int) o;
            // cheap first pass on 256 samples, full correlation only for candidates
            for (int i = 0; i < 256; i++) dot += s[from + i] * ref[oi + i];
            double nr = 0;
            for (int i = 0; i < 256; i++) nr += ref[oi + i] * ref[oi + i];
            double ns256 = 0;
            for (int i = 0; i < 256; i++) ns256 += s[from + i] * s[from + i];
            if (dot / Math.sqrt(nr * ns256 + 1e-12) < 0.4) continue;
            dot = 0; nr = 0;
            for (int i = 0; i < len; i++) { dot += s[from + i] * ref[oi + i]; nr += ref[oi + i] * ref[oi + i]; }
            double c = dot / Math.sqrt(nr * ns + 1e-12);
            if (c > best) { best = c; at = o; }
        }
        return new long[]{at, Math.round(best * 1000)};
    }
}
