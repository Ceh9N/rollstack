package dev.rollstack.round;

import dev.rollstack.packing.PickSequence;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A stored plan. Versions are append-only: a new one is added when a container is
 * marked full, and older ones keep showing what the picker was told at the time.
 *
 * @param closedContainer the container marked full that caused this version, or null
 */
public record PlanVersion(
        long id, int version, PlanReason reason, Integer closedContainer, Instant createdAt, List<PlannedUnit> units) {

    public PlanVersion {
        units = List.copyOf(units);
    }

    /** Placed units in picking order. */
    public List<PlannedUnit> steps() {
        return units.stream().filter(PlannedUnit::placed).sorted(Comparator.comparing(PlannedUnit::step)).toList();
    }

    public List<PlannedUnit> unplaced() {
        return units.stream().filter(unit -> !unit.placed()).toList();
    }

    /** The first placed unit that was not picked yet. */
    public Optional<PlannedUnit> nextStep() {
        return steps().stream().filter(unit -> !unit.picked()).findFirst();
    }

    /** The units to take next: the same product for the same container. Empty when all are picked. */
    public List<PlannedUnit> nextTake() {
        List<List<PlannedUnit>> takes = takes();
        return takes.isEmpty() ? List.of() : takes.getFirst();
    }

    /** Units still to pick, grouped into takes of one product for one container, in picking order. */
    public List<List<PlannedUnit>> takes() {
        List<List<PlannedUnit>> takes = new ArrayList<>();
        for (PlannedUnit unit : steps()) {
            if (unit.picked()) {
                continue;
            }
            if (takes.isEmpty() || !PickSequence.sameTake(takes.getLast().getLast().placement(), unit.placement())) {
                takes.add(new ArrayList<>());
            }
            takes.getLast().add(unit);
        }
        return takes;
    }

    public List<PlannedUnit> in(int containerNumber) {
        return steps().stream().filter(unit -> unit.containerNumber() == containerNumber).toList();
    }
}
