# sandbox: record the monitor while the test speaks, print the loudest sample
parec --raw --format=s16le --channels=1 --rate=48000 -d phase0_null.monitor > out/mute.raw & P=$!
./jrun.sh Muted
kill $P; wait $P 2>/dev/null
cat > /run/private/Peak.java <<'J'
public class Peak { public static void main(String[] a) throws Exception { var b = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(a[0])); int m = 0;
  for (int i = 0; i + 1 < b.length; i += 2) m = Math.max(m, Math.abs((short) ((b[i] & 0xff) | (b[i + 1] << 8)))); System.out.println("  loudest sample at the sink: " + m + " of 32768, over " + b.length / 96000 + " s"); } }
J
java -Xmx256m /run/private/Peak.java out/mute.raw; rm out/mute.raw
