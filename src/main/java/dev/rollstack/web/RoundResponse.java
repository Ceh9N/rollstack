package dev.rollstack.web;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.Placement;
import dev.rollstack.round.CloseReason;
import dev.rollstack.round.PlanReason;
import dev.rollstack.round.PlanVersion;
import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.Round;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.round.RoundStatus;
import java.time.Instant;
import java.util.List;

/** JSON view of a round and one of its plan versions. Containers are numbered from 1. */
record RoundResponse(
        long id,
        String orderId,
        boolean simulated,
        RoundStatus status,
        Instant startedAt,
        Instant finishedAt,
        int version,
        int latestVersion,
        PlanReason versionReason,
        Integer versionClosedContainer,
        PlanResponse.ContainerSpecView container,
        List<ContainerView> containers,
        StepView nextStep,
        List<StepView> steps,
        List<UnitView> unplaced) {

    record ContainerView(int number, boolean open, CloseReason closeReason, Instant closedAt,
                         int units, int pickedUnits, int loadGrams, int volumeFillPercent) {
    }

    record StepView(int step, long unitId, int container, String sku, String name, int x, int y, int z,
                    int widthMm, int depthMm, int heightMm, int weightGrams, boolean fragile, boolean turned,
                    boolean picked) {

        static StepView of(PlannedUnit unit) {
            Placement p = unit.placement();
            return new StepView(unit.step(), unit.unitId(), unit.containerNumber(), unit.product().sku(),
                    unit.product().name(), p.x(), p.y(), p.z(), p.size().width(), p.size().depth(),
                    p.size().height(), unit.product().weightGrams(), unit.product().fragile(), p.turned(),
                    unit.picked());
        }
    }

    record UnitView(long unitId, String sku, String name) {
    }

    record Summary(long id, String orderId, boolean simulated, RoundStatus status, int containerCount,
                   Instant startedAt, Instant finishedAt, int latestVersion) {

        static Summary of(Round round) {
            return new Summary(round.id(), round.orderId(), round.simulated(), round.status(),
                    round.containerCount(), round.startedAt(), round.finishedAt(), round.latestVersion());
        }
    }

    static RoundResponse of(RoundSnapshot snapshot, ContainerSpec spec) {
        Round round = snapshot.round();
        PlanVersion plan = snapshot.plan();
        long capacity = spec.inner().volume();
        List<ContainerView> containers = snapshot.containers().stream().map(state -> {
            List<PlannedUnit> units = plan.in(state.number());
            return new ContainerView(state.number(), state.open(), state.closeReason(), state.closedAt(),
                    units.size(),
                    (int) units.stream().filter(PlannedUnit::picked).count(),
                    units.stream().mapToInt(unit -> unit.product().weightGrams()).sum(),
                    (int) Math.round(100.0 * units.stream().mapToLong(unit -> unit.product().size().volume()).sum()
                            / capacity));
        }).toList();
        return new RoundResponse(round.id(), round.orderId(), round.simulated(), round.status(),
                round.startedAt(), round.finishedAt(), plan.version(), round.latestVersion(), plan.reason(),
                plan.closedContainer(), PlanResponse.ContainerSpecView.of(spec), containers,
                snapshot.latest() && round.status() == RoundStatus.IN_PROGRESS
                        ? plan.nextStep().map(StepView::of).orElse(null) : null,
                plan.steps().stream().map(StepView::of).toList(),
                plan.unplaced().stream().map(u -> new UnitView(u.unitId(), u.product().sku(), u.product().name()))
                        .toList());
    }
}
