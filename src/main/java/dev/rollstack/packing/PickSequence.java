package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;

/**
 * Orders a plan's units for picking so that units of one product come together, and the
 * picker takes several at a location instead of coming back for each one.
 *
 * <p>Two rules always hold within a container: a unit comes after everything below it,
 * and after units behind it that start at the same height or lower, which it would
 * otherwise block. Both agree with {@link PackingPlan#STACKING_ORDER}, so an order exists.
 */
public final class PickSequence {

    private final List<Placement> units;
    private final List<BitSet> before;

    private PickSequence(PackingPlan plan) {
        units = plan.stackingOrder();
        before = units.stream().map(this::before).toList();
    }

    /**
     * @param picked units already in their container; they come first, in stacking order
     * @return every placed unit of the plan, in picking order
     */
    public static List<Placement> of(PackingPlan plan, Collection<Placement> picked) {
        return new PickSequence(plan).order(picked);
    }

    /** True when both units would be taken at the same location for the same container. */
    public static boolean sameTake(Placement a, Placement b) {
        return a.container() == b.container() && a.product().equals(b.product());
    }

    private BitSet before(Placement unit) {
        BitSet earlier = new BitSet(units.size());
        for (int i = 0; i < units.size(); i++) {
            Placement other = units.get(i);
            if (other.container() == unit.container() && (isBelow(other, unit) || isBehind(other, unit))) {
                earlier.set(i);
            }
        }
        return earlier;
    }

    private static boolean isBelow(Placement other, Placement unit) {
        return other.top() <= unit.z()
                && other.footprintOverlap(unit.x(), unit.y(), unit.size().width(), unit.size().depth()) > 0;
    }

    private static boolean isBehind(Placement other, Placement unit) {
        return other.maxY() <= unit.y() && other.z() <= unit.z()
                && other.x() < unit.maxX() && unit.x() < other.maxX();
    }

    private List<Placement> order(Collection<Placement> picked) {
        List<Placement> sequence = new ArrayList<>();
        BitSet done = new BitSet(units.size());
        for (int i = 0; i < units.size(); i++) {
            if (picked.contains(units.get(i))) {
                done.set(i);
                sequence.add(units.get(i));
            }
        }
        Placement last = null;
        while (done.cardinality() < units.size()) {
            List<Integer> take = nextTake(done, last);
            for (int i : take) {
                done.set(i);
                sequence.add(units.get(i));
            }
            last = units.get(take.getFirst());
        }
        return sequence;
    }

    /** The largest take possible now, preferring the product the picker is already at. */
    private List<Integer> nextTake(BitSet done, Placement last) {
        List<Integer> best = List.of();
        boolean bestStays = false;
        BitSet seen = new BitSet(units.size());
        for (int i = done.nextClearBit(0); i < units.size(); i = done.nextClearBit(i + 1)) {
            if (seen.get(i) || !ready(i, done)) {
                continue;
            }
            List<Integer> take = takeFrom(i, done);
            take.forEach(seen::set);
            boolean stays = last != null && units.get(i).product().equals(last.product());
            if (best.isEmpty() || (stays && !bestStays) || (stays == bestStays && take.size() > best.size())) {
                best = take;
                bestStays = stays;
            }
        }
        return best;
    }

    /** Units of the same product and container that can follow each other, starting anywhere ready. */
    private List<Integer> takeFrom(int start, BitSet done) {
        BitSet placed = (BitSet) done.clone();
        List<Integer> take = new ArrayList<>();
        boolean found = true;
        while (found) {
            found = false;
            for (int i = placed.nextClearBit(0); i < units.size(); i = placed.nextClearBit(i + 1)) {
                if (sameTake(units.get(i), units.get(start)) && ready(i, placed)) {
                    placed.set(i);
                    take.add(i);
                    found = true;
                }
            }
        }
        return take;
    }

    private boolean ready(int unit, BitSet done) {
        BitSet missing = (BitSet) before.get(unit).clone();
        missing.andNot(done);
        return missing.isEmpty();
    }
}
