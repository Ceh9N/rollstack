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
 * <p>Units are placed heaviest first and fragile last, each at the lowest valid spot.
 * A plan first finds how many containers are needed by filling them one after the
 * other, then spreads the units over that many containers so heavy units end up on
 * the floor of every container instead of high up in the first one.
 */
public final class Packer {

    /** Fragile last, then heavy before light, then large footprints first. */
    public static final Comparator<Product> PLACING_ORDER = Comparator
            .comparing(Product::fragile)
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

    /** Plans the units into as few containers as possible, at most {@code maxContainers}. */
    public PackingPlan plan(Collection<Product> units, int maxContainers) {
        if (maxContainers < 1) {
            throw new IllegalArgumentException("At least one container is needed");
        }
        List<Product> ordered = units.stream().sorted(PLACING_ORDER).toList();
        Attempt firstFit = fillOneByOne(ordered, maxContainers);
        if (firstFit.containersUsed() <= 1) {
            return firstFit.toPlan();
        }
        List<Bin> bins = new ArrayList<>();
        for (int i = 0; i < firstFit.containersUsed(); i++) {
            bins.add(new Bin(i, spec, true));
        }
        Attempt spread = spread(ordered, bins, new ArrayList<>());
        return spread.unplaced.size() <= firstFit.unplaced.size() ? spread.toPlan() : firstFit.toPlan();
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

    private Attempt fillOneByOne(List<Product> ordered, int maxContainers) {
        List<Bin> bins = new ArrayList<>();
        Attempt attempt = new Attempt(new ArrayList<>(), new ArrayList<>(), bins);
        for (Product product : ordered) {
            Optional<Bin.Candidate> spot = Optional.empty();
            if (spec.canHold(product)) {
                for (Bin bin : bins) {
                    spot = bin.lowestSpotFor(product);
                    if (spot.isPresent()) {
                        break;
                    }
                }
                if (spot.isEmpty() && bins.size() < maxContainers) {
                    Bin bin = new Bin(bins.size(), spec, true);
                    bins.add(bin);
                    spot = bin.lowestSpotFor(product);
                }
            }
            attempt.place(product, spot);
        }
        return attempt;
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

        int containersUsed() {
            return (int) bins.stream().filter(bin -> !bin.isEmpty()).count();
        }

        PackingPlan toPlan() {
            return new PackingPlan(spec, containersUsed(), placements, unplaced);
        }
    }
}
