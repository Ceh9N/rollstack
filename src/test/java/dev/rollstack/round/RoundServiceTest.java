package dev.rollstack.round;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.rollstack.TestcontainersConfiguration;
import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.PackingPlan;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.PlanValidator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RoundServiceTest {

    @Autowired
    private RoundService service;

    @Autowired
    private ContainerSpec spec;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void startStoresTheFirstPlanVersionWithEveryUnitPlaced() {
        RoundSnapshot round = service.start(3, 7);

        assertThat(round.round().orderId()).isEqualTo("ORD-3RC-7");
        assertThat(round.round().status()).isEqualTo(RoundStatus.IN_PROGRESS);
        assertThat(round.round().simulated()).isTrue();
        assertThat(round.containers()).extracting(ContainerState::number).containsExactly(1, 2, 3);
        assertThat(round.containers()).allMatch(ContainerState::open);
        assertThat(round.plan().version()).isEqualTo(1);
        assertThat(round.plan().reason()).isEqualTo(PlanReason.INITIAL);
        assertThat(round.plan().unplaced()).isEmpty();
        assertThat(round.plan().steps()).extracting(PlannedUnit::step)
                .containsExactlyElementsOf(range(1, round.plan().steps().size()));
        assertThat(round.plan().nextStep()).map(PlannedUnit::step).contains(1);
        assertThat(violations(round)).isEmpty();
    }

    @Test
    void stepsArePickedInOrderAgainstTheCurrentVersion() {
        long id = service.start(1, 3).round().id();

        assertThatThrownBy(() -> service.pick(id, 1, 2)).hasFieldOrPropertyWithValue("code", "NOT_NEXT_STEP");
        assertThatThrownBy(() -> service.pick(id, 2, 1)).hasFieldOrPropertyWithValue("code", "PLAN_CHANGED");

        RoundSnapshot after = service.pick(id, 1, 1);

        assertThat(after.plan().steps().getFirst().picked()).isTrue();
        assertThat(after.plan().nextStep()).map(PlannedUnit::step).contains(2);
        assertThatThrownBy(() -> service.pick(id, 1, 1)).hasFieldOrPropertyWithValue("code", "NOT_NEXT_STEP");
    }

    @Test
    void pickingTheLastStepCompletesTheRoundAndClosesItsContainers() {
        RoundSnapshot round = service.start(2, 5);
        int steps = round.plan().steps().size();

        for (int step = 1; step <= steps; step++) {
            round = service.pick(round.round().id(), 1, step);
        }

        assertThat(round.round().status()).isEqualTo(RoundStatus.COMPLETED);
        assertThat(round.round().finishedAt()).isNotNull();
        assertThat(round.plan().nextStep()).isEmpty();
        assertThat(round.containers()).extracting(ContainerState::closeReason)
                .containsOnly(CloseReason.ROUND_COMPLETED);
        long roundId = round.round().id();
        assertThatThrownBy(() -> service.pick(roundId, 1, 1)).hasFieldOrPropertyWithValue("code", "ROUND_COMPLETED");
        assertThatThrownBy(() -> service.markFull(roundId, 1)).hasFieldOrPropertyWithValue("code", "ROUND_COMPLETED");
    }

    @Test
    void markingAContainerFullKeepsPickedUnitsAndMovesTheRestToOpenContainers() {
        RoundSnapshot round = service.start(3, 11);
        long id = round.round().id();
        int picked = round.plan().steps().size() / 3;
        for (int step = 1; step <= picked; step++) {
            service.pick(id, 1, step);
        }
        RoundSnapshot before = service.get(id);
        int full = 1;

        RoundSnapshot after = service.markFull(id, full);

        assertThat(after.plan().version()).isEqualTo(2);
        assertThat(after.plan().reason()).isEqualTo(PlanReason.CONTAINER_MARKED_FULL);
        assertThat(after.plan().closedContainer()).isEqualTo(full);
        assertThat(after.containers().getFirst().closeReason()).isEqualTo(CloseReason.MARKED_FULL);
        assertThat(violations(after)).isEmpty();
        assertThat(after.plan().units()).hasSameSizeAs(before.plan().units());

        Map<Long, Placement> was = byUnit(before.plan());
        Map<Long, Placement> now = byUnit(after.plan());
        before.plan().steps().stream().filter(PlannedUnit::picked)
                .forEach(unit -> assertThat(now.get(unit.unitId())).isEqualTo(was.get(unit.unitId())));
        after.plan().steps().stream().filter(unit -> !unit.picked())
                .forEach(unit -> assertThat(unit.containerNumber()).isNotEqualTo(full));
        assertThat(after.plan().steps()).filteredOn(PlannedUnit::picked).hasSize(picked);

        RoundSnapshot first = service.get(id, 1);
        assertThat(byUnit(first.plan())).isEqualTo(was);
        assertThatThrownBy(() -> service.markFull(id, full)).hasFieldOrPropertyWithValue("code", "CONTAINER_CLOSED");
        assertThatThrownBy(() -> service.pick(id, 1, picked + 1)).hasFieldOrPropertyWithValue("code", "PLAN_CHANGED");
    }

    @Test
    void unitsThatFitNowhereAreKeptAsUnplacedAndTheRoundCompletes() {
        RoundSnapshot round = service.start(2, 9);
        long id = round.round().id();
        service.pick(id, 1, 1);
        service.markFull(id, 1);

        RoundSnapshot after = service.markFull(id, 2);

        assertThat(after.round().status()).isEqualTo(RoundStatus.COMPLETED);
        assertThat(after.plan().version()).isEqualTo(3);
        assertThat(after.plan().steps()).hasSize(1).allMatch(PlannedUnit::picked);
        assertThat(after.plan().unplaced()).hasSize(round.plan().units().size() - 1);
        assertThat(after.containers()).extracting(ContainerState::closeReason)
                .containsExactly(CloseReason.MARKED_FULL, CloseReason.MARKED_FULL);
    }

    @Test
    void oldVersionsShowOnlyThePicksMadeWhileTheyWereCurrent() {
        long id = service.start(2, 4).round().id();
        service.pick(id, 1, 1);
        service.markFull(id, 2);
        service.pick(id, 2, service.get(id).plan().nextStep().orElseThrow().step());

        assertThat(service.get(id, 1).plan().units()).filteredOn(PlannedUnit::picked).hasSize(1);
        assertThat(service.get(id, 2).plan().units()).filteredOn(PlannedUnit::picked).hasSize(2);
    }

    @Test
    void unknownRoundsVersionsAndContainersAreNotFound() {
        long id = service.start(1, 2).round().id();

        assertThatThrownBy(() -> service.get(Long.MAX_VALUE)).hasFieldOrPropertyWithValue("code", "ROUND_NOT_FOUND");
        assertThatThrownBy(() -> service.get(id, 2)).hasFieldOrPropertyWithValue("code", "VERSION_NOT_FOUND");
        assertThatThrownBy(() -> service.markFull(id, 2)).hasFieldOrPropertyWithValue("code", "CONTAINER_NOT_FOUND");
    }

    @Test
    void phonesPickingTheSameStepAtOnceRecordItOnce() throws Exception {
        int phones = 4;
        try (ExecutorService pool = Executors.newFixedThreadPool(phones)) {
            for (int attempt = 0; attempt < 10; attempt++) {
                long id = service.start(1, 30 + attempt).round().id();
                CyclicBarrier together = new CyclicBarrier(phones);
                Callable<String> pickFirst = () -> {
                    together.await();
                    try {
                        service.pick(id, 1, 1);
                        return "OK";
                    } catch (RoundException e) {
                        return e.code();
                    }
                };
                List<Future<String>> results = pool.invokeAll(Collections.nCopies(phones, pickFirst));
                List<String> codes = new ArrayList<>();
                for (Future<String> result : results) {
                    codes.add(result.get());
                }

                assertThat(codes).containsOnlyOnce("OK").containsOnly("OK", "NOT_NEXT_STEP");
                assertThat(service.get(id).plan().steps()).filteredOn(PlannedUnit::picked).hasSize(1);
            }
        }
    }

    @Test
    void storedPlansAndPicksCannotBeChanged() {
        long id = service.start(1, 6).round().id();
        service.pick(id, 1, 1);

        assertThatThrownBy(() -> jdbc.sql("update planned_unit set x_mm = 0 where plan_version_id in "
                + "(select id from plan_version where round_id = ?)").param(id).update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from pick where round_id = ?").param(id).update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from plan_version where round_id = ?").param(id).update())
                .hasMessageContaining("append-only");
    }

    @Test
    void recentRoundsComeNewestFirst() {
        long older = service.start(1, 21).round().id();
        long newer = service.start(1, 22).round().id();

        assertThat(service.recent(200)).extracting(Round::id).containsSubsequence(newer, older);
    }

    private List<String> violations(RoundSnapshot round) {
        List<Placement> placements = round.plan().steps().stream().map(PlannedUnit::placement).toList();
        return PlanValidator.violations(new PackingPlan(spec, round.round().containerCount(), placements,
                round.plan().unplaced().stream().map(PlannedUnit::product).toList()));
    }

    private static Map<Long, Placement> byUnit(PlanVersion plan) {
        return plan.steps().stream().collect(Collectors.toMap(PlannedUnit::unitId, PlannedUnit::placement));
    }

    private static List<Integer> range(int from, int to) {
        return IntStream.rangeClosed(from, to).boxed().toList();
    }
}
