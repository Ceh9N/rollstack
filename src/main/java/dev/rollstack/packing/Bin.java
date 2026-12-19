package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
            if (fits(point, size, product.fragile())) {
                return Optional.of(new Candidate(this, point, size, false));
            }
            if (!square && fits(point, size.turned(), product.fragile())) {
                return Optional.of(new Candidate(this, point, size.turned(), true));
            }
        }
        return Optional.empty();
    }

    private boolean fits(Point p, Dimensions size, boolean fragile) {
        Dimensions inner = spec.inner();
        if (p.x() + size.width() > inner.width()
                || p.y() + size.depth() > inner.depth()
                || p.z() + size.height() > inner.height()) {
            return false;
        }
        Placement probe = new Placement(index, PROBE, p.x(), p.y(), p.z(), size, false);
        long supported = 0;
        for (Placement other : placed) {
            if (probe.overlaps(other)) {
                return false;
            }
            // A fragile unit must not slide under something that already rests at its top.
            if (fragile && other.z() == p.z() + size.height()
                    && other.footprintOverlap(p.x(), p.y(), size.width(), size.depth()) > 0) {
                return false;
            }
            if (p.z() > 0 && other.top() == p.z()) {
                long area = other.footprintOverlap(p.x(), p.y(), size.width(), size.depth());
                if (area > 0 && other.product().fragile()) {
                    return false;
                }
                supported += area;
            }
        }
        return p.z() == 0 || supported * 100 >= size.baseArea() * spec.minSupportPercent();
    }

    private static final Product PROBE = new Product("probe", "probe", new Dimensions(1, 1, 1), 1, false);
}
