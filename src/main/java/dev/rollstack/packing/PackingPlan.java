package dev.rollstack.packing;

import java.util.Comparator;
import java.util.List;

/**
 * Where each unit of an order goes.
 *
 * @param containerCount number of containers the plan uses
 * @param placements     placed units
 * @param unplaced       units that fit in none of the allowed containers
 */
public record PackingPlan(ContainerSpec spec, int containerCount, List<Placement> placements, List<Product> unplaced) {

    /** Bottom layers first, so every supporting unit comes before what rests on it. */
    public static final Comparator<Placement> STACKING_ORDER = Comparator
            .comparingInt(Placement::z)
            .thenComparingInt(Placement::container)
            .thenComparingInt(Placement::y)
            .thenComparingInt(Placement::x);

    public PackingPlan {
        placements = List.copyOf(placements);
        unplaced = List.copyOf(unplaced);
    }

    public List<Placement> stackingOrder() {
        return placements.stream().sorted(STACKING_ORDER).toList();
    }

    public List<Placement> in(int container) {
        return placements.stream().filter(p -> p.container() == container).sorted(STACKING_ORDER).toList();
    }

    public int loadGrams(int container) {
        return in(container).stream().mapToInt(Placement::weightGrams).sum();
    }

    public long usedVolume(int container) {
        return in(container).stream().mapToLong(p -> p.size().volume()).sum();
    }
}
