package dev.rollstack.demo;

import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.RoundService;
import dev.rollstack.round.RoundSnapshot;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

/**
 * Starts a few rounds in different states when the database has none, so a fresh install
 * shows every screen. Off by default; turn it on with {@code rollstack.demo.enabled=true}.
 * A database that already holds rounds is never touched.
 *
 * <p>All demo rounds come from the synthetic order generator with fixed seeds, so they are
 * the same on every install and flagged simulated like every other round.
 */
@Component
@ConditionalOnBooleanProperty("rollstack.demo.enabled")
class DemoRounds implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoRounds.class);

    private final RoundService rounds;

    DemoRounds(RoundService rounds) {
        this.rounds = rounds;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!rounds.recent(1).isEmpty()) {
            log.info("Demo rounds skipped: the database already has rounds");
            return;
        }
        List<RoundSnapshot> created = load();
        log.info("Created {} demo rounds", created.size());
    }

    /** Creates the demo rounds, oldest first, and returns them in their final state. */
    List<RoundSnapshot> load() {
        // Completed: every item picked.
        RoundSnapshot completed = pick(rounds.start(2, 7), Integer.MAX_VALUE);

        // Picked part way, then one container marked full and replanned, then picked on.
        RoundSnapshot replanned = pick(rounds.start(4, 56205), 40);
        replanned = rounds.markFull(replanned.round().id(), 2);
        replanned = pick(replanned, 5);

        // About a third picked.
        RoundSnapshot started = rounds.start(3, 42);
        started = pick(started, started.plan().steps().size() / 3);

        // Just started.
        RoundSnapshot fresh = rounds.start(1, 3);
        return List.of(completed, replanned, started, fresh);
    }

    private RoundSnapshot pick(RoundSnapshot round, int count) {
        RoundSnapshot current = round;
        for (int i = 0; i < count; i++) {
            var next = current.plan().nextStep();
            if (next.isEmpty()) {
                break;
            }
            PlannedUnit unit = next.get();
            current = rounds.pick(current.round().id(), current.plan().version(), unit.step());
        }
        return current;
    }
}
