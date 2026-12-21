package dev.rollstack.picker;

import static org.assertj.core.api.Assertions.assertThat;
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
import dev.rollstack.stock.Locations;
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

    @Autowired
    private Locations locations;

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
                .andExpect(content().string(containsString("<b>0 / " + round.plan().steps().size() + "</b>")))
                .andExpect(content().string(containsString("class=\"location\">" + location(round))))
                .andExpect(content().string(containsString("class=\"count\">" + round.plan().nextTake().size() + "<")))
                .andExpect(content().string(containsString("name=\"version\" value=\"1\"")))
                .andExpect(content().string(containsString("simulated")));
        mvc.perform(get("/picker/rounds/{id}?version=1&taken=1", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("in <strong>RC " + rc + "</strong>")))
                .andExpect(content().string(containsString("on the floor")))
                .andExpect(content().string(containsString("class=\"target\"")))
                .andExpect(content().string(containsString("data-scene=\"{&quot;width&quot;:700")))
                .andExpect(content().string(containsString("&quot;kind&quot;:&quot;target&quot;")))
                .andExpect(content().string(containsString("&quot;kind&quot;:&quot;planned&quot;")))
                .andExpect(content().string(containsString("/webjars/three/build/three.module.js")));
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
                .andExpect(redirectedUrlPattern("/picker/rounds/" + id + "*"))
                .andExpect(flash().attributeCount(0));
        mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andExpect(content().string(containsString("<b>1 / ")));

        mvc.perform(post("/picker/rounds/{id}/picks", id).param("version", "1").param("step", "1"))
                .andExpect(redirectedUrl("/picker/rounds/" + id))
                .andExpect(flash().attribute("error", "That step was already confirmed. This is the next one."));
    }

    @Test
    void scanningTheRightLocationShowsWhereToPutTheItems() throws Exception {
        RoundSnapshot round = rounds.start(2, 6);
        long id = round.round().id();
        String page = "/picker/rounds/" + id;

        mvc.perform(post(page + "/scans").param("version", "1").param("step", "1").param("code", "8720000000001"))
                .andExpect(redirectedUrl(page))
                .andExpect(flash().attribute("error",
                        "Scan location " + location(round) + ", not 8720000000001"));
        mvc.perform(post(page + "/scans").param("version", "1").param("step", "1")
                        .param("code", location(round).toLowerCase()))
                .andExpect(redirectedUrl(page + "?version=1&taken=1"));
        // Without a scanner the location is confirmed by hand.
        mvc.perform(post(page + "/scans").param("version", "1").param("step", "1"))
                .andExpect(redirectedUrl(page + "?version=1&taken=1"));
        mvc.perform(post(page + "/scans").param("version", "1").param("step", "2"))
                .andExpect(redirectedUrl(page)).andExpect(flash().attributeExists("error"));
        // A link to another step or plan version asks for the location again.
        mvc.perform(get(page + "?version=1&taken=2")).andExpect(content().string(containsString("Scan location")));
        mvc.perform(get(page + "?version=2&taken=1")).andExpect(content().string(containsString("Scan location")));
    }

    @Test
    void aTakeIsPlacedAtOnceOrInParts() throws Exception {
        RoundSnapshot round = rounds.start(1, 3);
        long id = round.round().id();
        String page = "/picker/rounds/" + id;
        int take = round.plan().nextTake().size();
        assertThat(take).isGreaterThan(2);

        mvc.perform(post(page + "/picks").param("version", "1").param("step", "1").param("count", "" + (take + 1)))
                .andExpect(redirectedUrl(page)).andExpect(flash().attributeExists("error"));
        // Part of it: the rest is still at hand, so there is no new scan.
        mvc.perform(post(page + "/picks").param("version", "1").param("step", "1").param("count", "2"))
                .andExpect(redirectedUrl(page + "?version=1&taken=3"));
        mvc.perform(get(page + "?version=1&taken=3"))
                .andExpect(content().string(containsString("Placed " + (take - 2))));
        mvc.perform(post(page + "/picks").param("version", "1").param("step", "3").param("count", "" + (take - 2)))
                .andExpect(redirectedUrl(page));
        assertThat(rounds.get(id).plan().nextStep().orElseThrow().step()).isEqualTo(take + 1);
    }

    private String location(RoundSnapshot round) {
        return locations.of(round.plan().nextTake().getFirst().product().sku()).toString();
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
                .andExpect(content().string(containsString("plan v2")))
                .andExpect(content().string(not(containsString("RC 2 is full"))));

        mvc.perform(post("/picker/rounds/{id}/picks", id).param("version", "1").param("step", "1"))
                .andExpect(flash().attribute("error", "The plan changed on another phone. This is the new plan."));
    }

    @Test
    void everyOpenContainerCanBeClosedTheCurrentOneFirst() throws Exception {
        RoundSnapshot round = rounds.start(3, 9);
        long id = round.round().id();
        int current = round.plan().nextStep().orElseThrow().containerNumber();

        String html = mvc.perform(get("/picker/rounds/{id}", id)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("RC 1 is full", "RC 2 is full", "RC 3 is full");
        assertThat(html.indexOf("RC " + current + " is full")).isEqualTo(html.indexOf(" is full") - 4);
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
                .andExpect(content().string(not(containsString("Scan location"))));
    }

    @Test
    void unknownRoundsAndContainersAreNotFound() throws Exception {
        long id = rounds.start(1, 5).round().id();

        mvc.perform(get("/picker/rounds/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound())
                .andExpect(content().string(containsString("There is no round")));
        mvc.perform(get("/picker/rounds/{id}/containers/{n}/full", id, 3)).andExpect(status().isNotFound());
    }
}
