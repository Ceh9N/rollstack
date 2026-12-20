package dev.rollstack.packing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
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

    /**
     * Columns leave 264 of 466 units from closed containers without a place. The figure
     * depends on the first plans too: on the first plans before balancing and top-up,
     * columns left 242 of 458, and the first replanner, placing every unpicked unit anew
     * one by one, left 352.
     */
    private static final int MAX_UNPLACED_AFTER_REPLAN = 270;

    @Test
    void replansAroundPickedUnitsDensely() {
        // Rounds of 2 to 4 containers filled to 62%. After 20-60% of the units are picked,
        // one container is closed and the rest are planned again around what is in place.
        ContainerSpec spec = ContainerSpec.DEFAULT;
        Packer packer = new Packer(spec);
        long capacity = spec.inner().volume();
        int unplaced = 0;
        int remaining = 0;
        for (int containers = 2; containers <= 4; containers++) {
            for (int seed = 1; seed <= 12; seed++) {
                Random random = new Random(seed * 31L + containers);
                PackingPlan plan = packer.plan(order(random, (long) (capacity * containers * 0.62)), containers);
                List<Placement> steps = plan.stackingOrder();
                int picked = (int) (steps.size() * (0.2 + 0.4 * random.nextDouble()));
                List<Placement> kept = steps.subList(0, picked);
                List<Placement> pending = steps.subList(picked, steps.size());
                int closed = random.nextInt(plan.containerCount());
                long lost = pending.stream().filter(p -> p.container() == closed).count();

                PackingPlan replan = packer.replan(kept, pending, List.of(), plan.containerCount(), Set.of(closed));

                assertThat(PlanValidator.violations(replan)).as("violations, %d containers, seed %d", containers, seed)
                        .isEmpty();
                assertThat(replan.placements()).containsAll(kept);
                assertThat((long) replan.unplaced().size()).as("never worse than losing the closed container's units")
                        .isLessThanOrEqualTo(lost);
                unplaced += replan.unplaced().size();
                remaining += (int) lost;
            }
        }
        System.out.printf("Replanning: %d of %d units from closed containers left without a place%n", unplaced, remaining);
        assertThat(unplaced).isLessThanOrEqualTo(MAX_UNPLACED_AFTER_REPLAN);
    }

    /** Before loads were evened out by moving and swapping columns, the average gap here was 69 kg. */
    private static final int MAX_AVERAGE_LOAD_GAP_GRAMS = 40_000;

    @Test
    void sharesLoadsEvenlyBetweenContainers() {
        // Rounds of 2 to 4 containers' worth, so there is some room left to move columns.
        ContainerSpec spec = ContainerSpec.DEFAULT;
        Packer packer = new Packer(spec);
        long capacity = spec.inner().volume();
        long gaps = 0;
        int rounds = 0;
        for (int containers = 2; containers <= 4; containers++) {
            for (int seed = 1; seed <= 20; seed++) {
                PackingPlan plan = packer.plan(order(new Random(seed * 7L + containers),
                        (long) (capacity * containers * 0.68)), 4);
                assertThat(PlanValidator.violations(plan)).isEmpty();
                if (plan.containerCount() > 1) {
                    gaps += ColumnPlanner.loadGap(plan);
                    rounds++;
                }
            }
        }
        long average = gaps / rounds;
        System.out.printf("Load balance: %.1f kg between the heaviest and lightest container on average%n",
                average / 1000.0);
        assertThat(average).isLessThanOrEqualTo(MAX_AVERAGE_LOAD_GAP_GRAMS);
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
