package dev.rollstack.web;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.rollstack.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RoundControllerTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void startsARoundAndPointsToIt() throws Exception {
        String body = start("{\"containers\": 2, \"seed\": 7}")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern("/api/rounds/\\d+")))
                .andExpect(jsonPath("$.orderId").value("ORD-2RC-7"))
                .andExpect(jsonPath("$.simulated").value(true))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.containers", hasSize(2)))
                .andExpect(jsonPath("$.containers[0].number").value(1))
                .andExpect(jsonPath("$.containers[0].open").value(true))
                .andExpect(jsonPath("$.nextStep.step").value(1))
                .andExpect(jsonPath("$.steps[0].picked").value(false))
                .andExpect(jsonPath("$.unplaced", empty()))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/api/rounds/" + id(body))).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("ORD-2RC-7"));
        mvc.perform(get("/api/rounds")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id(body)));
    }

    @Test
    void picksAndMarksAContainerFull() throws Exception {
        long id = id(start("{\"containers\": 2, \"seed\": 3}").andReturn().getResponse().getContentAsString());

        pick(id, 1, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].picked").value(true))
                .andExpect(jsonPath("$.nextStep.step").value(2));

        mvc.perform(post("/api/rounds/{id}/containers/{n}/full", id, 2)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.versionReason").value("CONTAINER_MARKED_FULL"))
                .andExpect(jsonPath("$.versionClosedContainer").value(2))
                .andExpect(jsonPath("$.containers[1].open").value(false))
                .andExpect(jsonPath("$.containers[1].closeReason").value("MARKED_FULL"));

        mvc.perform(get("/api/rounds/{id}/versions/{v}", id, 1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.latestVersion").value(2))
                .andExpect(jsonPath("$.nextStep").value(nullValue()));
    }

    @Test
    void conflictsCarryAStableCode() throws Exception {
        long id = id(start("{\"containers\": 1, \"seed\": 8}").andReturn().getResponse().getContentAsString());

        pick(id, 1, 5).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_NEXT_STEP"))
                .andExpect(jsonPath("$.detail").value("Step 1 comes next, not step 5"));
        pick(id, 4, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_CHANGED"));
        mvc.perform(get("/api/rounds/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROUND_NOT_FOUND"));
    }

    @Test
    void rejectsInvalidRequests() throws Exception {
        start("{\"containers\": 5}").andExpect(status().isBadRequest());
        start("{}").andExpect(status().isBadRequest());
        start("{\"containers\": 1, \"seed\": 0}").andExpect(status().isBadRequest());
    }

    @Test
    void startsWithARandomSeedWhenNoneIsGiven() throws Exception {
        start("{\"containers\": 1}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(matchesPattern("ORD-1RC-\\d+")));
    }

    private ResultActions start(String json) throws Exception {
        return mvc.perform(post("/api/rounds").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions pick(long id, int version, int step) throws Exception {
        return mvc.perform(post("/api/rounds/{id}/picks", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": %d, \"step\": %d}".formatted(version, step)));
    }

    private static long id(String body) {
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }
}
