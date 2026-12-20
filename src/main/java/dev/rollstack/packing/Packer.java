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
 * work around units already in place: the remaining units are stacked into columns the
 * same way, and each column goes to the lowest spot in an open container where every
 * unit in it fits. Units that fit in no column spot are placed one by one.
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
        for (Placement placement : kept) {
            if (placement.container() >= containerCount) {
                throw new IllegalArgumentException("Placement outside the round: container " + placement.container());
            }
        }
        // Unit by unit, as a baseline, then column by column with every stacking strategy.
        Attempt best = spread(units.stream().sorted(PLACING_ORDER).toList(),
                bins(kept, containerCount, closed), new ArrayList<>(kept));
        ColumnPlanner planner = new ColumnPlanner(spec);
        for (Comparator<Product> order : ColumnPlanner.orders()) {
            for (int reserve : ColumnPlanner.topReserves()) {
                List<Product> leftover = new ArrayList<>();
                List<Column> columns = planner.columns(units, order, spec.inner().height() - reserve, leftover);
                for (Comparator<Bin> binOrder : BIN_ORDERS) {
                    Attempt attempt = inColumns(columns, leftover, bins(kept, containerCount, closed), kept, binOrder);
                    if (BETTER.compare(attempt, best) < 0) {
                        best = attempt;
                    }
                }
            }
        }
        return new PackingPlan(spec, containerCount, best.placements, best.unplaced);
    }

    /**
     * Plans again after containers were closed, choosing between two ways: keep the
     * planned spots in open containers and find room only for units that lost theirs,
     * or plan every unpicked unit anew around the picked ones. The one that leaves fewer
     * units without a place wins; on a tie the picker's plan changes least.
     *
     * @param picked     placements of units already in a container
     * @param pending    planned placements of units not picked yet
     * @param waiting    units that had no place in the previous plan
     */
    public PackingPlan replan(List<Placement> picked, List<Placement> pending, Collection<Product> waiting,
                              int containerCount, Set<Integer> closed) {
        List<Placement> keep = new ArrayList<>(picked);
        List<Product> moving = new ArrayList<>(waiting);
        List<Product> everyUnpicked = new ArrayList<>(waiting);
        for (Placement placement : pending) {
            everyUnpicked.add(placement.product());
            if (closed.contains(placement.container())) {
                moving.add(placement.product());
            } else {
                keep.add(placement);
            }
        }
        PackingPlan around = replan(keep, containerCount, closed, moving);
        PackingPlan anew = replan(picked, containerCount, closed, everyUnpicked);
        return anew.unplaced().size() < around.unplaced().size() ? anew : around;
    }

    /** Least loaded container first, which spreads weight, or fill containers in turn. */
    private static final List<Comparator<Bin>> BIN_ORDERS = List.of(
            Comparator.comparingInt(Bin::load).thenComparingInt(bin -> bin.index),
            Comparator.comparingInt(bin -> bin.index));

    /** Fewest units left over, then the lowest centre of gravity. */
    private static final Comparator<Attempt> BETTER = Comparator
            .comparingInt((Attempt a) -> a.unplaced.size())
            .thenComparingDouble(a -> ColumnPlanner.centreOfGravityHeight(a.placements));

    private List<Bin> bins(List<Placement> kept, int containerCount, Set<Integer> closed) {
        List<Bin> bins = new ArrayList<>();
        for (int i = 0; i < containerCount; i++) {
            bins.add(new Bin(i, spec, !closed.contains(i)));
        }
        kept.forEach(placement -> bins.get(placement.container()).add(placement));
        return bins;
    }

    /**
     * Places whole columns, largest footprint first, each in the first open container,
     * in the given order, where it fits. Units of columns that fit nowhere are then placed one by one.
     */
    private Attempt inColumns(List<Column> columns, List<Product> leftover, List<Bin> bins, List<Placement> kept,
                              Comparator<Bin> binOrder) {
        List<Placement> placements = new ArrayList<>(kept);
        List<Product> single = new ArrayList<>(leftover);
        List<Column> ordered = columns.stream()
                .sorted(Comparator.comparingLong(Column::footprint).reversed()
                        .thenComparing(Comparator.comparingInt(Column::height).reversed()))
                .toList();
        for (Column column : ordered) {
            Optional<List<Placement>> placed = bins.stream()
                    .sorted(binOrder)
                    .map(bin -> bin.placeColumn(column))
                    .flatMap(Optional::stream)
                    .findFirst();
            placed.ifPresentOrElse(placements::addAll,
                    () -> column.levels().forEach(level -> single.add(level.product())));
        }
        return spread(single.stream().sorted(PLACING_ORDER).toList(), bins, placements);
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
