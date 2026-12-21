package dev.rollstack.manager;

import dev.rollstack.packing.ContainerSpec;
import dev.rollstack.round.RoundException;
import dev.rollstack.round.RoundService;
import dev.rollstack.round.RoundSnapshot;
import dev.rollstack.stock.Locations;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tools.jackson.databind.json.JsonMapper;

/** Read-only screens: recent rounds, and any container of any plan version in 3D. */
@Controller
@RequestMapping("/manager")
class ManagerController {

    private static final int RECENT_ROUNDS = 50;

    private final RoundService rounds;
    private final ContainerSpec spec;
    private final Locations locations;
    private final JsonMapper json;

    ManagerController(RoundService rounds, ContainerSpec spec, Locations locations, JsonMapper json) {
        this.rounds = rounds;
        this.spec = spec;
        this.locations = locations;
        this.json = json;
    }

    @GetMapping
    String home(Model model) {
        model.addAttribute("rounds", rounds.recent(RECENT_ROUNDS));
        return "manager/home";
    }

    @GetMapping("/rounds/{id}")
    String round(@PathVariable long id, @RequestParam(required = false) Integer version,
                 @RequestParam(defaultValue = "1") int rc, @RequestParam(required = false) Integer step,
                 Model model, HttpServletResponse response) {
        RoundSnapshot snapshot = version == null ? rounds.get(id) : rounds.get(id, version);
        if (rc < 1 || rc > snapshot.round().containerCount()) {
            return notFound("Round " + id + " has no RC " + rc + ".", model, response);
        }
        ManagerPage page = ManagerPage.of(snapshot, rc, spec, locations);
        model.addAttribute("page", page);
        // A link can open the stepper at an item; by default the whole container shows.
        int items = page.steps().size();
        model.addAttribute("shownSteps", step == null ? items : Math.clamp(step, 0, items));
        // Rendered into a data attribute, so the browser decodes it before JSON.parse.
        model.addAttribute("scene", json.writeValueAsString(page.scene()));
        return "manager/round";
    }

    @ExceptionHandler(RoundException.class)
    String missing(RoundException e, Model model, HttpServletResponse response) {
        if (e.kind() != RoundException.Kind.NOT_FOUND) {
            throw e;
        }
        return notFound(e.getMessage(), model, response);
    }

    private static String notFound(String message, Model model, HttpServletResponse response) {
        response.setStatus(HttpStatus.NOT_FOUND.value());
        model.addAttribute("message", message);
        model.addAttribute("role", "Manager");
        model.addAttribute("back", "/manager");
        return "not-found";
    }
}
