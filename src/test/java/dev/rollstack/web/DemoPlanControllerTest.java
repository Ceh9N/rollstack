package dev.rollstack.web;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.rollstack.TestcontainersConfiguration;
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
class DemoPlanControllerTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void returnsAValidPlanForTheRequestedContainers() throws Exception {
        mvc.perform(get("/api/demo-plans").param("containers", "3").param("seed", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("ORD-3RC-7"))
                .andExpect(jsonPath("$.containers", hasSize(3)))
                .andExpect(jsonPath("$.container.widthMm").value(700))
                .andExpect(jsonPath("$.steps[0].step").value(1))
                .andExpect(jsonPath("$.steps[0].z").value(0))
                .andExpect(jsonPath("$.unplacedSkus", empty()))
                .andExpect(jsonPath("$.violations", empty()));
    }

    @Test
    void rejectsMoreThanFourContainers() throws Exception {
        mvc.perform(get("/api/demo-plans").param("containers", "5")).andExpect(status().isBadRequest());
    }

    @Test
    void exposesHealthProbes() throws Exception {
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }
}
