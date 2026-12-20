package dev.rollstack.packing;

import static dev.rollstack.packing.TestProducts.box;
import static dev.rollstack.packing.TestProducts.find;
import static dev.rollstack.packing.TestProducts.mixedUnits;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PackerTest {

    private static final ContainerSpec SPEC = ContainerSpec.DEFAULT;
    private final Packer packer = new Packer(SPEC);

    @Test
    void emptyOrderNeedsNoContainer() {
        PackingPlan plan = packer.plan(List.of(), 4);
        assertThat(plan.containerCount()).isZero();
        assertThat(plan.placements()).isEmpty();
    }

    @Test
    void firstUnitGoesToTheBackLeftFloorCorner() {
        PackingPlan plan = packer.plan(List.of(box("A", 300, 200, 100, 1_000, false)), 4);
        Placement placement = plan.placements().getFirst();
        assertThat(List.of(placement.container(), placement.x(), placement.y(), placement.z())).containsOnly(0);
    }

    @Test
    void weightLimitOpensAnotherContainer() {
        List<Product> units = Collections.nCopies(30, find("WATER-6X1500"));
        PackingPlan plan = packer.plan(units, 4);
        assertThat(30 * 9_300).isGreaterThan(SPEC.maxPayloadGrams());
        assertThat(plan.containerCount()).isEqualTo(2);
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void unitIsTurnedWhenOnlyThatFits() {
        PackingPlan plan = packer.plan(List.of(box("LONG", 300, 650, 100, 1_000, false)), 1);
        Placement placement = plan.placements().getFirst();
        assertThat(placement.turned()).isTrue();
        assertThat(placement.size()).isEqualTo(new Dimensions(650, 300, 100));
    }

    @Test
    void unitThatNeverFitsIsReportedNotDropped() {
        Product tooTall = box("TALL", 100, 100, 1_600, 1_000, false);
        Product tooHeavy = box("HEAVY", 100, 100, 100, 300_000, false);
        PackingPlan plan = packer.plan(List.of(tooTall, tooHeavy, box("OK", 100, 100, 100, 1_000, false)), 4);
        assertThat(plan.unplaced()).containsExactlyInAnyOrder(tooTall, tooHeavy);
        assertThat(plan.placements()).hasSize(1);
    }

    @Test
    void unitsThatDoNotFitTheContainerLimitAreUnplaced() {
        List<Product> units = Collections.nCopies(40, find("WATER-6X1500"));
        PackingPlan plan = packer.plan(units, 1);
        assertThat(plan.containerCount()).isEqualTo(1);
        assertThat(plan.unplaced()).isNotEmpty();
        assertThat(plan.placements().size() + plan.unplaced().size()).isEqualTo(40);
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void fragileUnitsKeepWithinTheirLoadLimitsAndHeavyUnitsStayLow() {
        List<Product> units = new ArrayList<>();
        units.addAll(Collections.nCopies(6, find("EGGS-6X10")));
        units.addAll(Collections.nCopies(10, find("SODA-24X330")));
        units.addAll(Collections.nCopies(6, find("CEREAL-6")));
        PackingPlan plan = packer.plan(units, 4);
        assertThat(PlanValidator.violations(plan)).isEmpty();
        Placement heaviest = plan.placements().stream()
                .max(Comparator.comparingInt(Placement::weightGrams)).orElseThrow();
        assertThat(heaviest.z()).isZero();
    }

    @Test
    void fragileUnitNeverSlidesUnderAnOverhang() {
        // The long board rests on the block and overhangs a gap exactly as high as the eggs.
        Product block = box("BLOCK", 300, 600, 180, 9_000, false);
        Product board = box("BOARD", 600, 600, 50, 8_000, false);
        Product eggs = box("EGGS", 300, 600, 180, 1_000, true);
        ContainerSpec narrow = new ContainerSpec(new Dimensions(600, 600, 400), 250_000, 50);
        PackingPlan plan = new Packer(narrow).plan(List.of(block, board, eggs), 1);
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void heavyUnitsAreSpreadOverTheFloorOfEveryContainer() {
        // Filling one container after the other would stack all the water in container 1.
        List<Product> units = new ArrayList<>(Collections.nCopies(24, find("WATER-6X1500")));
        units.addAll(Collections.nCopies(10, find("KITCHEN-ROLL-8")));
        PackingPlan plan = packer.plan(units, 4);
        assertThat(plan.containerCount()).isGreaterThan(1);
        for (int c = 0; c < plan.containerCount(); c++) {
            int container = c;
            assertThat(plan.in(c)).as("container %d floor", c + 1)
                    .anyMatch(p -> p.container() == container && p.z() == 0 && p.product().sku().startsWith("WATER"));
        }
        assertThat(plan.unplaced()).isEmpty();
        assertThat(PlanValidator.violations(plan)).isEmpty();
    }

    @Test
    void stackingOrderPlacesSupportBeforeWhatRestsOnIt() {
        List<Placement> order3 = packer.plan(mixedUnits(), 4).stackingOrder();
        for (int i = 0; i < order3.size(); i++) {
            Placement upper = order3.get(i);
            for (int j = i + 1; j < order3.size(); j++) {
                Placement later = order3.get(j);
                boolean supportsUpper = later.container() == upper.container() && later.top() == upper.z()
                        && later.footprintOverlap(upper.x(), upper.y(), upper.size().width(), upper.size().depth()) > 0;
                assertThat(supportsUpper).as("%s placed after the unit it supports", later.product().sku()).isFalse();
            }
        }
    }

    @Test
    void replanKeepsPlacedUnitsAndAvoidsClosedContainers() {
        PackingPlan plan = packer.plan(mixedUnits(), 4);
        assertThat(plan.containerCount()).isGreaterThan(1);
        List<Placement> sequence = plan.stackingOrder();
        int picked = sequence.size() / 2;
        List<Placement> placed = sequence.subList(0, picked);
        List<Placement> waiting = sequence.subList(picked, sequence.size());

        // The picker marks container 1 as full: its waiting units need a new place.
        List<Placement> kept = new ArrayList<>(placed);
        List<Product> moved = new ArrayList<>();
        for (Placement p : waiting) {
            if (p.container() == 0) {
                moved.add(p.product());
            } else {
                kept.add(p);
            }
        }
        assertThat(moved).isNotEmpty();

        PackingPlan replan = packer.replan(kept, plan.containerCount(), Set.of(0), moved);

        assertThat(PlanValidator.violations(replan)).isEmpty();
        assertThat(replan.placements()).containsAll(kept);
        List<Placement> added = replan.placements().stream().filter(p -> !kept.contains(p)).toList();
        assertThat(added).noneMatch(p -> p.container() == 0);
        assertThat(added.size() + replan.unplaced().size()).isEqualTo(moved.size());
    }

    @Test
    void replanWithEveryContainerClosedLeavesUnitsUnplaced() {
        Product unit = box("A", 100, 100, 100, 1_000, false);
        PackingPlan replan = packer.replan(List.of(), 2, Set.of(0, 1), List.of(unit));
        assertThat(replan.unplaced()).containsExactly(unit);
    }

    @Test
    void samePlanForTheSameUnits() {
        List<Product> reversed = new ArrayList<>(mixedUnits());
        Collections.reverse(reversed);
        assertThat(packer.plan(reversed, 4).stackingOrder()).isEqualTo(packer.plan(mixedUnits(), 4).stackingOrder());
    }
}
