package dev.rollstack.round;

import java.util.List;

/** A round with its containers and one plan version. */
public record RoundSnapshot(Round round, List<ContainerState> containers, PlanVersion plan) {

    public RoundSnapshot {
        containers = List.copyOf(containers);
    }

    public boolean latest() {
        return plan.version() == round.latestVersion();
    }
}
