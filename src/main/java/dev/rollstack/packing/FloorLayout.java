package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Free floor space of one container, as maximal free rectangles (the MaxRects method).
 * Footprints may turn 90 degrees. Where a footprint goes depends on the {@link Rule}.
 */
final class FloorLayout {

    /** How to choose among the spots where a footprint fits. */
    enum Rule {
        /** Touch as much wall and as many neighbours as possible: keeps the floor tight. */
        CONTACT,
        /** Leave the smallest gap along the shorter side of the free space. */
        SHORT_SIDE
    }

    record Spot(int x, int y, boolean turned, int width, int depth) {
    }

    private record Rect(int x, int y, int width, int depth) {

        int maxX() {
            return x + width;
        }

        int maxY() {
            return y + depth;
        }

        boolean intersects(Rect o) {
            return x < o.maxX() && o.x < maxX() && y < o.maxY() && o.y < maxY();
        }

        boolean contains(Rect o) {
            return o.x >= x && o.y >= y && o.maxX() <= maxX() && o.maxY() <= maxY();
        }
    }

    /** Lower is better for both scores. */
    private record Fit(Spot spot, long first, long second) {
    }

    private static final Comparator<Fit> BEST = Comparator
            .comparingLong(Fit::first)
            .thenComparingLong(Fit::second)
            .thenComparingInt(f -> f.spot().y())
            .thenComparingInt(f -> f.spot().x())
            .thenComparing(f -> f.spot().turned());

    private final int width;
    private final int depth;
    private final Rule rule;
    private final List<Rect> free = new ArrayList<>();
    private final List<Rect> used = new ArrayList<>();

    FloorLayout(int width, int depth) {
        this(width, depth, Rule.CONTACT);
    }

    FloorLayout(int width, int depth, Rule rule) {
        this.width = width;
        this.depth = depth;
        this.rule = rule;
        free.add(new Rect(0, 0, width, depth));
    }

    /** The best spot for a footprint, trying both orientations, without taking it. */
    Optional<Spot> find(int width, int depth) {
        Fit best = null;
        for (Rect rect : free) {
            for (boolean turned : new boolean[] {false, true}) {
                int w = turned ? depth : width;
                int d = turned ? width : depth;
                if (turned && width == depth) {
                    continue;
                }
                if (w <= rect.width() && d <= rect.depth()) {
                    Spot spot = new Spot(rect.x(), rect.y(), turned, w, d);
                    Fit fit;
                    if (rule == Rule.CONTACT) {
                        fit = new Fit(spot, -contact(new Rect(rect.x(), rect.y(), w, d)), 0);
                    } else {
                        int gapW = rect.width() - w;
                        int gapD = rect.depth() - d;
                        fit = new Fit(spot, Math.min(gapW, gapD), Math.max(gapW, gapD));
                    }
                    if (best == null || BEST.compare(fit, best) < 0) {
                        best = fit;
                    }
                }
            }
        }
        return Optional.ofNullable(best).map(Fit::spot);
    }

    /** Length of the footprint's edges that touch a wall or a footprint already placed. */
    private long contact(Rect r) {
        long touching = 0;
        if (r.x() == 0 || r.maxX() == width) {
            touching += r.depth();
        }
        if (r.y() == 0 || r.maxY() == depth) {
            touching += r.width();
        }
        for (Rect u : used) {
            if (u.maxX() == r.x() || u.x() == r.maxX()) {
                touching += Math.max(0, Math.min(u.maxY(), r.maxY()) - Math.max(u.y(), r.y()));
            }
            if (u.maxY() == r.y() || u.y() == r.maxY()) {
                touching += Math.max(0, Math.min(u.maxX(), r.maxX()) - Math.max(u.x(), r.x()));
            }
        }
        return touching;
    }

    /** Marks the spot as used and splits the free rectangles around it. */
    void take(Spot spot) {
        Rect used = new Rect(spot.x(), spot.y(), spot.width(), spot.depth());
        this.used.add(used);
        List<Rect> next = new ArrayList<>();
        for (Rect rect : free) {
            if (!rect.intersects(used)) {
                next.add(rect);
                continue;
            }
            if (used.x() > rect.x()) {
                next.add(new Rect(rect.x(), rect.y(), used.x() - rect.x(), rect.depth()));
            }
            if (used.maxX() < rect.maxX()) {
                next.add(new Rect(used.maxX(), rect.y(), rect.maxX() - used.maxX(), rect.depth()));
            }
            if (used.y() > rect.y()) {
                next.add(new Rect(rect.x(), rect.y(), rect.width(), used.y() - rect.y()));
            }
            if (used.maxY() < rect.maxY()) {
                next.add(new Rect(rect.x(), used.maxY(), rect.width(), rect.maxY() - used.maxY()));
            }
        }
        free.clear();
        for (int i = 0; i < next.size(); i++) {
            Rect rect = next.get(i);
            boolean redundant = false;
            for (int j = 0; j < next.size() && !redundant; j++) {
                Rect other = next.get(j);
                redundant = i != j && other.contains(rect) && (!rect.contains(other) || j < i);
            }
            if (!redundant) {
                free.add(rect);
            }
        }
    }
}
