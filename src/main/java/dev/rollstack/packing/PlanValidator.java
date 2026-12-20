package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.List;

/** Checks a plan against the physical rules, independently of how it was built. */
public final class PlanValidator {

    private PlanValidator() {
    }

    /** Human-readable rule violations. An empty list means the plan is valid. */
    public static List<String> violations(PackingPlan plan) {
        ContainerSpec spec = plan.spec();
        Dimensions inner = spec.inner();
        List<String> problems = new ArrayList<>();
        List<Placement> all = plan.placements();
        for (Placement p : all) {
            String name = p.product().sku() + " in container " + (p.container() + 1);
            if (p.container() >= plan.containerCount()) {
                problems.add(name + " is outside the plan's containers");
            }
            if (p.maxX() > inner.width() || p.maxY() > inner.depth() || p.top() > inner.height()) {
                problems.add(name + " sticks out of the container");
            }
            Dimensions own = p.product().size();
            if (!p.size().equals(p.turned() ? own.turned() : own)) {
                problems.add(name + " is not upright");
            }
            long supported = 0;
            for (Placement other : all) {
                if (other == p) {
                    continue;
                }
                if (p.overlaps(other)) {
                    problems.add(name + " overlaps " + other.product().sku());
                }
                if (other.container() == p.container() && p.z() > 0 && other.top() == p.z()) {
                    long area = other.footprintOverlap(p.x(), p.y(), p.size().width(), p.size().depth());
                    supported += area;
                }
            }
            if (p.z() > 0 && supported * 100 < p.size().baseArea() * spec.minSupportPercent()) {
                problems.add(name + " has too little support");
            }
        }
        Loads.carried(all).forEach((unit, grams) -> {
            if (!Loads.within(unit, grams)) {
                problems.add(unit.product().sku() + " in container " + (unit.container() + 1) + " carries "
                        + kilos(grams) + ", more than its limit of " + kilos(unit.product().maxLoadOnTopGrams()));
            }
        });
        for (int c = 0; c < plan.containerCount(); c++) {
            if (plan.loadGrams(c) > spec.maxPayloadGrams()) {
                problems.add("Container " + (c + 1) + " is overloaded");
            }
        }
        return problems;
    }

    private static String kilos(double grams) {
        return String.format(java.util.Locale.ROOT, "%.1f kg", grams / 1000);
    }
}
