package dev.rollstack.packing;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * How much weight rests on each unit. A unit passes its own weight plus everything it
 * carries down to the units it stands on, shared in proportion to the area it rests on
 * each of them.
 */
final class Loads {

    private Loads() {
    }

    /** Grams carried by each placement, keyed by identity. Units on the floor pass nothing on. */
    static Map<Placement, Double> carried(List<Placement> placements) {
        Map<Placement, Double> carried = new IdentityHashMap<>();
        placements.forEach(p -> carried.put(p, 0.0));
        List<Placement> topDown = placements.stream()
                .sorted(Comparator.comparingInt(Placement::z).reversed())
                .toList();
        for (Placement unit : topDown) {
            if (unit.z() == 0) {
                continue;
            }
            double total = unit.weightGrams() + carried.get(unit);
            List<Placement> below = placements.stream()
                    .filter(p -> p.container() == unit.container() && p.top() == unit.z()
                            && p.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth()) > 0)
                    .toList();
            long area = below.stream()
                    .mapToLong(p -> p.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth()))
                    .sum();
            for (Placement support : below) {
                long share = support.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth());
                carried.merge(support, total * share / area, Double::sum);
            }
        }
        return carried;
    }

    /** True when the carried weight is within the product's limit, allowing for rounding. */
    static boolean within(Placement unit, double grams) {
        return grams <= unit.product().maxLoadOnTopGrams() + 0.5;
    }
}
