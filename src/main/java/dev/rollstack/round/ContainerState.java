package dev.rollstack.round;

import java.time.Instant;

/** A container of a round, numbered from 1. Open while {@code closeReason} is null. */
public record ContainerState(int number, Instant closedAt, CloseReason closeReason) {

    public boolean open() {
        return closeReason == null;
    }
}
