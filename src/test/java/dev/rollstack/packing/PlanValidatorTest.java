package dev.rollstack.packing;

import static dev.rollstack.packing.TestProducts.box;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PlanValidatorTest {

    private static final ContainerSpec SPEC = ContainerSpec.DEFAULT;

    private static Placement at(Product product, int x, int y, int z) {
        return new Placement(0, product, x, y, z, product.size(), false);
    }

    private static List<String> check(Placement... placements) {
        return PlanValidator.violations(new PackingPlan(SPEC, 1, List.of(placements), List.of()));
    }

    @Test
    void acceptsAStableStack() {
        Product base = box("BASE", 400, 300, 100, 5_000, false);
        assertThat(check(at(base, 0, 0, 0), at(base, 0, 0, 100))).isEmpty();
    }

    @Test
    void reportsEachBrokenRule() {
        Product base = box("BASE", 400, 300, 100, 5_000, false);
        Product eggs = box("EGGS", 400, 300, 100, 2_000, true);
        assertThat(check(at(base, 0, 0, 0), at(base, 200, 0, 50))).anyMatch(v -> v.contains("overlaps"));
        assertThat(check(at(base, 400, 0, 0))).anyMatch(v -> v.contains("sticks out"));
        assertThat(check(at(base, 0, 0, 0), at(base, 200, 0, 100))).anyMatch(v -> v.contains("too little support"));
        assertThat(check(at(base, 0, 0, 50))).anyMatch(v -> v.contains("too little support"));
        assertThat(check(at(eggs, 0, 0, 0), at(base, 0, 0, 100))).anyMatch(v -> v.contains("rests on fragile"));
        Product heavy = box("HEAVY", 100, 100, 100, 200_000, false);
        assertThat(check(at(heavy, 0, 0, 0), at(heavy, 100, 0, 0))).anyMatch(v -> v.contains("overloaded"));
        Placement lying = new Placement(0, base, 0, 0, 0, new Dimensions(100, 300, 400), false);
        assertThat(check(lying)).anyMatch(v -> v.contains("not upright"));
    }
}
