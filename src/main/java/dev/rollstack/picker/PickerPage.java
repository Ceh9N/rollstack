package dev.rollstack.picker;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.Product;
import dev.rollstack.round.CloseReason;
import dev.rollstack.round.ContainerState;
import dev.rollstack.round.PlanVersion;
import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.Round;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.round.RoundStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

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
        Current current,
        List<Upcoming> upcoming,
        List<String> unplaced) {

    /** How many later steps the screen lists below the current one. */
    static final int UPCOMING = 3;

    record Container(int number, boolean open, String state, int units, int picked) {
    }

    /**
     * The unit to place now and two drawings of its container, in millimetres:
     * a front view (width x height) and a top view (width x depth, back at the top).
     */
    record Current(int step, int container, String sku, String name, String size, String weight,
                   boolean fragile, boolean turned, String spot, String level,
                   int widthMm, int depthMm, int heightMm, List<Box> front, List<Box> top) {
    }

    /** A rectangle in a drawing. {@code kind} is "placed", "fragile" or "target". */
    record Box(int x, int y, int width, int height, String kind, String label) {
    }

    record Upcoming(int step, int container, String name) {
    }

    /** Open containers other than the one the current step goes into. */
    public List<Container> otherOpenContainers() {
        return containers.stream()
                .filter(Container::open)
                .filter(rc -> current == null || rc.number() != current.container())
                .toList();
    }

    static PickerPage of(RoundSnapshot snapshot, ContainerSpec spec) {
        Round round = snapshot.round();
        PlanVersion plan = snapshot.plan();
        List<PlannedUnit> steps = plan.steps();
        List<Container> containers = snapshot.containers().stream().map(state -> {
            List<PlannedUnit> units = plan.in(state.number());
            return new Container(state.number(), state.open(), state(state), units.size(),
                    (int) units.stream().filter(PlannedUnit::picked).count());
        }).toList();
        boolean completed = round.status() == RoundStatus.COMPLETED;
        List<PlannedUnit> waiting = steps.stream().filter(unit -> !unit.picked()).toList();
        Current current = completed || waiting.isEmpty() ? null : current(waiting.getFirst(), steps, spec.inner());
        List<Upcoming> upcoming = waiting.stream().skip(1).limit(UPCOMING)
                .map(unit -> new Upcoming(unit.step(), unit.containerNumber(), unit.product().name()))
                .toList();
        return new PickerPage(round.id(), round.orderId(), round.simulated(), completed, plan.version(),
                steps.size() - waiting.size(), steps.size(), containers, current, upcoming,
                plan.unplaced().stream().map(unit -> unit.product().name() + " (" + unit.product().sku() + ")").toList());
    }

    private static Current current(PlannedUnit next, List<PlannedUnit> steps, Dimensions inner) {
        Placement target = next.placement();
        List<Placement> placed = steps.stream().filter(PlannedUnit::picked).map(PlannedUnit::placement)
                .filter(p -> p.container() == target.container()).toList();

        List<Box> front = new ArrayList<>();
        // Back units first, so units nearer the picker are drawn over them.
        placed.stream().sorted(Comparator.comparingInt(Placement::y))
                .forEach(p -> front.add(frontBox(p, inner, kind(p))));
        front.add(frontBox(target, inner, "target"));

        List<Box> top = new ArrayList<>();
        // Low units first, so higher units are drawn over them.
        placed.stream().sorted(Comparator.comparingInt(Placement::top))
                .forEach(p -> top.add(topBox(p, kind(p))));
        top.add(topBox(target, "target"));

        Product product = next.product();
        Dimensions size = target.size();
        return new Current(next.step(), next.containerNumber(), product.sku(), product.name(),
                size.width() + " × " + size.depth() + " × " + size.height() + " mm",
                String.format(Locale.ROOT, "%.1f kg", product.weightGrams() / 1000.0),
                product.fragile(), target.turned(), Where.spot(target, inner), Where.level(target, placed),
                inner.width(), inner.depth(), inner.height(), front, top);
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

    private static String state(ContainerState state) {
        if (state.open()) {
            return "Open";
        }
        return state.closeReason() == CloseReason.MARKED_FULL ? "Marked full" : "Done";
    }
}
