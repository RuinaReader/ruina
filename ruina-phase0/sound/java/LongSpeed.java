public class LongSpeed {
    public static void main(String[] args) throws Exception {
        for (double speed : new double[]{1.0, 1.5, 2.0}) {
            try (Mpv m = Mpv.open("ao", "null", "speed", "" + speed)) {
                m.load(System.getenv("HERE") + "/media/noise.wav", false);
                Thread.sleep(1000);
                double p0 = m.getDouble("time-pos"); long t0 = System.nanoTime();
                Thread.sleep(30000);
                double real = (m.getDouble("time-pos") - p0) / ((System.nanoTime() - t0) / 1e9);
                System.out.printf("over 30 s at %.1f: %.4f (%+.3f%%)%n", speed, real, (real / speed - 1) * 100);
            }
        }
    }
}
