/** The silence espeak itself puts around a sentence, measured in its own WAV output. */
public class Silence {
    public static void main(String[] args) throws Exception {
        String[] t = {"The first sentence is short and plain.", "The second sentence follows it closely.", "The third sentence ends this little test.", "This is sentence number 27"};
        for (String text : t) {
            String out = System.getenv("HERE") + "/out/silence.wav";
            new ProcessBuilder("espeak-ng", "-v", "en", "-s", "170", "-w", out, text).inheritIO().start().waitFor();
            Wav w = Wav.read(out);
            int first = 0, last = w.s().length - 1;
            while (first < last && Math.abs(w.s()[first]) < 100 / 32768f) first++;
            while (last > 0 && Math.abs(w.s()[last]) < 100 / 32768f) last--;
            System.out.printf("  espeak-ng -w: leading %.0f ms, trailing %.0f ms of %.0f ms  '%s'%n", first * 1000.0 / w.rate(), (w.s().length - last) * 1000.0 / w.rate(), w.seconds() * 1000, text);
            new java.io.File(out).delete();
        }
    }
}
