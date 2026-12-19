package dev.rollstack.web;

import dev.rollstack.packing.Order;
import dev.rollstack.packing.OrderGenerator;
import dev.rollstack.packing.Packer;
import dev.rollstack.packing.PackingPlan;
import dev.rollstack.packing.PlanValidator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Generates a synthetic order and returns its stacking plan. */
@RestController
@RequestMapping("/api/demo-plans")
class DemoPlanController {

    private final OrderGenerator generator;
    private final Packer packer;

    DemoPlanController(OrderGenerator generator, Packer packer) {
        this.generator = generator;
        this.packer = packer;
    }

    @GetMapping
    PlanResponse plan(
            @RequestParam(defaultValue = "1") @Min(1) @Max(OrderGenerator.MAX_CONTAINERS) int containers,
            @RequestParam(defaultValue = "1") long seed) {
        Order order = generator.generate(containers, seed);
        PackingPlan plan = packer.plan(order.units(), OrderGenerator.MAX_CONTAINERS);
        return PlanResponse.of(order, plan, PlanValidator.violations(plan));
    }
}
