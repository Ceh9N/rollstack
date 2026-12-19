package dev.rollstack.round;

import java.time.Instant;

/**
 * A picking round. No picker identity is stored.
 *
 * @param simulated true for rounds built from generated orders
 */
public record Round(
        long id,
        String orderId,
        long seed,
        int containerCount,
        RoundStatus status,
        boolean simulated,
        Instant startedAt,
        Instant finishedAt,
        int latestVersion) {
}
