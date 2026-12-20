package dev.rollstack.demo;

import static org.assertj.core.api.Assertions.assertThat;

import dev.rollstack.TestcontainersConfiguration;
import dev.rollstack.round.PlanReason;
import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.RoundService;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.round.RoundStatus;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = "rollstack.demo.enabled=true")
@Import(TestcontainersConfiguration.class)
class DemoRoundsTest {

    @Autowired
    private DemoRounds demo;

    @Autowired
    private RoundService rounds;

    @Test
    void demoRoundsCoverEveryStateAndAreSimulated() {
        List<RoundSnapshot> created = demo.load();

        RoundSnapshot completed = created.get(0);
        assertThat(completed.round().status()).isEqualTo(RoundStatus.COMPLETED);

        RoundSnapshot replanned = created.get(1);
        assertThat(replanned.plan().version()).isEqualTo(2);
        assertThat(replanned.plan().reason()).isEqualTo(PlanReason.CONTAINER_MARKED_FULL);
        assertThat(replanned.containers().get(1).open()).isFalse();

        RoundSnapshot started = created.get(2);
        long picked = started.plan().steps().stream().filter(PlannedUnit::picked).count();
        assertThat(picked).isEqualTo(started.plan().steps().size() / 3);

        RoundSnapshot fresh = created.get(3);
        assertThat(fresh.plan().steps()).noneMatch(PlannedUnit::picked);
        // A new round's order always fits its containers.
        assertThat(fresh.plan().unplaced()).isEmpty();
        assertThat(started.plan().unplaced()).isEmpty();

        assertThat(created).allMatch(round -> round.round().simulated());
    }

    @Test
    void neverAddsRoundsToADatabaseThatHasSome() {
        int before = rounds.recent(200).size();
        assertThat(before).isPositive(); // At least the rounds created on startup.

        demo.run(new DefaultApplicationArguments());

        assertThat(rounds.recent(200)).hasSize(before);
    }
}
