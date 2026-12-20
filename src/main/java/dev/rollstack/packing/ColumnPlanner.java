package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Plans an order in two steps, the way roll containers are loaded by hand:
 *
 * <ol>
 *   <li>Stack units into columns. Heavy units come first and become bases; each next
 *       unit goes on the column whose top fits it most tightly. Fragile units come
 *       last, so they end up as the top of a column.</li>
 *   <li>Lay the column footprints out on the container floors, largest first, with
 *       {@link FloorLayout}. Then spread them over that many containers by weight,
 *       if they still all fit.</li>
 *   <li>Even out the loads by moving a column to the lightest container, or swapping
 *       two columns that fit each other's spot.</li>
 *   <li>Top up: units that found no column spot are placed one by one, where they may
 *       rest on several level columns at once; then the emptiest container is emptied
 *       into the others if it can be.</li>
 * </ol>
 */
final class ColumnPlanner {

    /**
     * Units with a load limit last, the weakest at the very end, so they end up high in
     * the columns. Otherwise large footprints first, so columns narrow upwards, and
     * heavy before light among similar footprints.
     */
    static final Comparator<Product> STACKING = Comparator
            .comparing(Product::limitsLoad)
            .thenComparing(Comparator.comparingInt(Product::maxLoadOnTopGrams).reversed())
            .thenComparing(Comparator.comparingLong((Product p) -> p.size().baseArea()).reversed())
            .thenComparing(Comparator.comparingInt(Product::weightGrams).reversed())
            .thenComparing(Comparator.comparingInt((Product p) -> p.size().height()).reversed())
            .thenComparing(Product::sku);

    /** Same as {@link #STACKING} but heavy first, for orders where weight is the limit. */
    static final Comparator<Product> HEAVY_FIRST = Comparator
            .comparing(Product::limitsLoad)
            .thenComparing(Comparator.comparingInt(Product::maxLoadOnTopGrams).reversed())
            .thenComparing(Comparator.comparingInt(Product::weightGrams).reversed())
            .thenComparing(Comparator.comparingLong((Product p) -> p.size().baseArea()).reversed())
            .thenComparing(Product::sku);

    /** Same as {@link #STACKING} but grouped by height, so neighbouring columns end level. */
    static final Comparator<Product> BY_HEIGHT = Comparator
            .comparing(Product::limitsLoad)
            .thenComparing(Comparator.comparingInt(Product::maxLoadOnTopGrams).reversed())
            .thenComparing(Comparator.comparingInt((Product p) -> p.size().height()).reversed())
            .thenComparing(Comparator.comparingLong((Product p) -> p.size().baseArea()).reversed())
            .thenComparing(Product::sku);

    private static final List<Comparator<Product>> ORDERS = List.of(STACKING, HEAVY_FIRST, BY_HEIGHT);

    /**
     * Height left free above columns of sturdy units, so units with a load limit can go
     * on top of them. Each is tried; the best plan wins.
     */
    private static final int[] TOP_RESERVES_MM = {0, 350, 700};

    /** Most columns moved or swapped while evening out loads. */
    private static final int MAX_BALANCE_STEPS = 60;

    /** Load gaps within the same 20 kg band count as equal, so a lower centre of gravity decides. */
    private static final int BALANCE_STEP_GRAMS = 20_000;

    /**
     * Best plan first: everything placed, then fewest containers, then the most even loads,
     * then the lowest centre of gravity, which keeps heavy units low and the containers stable.
     */
    private static final Comparator<PackingPlan> BETTER = Comparator
            .comparingInt((PackingPlan p) -> p.unplaced().size())
            .thenComparingInt(PackingPlan::containerCount)
            .thenComparingInt(p -> loadGap(p) / BALANCE_STEP_GRAMS)
            .thenComparingDouble(ColumnPlanner::centreOfGravityHeight);

    /** Heaviest container's load minus the lightest one's. */
    static int loadGap(PackingPlan plan) {
        int max = 0;
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < plan.containerCount(); i++) {
            int load = plan.loadGrams(i);
            max = Math.max(max, load);
            min = Math.min(min, load);
        }
        return plan.containerCount() < 2 ? 0 : max - min;
    }

    private static final Comparator<Column> LARGEST_FIRST = Comparator
            .comparingLong(Column::footprint).reversed()
            .thenComparing(Comparator.comparingInt(Column::height).reversed())
            .thenComparing(Comparator.comparingInt(Column::weight).reversed());

    /** Orders for laying columns out on the floors; the one needing fewest containers wins. */
    private static final List<Comparator<Column>> FLOOR_ORDERS = List.of(
            LARGEST_FIRST,
            Comparator.comparingInt((Column c) -> Math.max(c.base().width(), c.base().depth())).reversed()
                    .thenComparing(LARGEST_FIRST),
            Comparator.comparingInt(Column::height).reversed().thenComparing(LARGEST_FIRST));

    /** Orders for spreading columns by weight; the first that places every column wins. */
    private static final List<Comparator<Column>> SPREAD_ORDERS = List.of(
            Comparator.comparingInt(Column::weight).reversed().thenComparing(LARGEST_FIRST),
            LARGEST_FIRST);

    private final ContainerSpec spec;

    ColumnPlanner(ContainerSpec spec) {
        this.spec = spec;
    }

    /** Tries each stacking strategy and keeps the best plan. Deterministic. */
    PackingPlan plan(Collection<Product> units, int maxContainers) {
        PackingPlan best = bestOf(units, maxContainers);
        // With more containers allowed, the floor layout may open one it did not need: units
        // left over with a tighter limit are placed by the top-up instead. So try one fewer
        // while that could work, and keep it if everything still fits.
        while (best.containerCount() > 1 && best.unplaced().isEmpty() && couldFit(units, best.containerCount() - 1)) {
            PackingPlan fewer = bestOf(units, best.containerCount() - 1);
            if (!fewer.unplaced().isEmpty()) {
                break;
            }
            best = fewer;
        }
        return best;
    }

    /** Share of a container's volume a plan cannot be expected to beat; above it, fewer is not tried. */
    private static final double MAX_EXPECTED_FILL = 0.85;

    private boolean couldFit(Collection<Product> units, int containers) {
        long volume = units.stream().mapToLong(p -> p.size().volume()).sum();
        long weight = units.stream().mapToLong(Product::weightGrams).sum();
        return volume <= spec.inner().volume() * containers * MAX_EXPECTED_FILL
                && weight <= (long) spec.maxPayloadGrams() * containers;
    }

    private PackingPlan bestOf(Collection<Product> units, int maxContainers) {
        PackingPlan best = null;
        for (Comparator<Product> order : ORDERS) {
            for (int reserve : TOP_RESERVES_MM) {
                PackingPlan plan = plan(units, maxContainers, order, spec.inner().height() - reserve);
                if (best == null || BETTER.compare(plan, best) < 0) {
                    best = plan;
                }
            }
        }
        return best;
    }

    /**
     * Stacks units into columns and puts short columns on others, without laying them
     * out. Used when planning around units already in place.
     */
    List<Column> columns(Collection<Product> units, Comparator<Product> order, int sturdyHeight, List<Product> unplaced) {
        return merge(stack(units, order, sturdyHeight, unplaced));
    }

    static List<Comparator<Product>> orders() {
        return ORDERS;
    }

    static int[] topReserves() {
        return TOP_RESERVES_MM.clone();
    }

    static double centreOfGravityHeight(PackingPlan plan) {
        return centreOfGravityHeight(plan.placements());
    }

    static double centreOfGravityHeight(List<Placement> placements) {
        double moment = 0;
        long weight = 0;
        for (Placement p : placements) {
            moment += p.weightGrams() * (p.z() + p.size().height() / 2.0);
            weight += p.weightGrams();
        }
        return weight == 0 ? 0 : moment / weight;
    }

    private PackingPlan plan(Collection<Product> units, int maxContainers, Comparator<Product> order, int sturdyHeight) {
        List<Product> unplaced = new ArrayList<>();
        List<Column> columns = merge(stack(units, order, sturdyHeight, unplaced));

        Layout packed = null;
        FloorLayout.Rule packedRule = FloorLayout.Rule.CONTACT;
        for (FloorLayout.Rule rule : FloorLayout.Rule.values()) {
            for (Comparator<Column> floorOrder : FLOOR_ORDERS) {
                columns.sort(floorOrder);
                Layout layout = firstFit(columns, maxContainers, rule);
                // Count units, not columns: one tall column left out costs more than one tray.
                if (packed == null || layout.unplacedUnits() < packed.unplacedUnits()
                        || (layout.unplacedUnits() == packed.unplacedUnits() && layout.containers < packed.containers)) {
                    packed = layout;
                    packedRule = rule;
                }
            }
        }
        Layout spread = null;
        for (FloorLayout.Rule rule : List.of(packedRule, other(packedRule))) {
            for (Comparator<Column> spreadOrder : SPREAD_ORDERS) {
                if (spread == null) {
                    spread = spread(columns, packed.containers, rule, spreadOrder);
                }
            }
        }
        Layout best = spread != null ? spread : packed;
        balance(best);
        best.unplaced.forEach(column -> column.levels().forEach(level -> unplaced.add(level.product())));
        return topUp(new PackingPlan(spec, best.containers, best.placements(), unplaced));
    }

    /**
     * Evens out the loads: moves a column from the heaviest container to another one, or
     * swaps it for a lighter column whose spot it fits, whichever narrows the gap between
     * the heaviest and lightest container most, until nothing narrows it.
     */
    private void balance(Layout layout) {
        List<Floor> floors = layout.floors.stream().filter(floor -> !floor.columns.isEmpty()).toList();
        for (int round = 0; round < MAX_BALANCE_STEPS && floors.size() > 1; round++) {
            Floor heavy = floors.stream().max(Comparator.comparingInt((Floor f) -> f.load)).orElseThrow();
            int spread = spread(floors, null, 0, null, 0);
            Runnable bestChange = null;
            int bestSpread = spread;
            // Take weight off the heaviest container, into any other one.
            for (Floor light : floors) {
                if (light == heavy) {
                    continue;
                }
                for (Spotted a : heavy.columns) {
                    int weight = a.column().weight();
                    if (light.load + weight <= spec.maxPayloadGrams()) {
                        int after = spread(floors, heavy, -weight, light, weight);
                        if (after < bestSpread
                                && light.layout.find(a.column().base().width(), a.column().base().depth()).isPresent()) {
                            bestSpread = after;
                            bestChange = () -> move(a, heavy, light);
                        }
                    }
                    for (Spotted b : light.columns) {
                        int delta = weight - b.column().weight();
                        if (delta <= 0 || light.load + delta > spec.maxPayloadGrams()) {
                            continue;
                        }
                        int after = spread(floors, heavy, -delta, light, delta);
                        Boolean aTurn = turnFor(a.column(), b.spot());
                        Boolean bTurn = turnFor(b.column(), a.spot());
                        if (after < bestSpread && aTurn != null && bTurn != null) {
                            bestSpread = after;
                            bestChange = () -> swap(a, heavy, aTurn, b, light, bTurn);
                        }
                    }
                }
            }
            if (bestChange == null) {
                return;
            }
            bestChange.run();
        }
    }

    /** Heaviest load minus lightest, with two floors' loads changed as given. */
    private static int spread(List<Floor> floors, Floor first, int firstChange, Floor second, int secondChange) {
        int max = Integer.MIN_VALUE;
        int min = Integer.MAX_VALUE;
        for (Floor floor : floors) {
            int load = floor.load + (floor == first ? firstChange : 0) + (floor == second ? secondChange : 0);
            max = Math.max(max, load);
            min = Math.min(min, load);
        }
        return max - min;
    }

    private void move(Spotted a, Floor from, Floor to) {
        FloorLayout.Spot spot = to.layout.find(a.column().base().width(), a.column().base().depth()).orElseThrow();
        to.layout.take(spot);
        from.columns.remove(a);
        to.columns.add(new Spotted(a.column(), spot));
        from.load -= a.column().weight();
        to.load += a.column().weight();
    }

    private static void swap(Spotted a, Floor heavy, boolean aTurn, Spotted b, Floor light, boolean bTurn) {
        heavy.columns.remove(a);
        light.columns.remove(b);
        heavy.columns.add(new Spotted(b.column(), withTurn(a.spot(), bTurn)));
        light.columns.add(new Spotted(a.column(), withTurn(b.spot(), aTurn)));
        int delta = a.column().weight() - b.column().weight();
        heavy.load -= delta;
        light.load += delta;
    }

    /** Whether the column fits the spot as it is (false) or turned (true); null if neither. */
    private static Boolean turnFor(Column column, FloorLayout.Spot spot) {
        Dimensions base = column.base();
        if (base.width() <= spot.width() && base.depth() <= spot.depth()) {
            return false;
        }
        if (base.depth() <= spot.width() && base.width() <= spot.depth()) {
            return true;
        }
        return null;
    }

    private static FloorLayout.Spot withTurn(FloorLayout.Spot spot, boolean turned) {
        return new FloorLayout.Spot(spot.x(), spot.y(), turned, spot.width(), spot.depth());
    }

    /**
     * Fills gaps the columns left, one unit at a time. A unit can rest on several columns
     * whose tops are level, which no single column offers. First the units that found no
     * column spot, then, while it works, every unit of the emptiest container, so that
     * container is no longer needed.
     */
    private PackingPlan topUp(PackingPlan plan) {
        List<Placement> placements = new ArrayList<>(plan.placements());
        int containers = plan.containerCount();
        List<Product> left = new ArrayList<>();
        if (!plan.unplaced().isEmpty() && containers > 0) {
            List<Bin> bins = bins(placements, containers, -1);
            for (Product product : plan.unplaced().stream().sorted(Packer.PLACING_ORDER).toList()) {
                Optional<Placement> placed = placeInto(bins, product);
                placed.ifPresentOrElse(placements::add, () -> left.add(product));
            }
        } else {
            left.addAll(plan.unplaced());
        }
        while (containers > 1) {
            int emptiest = emptiest(placements, containers);
            List<Placement> moved = new ArrayList<>();
            List<Bin> bins = bins(placements, containers, emptiest);
            boolean all = true;
            List<Product> units = placements.stream().filter(p -> p.container() == emptiest)
                    .map(Placement::product).sorted(Packer.PLACING_ORDER).toList();
            for (Product product : units) {
                Optional<Placement> placed = placeInto(bins, product);
                if (placed.isEmpty()) {
                    all = false;
                    break;
                }
                moved.add(placed.get());
            }
            if (!all) {
                break;
            }
            List<Placement> next = new ArrayList<>();
            for (Placement p : placements) {
                if (p.container() != emptiest) {
                    next.add(renumbered(p, emptiest));
                }
            }
            moved.forEach(p -> next.add(renumbered(p, emptiest)));
            placements = next;
            containers--;
        }
        return new PackingPlan(spec, containers, placements, left);
    }

    private List<Bin> bins(List<Placement> placements, int containers, int closed) {
        List<Bin> bins = new ArrayList<>();
        for (int i = 0; i < containers; i++) {
            bins.add(new Bin(i, spec, i != closed));
        }
        for (Placement p : placements) {
            if (p.container() != closed) {
                bins.get(p.container()).add(p);
            }
        }
        return bins;
    }

    /** The lowest spot over all open containers, the least loaded container on a tie. */
    private static Optional<Placement> placeInto(List<Bin> bins, Product product) {
        Optional<Bin.Candidate> spot = bins.stream()
                .map(bin -> bin.lowestSpotFor(product))
                .flatMap(Optional::stream)
                .min(Comparator.comparingInt((Bin.Candidate c) -> c.point().z())
                        .thenComparingInt(c -> c.bin().load())
                        .thenComparingInt(c -> c.bin().index));
        spot.ifPresent(candidate -> candidate.bin().add(candidate.toPlacement(product)));
        return spot.map(candidate -> candidate.toPlacement(product));
    }

    private static int emptiest(List<Placement> placements, int containers) {
        long[] volume = new long[containers];
        placements.forEach(p -> volume[p.container()] += p.size().volume());
        int emptiest = 0;
        for (int i = 1; i < containers; i++) {
            if (volume[i] < volume[emptiest]) {
                emptiest = i;
            }
        }
        return emptiest;
    }

    /** Shifts container numbers down past a removed container. */
    private static Placement renumbered(Placement p, int removed) {
        return p.container() > removed
                ? new Placement(p.container() - 1, p.product(), p.x(), p.y(), p.z(), p.size(), p.turned())
                : p;
    }

    /**
     * Puts short columns on top of others while that is allowed, smallest first, onto
     * the column that ends up narrowest. Fewer, taller columns need less floor.
     */
    private List<Column> merge(List<Column> columns) {
        List<Column> result = new ArrayList<>(columns);
        boolean merged = true;
        while (merged) {
            merged = false;
            result.sort(Comparator.comparingLong(Column::footprint).thenComparingInt(Column::height));
            for (int i = 0; i < result.size() && !merged; i++) {
                Column upper = result.get(i);
                Column target = null;
                boolean turn = false;
                long targetArea = Long.MAX_VALUE;
                for (Column lower : result) {
                    if (lower == upper) {
                        continue;
                    }
                    Boolean orientation = lower.canCarry(upper, spec);
                    if (orientation != null && lower.footprint() < targetArea) {
                        target = lower;
                        turn = orientation;
                        targetArea = lower.footprint();
                    }
                }
                if (target != null) {
                    target.carry(upper, turn);
                    result.remove(i);
                    merged = true;
                }
            }
        }
        return result;
    }

    private List<Column> stack(Collection<Product> units, Comparator<Product> order, int sturdyHeight,
                               List<Product> unplaced) {
        List<Column> columns = new ArrayList<>();
        for (Product product : units.stream().sorted(order).toList()) {
            if (!spec.canHold(product)) {
                unplaced.add(product);
                continue;
            }
            // The column that grows least on the floor, then the one whose top fits most tightly.
            Column best = null;
            Column.Level bestLevel = null;
            long bestGrowth = Long.MAX_VALUE;
            long bestSlack = Long.MAX_VALUE;
            for (Column column : columns) {
                int maxHeight = product.limitsLoad() ? spec.inner().height() : sturdyHeight;
                Column.Level level = column.onTop(product, spec, maxHeight);
                if (level == null) {
                    continue;
                }
                long growth = column.growth(level);
                long slack = Math.abs(column.top().size().baseArea() - product.size().baseArea());
                if (growth < bestGrowth || (growth == bestGrowth && slack < bestSlack)) {
                    best = column;
                    bestLevel = level;
                    bestGrowth = growth;
                    bestSlack = slack;
                }
            }
            if (best != null) {
                best.add(bestLevel);
            } else {
                columns.add(new Column(new Column.Level(product, product.size(), false)));
            }
        }
        return columns;
    }

    /** Each column goes into the first container with room, opening containers as needed. */
    private Layout firstFit(List<Column> columns, int maxContainers, FloorLayout.Rule rule) {
        Layout layout = new Layout();
        List<Floor> floors = layout.floors;
        for (Column column : columns) {
            boolean placed = false;
            for (Floor floor : floors) {
                if (floor.tryPlace(column, layout)) {
                    placed = true;
                    break;
                }
            }
            if (!placed && floors.size() < maxContainers) {
                Floor floor = new Floor(floors.size(), rule);
                floors.add(floor);
                placed = floor.tryPlace(column, layout);
            }
            if (!placed) {
                layout.unplaced.add(column);
            }
        }
        layout.containers = (int) floors.stream().filter(floor -> floor.load > 0).count();
        return layout;
    }

    /**
     * Places columns in the given order into the least loaded of {@code containers} that
     * has room. Returns null if some column fits nowhere, so the packed layout is kept.
     */
    private static FloorLayout.Rule other(FloorLayout.Rule rule) {
        return rule == FloorLayout.Rule.CONTACT ? FloorLayout.Rule.SHORT_SIDE : FloorLayout.Rule.CONTACT;
    }

    private Layout spread(List<Column> columns, int containers, FloorLayout.Rule rule, Comparator<Column> order) {
        if (containers <= 1) {
            return null;
        }
        Layout layout = new Layout();
        List<Floor> floors = layout.floors;
        for (int i = 0; i < containers; i++) {
            floors.add(new Floor(i, rule));
        }
        for (Column column : columns.stream().sorted(order).toList()) {
            Optional<Floor> target = floors.stream()
                    .filter(floor -> floor.fits(column))
                    .min(Comparator.comparingInt((Floor floor) -> floor.load).thenComparingInt(floor -> floor.index));
            if (target.isEmpty() || !target.get().tryPlace(column, layout)) {
                return null;
            }
        }
        layout.containers = containers;
        return layout;
    }

    private static final class Layout {
        final List<Floor> floors = new ArrayList<>();
        final List<Column> unplaced = new ArrayList<>();
        int containers;

        int unplacedUnits() {
            return unplaced.stream().mapToInt(column -> column.levels().size()).sum();
        }

        List<Placement> placements() {
            List<Placement> placements = new ArrayList<>();
            for (Floor floor : floors) {
                for (Spotted s : floor.columns) {
                    placements.addAll(s.column().place(floor.index, s.spot().x(), s.spot().y(), s.spot().turned()));
                }
            }
            return placements;
        }
    }

    /** A column and the floor spot it stands on. */
    private record Spotted(Column column, FloorLayout.Spot spot) {
    }

    private final class Floor {
        final int index;
        final FloorLayout layout;
        int load;
        final List<Spotted> columns = new ArrayList<>();

        Floor(int index, FloorLayout.Rule rule) {
            this.index = index;
            this.layout = new FloorLayout(spec.inner().width(), spec.inner().depth(), rule);
        }

        boolean fits(Column column) {
            return load + column.weight() <= spec.maxPayloadGrams()
                    && layout.find(column.base().width(), column.base().depth()).isPresent();
        }

        boolean tryPlace(Column column, Layout target) {
            if (load + column.weight() > spec.maxPayloadGrams()) {
                return false;
            }
            Optional<FloorLayout.Spot> spot = layout.find(column.base().width(), column.base().depth());
            if (spot.isEmpty()) {
                return false;
            }
            layout.take(spot.get());
            load += column.weight();
            columns.add(new Spotted(column, spot.get()));
            return true;
        }
    }
}
