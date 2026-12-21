package dev.rollstack.manager;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import dev.rollstack.round.PlanReason;
import dev.rollstack.round.PlanVersion;
import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.Round;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.round.RoundStatus;
import dev.rollstack.stock.Locations;
import dev.rollstack.view.Labels;
import dev.rollstack.view.Scene;
import dev.rollstack.view.Where;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * One container of one plan version, as the manager screen shows it: the units in
 * stacking order and a 3D scene with one block per unit in the same order.
 *
 * <p>Container states are the round's current ones, also when an older version is shown.
 */
record ManagerPage(
        long roundId,
        String orderId,
        boolean simulated,
        boolean completed,
        int version,
        int latestVersion,
        String versionNote,
        int stepsDone,
        int stepsTotal,
        List<Container> containers,
        int selected,
        List<Step> steps,
        Scene scene,
        List<String> unplaced) {

    /** A container tab. {@code fillPercent} is the share of its inside volume the plan uses. */
    record Container(int number, String state, int units, int picked, String load, int fillPercent) {
    }

    /**
     * A unit of the selected container. {@code number} counts within the container;
     * {@code planStep} is its place in the whole round's picking sequence.
     */
    record Step(int number, int planStep, String location, String name, String sku, String size, String weight, String loadLimit,
                boolean turned, String spot, String level, boolean picked) {
    }

    public List<Integer> versions() {
        return IntStream.rangeClosed(1, latestVersion).boxed().toList();
    }

    public long pickedSteps() {
        return steps.stream().filter(Step::picked).count();
    }

    static ManagerPage of(RoundSnapshot snapshot, int selected, ContainerSpec spec, Locations locations) {
        Round round = snapshot.round();
        PlanVersion plan = snapshot.plan();
        Dimensions inner = spec.inner();
        List<Container> containers = snapshot.containers().stream().map(state -> {
            List<PlannedUnit> units = plan.in(state.number());
            long volume = units.stream().mapToLong(unit -> unit.placement().size().volume()).sum();
            int grams = units.stream().mapToInt(unit -> unit.product().weightGrams()).sum();
            return new Container(state.number(), Labels.state(state), units.size(),
                    (int) units.stream().filter(PlannedUnit::picked).count(), Labels.weight(grams),
                    (int) Math.round(100.0 * volume / inner.volume()));
        }).toList();

        List<PlannedUnit> units = plan.in(selected);
        List<Placement> placements = units.stream().map(PlannedUnit::placement).toList();
        List<Step> steps = new ArrayList<>();
        List<Scene.Block> blocks = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            PlannedUnit unit = units.get(i);
            Placement p = unit.placement();
            String spot = Where.spot(p, inner);
            String level = Where.level(p, placements.subList(0, i));
            steps.add(new Step(i + 1, unit.step(), locations.of(unit.product().sku()).toString(),
                    unit.product().name(), unit.product().sku(), Labels.size(p.size()),
                    Labels.weight(unit.product().weightGrams()), Labels.loadLimit(unit.product()), p.turned(),
                    spot, level, unit.picked()));
            blocks.add(Scene.Block.of(p, unit.product().limitsLoad() ? "fragile" : "placed",
                    (i + 1) + ". " + unit.product().name() + " · " + spot + ", " + level));
        }
        return new ManagerPage(round.id(), round.orderId(), round.simulated(), round.status() == RoundStatus.COMPLETED,
                plan.version(), round.latestVersion(), note(plan),
                (int) plan.steps().stream().filter(PlannedUnit::picked).count(), plan.steps().size(),
                containers, selected, steps,
                Scene.of(inner, blocks),
                plan.unplaced().stream().map(unit -> unit.product().name() + " (" + unit.product().sku() + ")").toList());
    }

    private static String note(PlanVersion plan) {
        if (plan.reason() == PlanReason.CONTAINER_MARKED_FULL && plan.closedContainer() != null) {
            return "Planned again after RC " + plan.closedContainer() + " was marked full";
        }
        return "First plan";
    }
}
