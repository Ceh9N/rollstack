package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * Generates synthetic orders that need exactly the requested number of containers.
 * The same seed always gives the same order.
 */
public final class OrderGenerator {

    public static final int MAX_CONTAINERS = 4;

    /** Rough share of a container's volume the packer fills, used only as a starting size. */
    private static final double EXPECTED_FILL = 0.55;
    private static final int ATTEMPTS = 20;
    private static final int MAX_STEPS = 400;
    private static final int MAX_MISSES = 15;

    private final List<Product> catalogue;
    private final Packer packer;

    public OrderGenerator(List<Product> catalogue, Packer packer) {
        if (catalogue.isEmpty()) {
            throw new IllegalArgumentException("Catalogue is empty");
        }
        this.catalogue = List.copyOf(catalogue);
        this.packer = Objects.requireNonNull(packer, "packer");
    }

    public Order generate(int containers, long seed) {
        if (containers < 1 || containers > MAX_CONTAINERS) {
            throw new IllegalArgumentException("Containers must be between 1 and " + MAX_CONTAINERS);
        }
        Random random = new Random(seed);
        long capacity = packer.spec().inner().volume();
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            Map<Product, Integer> quantities = new LinkedHashMap<>();
            // Start well below the size that needs all containers, then grow one unit at a time.
            long start = (long) (capacity * EXPECTED_FILL * (containers - 1) * 0.8);
            long volume = 0;
            while (volume < start) {
                Product product = pick(random);
                int quantity = 1 + random.nextInt(3);
                quantities.merge(product, quantity, Integer::sum);
                volume += product.size().volume() * quantity;
            }
            PackingPlan plan = plan(quantities);
            for (int step = 0; step < MAX_STEPS && plan.containerCount() < containers; step++) {
                quantities.merge(pick(random), 1, Integer::sum);
                plan = plan(quantities);
            }
            if (plan.containerCount() != containers || !plan.unplaced().isEmpty()) {
                continue;
            }
            // Keep adding units so the last container is not almost empty.
            double lastFill = 0.3 + random.nextDouble() * 0.5;
            long target = (long) (capacity * EXPECTED_FILL * (containers - 1 + lastFill));
            int misses = 0;
            for (int step = 0; step < MAX_STEPS && misses < MAX_MISSES && usedVolume(plan) < target; step++) {
                Product product = pick(random);
                quantities.merge(product, 1, Integer::sum);
                PackingPlan next = plan(quantities);
                if (next.containerCount() != containers || !next.unplaced().isEmpty()) {
                    // This unit would need another container: undo it and try a different one.
                    quantities.computeIfPresent(product, (p, q) -> q > 1 ? q - 1 : null);
                    misses++;
                } else {
                    plan = next;
                }
            }
            return toOrder(containers, seed, quantities);
        }
        throw new IllegalStateException("Could not generate an order for " + containers + " containers");
    }

    private PackingPlan plan(Map<Product, Integer> quantities) {
        List<Product> units = new ArrayList<>();
        quantities.forEach((product, quantity) -> units.addAll(Collections.nCopies(quantity, product)));
        return packer.plan(units, MAX_CONTAINERS);
    }

    private static long usedVolume(PackingPlan plan) {
        return plan.placements().stream().mapToLong(p -> p.size().volume()).sum();
    }

    private Product pick(Random random) {
        return catalogue.get(random.nextInt(catalogue.size()));
    }

    private static Order toOrder(int containers, long seed, Map<Product, Integer> quantities) {
        List<OrderLine> lines = new ArrayList<>();
        quantities.forEach((product, quantity) -> lines.add(new OrderLine(product, quantity)));
        lines.sort(Comparator.comparing(line -> line.product().sku()));
        return new Order("ORD-" + containers + "RC-" + seed, lines);
    }
}
