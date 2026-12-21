package dev.rollstack.round;

import dev.rollstack.packing.Order;
import dev.rollstack.packing.OrderGenerator;
import dev.rollstack.packing.Packer;
import dev.rollstack.packing.PackingPlan;
import dev.rollstack.packing.PickSequence;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.PlanValidator;
import dev.rollstack.packing.Product;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starts rounds, records picks and plans again when a container is marked full.
 *
 * <p>Every change locks the round row first, so two phones acting on one round
 * cannot interleave. A pick names the plan version it was made on: a phone showing
 * an old plan gets a conflict instead of recording a unit in the wrong place.
 */
@Service
public class RoundService {

    private final RoundRepository rounds;
    private final OrderGenerator generator;
    private final Packer packer;
    private final Clock clock;

    RoundService(RoundRepository rounds, OrderGenerator generator, Packer packer, Clock clock) {
        this.rounds = rounds;
        this.generator = generator;
        this.packer = packer;
        this.clock = clock;
    }

    /** Generates an order for the given number of containers and stores its first plan. */
    @Transactional
    public RoundSnapshot start(int containers, long seed) {
        Order order;
        try {
            order = generator.generate(containers, seed);
        } catch (IllegalStateException e) {
            throw RoundException.unprocessable("ORDER_NOT_GENERATED",
                    "No order for " + containers + " containers could be generated with seed " + seed);
        }
        PackingPlan plan = checked(packer.plan(order.units(), containers));
        Instant now = clock.instant();
        long roundId = rounds.insertRound(order.id(), seed, containers, now);
        Map<Product, Deque<Long>> unitIds = new HashMap<>();
        for (Product unit : order.units()) {
            unitIds.computeIfAbsent(unit, p -> new ArrayDeque<>()).add(rounds.insertUnit(roundId, unit));
        }
        long versionId = rounds.insertVersion(roundId, 1, PlanReason.INITIAL, null, now);
        save(versionId, plan, Map.of(), unitIds);
        if (plan.placements().isEmpty()) {
            rounds.complete(roundId, now);
        }
        return snapshot(roundId);
    }

    @Transactional(readOnly = true)
    public RoundSnapshot get(long roundId) {
        return snapshot(roundId);
    }

    @Transactional(readOnly = true)
    public RoundSnapshot get(long roundId, int version) {
        Round round = rounds.find(roundId).orElseThrow(() -> roundNotFound(roundId));
        PlanVersion plan = rounds.plan(roundId, version).orElseThrow(() -> RoundException.notFound(
                "VERSION_NOT_FOUND", "Round " + roundId + " has no plan version " + version));
        return new RoundSnapshot(round, rounds.containers(roundId), plan);
    }

    @Transactional(readOnly = true)
    public List<Round> recent(int limit) {
        return rounds.recent(limit);
    }

    /** Records that the picker placed the unit of {@code step}. */
    @Transactional
    public RoundSnapshot pick(long roundId, int version, int step) {
        return pick(roundId, version, step, 1);
    }

    /**
     * Records that the picker placed {@code count} units of the current take, starting at
     * {@code step}. Steps are picked in order, so every unit's support is in place before
     * the unit itself.
     */
    @Transactional
    public RoundSnapshot pick(long roundId, int version, int step, int count) {
        Round round = lockInProgress(roundId);
        if (version != round.latestVersion()) {
            throw RoundException.conflict("PLAN_CHANGED",
                    "The plan changed to version " + round.latestVersion() + ". Reload it before picking.");
        }
        PlanVersion plan = currentPlan(round);
        List<PlannedUnit> take = plan.nextTake();
        int next = take.getFirst().step();
        if (next != step) {
            throw RoundException.conflict("NOT_NEXT_STEP", "Step " + next + " comes next, not step " + step);
        }
        if (count < 1 || count > take.size()) {
            throw RoundException.unprocessable("INVALID_COUNT",
                    "Between 1 and " + take.size() + " units can be placed now, not " + count);
        }
        Instant now = clock.instant();
        for (PlannedUnit unit : take.subList(0, count)) {
            rounds.insertPick(unit.unitId(), roundId, plan.id(), unit.containerNumber(), now);
        }
        boolean lastSteps = plan.steps().stream().filter(unit -> !unit.picked()).count() == count;
        if (lastSteps) {
            rounds.complete(roundId, now);
        }
        return snapshot(roundId);
    }

    /**
     * Closes a container the picker says is full. Units already picked stay where they
     * are; the rest are planned again into containers that are still open, as a new
     * plan version. Units that fit nowhere are listed in the plan, never dropped.
     */
    @Transactional
    public RoundSnapshot markFull(long roundId, int containerNumber) {
        Round round = lockInProgress(roundId);
        List<ContainerState> containers = rounds.containers(roundId);
        ContainerState container = containers.stream().filter(c -> c.number() == containerNumber).findFirst()
                .orElseThrow(() -> RoundException.notFound("CONTAINER_NOT_FOUND",
                        "Round " + roundId + " has no container " + containerNumber));
        if (!container.open()) {
            throw RoundException.conflict("CONTAINER_CLOSED", "Container " + containerNumber + " is already closed");
        }
        Instant now = clock.instant();
        rounds.closeContainer(roundId, containerNumber, CloseReason.MARKED_FULL, now);

        PlanVersion current = currentPlan(round);
        Map<Placement, Long> kept = new HashMap<>();
        Map<Product, Deque<Long>> remaining = new HashMap<>();
        for (PlannedUnit unit : current.units()) {
            if (unit.picked()) {
                kept.put(unit.placement(), unit.unitId());
            } else {
                remaining.computeIfAbsent(unit.product(), p -> new ArrayDeque<>()).add(unit.unitId());
            }
        }
        Set<Integer> closed = containers.stream()
                .filter(c -> !c.open() || c.number() == containerNumber)
                .map(c -> c.number() - 1)
                .collect(Collectors.toSet());
        List<Placement> keptPlacements = current.steps().stream()
                .filter(PlannedUnit::picked).map(PlannedUnit::placement).toList();
        List<Placement> pending = current.steps().stream()
                .filter(unit -> !unit.picked()).map(PlannedUnit::placement).toList();
        List<Product> waiting = current.unplaced().stream().map(PlannedUnit::product).toList();
        PackingPlan plan = checked(packer.replan(keptPlacements, pending, waiting, round.containerCount(), closed));

        long versionId = rounds.insertVersion(roundId, round.latestVersion() + 1,
                PlanReason.CONTAINER_MARKED_FULL, containerNumber, now);
        save(versionId, plan, kept, remaining);
        if (plan.placements().size() == keptPlacements.size()) {
            rounds.complete(roundId, now);
        }
        return snapshot(roundId);
    }

    private void save(long versionId, PackingPlan plan, Map<Placement, Long> kept, Map<Product, Deque<Long>> free) {
        int step = 1;
        for (Placement placement : PickSequence.of(plan, kept.keySet())) {
            Long unitId = kept.get(placement);
            if (unitId == null) {
                unitId = free.get(placement.product()).pop();
            }
            rounds.insertPlaced(versionId, unitId, step++, placement);
        }
        for (Product product : plan.unplaced()) {
            rounds.insertUnplaced(versionId, free.get(product).pop());
        }
    }

    /** A plan that breaks a stacking rule is a bug in the engine: never store it. */
    private static PackingPlan checked(PackingPlan plan) {
        List<String> violations = PlanValidator.violations(plan);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("The engine made an invalid plan: " + violations);
        }
        return plan;
    }

    private Round lockInProgress(long roundId) {
        Round round = rounds.lock(roundId).orElseThrow(() -> roundNotFound(roundId));
        if (round.status() == RoundStatus.COMPLETED) {
            throw RoundException.conflict("ROUND_COMPLETED", "Round " + roundId + " is already completed");
        }
        return round;
    }

    private PlanVersion currentPlan(Round round) {
        return rounds.plan(round.id(), round.latestVersion()).orElseThrow();
    }

    private RoundSnapshot snapshot(long roundId) {
        Round round = rounds.find(roundId).orElseThrow(() -> roundNotFound(roundId));
        return new RoundSnapshot(round, rounds.containers(roundId), currentPlan(round));
    }

    private static RoundException roundNotFound(long roundId) {
        return RoundException.notFound("ROUND_NOT_FOUND", "There is no round " + roundId);
    }
}
