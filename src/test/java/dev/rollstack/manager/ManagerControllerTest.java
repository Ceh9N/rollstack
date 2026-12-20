package dev.rollstack.manager;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.rollstack.TestcontainersConfiguration;
import dev.rollstack.round.PlannedUnit;
import dev.rollstack.round.RoundService;
import dev.rollstack.round.RoundSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ManagerControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RoundService rounds;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void listsRoundsWithLinksToThem() throws Exception {
        RoundSnapshot round = rounds.start(2, 11);

        mvc.perform(get("/manager")).andExpect(status().isOk())
                .andExpect(content().string(containsString("ORD-2RC-11")))
                .andExpect(content().string(containsString("/manager/rounds/" + round.round().id())))
                .andExpect(content().string(containsString("aria-current=\"page\">Manager")));
    }

    @Test
    void showsTheChosenContainerInStackingOrderWithA3dScene() throws Exception {
        RoundSnapshot round = rounds.start(3, 12);
        long id = round.round().id();
        var units = round.plan().in(2);
        PlannedUnit first = units.getFirst();

        mvc.perform(get("/manager/rounds/{id}", id).param("rc", "2")).andExpect(status().isOk())
                .andExpect(content().string(containsString("RC 2 as planned")))
                .andExpect(content().string(containsString("First plan")))
                .andExpect(content().string(containsString("data-scene=\"{&quot;width&quot;:700")))
                .andExpect(content().string(containsString("&quot;label&quot;:&quot;1. " + first.product().name())))
                .andExpect(content().string(containsString("max=\"" + units.size() + "\"")))
                .andExpect(content().string(containsString("data-step-row=\"" + units.size() + "\"")))
                .andExpect(content().string(containsString("on the floor")))
                .andExpect(content().string(containsString("/webjars/three/build/three.module.js")))
                // The tabs link to every container of the same version.
                .andExpect(content().string(containsString("/manager/rounds/" + id + "?version=1&amp;rc=3")))
                // Read only: no forms that change the round.
                .andExpect(content().string(not(containsString("<form"))));
    }

    @Test
    void aLinkCanOpenTheStepperAtAnItem() throws Exception {
        RoundSnapshot round = rounds.start(1, 15);
        long id = round.round().id();
        int items = round.plan().in(1).size();

        mvc.perform(get("/manager/rounds/{id}", id).param("step", "3"))
                .andExpect(content().string(containsString("value=\"3\" data-step-slider")));
        mvc.perform(get("/manager/rounds/{id}", id).param("step", "999"))
                .andExpect(content().string(containsString("value=\"" + items + "\" data-step-slider")));
    }

    @Test
    void olderVersionsStayViewableAfterAContainerIsMarkedFull() throws Exception {
        RoundSnapshot round = rounds.start(2, 13);
        long id = round.round().id();
        rounds.markFull(id, 1);

        mvc.perform(get("/manager/rounds/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Planned again after RC 1 was marked full")))
                .andExpect(content().string(containsString("Marked full")));
        mvc.perform(get("/manager/rounds/{id}", id).param("version", "1").param("rc", "1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Plan v1</span>:")))
                .andExpect(content().string(containsString("First plan")));
    }

    @Test
    void unknownRoundsVersionsAndContainersAreNotFound() throws Exception {
        RoundSnapshot round = rounds.start(1, 14);
        long id = round.round().id();

        mvc.perform(get("/manager/rounds/{id}", 999_999)).andExpect(status().isNotFound())
                .andExpect(content().string(containsString("Back to rounds")));
        mvc.perform(get("/manager/rounds/{id}", id).param("version", "9")).andExpect(status().isNotFound());
        mvc.perform(get("/manager/rounds/{id}", id).param("rc", "2")).andExpect(status().isNotFound())
                .andExpect(content().string(containsString("has no RC 2")))
                .andExpect(content().string(containsString("href=\"/manager\"")));
    }
}
