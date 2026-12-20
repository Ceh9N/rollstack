package dev.rollstack.packing;

import static dev.rollstack.packing.TestProducts.box;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class ColumnPlannerTest {

    private final Packer packer = new Packer(ContainerSpec.DEFAULT);

    @Test
    void identicalCasesBecomeFullHeightColumnsOnAFullFloor() {
        // 350 x 300 x 150: four fit on the 700 x 600 floor and ten fit under 1500 mm.
        Product crate = box("CRATE", 350, 300, 150, 4_000, false);

        PackingPlan plan = packer.plan(Collections.nCopies(40, crate), 4);

        assertThat(plan.containerCount()).isEqualTo(1);
        assertThat(plan.unplaced()).isEmpty();
        assertThat(plan.usedVolume(0)).isEqualTo(ContainerSpec.DEFAULT.inner().volume());
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void fragileTraysStackOnlyAsFarAsTheirLoadLimitAllows() {
        // Each tray weighs 2 kg and carries at most 4 kg: three high, never four.
        Product tray = new Product("TRAY", "Tray", new Dimensions(700, 600, 100), 2_000, true, 4_000);

        PackingPlan plan = packer.plan(Collections.nCopies(6, tray), 4);

        assertThat(plan.containerCount()).isEqualTo(2);
        assertThat(plan.placements()).allMatch(p -> p.z() <= 200);
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void unitsWithALoadLimitEndUpAboveSturdyOnes() {
        Product eggs = TestProducts.find("EGGS-6X10");
        Product cans = TestProducts.find("TOMATO-CAN-12");
        List<Product> units = new ArrayList<>(Collections.nCopies(8, cans));
        units.addAll(Collections.nCopies(4, eggs));

        PackingPlan plan = packer.plan(units, 4);

        // Eight cans make two full floors of columns; every tray of eggs goes on top of them.
        assertThat(plan.containerCount()).isEqualTo(1);
        assertThat(plan.placements()).filteredOn(p -> p.product().equals(eggs)).allMatch(p -> p.z() > 0);
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void heavyOrdersAreSpreadSoContainersCarrySimilarLoads() {
        Product water = TestProducts.find("WATER-6X1500");
        Product rolls = TestProducts.find("KITCHEN-ROLL-8");
        List<Product> units = new ArrayList<>(Collections.nCopies(30, water));
        units.addAll(Collections.nCopies(20, rolls));

        PackingPlan plan = packer.plan(units, 4);

        assertThat(plan.containerCount()).isGreaterThan(1);
        int lightest = Integer.MAX_VALUE;
        int heaviest = 0;
        for (int c = 0; c < plan.containerCount(); c++) {
            lightest = Math.min(lightest, plan.loadGrams(c));
            heaviest = Math.max(heaviest, plan.loadGrams(c));
        }
        // Units move in whole columns, so loads cannot match exactly: within 10% of the total.
        int total = units.stream().mapToInt(Product::weightGrams).sum();
        assertThat(heaviest - lightest).isLessThanOrEqualTo(total / 10);
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }
}
