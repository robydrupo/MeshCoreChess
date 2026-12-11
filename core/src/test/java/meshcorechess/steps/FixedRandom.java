package meshcorechess.steps;

import java.util.Random;

/** A random source that returns given values, for scenarios that name their game ID. */
final class FixedRandom extends Random {

    private final int[] values;
    private int next;

    FixedRandom(int... values) {
        this.values = values.clone();
    }

    @Override
    public int nextInt(int bound) {
        int v = values[next++ % values.length];
        if (v >= bound) {
            throw new IllegalArgumentException(v + " is out of bound " + bound);
        }
        return v;
    }
}
