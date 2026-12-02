package com.roleplayhitos.api;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(GameController.class)
@Import({GameService.class, CharacterFileRepository.class, CampaignSettingsRepository.class})
@TestPropertySource(properties = "hitos.campaign.file=target/test-data/campaign.json")
class GameControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void resetState() throws Exception {
        mockMvc.perform(put("/api/campaign")
                .contentType("application/json")
                .content("""
                        {"level":"PEOPLE"}
                        """));
        mockMvc.perform(delete("/api/turns"));
        mockMvc.perform(delete("/api/events"));
    }

    @Test
    void exposesCampaignLevels() throws Exception {
        mockMvc.perform(get("/api/campaigns"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].name").value("TITANS"))
                .andExpect(jsonPath("$[3].selected").value(true));
    }

    @Test
    void selectingCampaignUpdatesBudgetsAndPersistsSelection() throws Exception {
        String id = null;
        try {
            mockMvc.perform(put("/api/campaign")
                            .contentType("application/json")
                            .content("""
                                    {"level":"TITANS"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].selected").value(true));

            MvcResult created = mockMvc.perform(post("/api/characters")
                            .contentType("application/json")
                            .content("""
                                    {"name":"Campaign budget test"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.characterPoints").value(30))
                    .andExpect(jsonPath("$.skillPoints").value(50))
                    .andReturn();
            id = objectMapper
                    .readTree(created.getResponse().getContentAsString())
                    .get("id")
                    .asText();
            assertTrue(Files.readString(Path.of("target", "test-data", "campaign.json")).contains("TITANS"));
        } finally {
            if (id != null) {
                mockMvc.perform(delete("/api/characters/" + id));
            }
            mockMvc.perform(put("/api/campaign")
                    .contentType("application/json")
                    .content("""
                            {"level":"PEOPLE"}
                            """));
        }
    }

    @Test
    void returnsSortedDiceValues() throws Exception {
        mockMvc.perform(get("/api/dice/roll"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimum").isNumber())
                .andExpect(jsonPath("$.center").isNumber())
                .andExpect(jsonPath("$.maximum").isNumber());
    }

    @Test
    void createsCharacterWithDerivedValues() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/characters")
                        .contentType("application/json")
                        .content("""
                                {"name":"Derived stats test"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initiative").value(6))
                .andExpect(jsonPath("$.stamina").value(6))
                .andExpect(jsonPath("$.defense").value(10))
                .andReturn();
        String id = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
        mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
    }

    @Test
    void rollsInitiativeForACharacter() throws Exception {
        String id = createCharacter("Initiative test");
        try {
            mockMvc.perform(post("/api/characters/" + id + "/rolls")
                        .contentType("application/json")
                        .content("""
                                {"type":"INITIATIVE"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseValue").value(6))
                .andExpect(jsonPath("$.total").isNumber())
                .andExpect(jsonPath("$.dice.minimum").isNumber())
                .andExpect(jsonPath("$.dice.center").isNumber())
                .andExpect(jsonPath("$.dice.maximum").isNumber());
        } finally {
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
    }

    @Test
    void acceptsCharacterSheetsWithBudgetAndCampaignMaximumWarnings() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/characters")
                        .contentType("application/json")
                        .content("""
                                {"name":"Budget mismatch"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        String id = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();

        try {
            mockMvc.perform(put("/api/characters/" + id)
                        .contentType("application/json")
                        .content("""
                                {
                                  "name":"Budget mismatch",
                                  "characteristics":{"Fortaleza":8,"Voluntad":4,"Reflejos":4,"Intelecto":4},
                                  "skills":{"Forma_Fisica":6,"Combate":5,"Interaccion":5,"Percepcion":5,"Subterfugio":5,"Cultura":5,"Profesion":5}
                                }
                                """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.characteristics.Fortaleza").value(8))
                    .andExpect(jsonPath("$.skills.Forma_Fisica").value(6));
        } finally {
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
    }

    @Test
    void rejectsCharacterValuesOutsideSupportedRange() throws Exception {
        String id = createCharacter("Invalid value test");
        try {
            mockMvc.perform(put("/api/characters/" + id)
                        .contentType("application/json")
                        .content("""
                                {
                                  "name":"Invalid value test",
                                  "characteristics":{"Fortaleza":13,"Voluntad":1,"Reflejos":1,"Intelecto":1},
                                  "skills":{"Forma_Fisica":5,"Combate":5,"Interaccion":5,"Percepcion":5,"Subterfugio":5,"Cultura":5,"Profesion":5}
                                }
                                """))
                .andExpect(status().isBadRequest());
        } finally {
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
    }

    @Test
    void createsEditsAndDeletesCharacterJsonFile() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/characters")
                        .contentType("application/json")
                        .content("""
                                {"name":"New adventurer"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New adventurer"))
                .andReturn();

        String id = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
        Path file = Path.of("data", "characters", id + ".json");

        try {
            assertTrue(Files.exists(file));
            mockMvc.perform(put("/api/characters/" + id)
                            .contentType("application/json")
                            .content("""
                                    {
                                      "name":"Edited adventurer",
                                      "characteristics":{"Fortaleza":4,"Voluntad":4,"Reflejos":4,"Intelecto":4},
                                      "skills":{"Forma_Fisica":5,"Combate":5,"Interaccion":5,"Percepcion":5,"Subterfugio":5,"Cultura":5,"Profesion":5}
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Edited adventurer"));
            assertTrue(Files.readString(file).contains("Edited adventurer"));
        } finally {
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
        assertFalse(Files.exists(file));
    }

    @Test
    void startsAndAdvancesTurnOrder() throws Exception {
        String id = createCharacter("Turn order test");
        int characterCount = objectMapper
                .readTree(mockMvc.perform(get("/api/characters"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .size();
        try {
            mockMvc.perform(post("/api/turns/start"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.started").value(true))
                .andExpect(jsonPath("$.round").value(1))
                .andExpect(jsonPath("$.participants", hasSize(characterCount)));

            mockMvc.perform(post("/api/turns/next"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value(1));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
    }

    private String createCharacter(String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/characters")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
    }
}
