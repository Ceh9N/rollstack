package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeSet;

/** One container while a plan is being built. Uses extreme points as candidate corners. */
final class Bin {

    record Point(int x, int y, int z) {
    }

    record Candidate(Bin bin, Point point, Dimensions size, boolean turned) {

        Placement toPlacement(Product product) {
            return new Placement(bin.index, product, point.x(), point.y(), point.z(), size, turned);
        }
    }

    private static final Comparator<Point> LOWEST_FIRST = Comparator
            .comparingInt(Point::z).thenComparingInt(Point::y).thenComparingInt(Point::x);

    final int index;
    final boolean open;
    private final ContainerSpec spec;
    private final List<Placement> placed = new ArrayList<>();
    private final NavigableSet<Point> points = new TreeSet<>(LOWEST_FIRST);
    private int load;
    private Map<Placement, Double> carried = new IdentityHashMap<>();

    Bin(int index, ContainerSpec spec, boolean open) {
        this.index = index;
        this.spec = spec;
        this.open = open;
        points.add(new Point(0, 0, 0));
    }

    int load() {
        return load;
    }

    boolean isEmpty() {
        return placed.isEmpty();
    }

    void add(Placement placement) {
        placed.add(placement);
        load += placement.weightGrams();
        carried = Loads.carried(placed);
        points.remove(new Point(placement.x(), placement.y(), placement.z()));
        addPoint(placement.maxX(), placement.y(), placement.z());
        addPoint(placement.x(), placement.maxY(), placement.z());
        addPoint(placement.x(), placement.y(), placement.top());
        addPoint(placement.maxX(), 0, placement.z());
        addPoint(0, placement.maxY(), placement.z());
        addPoint(placement.x(), 0, placement.top());
        addPoint(0, placement.y(), placement.top());
    }

    private void addPoint(int x, int y, int z) {
        Dimensions inner = spec.inner();
        if (x < inner.width() && y < inner.depth() && z < inner.height()) {
            points.add(new Point(x, y, z));
        }
    }

    /** The lowest, then rearmost, then leftmost valid spot for the product. */
    Optional<Candidate> lowestSpotFor(Product product) {
        if (!open || load + product.weightGrams() > spec.maxPayloadGrams()) {
            return Optional.empty();
        }
        Dimensions size = product.size();
        boolean square = size.width() == size.depth();
        for (Point point : points) {
            if (fits(point, size, product)) {
                return Optional.of(new Candidate(this, point, size, false));
            }
            if (!square && fits(point, size.turned(), product)) {
                return Optional.of(new Candidate(this, point, size.turned(), true));
            }
        }
        return Optional.empty();
    }

    /**
     * Places the whole column at the lowest, then rearmost, then leftmost spot where every
     * unit in it fits, and returns its placements; empty if there is no such spot.
     */
    Optional<List<Placement>> placeColumn(Column column) {
        if (!open || load + column.weight() > spec.maxPayloadGrams()) {
            return Optional.empty();
        }
        for (Point point : List.copyOf(points)) {
            for (boolean turn : new boolean[] {false, true}) {
                List<Placement> units = column.place(index, point.x(), point.y(), point.z(), turn);
                if (tryAddAll(units)) {
                    return Optional.of(units);
                }
            }
        }
        return Optional.empty();
    }

    /** Adds the units in order if each fits on what is below it; otherwise changes nothing. */
    private boolean tryAddAll(List<Placement> units) {
        List<Point> savedPoints = List.copyOf(points);
        Map<Placement, Double> savedCarried = carried;
        int savedLoad = load;
        int added = 0;
        for (Placement unit : units) {
            if (!fits(new Point(unit.x(), unit.y(), unit.z()), unit.size(), unit.product())) {
                break;
            }
            add(unit);
            added++;
        }
        if (added == units.size()) {
            return true;
        }
        for (int i = 0; i < added; i++) {
            placed.removeLast();
        }
        points.clear();
        points.addAll(savedPoints);
        carried = savedCarried;
        load = savedLoad;
        return false;
    }

    private boolean fits(Point p, Dimensions size, Product product) {
        Dimensions inner = spec.inner();
        if (p.x() + size.width() > inner.width()
                || p.y() + size.depth() > inner.depth()
                || p.z() + size.height() > inner.height()) {
            return false;
        }
        Placement probe = new Placement(index, product, p.x(), p.y(), p.z(), size, false);
        long supported = 0;
        for (Placement other : placed) {
            if (probe.overlaps(other)) {
                return false;
            }
            // Never slide a unit under one that already rests at its top: that unit's
            // support, and the loads below it, were worked out without this one.
            if (other.z() == probe.top() && other.footprintOverlap(p.x(), p.y(), size.width(), size.depth()) > 0) {
                return false;
            }
            if (p.z() > 0 && other.top() == p.z()) {
                supported += other.footprintOverlap(p.x(), p.y(), size.width(), size.depth());
            }
        }
        if (p.z() > 0 && supported * 100 < size.baseArea() * spec.minSupportPercent()) {
            return false;
        }
        return p.z() == 0 || loadsStayWithinLimits(probe);
    }

    /** Passes the probe's weight down through the units below and checks every limit. */
    private boolean loadsStayWithinLimits(Placement probe) {
        Map<Placement, Double> extra = new IdentityHashMap<>();
        share(probe, probe.weightGrams(), extra);
        List<Placement> topDown = placed.stream().sorted(Comparator.comparingInt(Placement::z).reversed()).toList();
        for (Placement unit : topDown) {
            Double added = extra.get(unit);
            if (added == null) {
                continue;
            }
            if (!Loads.within(unit, carried.get(unit) + added)) {
                return false;
            }
            share(unit, added, extra);
        }
        return true;
    }

    private void share(Placement unit, double grams, Map<Placement, Double> extra) {
        if (unit.z() == 0) {
            return;
        }
        List<Placement> below = placed.stream()
                .filter(p -> p.top() == unit.z()
                        && p.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth()) > 0)
                .toList();
        long area = below.stream()
                .mapToLong(p -> p.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth()))
                .sum();
        for (Placement support : below) {
            long part = support.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth());
            extra.merge(support, grams * part / area, Double::sum);
        }
    }

}
