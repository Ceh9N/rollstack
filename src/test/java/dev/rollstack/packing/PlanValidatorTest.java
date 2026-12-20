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
    void loadsPassDownAndAreSharedBetweenSupports() {
        Product tray = new Product("TRAY", "Tray", new Dimensions(200, 300, 100), 2_000, true, 3_000);
        Product board = box("BOARD", 400, 300, 50, 4_000, false);
        Product box = box("BOX", 200, 300, 100, 1_000, false);

        // The board rests half on each tray: 2 kg each, within the 3 kg limit.
        assertThat(check(at(tray, 0, 0, 0), at(tray, 200, 0, 0), at(board, 0, 0, 100))).isEmpty();
        // A box on the board makes 5 kg, 2.5 kg per tray: still within the limit.
        assertThat(check(at(tray, 0, 0, 0), at(tray, 200, 0, 0), at(board, 0, 0, 100), at(box, 0, 0, 150)))
                .isEmpty();
        // Three boxes make 7 kg on the board, 3.5 kg per tray: over the limit.
        assertThat(check(at(tray, 0, 0, 0), at(tray, 200, 0, 0), at(board, 0, 0, 100),
                at(box, 0, 0, 150), at(box, 0, 0, 250), at(box, 0, 0, 350)))
                .hasSize(2)
                .allMatch(v -> v.equals("TRAY in container 1 carries 3.5 kg, more than its limit of 3.0 kg"));
    }

    @Test
    void reportsEachBrokenRule() {
        Product base = box("BASE", 400, 300, 100, 5_000, false);
        Product eggs = box("EGGS", 400, 300, 100, 2_000, true);
        assertThat(check(at(base, 0, 0, 0), at(base, 200, 0, 50))).anyMatch(v -> v.contains("overlaps"));
        assertThat(check(at(base, 400, 0, 0))).anyMatch(v -> v.contains("sticks out"));
        assertThat(check(at(base, 0, 0, 0), at(base, 200, 0, 100))).anyMatch(v -> v.contains("too little support"));
        assertThat(check(at(base, 0, 0, 50))).anyMatch(v -> v.contains("too little support"));
        assertThat(check(at(eggs, 0, 0, 0), at(base, 0, 0, 100)))
                .contains("EGGS in container 1 carries 5.0 kg, more than its limit of 0.0 kg");
        Product heavy = box("HEAVY", 100, 100, 100, 200_000, false);
        assertThat(check(at(heavy, 0, 0, 0), at(heavy, 100, 0, 0))).anyMatch(v -> v.contains("overloaded"));
        Placement lying = new Placement(0, base, 0, 0, 0, new Dimensions(100, 300, 400), false);
        assertThat(check(lying)).anyMatch(v -> v.contains("not upright"));
    }
}
