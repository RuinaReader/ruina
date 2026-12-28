// Phase 0, throwaway code. Java, because Kotlin checks for null itself; here the JVM has to find it, by a SIGSEGV.
package phase0;

public final class Faults {
    static final class Node { int value = 1; Node next; }

    /** Without a check in the code: C2 leaves it out as well and lets the read of address 12 fail. */
    static int read(Node n) { return n.value; }

    /** Every [every]th node is null */
    static long[] nullPointers(int rounds, int every) {
        Node good = new Node();
        long caught = 0, sum = 0;
        for (int i = 1; i <= rounds; i++) {
            try { sum += read(i % every == 0 ? null : good); }
            catch (NullPointerException e) { caught++; }
        }
        return new long[]{caught, sum};
    }

    static int depth;
    static int recurse(int n) { depth++; return recurse(n + 1) + n; }

    static int stackOverflow() {
        depth = 0;
        try { recurse(0); return -1; } catch (StackOverflowError e) { return depth; }
    }
}
