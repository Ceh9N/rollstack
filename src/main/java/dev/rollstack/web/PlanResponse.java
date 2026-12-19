package dev.rollstack.web;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.Order;
import dev.rollstack.packing.PackingPlan;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.Product;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** JSON view of a plan. Containers are numbered from 1, like on the warehouse floor. */
record PlanResponse(
        String orderId,
        int unitCount,
        ContainerSpecView container,
        List<ContainerView> containers,
        List<StepView> steps,
        List<String> unplacedSkus,
        List<String> violations) {

    record ContainerSpecView(int widthMm, int depthMm, int heightMm, int maxPayloadGrams, int minSupportPercent) {

        static ContainerSpecView of(ContainerSpec spec) {
            return new ContainerSpecView(spec.inner().width(), spec.inner().depth(), spec.inner().height(),
                    spec.maxPayloadGrams(), spec.minSupportPercent());
        }
    }

    record ContainerView(int number, int units, int loadGrams, int volumeFillPercent) {
    }

    record StepView(int step, int container, String sku, String name, int x, int y, int z,
                    int widthMm, int depthMm, int heightMm, int weightGrams, boolean fragile, boolean turned) {
    }

    static PlanResponse of(Order order, PackingPlan plan, List<String> violations) {
        ContainerSpec spec = plan.spec();
        long capacity = spec.inner().volume();
        List<ContainerView> containers = IntStream.range(0, plan.containerCount())
                .mapToObj(c -> new ContainerView(c + 1, plan.in(c).size(), plan.loadGrams(c),
                        (int) Math.round(100.0 * plan.usedVolume(c) / capacity)))
                .toList();
        List<StepView> steps = new ArrayList<>();
        for (Placement p : plan.stackingOrder()) {
            Product product = p.product();
            steps.add(new StepView(steps.size() + 1, p.container() + 1, product.sku(), product.name(),
                    p.x(), p.y(), p.z(), p.size().width(), p.size().depth(), p.size().height(),
                    product.weightGrams(), product.fragile(), p.turned()));
        }
        return new PlanResponse(order.id(), order.unitCount(),
                ContainerSpecView.of(spec),
                containers, steps, plan.unplaced().stream().map(Product::sku).toList(), violations);
    }
}
