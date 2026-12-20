package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.List;

/**
 * Units stacked straight up from one floor spot, all aligned at the column's back-left
 * corner. Each unit rests on the one below with at least the minimum support, and no
 * unit carries more than its load limit. On the floor the column takes the
 * width and depth of its widest units, so an overhang never reaches a neighbour.
 */
final class Column {

    record Level(Product product, Dimensions size, boolean turned) {
    }

    private final List<Level> levels = new ArrayList<>();
    private int height;
    private int weight;
    private int width;
    private int depth;
    /** Most weight that can still go on top without exceeding any unit's limit. */
    private long headroom = Long.MAX_VALUE;

    Column(Level base) {
        add(base);
    }

    void add(Level level) {
        levels.add(level);
        height += level.size().height();
        weight += level.product().weightGrams();
        headroom = Math.min(headroom - level.product().weightGrams(), level.product().maxLoadOnTopGrams());
        width = Math.max(width, level.size().width());
        depth = Math.max(depth, level.size().depth());
    }

    List<Level> levels() {
        return levels;
    }

    Level top() {
        return levels.getLast();
    }

    /** Width and depth the column needs on the floor. */
    Dimensions base() {
        return new Dimensions(width, depth, height);
    }

    int height() {
        return height;
    }

    int weight() {
        return weight;
    }

    long footprint() {
        return base().baseArea();
    }

    /**
     * How the product would sit on top of this column, or null when it cannot: a unit
     * below would carry more than its limit, the column would be too tall or too heavy,
     * or the product would get less than the minimum support. Of the two orientations, the one that keeps the
     * column narrower wins, then the one with more support.
     */
    Level onTop(Product product, ContainerSpec spec, int maxHeight) {
        Level top = top();
        Dimensions inner = spec.inner();
        if (product.weightGrams() > headroom
                || height + product.size().height() > maxHeight
                || weight + product.weightGrams() > spec.maxPayloadGrams()) {
            return null;
        }
        Level best = null;
        long bestGrowth = Long.MAX_VALUE;
        long bestSupport = -1;
        for (boolean turned : new boolean[] {false, true}) {
            Dimensions size = turned ? product.size().turned() : product.size();
            long support = (long) Math.min(size.width(), top.size().width()) * Math.min(size.depth(), top.size().depth());
            if (support * 100 < size.baseArea() * spec.minSupportPercent()) {
                continue;
            }
            int w = Math.max(width, size.width());
            int d = Math.max(depth, size.depth());
            boolean fitsFloor = (w <= inner.width() && d <= inner.depth()) || (d <= inner.width() && w <= inner.depth());
            if (!fitsFloor) {
                continue;
            }
            long growth = (long) w * d - (long) width * depth;
            if (growth < bestGrowth || (growth == bestGrowth && support > bestSupport)) {
                best = new Level(product, size, turned);
                bestGrowth = growth;
                bestSupport = support;
            }
        }
        return best;
    }

    /**
     * Whether the whole {@code upper} column can stand on this one: its base gets the
     * minimum support from this column's top, every unit here stays within its load
     * limit, and the result fits the container. The upper column may turn as a whole.
     * Returns the orientation to use, or null.
     */
    Boolean canCarry(Column upper, ContainerSpec spec) {
        Dimensions inner = spec.inner();
        if (upper.weight > headroom
                || height + upper.height > inner.height()
                || weight + upper.weight > spec.maxPayloadGrams()) {
            return null;
        }
        Boolean best = null;
        long bestArea = Long.MAX_VALUE;
        for (boolean turn : new boolean[] {false, true}) {
            int upperWidth = turn ? upper.depth : upper.width;
            int upperDepth = turn ? upper.width : upper.depth;
            Dimensions base = upper.levels.getFirst().size();
            Dimensions upperBase = turn ? base.turned() : base;
            long support = (long) Math.min(upperBase.width(), top().size().width())
                    * Math.min(upperBase.depth(), top().size().depth());
            if (support * 100 < upperBase.baseArea() * spec.minSupportPercent()) {
                continue;
            }
            int w = Math.max(width, upperWidth);
            int d = Math.max(depth, upperDepth);
            boolean fitsFloor = (w <= inner.width() && d <= inner.depth()) || (d <= inner.width() && w <= inner.depth());
            if (fitsFloor && (long) w * d < bestArea) {
                best = turn;
                bestArea = (long) w * d;
            }
        }
        return best;
    }

    /** Puts the {@code upper} column on top of this one. */
    void carry(Column upper, boolean turn) {
        for (Level level : upper.levels) {
            add(turn ? new Level(level.product(), level.size().turned(), !level.turned()) : level);
        }
    }

    /** Floor area the column would gain if the level were added. */
    long growth(Level level) {
        return (long) Math.max(width, level.size().width()) * Math.max(depth, level.size().depth())
                - (long) width * depth;
    }

    /** Places the column with its back-left corner at (x, y), turned as a whole if asked. */
    List<Placement> place(int container, int x, int y, boolean turnAll) {
        return place(container, x, y, 0, turnAll);
    }

    /** Places the column with its lowest unit at height {@code base}. */
    List<Placement> place(int container, int x, int y, int base, boolean turnAll) {
        List<Placement> placements = new ArrayList<>(levels.size());
        int z = base;
        for (Level level : levels) {
            Dimensions size = turnAll ? level.size().turned() : level.size();
            placements.add(new Placement(container, level.product(), x, y, z, size, level.turned() != turnAll));
            z += size.height();
        }
        return placements;
    }
}
