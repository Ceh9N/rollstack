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
 * Generates synthetic orders that fill the requested number of containers: units are
 * added until no more fit, so every container is about as full as the packer can make it.
 * The same seed always gives the same order.
 */
public final class OrderGenerator {

    public static final int MAX_CONTAINERS = 4;

    /** Share of the volume filled without planning every unit; the packer reaches about 70%. */
    private static final double QUICK_FILL = 0.45;
    private static final int ATTEMPTS = 20;
    private static final int MAX_STEPS = 600;
    /** Units in a row that did not fit before the order counts as full. */
    private static final int MAX_MISSES = 25;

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
            // Far from full, add a few units at a time without planning each one.
            long quick = (long) (capacity * QUICK_FILL * containers);
            long volume = 0;
            while (volume < quick) {
                Product product = pick(random);
                int quantity = 1 + random.nextInt(3);
                quantities.merge(product, quantity, Integer::sum);
                volume += product.size().volume() * quantity;
            }
            if (!fits(plan(quantities, containers), containers)) {
                continue;
            }
            // Then add one unit at a time until the containers are full: units that would
            // need another container are taken out again, and after enough of those in a
            // row there is no room left worth filling.
            int misses = 0;
            for (int step = 0; step < MAX_STEPS && misses < MAX_MISSES; step++) {
                Product product = pick(random);
                quantities.merge(product, 1, Integer::sum);
                if (fits(plan(quantities, containers), containers)) {
                    misses = 0;
                } else {
                    quantities.computeIfPresent(product, (p, q) -> q > 1 ? q - 1 : null);
                    misses++;
                }
            }
            PackingPlan last = plan(quantities, containers);
            if (last.containerCount() == containers && last.unplaced().isEmpty()) {
                return toOrder(containers, seed, quantities);
            }
        }
        throw new IllegalStateException("Could not generate an order for " + containers + " containers");
    }

    private static boolean fits(PackingPlan plan, int containers) {
        return plan.containerCount() <= containers && plan.unplaced().isEmpty();
    }

    /** Plans as a round does: into at most the requested number of containers. */
    private PackingPlan plan(Map<Product, Integer> quantities, int containers) {
        List<Product> units = new ArrayList<>();
        quantities.forEach((product, quantity) -> units.addAll(Collections.nCopies(quantity, product)));
        return packer.plan(units, containers);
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
