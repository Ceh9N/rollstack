package dev.rollstack.picker;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.packing.OrderGenerator;
import dev.rollstack.round.Round;
import dev.rollstack.round.RoundException;
import dev.rollstack.round.RoundService;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.round.RoundStatus;
import dev.rollstack.stock.Locations;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phone screens for the order picker. Every action redirects back to the round, so
 * reloading a page never repeats a pick. Conflicts, such as a plan that changed on
 * another phone, show as a message on the reloaded round instead of an error page.
 */
@Controller
@RequestMapping("/picker")
class PickerController {

    private static final int RECENT_ROUNDS = 20;
    private static final int MAX_RANDOM_SEED = 99_999;

    private final RoundService rounds;
    private final ContainerSpec spec;
    private final Locations locations;
    private final JsonMapper json;

    PickerController(RoundService rounds, ContainerSpec spec, Locations locations, JsonMapper json) {
        this.rounds = rounds;
        this.spec = spec;
        this.locations = locations;
        this.json = json;
    }

    @GetMapping
    String home(Model model) {
        List<Round> recent = rounds.recent(RECENT_ROUNDS);
        model.addAttribute("inProgress", recent.stream().filter(r -> r.status() == RoundStatus.IN_PROGRESS).toList());
        model.addAttribute("completed", recent.stream().filter(r -> r.status() == RoundStatus.COMPLETED).toList());
        model.addAttribute("maxContainers", OrderGenerator.MAX_CONTAINERS);
        return "picker/home";
    }

    @PostMapping("/rounds")
    String start(@RequestParam int containers, @RequestParam(required = false) Long seed, RedirectAttributes flash) {
        if (containers < 1 || containers > OrderGenerator.MAX_CONTAINERS || (seed != null && seed < 1)) {
            flash.addFlashAttribute("error", "Choose 1 to " + OrderGenerator.MAX_CONTAINERS
                    + " containers and a seed of 1 or more.");
            return "redirect:/picker";
        }
        long chosen = seed != null ? seed : ThreadLocalRandom.current().nextLong(1, MAX_RANDOM_SEED + 1);
        try {
            RoundSnapshot round = rounds.start(containers, chosen);
            return "redirect:/picker/rounds/" + round.round().id();
        } catch (RoundException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/picker";
        }
    }

    /** The current take on one screen: where to take it, how many, which container and how to stack it. */
    @GetMapping("/rounds/{id}")
    String round(@PathVariable long id, Model model) {
        PickerPage page = PickerPage.of(rounds.get(id), spec, locations);
        model.addAttribute("page", page);
        if (page.take() != null) {
            // Rendered into a data attribute, so the browser decodes it before JSON.parse.
            model.addAttribute("scene", json.writeValueAsString(page.take().scene()));
        }
        return "picker/round";
    }

    @PostMapping("/rounds/{id}/picks")
    String pick(@PathVariable long id, @RequestParam int version, @RequestParam int step,
                @RequestParam(defaultValue = "1") int count, RedirectAttributes flash) {
        try {
            rounds.pick(id, version, step, count);
        } catch (RoundException e) {
            flash.addFlashAttribute("error", message(e));
        }
        return "redirect:/picker/rounds/" + id;
    }

    @GetMapping("/rounds/{id}/containers/{number}/full")
    String confirmFull(@PathVariable long id, @PathVariable int number, Model model) {
        PickerPage page = PickerPage.of(rounds.get(id), spec, locations);
        PickerPage.Container container = page.containers().stream().filter(c -> c.number() == number).findFirst()
                .orElseThrow(() -> new NotFound());
        model.addAttribute("page", page);
        model.addAttribute("container", container);
        model.addAttribute("waiting", container.units() - container.picked());
        return "picker/confirm-full";
    }

    @PostMapping("/rounds/{id}/containers/{number}/full")
    String markFull(@PathVariable long id, @PathVariable int number, RedirectAttributes flash) {
        try {
            RoundSnapshot round = rounds.markFull(id, number);
            int unplaced = round.plan().unplaced().size();
            flash.addFlashAttribute("notice", "RC " + number + " is closed. The plan was updated"
                    + (unplaced == 0 ? "." : ": " + unplaced + (unplaced == 1 ? " item does" : " items do")
                    + " not fit anywhere."));
        } catch (RoundException e) {
            flash.addFlashAttribute("error", message(e));
        }
        return "redirect:/picker/rounds/" + id;
    }

    @ExceptionHandler(RoundException.class)
    String missing(RoundException e, Model model, HttpServletResponse response) {
        if (e.kind() != RoundException.Kind.NOT_FOUND) {
            throw e;
        }
        response.setStatus(HttpStatus.NOT_FOUND.value());
        model.addAttribute("message", e.getMessage());
        return "not-found";
    }

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NotFound.class)
    String notFound(Model model) {
        model.addAttribute("message", "That container is not part of the round.");
        return "not-found";
    }

    private static String message(RoundException e) {
        return switch (e.code()) {
            case "PLAN_CHANGED" -> "The plan changed on another phone. This is the new plan.";
            case "NOT_NEXT_STEP" -> "That step was already confirmed. This is the next one.";
            default -> e.getMessage();
        };
    }

    private static final class NotFound extends RuntimeException {
    }
}
