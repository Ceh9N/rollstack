package dev.rollstack.picker;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.Product;
import dev.rollstack.round.PlanVersion;
import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.Round;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.round.RoundStatus;
import dev.rollstack.stock.Locations;
import dev.rollstack.view.Labels;
import dev.rollstack.view.Scene;
import dev.rollstack.view.Scene.Block;
import dev.rollstack.view.Where;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Everything the picking screen shows, prepared so the template stays simple. */
record PickerPage(
        long roundId,
        String orderId,
        boolean simulated,
        boolean completed,
        int version,
        int stepsDone,
        int stepsTotal,
        List<Container> containers,
        Take take,
        Next next,
        List<String> unplaced) {

    record Container(int number, boolean open, String state, int units, int picked) {
    }

    /**
     * The units to take now, all of one product for one container, and two drawings of that
     * container, in millimetres: a front view (width x height) and a top view (width x depth,
     * back at the top). {@code step} is the first unit's step.
     */
    record Take(int step, int count, String location, int container, String sku, String name, String size,
                String weight, boolean fragile, String loadLimit, List<Spot> spots,
                int widthMm, int depthMm, int heightMm, List<Box> front, List<Box> top, Scene scene) {
    }

    /** Consecutive units that go to the same part of the container, one on the other or side by side. */
    record Spot(int count, String where, String level, boolean turned) {
    }

    /** A rectangle in a drawing. {@code kind} is "placed", "fragile", "target" or "target-outline". */
    record Box(int x, int y, int width, int height, String kind, String label) {
    }

    /** The take after this one. */
    record Next(String location, int count, String name) {
    }

    /** Containers that can still be closed, the one in use first. */
    public List<Container> openContainers() {
        return containers.stream().filter(Container::open)
                .sorted(Comparator.comparing(rc -> take == null || rc.number() != take.container()))
                .toList();
    }

    static PickerPage of(RoundSnapshot snapshot, ContainerSpec spec, Locations locations) {
        Round round = snapshot.round();
        PlanVersion plan = snapshot.plan();
        List<PlannedUnit> steps = plan.steps();
        List<Container> containers = snapshot.containers().stream().map(state -> {
            List<PlannedUnit> units = plan.in(state.number());
            return new Container(state.number(), state.open(), Labels.state(state), units.size(),
                    (int) units.stream().filter(PlannedUnit::picked).count());
        }).toList();
        boolean completed = round.status() == RoundStatus.COMPLETED;
        List<List<PlannedUnit>> takes = completed ? List.of() : plan.takes();
        Take take = takes.isEmpty() ? null : take(takes.getFirst(), steps, spec.inner(), locations);
        Next next = takes.size() < 2 ? null : next(takes.get(1), locations);
        return new PickerPage(round.id(), round.orderId(), round.simulated(), completed, plan.version(),
                (int) steps.stream().filter(PlannedUnit::picked).count(), steps.size(), containers, take, next,
                plan.unplaced().stream().map(unit -> unit.product().name() + " (" + unit.product().sku() + ")").toList());
    }

    private static Next next(List<PlannedUnit> units, Locations locations) {
        Product product = units.getFirst().product();
        return new Next(locations.of(product.sku()).toString(), units.size(), product.name());
    }

    private static Take take(List<PlannedUnit> units, List<PlannedUnit> steps, Dimensions inner, Locations locations) {
        PlannedUnit first = units.getFirst();
        int container = first.placement().container();
        List<Placement> targets = units.stream().map(PlannedUnit::placement).toList();
        List<Placement> placed = steps.stream().filter(PlannedUnit::picked).map(PlannedUnit::placement)
                .filter(p -> p.container() == container).toList();

        List<Placement> shown = new ArrayList<>(placed);
        shown.addAll(targets);

        // Back units first, so units nearer the picker cover them, as in reality. The
        // targets' outlines are drawn again at the end so they stay visible behind others.
        List<Box> front = new ArrayList<>();
        shown.stream().sorted(Comparator.comparingInt(Placement::maxY))
                .forEach(p -> front.add(frontBox(p, inner, targets.contains(p) ? "target" : kind(p))));
        targets.forEach(p -> front.add(frontBox(p, inner, "target-outline")));

        // Low units first, so higher units cover them; the target outlines again on top.
        List<Box> top = new ArrayList<>();
        shown.stream().sorted(Comparator.comparingInt(Placement::top))
                .forEach(p -> top.add(topBox(p, targets.contains(p) ? "target" : kind(p))));
        targets.forEach(p -> top.add(topBox(p, "target-outline")));

        List<Block> blocks = new ArrayList<>();
        placed.forEach(p -> blocks.add(Block.of(p, kind(p))));
        targets.forEach(p -> blocks.add(Block.of(p, "target")));
        steps.stream().filter(unit -> !unit.picked())
                .map(PlannedUnit::placement)
                .filter(p -> p.container() == container && !targets.contains(p))
                .forEach(p -> blocks.add(Block.of(p, "planned")));

        Product product = first.product();
        return new Take(first.step(), units.size(), locations.of(product.sku()).toString(), first.containerNumber(),
                product.sku(), product.name(), Labels.size(product.size()), Labels.weight(product.weightGrams()),
                product.fragile(), Labels.loadLimit(product), spots(targets, placed, inner),
                inner.width(), inner.depth(), inner.height(), front, top, Scene.of(inner, blocks));
    }

    private static List<Spot> spots(List<Placement> targets, List<Placement> placed, Dimensions inner) {
        List<Placement> below = new ArrayList<>(placed);
        List<Spot> spots = new ArrayList<>();
        for (Placement p : targets) {
            String where = Where.spot(p, inner);
            Spot last = spots.isEmpty() ? null : spots.getLast();
            if (last != null && last.where().equals(where) && last.turned() == p.turned()) {
                spots.set(spots.size() - 1, new Spot(last.count() + 1, where, last.level(), p.turned()));
            } else {
                spots.add(new Spot(1, where, Where.level(p, below), p.turned()));
            }
            below.add(p);
        }
        return spots;
    }

    private static Box frontBox(Placement p, Dimensions inner, String kind) {
        return new Box(p.x(), inner.height() - p.top(), p.size().width(), p.size().height(), kind,
                p.product().name());
    }

    private static Box topBox(Placement p, String kind) {
        return new Box(p.x(), p.y(), p.size().width(), p.size().depth(), kind, p.product().name());
    }

    private static String kind(Placement p) {
        return p.product().fragile() ? "fragile" : "placed";
    }
}
