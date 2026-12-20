package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Builds stacking plans with an extreme-point heuristic.
 *
 * <p>A new plan stacks units into columns and lays the columns out on the container
 * floors ({@link ColumnPlanner}). Planning again after a container was closed has to
 * work around units already in place, so it places units one by one at the lowest
 * valid spot among the open containers, heaviest first and units with a load limit last.
 */
public final class Packer {

    /** Units with a load limit last, then heavy before light, then large footprints first. */
    public static final Comparator<Product> PLACING_ORDER = Comparator
            .comparing(Product::limitsLoad)
            .thenComparing(Comparator.comparingInt(Product::maxLoadOnTopGrams).reversed())
            .thenComparing(Comparator.comparingInt(Product::weightGrams).reversed())
            .thenComparing(Comparator.comparingLong((Product p) -> p.size().baseArea()).reversed())
            .thenComparing(Comparator.comparingInt((Product p) -> p.size().height()).reversed())
            .thenComparing(Product::sku);

    private final ContainerSpec spec;

    public Packer(ContainerSpec spec) {
        this.spec = Objects.requireNonNull(spec, "spec");
    }

    public ContainerSpec spec() {
        return spec;
    }

    /**
     * Plans the units into as few containers as possible, at most {@code maxContainers}.
     * Units are stacked into columns that are laid out on the container floors; see
     * {@link ColumnPlanner}.
     */
    public PackingPlan plan(Collection<Product> units, int maxContainers) {
        if (maxContainers < 1) {
            throw new IllegalArgumentException("At least one container is needed");
        }
        return new ColumnPlanner(spec).plan(units, maxContainers);
    }

    /**
     * Places units again after some containers were closed, keeping existing placements.
     *
     * @param kept           placements that stay where they are, in any container
     * @param containerCount containers in the round
     * @param closed         indexes of containers that take no more units
     * @param units          units that still need a place
     */
    public PackingPlan replan(List<Placement> kept, int containerCount, Set<Integer> closed, Collection<Product> units) {
        List<Bin> bins = new ArrayList<>();
        for (int i = 0; i < containerCount; i++) {
            bins.add(new Bin(i, spec, !closed.contains(i)));
        }
        for (Placement placement : kept) {
            if (placement.container() >= containerCount) {
                throw new IllegalArgumentException("Placement outside the round: container " + placement.container());
            }
            bins.get(placement.container()).add(placement);
        }
        List<Product> ordered = units.stream().sorted(PLACING_ORDER).toList();
        Attempt attempt = spread(ordered, bins, new ArrayList<>(kept));
        return new PackingPlan(spec, containerCount, attempt.placements, attempt.unplaced);
    }

    private Attempt spread(List<Product> ordered, List<Bin> bins, List<Placement> placements) {
        Attempt attempt = new Attempt(placements, new ArrayList<>(), bins);
        Comparator<Bin.Candidate> best = Comparator
                .comparingInt((Bin.Candidate c) -> c.point().z())
                .thenComparingInt(c -> c.bin().load())
                .thenComparingInt(c -> c.bin().index)
                .thenComparingInt(c -> c.point().y())
                .thenComparingInt(c -> c.point().x());
        for (Product product : ordered) {
            Optional<Bin.Candidate> spot = spec.canHold(product)
                    ? bins.stream().map(bin -> bin.lowestSpotFor(product)).flatMap(Optional::stream).min(best)
                    : Optional.empty();
            attempt.place(product, spot);
        }
        return attempt;
    }

    private final class Attempt {
        final List<Placement> placements;
        final List<Product> unplaced;
        final List<Bin> bins;

        Attempt(List<Placement> placements, List<Product> unplaced, List<Bin> bins) {
            this.placements = placements;
            this.unplaced = unplaced;
            this.bins = bins;
        }

        void place(Product product, Optional<Bin.Candidate> spot) {
            spot.ifPresentOrElse(candidate -> {
                Placement placement = candidate.toPlacement(product);
                candidate.bin().add(placement);
                placements.add(placement);
            }, () -> unplaced.add(product));
        }

    }
}
