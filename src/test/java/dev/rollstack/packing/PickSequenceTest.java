package dev.rollstack.packing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PickSequenceTest {

    private static final ContainerSpec SPEC = ContainerSpec.DEFAULT;
    private static final Product WATER = new Product("W", "Water", new Dimensions(300, 300, 300), 9_000, false);
    private static final Product FLOUR = new Product("F", "Flour", new Dimensions(300, 300, 300), 5_000, false);

    private final Packer packer = new Packer(SPEC);

    @Test
    void unitsOfOneProductComeTogether() {
        // Layer by layer this would alternate: water, flour, water, flour.
        Placement water1 = new Placement(0, WATER, 0, 0, 0, WATER.size(), false);
        Placement water2 = new Placement(0, WATER, 0, 0, 300, WATER.size(), false);
        Placement flour1 = new Placement(0, FLOUR, 300, 0, 0, FLOUR.size(), false);
        Placement flour2 = new Placement(0, FLOUR, 300, 0, 300, FLOUR.size(), false);

        assertThat(PickSequence.of(plan(water1, water2, flour1, flour2), List.of()))
                .containsExactly(water1, water2, flour1, flour2);
    }

    @Test
    void aUnitWaitsForWhatIsBehindIt() {
        Placement behind = new Placement(0, FLOUR, 0, 0, 0, FLOUR.size(), false);
        Placement front1 = new Placement(0, WATER, 0, 300, 0, WATER.size(), false);
        Placement front2 = new Placement(0, WATER, 0, 300, 300, WATER.size(), false);

        assertThat(PickSequence.of(plan(front1, front2, behind), List.of()))
                .containsExactly(behind, front1, front2);
    }

    @Test
    void generatedPlansKeepEveryUnitReachableAndNeedFewerTakes() {
        OrderGenerator generator = new OrderGenerator(SyntheticCatalogue.PRODUCTS, packer);
        int units = 0;
        int takes = 0;
        int layered = 0;
        for (int containers = 1; containers <= 4; containers++) {
            for (long seed = 1; seed <= 5; seed++) {
                PackingPlan plan = packer.plan(generator.generate(containers, seed).units(), containers);
                List<Placement> sequence = PickSequence.of(plan, List.of());

                assertThat(sequence).containsExactlyInAnyOrderElementsOf(plan.placements());
                assertReachable(sequence);
                units += sequence.size();
                takes += takes(sequence);
                layered += takes(plan.stackingOrder());
            }
        }
        System.out.printf("Picking: %d units in %d takes, against %d layer by layer%n", units, takes, layered);
        assertThat(takes).isLessThan(layered * 3 / 4);
    }

    @Test
    void pickedUnitsComeFirst() {
        PackingPlan plan = packer.plan(new OrderGenerator(SyntheticCatalogue.PRODUCTS, packer).generate(2, 7).units(), 2);
        Set<Placement> picked = new HashSet<>(PickSequence.of(plan, List.of()).subList(0, 10));

        assertThat(PickSequence.of(plan, picked).subList(0, 10)).containsExactlyInAnyOrderElementsOf(picked);
    }

    private static void assertReachable(List<Placement> sequence) {
        for (int i = 0; i < sequence.size(); i++) {
            Placement unit = sequence.get(i);
            assertThat(sequence.subList(i + 1, sequence.size())).noneMatch(later ->
                    later.container() == unit.container()
                            && later.x() < unit.maxX() && unit.x() < later.maxX()
                            && (later.y() < unit.maxY() && unit.y() < later.maxY() && later.top() <= unit.z()
                                    || later.maxY() <= unit.y() && later.z() <= unit.z()));
        }
    }

    private static int takes(List<Placement> sequence) {
        int takes = 1;
        for (int i = 1; i < sequence.size(); i++) {
            takes += PickSequence.sameTake(sequence.get(i - 1), sequence.get(i)) ? 0 : 1;
        }
        return takes;
    }

    private static PackingPlan plan(Placement... placements) {
        return new PackingPlan(SPEC, 1, List.of(placements), List.of());
    }
}
