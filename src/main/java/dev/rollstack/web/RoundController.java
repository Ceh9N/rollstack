package dev.rollstack.web;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.OrderGenerator;
import dev.rollstack.round.RoundService;
import dev.rollstack.round.RoundSnapshot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Picking rounds: start one, follow its plan, record picks and mark containers full. */
@RestController
@RequestMapping("/api/rounds")
class RoundController {

    /** Seeds for rounds started without one. Small numbers are easy to read back. */
    private static final int MAX_RANDOM_SEED = 99_999;

    private final RoundService rounds;
    private final ContainerSpec spec;

    RoundController(RoundService rounds, ContainerSpec spec) {
        this.rounds = rounds;
        this.spec = spec;
    }

    record StartRound(@NotNull @Min(1) @Max(OrderGenerator.MAX_CONTAINERS) Integer containers, @Min(1) Long seed) {
    }

    record Pick(@NotNull @Min(1) Integer version, @NotNull @Min(1) Integer step) {
    }

    @PostMapping
    ResponseEntity<RoundResponse> start(@Valid @RequestBody StartRound request) {
        long seed = request.seed() != null ? request.seed() : ThreadLocalRandom.current().nextLong(1, MAX_RANDOM_SEED + 1);
        RoundSnapshot round = rounds.start(request.containers(), seed);
        return ResponseEntity.created(URI.create("/api/rounds/" + round.round().id())).body(view(round));
    }

    @GetMapping
    List<RoundResponse.Summary> recent(@RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
        return rounds.recent(limit).stream().map(RoundResponse.Summary::of).toList();
    }

    @GetMapping("/{id}")
    RoundResponse get(@PathVariable long id) {
        return view(rounds.get(id));
    }

    @GetMapping("/{id}/versions/{version}")
    RoundResponse version(@PathVariable long id, @PathVariable int version) {
        return view(rounds.get(id, version));
    }

    @PostMapping("/{id}/picks")
    RoundResponse pick(@PathVariable long id, @Valid @RequestBody Pick request) {
        return view(rounds.pick(id, request.version(), request.step()));
    }

    @PostMapping("/{id}/containers/{number}/full")
    RoundResponse markFull(@PathVariable long id, @PathVariable int number) {
        return view(rounds.markFull(id, number));
    }

    private RoundResponse view(RoundSnapshot snapshot) {
        return RoundResponse.of(snapshot, spec);
    }
}
