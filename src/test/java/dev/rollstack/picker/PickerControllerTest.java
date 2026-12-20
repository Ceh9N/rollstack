package dev.rollstack.picker;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.rollstack.TestcontainersConfiguration;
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
class PickerControllerTest {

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
    void homeOffersToStartARound() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/picker"));
        mvc.perform(get("/picker")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Start a round")))
                .andExpect(content().string(containsString("name=\"containers\"")));
    }

    @Test
    void startingARoundOpensItsFirstStep() throws Exception {
        mvc.perform(post("/picker/rounds").param("containers", "2").param("seed", "7"))
                .andExpect(redirectedUrlPattern("/picker/rounds/*"));

        long id = rounds.recent(1).getFirst().id();
        RoundSnapshot round = rounds.get(id);
        int rc = round.plan().nextStep().orElseThrow().containerNumber();
        mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("ORD-2RC-7")))
                .andExpect(content().string(containsString("Item <span>1</span> of")))
                .andExpect(content().string(containsString("Put in <strong>RC " + rc + "</strong>")))
                .andExpect(content().string(containsString("on the floor")))
                .andExpect(content().string(containsString("class=\"target\"")))
                .andExpect(content().string(containsString("data-scene=\"{&quot;width&quot;:700")))
                .andExpect(content().string(containsString("&quot;kind&quot;:&quot;target&quot;")))
                .andExpect(content().string(containsString("&quot;kind&quot;:&quot;planned&quot;")))
                .andExpect(content().string(containsString("/webjars/three/build/three.module.js")))
                .andExpect(content().string(containsString("name=\"version\" value=\"1\"")))
                .andExpect(content().string(containsString("Simulated")));
    }

    @Test
    void invalidStartsGoBackWithAMessage() throws Exception {
        mvc.perform(post("/picker/rounds").param("containers", "5"))
                .andExpect(redirectedUrl("/picker"))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    void placedMovesToTheNextStepAndAReloadDoesNotRepeatIt() throws Exception {
        long id = rounds.start(1, 4).round().id();

        mvc.perform(post("/picker/rounds/{id}/picks", id).param("version", "1").param("step", "1"))
                .andExpect(redirectedUrl("/picker/rounds/" + id))
                .andExpect(flash().attributeCount(0));
        mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Item <span>2</span> of")));

        mvc.perform(post("/picker/rounds/{id}/picks", id).param("version", "1").param("step", "1"))
                .andExpect(redirectedUrl("/picker/rounds/" + id))
                .andExpect(flash().attribute("error", "That step was already confirmed. This is the next one."));
    }

    @Test
    void markingAContainerFullAsksFirstThenReplans() throws Exception {
        long id = rounds.start(3, 11).round().id();

        mvc.perform(get("/picker/rounds/{id}/containers/{n}/full", id, 2)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Is RC 2 full?")))
                .andExpect(content().string(containsString("Yes, close RC 2")));

        mvc.perform(post("/picker/rounds/{id}/containers/{n}/full", id, 2))
                .andExpect(redirectedUrl("/picker/rounds/" + id))
                .andExpect(flash().attribute("notice", containsString("RC 2 is closed")));
        mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("plan v<span>2</span>")))
                .andExpect(content().string(containsString("Marked full")))
                .andExpect(content().string(not(containsString("Put in <strong>RC 2</strong>"))));

        mvc.perform(post("/picker/rounds/{id}/picks", id).param("version", "1").param("step", "1"))
                .andExpect(flash().attribute("error", "The plan changed on another phone. This is the new plan."));
    }

    @Test
    void otherOpenContainersCanBeClosedButNotTheCurrentOneTwice() throws Exception {
        RoundSnapshot round = rounds.start(3, 9);
        long id = round.round().id();
        int current = round.plan().nextStep().orElseThrow().containerNumber();

        String html = mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String others = html.substring(html.indexOf("Close another container"));
        org.assertj.core.api.Assertions.assertThat(others)
                .doesNotContain("RC " + current + " is full")
                .contains("is full");
    }

    @Test
    void aFinishedRoundSaysSo() throws Exception {
        RoundSnapshot round = rounds.start(1, 2);
        long id = round.round().id();
        for (int step = 1; step <= round.plan().steps().size(); step++) {
            rounds.pick(id, 1, step);
        }

        mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Round complete")))
                .andExpect(content().string(not(containsString(">Placed<"))));
    }

    @Test
    void unknownRoundsAndContainersAreNotFound() throws Exception {
        long id = rounds.start(1, 5).round().id();

        mvc.perform(get("/picker/rounds/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound())
                .andExpect(content().string(containsString("There is no round")));
        mvc.perform(get("/picker/rounds/{id}/containers/{n}/full", id, 3)).andExpect(status().isNotFound());
    }
}
