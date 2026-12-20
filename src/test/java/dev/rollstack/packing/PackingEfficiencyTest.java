package dev.rollstack.packing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Guards how densely the packer fills containers. 150 random orders from 0.6 to 3
 * containers of volume are drawn from the catalogue without asking the packer, so the
 * orders are not shaped by the engine being measured.
 *
 * <p>The lower bound is what volume and weight alone would need. No real plan reaches it:
 * units must rest on 75% support, keep within load limits and have whole sizes.
 */
class PackingEfficiencyTest {

    private static final double[] SIZES = {0.6, 1.2, 1.8, 2.4, 3.0};
    private static final int ORDERS_PER_SIZE = 30;

    /** The first engine, which placed units one by one, needed 852 containers here. */
    private static final int MAX_CONTAINERS_USED = 505;

    @Test
    void packsRandomOrdersDenselyAndValidly() {
        ContainerSpec spec = ContainerSpec.DEFAULT;
        Packer packer = new Packer(spec);
        long capacity = spec.inner().volume();
        int containers = 0;
        int lowerBound = 0;
        long packed = 0;
        for (double size : SIZES) {
            for (int seed = 1; seed <= ORDERS_PER_SIZE; seed++) {
                List<Product> units = order(new Random(seed * 1000L + (long) (size * 10)), (long) (capacity * size));
                PackingPlan plan = packer.plan(units, 8);

                assertThat(plan.unplaced()).as("unplaced, size %s seed %d", size, seed).isEmpty();
                assertThat(PlanValidator.violations(plan)).as("violations, size %s seed %d", size, seed).isEmpty();

                long volume = units.stream().mapToLong(p -> p.size().volume()).sum();
                long weight = units.stream().mapToLong(Product::weightGrams).sum();
                containers += plan.containerCount();
                lowerBound += (int) Math.max(Math.ceil((double) volume / capacity),
                        Math.ceil((double) weight / spec.maxPayloadGrams()));
                packed += volume;
            }
        }
        System.out.printf("Packing efficiency: %d containers, lower bound %d, %.1f%% of their volume filled%n",
                containers, lowerBound, 100.0 * packed / ((double) containers * capacity));
        assertThat(containers).isLessThanOrEqualTo(MAX_CONTAINERS_USED);
    }

    private static List<Product> order(Random random, long volume) {
        List<Product> units = new ArrayList<>();
        long total = 0;
        while (total < volume) {
            Product product = SyntheticCatalogue.PRODUCTS.get(random.nextInt(SyntheticCatalogue.PRODUCTS.size()));
            int quantity = 1 + random.nextInt(4);
            for (int i = 0; i < quantity; i++) {
                units.add(product);
                total += product.size().volume();
            }
        }
        return units;
    }
}
