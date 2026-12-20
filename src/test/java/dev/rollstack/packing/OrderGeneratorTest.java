package dev.rollstack.packing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class OrderGeneratorTest {

    private final Packer packer = new Packer(ContainerSpec.DEFAULT);
    private final OrderGenerator generator = new OrderGenerator(SyntheticCatalogue.PRODUCTS, packer);

    static Stream<Arguments> containersAndSeeds() {
        return IntStream.rangeClosed(1, OrderGenerator.MAX_CONTAINERS).boxed()
                .flatMap(c -> LongStream.rangeClosed(1, 12).mapToObj(seed -> Arguments.of(c, seed)));
    }

    @ParameterizedTest(name = "{0} containers, seed {1}")
    @MethodSource("containersAndSeeds")
    void ordersNeedExactlyTheRequestedContainersAndPackValidly(int containers, long seed) {
        Order order = generator.generate(containers, seed);
        // Planned as a round plans it: into at most the requested containers.
        PackingPlan plan = packer.plan(order.units(), containers);
        assertThat(plan.containerCount()).isEqualTo(containers);
        // Allowing more containers never makes the plan use more than it needs.
        assertThat(packer.plan(order.units(), OrderGenerator.MAX_CONTAINERS).containerCount()).isEqualTo(containers);
        assertThat(plan.unplaced()).isEmpty();
        assertThat(plan.placements()).hasSize(order.unitCount());
        assertThat(PlanValidator.violations(plan)).isEmpty();
        long capacity = ContainerSpec.DEFAULT.inner().volume();
        long used = 0;
        for (int c = 0; c < containers; c++) {
            assertThat(plan.usedVolume(c)).as("container %d is not half empty", c + 1).isGreaterThan(capacity * 4 / 10);
            used += plan.usedVolume(c);
        }
        // The packer fills about 70% of a container; orders should use most of that room.
        assertThat(used).as("volume used").isGreaterThan(capacity * containers * 55 / 100);
    }

    @Test
    void sameSeedGivesTheSameOrder() {
        assertThat(generator.generate(2, 42)).isEqualTo(generator.generate(2, 42));
        assertThat(generator.generate(2, 42)).isNotEqualTo(generator.generate(2, 43));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 5})
    void rejectsUnsupportedContainerCounts(int containers) {
        assertThatThrownBy(() -> generator.generate(containers, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
