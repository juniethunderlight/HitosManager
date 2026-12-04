package com.roleplayhitos.api;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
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
                .andExpect(jsonPath("$.characteristicAspects.Fortaleza").value(""))
                .andExpect(jsonPath("$.skillAspects.Combate").value(""))
                .andReturn();
        String id = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asText();
        mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
    }

    @Test
    void savesAndUsesCharacteristicAndSkillAspectsInRolls() throws Exception {
        String id = createCharacter("Aspect test");
        Map<String, String> characteristicAspects = Map.of(
                "Fortaleza", "",
                "Voluntad", "No para",
                "Reflejos", "",
                "Intelecto", "");
        Map<String, String> skillAspects = Map.of(
                "Forma_Fisica", "",
                "Combate", "Siempre a la diana",
                "Interaccion", "",
                "Percepcion", "",
                "Subterfugio", "",
                "Cultura", "",
                "Profesion", "");
        try {
            mockMvc.perform(put("/api/characters/" + id)
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "name", "Aspect test",
                                    "characteristics", Map.of(
                                            "Fortaleza", 4, "Voluntad", 4, "Reflejos", 4, "Intelecto", 4),
                                    "skills", Map.of(
                                            "Forma_Fisica", 5, "Combate", 5, "Interaccion", 5,
                                            "Percepcion", 5, "Subterfugio", 5, "Cultura", 5, "Profesion", 5),
                                    "characteristicAspects", characteristicAspects,
                                    "skillAspects", skillAspects))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.characteristicAspects.Voluntad").value("No para"))
                    .andExpect(jsonPath("$.skillAspects.Combate").value("Siempre a la diana"));
            Path characterFile = Path.of("data", "characters", id + ".json");
            assertTrue(Files.readString(characterFile).contains("No para"));
            assertTrue(Files.readString(characterFile).contains("Siempre a la diana"));

            mockMvc.perform(post("/api/characters/" + id + "/rolls")
                            .contentType("application/json")
                            .content("""
                                    {"type":"CHARACTERISTIC_AND_SKILL","characteristic":"Voluntad","skill":"Combate"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.formula").value(
                            org.hamcrest.Matchers.containsString("Voluntad: \"No para\"")))
                    .andExpect(jsonPath("$.formula").value(
                            org.hamcrest.Matchers.containsString("Combate: \"Siempre a la diana\"")));

            mockMvc.perform(put("/api/characters/" + id)
                            .contentType("application/json")
                            .content("""
                                    {
                                      "name":"Aspect test",
                                      "characteristics":{"Fortaleza":4,"Voluntad":4,"Reflejos":4,"Intelecto":4},
                                      "skills":{"Forma_Fisica":5,"Combate":5,"Interaccion":5,"Percepcion":5,"Subterfugio":5,"Cultura":5,"Profesion":5}
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.characteristicAspects.Voluntad").value("No para"))
                    .andExpect(jsonPath("$.skillAspects.Combate").value("Siempre a la diana"));
        } finally {
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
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
        String firstId = createCharacter("First turn order test");
        String secondId = createCharacter("Second turn order test");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(firstId, secondId),
                                    "initiatives", Map.of(
                                            firstId, Map.of("total", 20),
                                            secondId, Map.of("total", 10))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.started").value(true))
                .andExpect(jsonPath("$.round").value(1))
                .andExpect(jsonPath("$.participants", hasSize(2)));

            mockMvc.perform(post("/api/turns/next")
                            .contentType("application/json")
                            .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentTurn").value(1));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + firstId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + secondId)).andExpect(status().isOk());
        }
    }

    @Test
    void startsOnlySelectedParticipantsAndUsesManualInitiative() throws Exception {
        String firstId = createCharacter("First initiative test");
        String secondId = createCharacter("Second initiative test");
        String unselectedId = createCharacter("Unselected initiative test");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(firstId, secondId),
                                    "initiatives", Map.of(
                                            firstId, Map.of("dice", List.of(3, 3, 3)),
                                            secondId, Map.of("total", 20))))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.participants", hasSize(2)))
                    .andExpect(jsonPath("$.participants[0].id").value(secondId))
                    .andExpect(jsonPath("$.participants[0].initiative").value(20))
                    .andExpect(jsonPath("$.participants[0].dice").doesNotExist())
                    .andExpect(jsonPath("$.participants[1].id").value(firstId))
                    .andExpect(jsonPath("$.participants[1].initiative").value(9))
                    .andExpect(jsonPath("$.participants[1].dice.minimum").value(3))
                    .andExpect(jsonPath("$.participants[1].dice.center").value(3))
                    .andExpect(jsonPath("$.participants[1].dice.maximum").value(3))
                    .andExpect(jsonPath("$.participants[*].id", hasSize(2)))
                    .andExpect(jsonPath(
                            "$.participants[?(@.id == '" + unselectedId + "')]",
                            hasSize(0)));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + firstId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + secondId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + unselectedId)).andExpect(status().isOk());
        }
    }

    @Test
    void manualInitiativeCanReorderAndAdvanceTheTurn() throws Exception {
        String firstId = createCharacter("Current initiative test");
        String secondId = createCharacter("Next initiative test");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(firstId, secondId),
                                    "initiatives", Map.of(
                                            firstId, Map.of("total", 20),
                                            secondId, Map.of("total", 10))))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.participants[0].id").value(firstId));

            mockMvc.perform(post("/api/turns/next")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantId", secondId,
                                    "initiative", Map.of("total", 30)))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.round").value(2))
                    .andExpect(jsonPath("$.currentTurn").value(0))
                    .andExpect(jsonPath("$.participants[0].id").value(secondId))
                    .andExpect(jsonPath("$.participants[0].initiative").value(30));

            mockMvc.perform(post("/api/turns/participants/" + firstId + "/initiative/roll"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.participants[0].id").value(secondId))
                    .andExpect(jsonPath("$.participants[1].dice.minimum").exists());

            mockMvc.perform(put("/api/turns/participants/" + firstId + "/initiative")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of("total", 40))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.participants[0].id").value(firstId))
                    .andExpect(jsonPath("$.participants[0].initiative").value(40));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + firstId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + secondId)).andExpect(status().isOk());
        }
    }

    @Test
    void rejectsManualInitiativeWithIncompleteDice() throws Exception {
        String id = createCharacter("Incomplete dice test");
        try {
            Map<String, Object> request = Map.of(
                    "participantIds", List.of(id),
                    "initiatives", Map.of(id, Map.of("dice", List.of(3, 3))));
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
    }

    @Test
    void treatsZeroAsTenInManualInitiativeDice() throws Exception {
        String id = createCharacter("Zero initiative die test");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(id),
                                    "initiatives", Map.of(id, Map.of("dice", List.of(0, 5, 9)))))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.participants[0].initiative").value(15))
                    .andExpect(jsonPath("$.participants[0].dice.minimum").value(5))
                    .andExpect(jsonPath("$.participants[0].dice.center").value(9))
                    .andExpect(jsonPath("$.participants[0].dice.maximum").value(10));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + id)).andExpect(status().isOk());
        }
    }

    @Test
    void addsSelectedCharacterWhenAdvancingTurn() throws Exception {
        String currentId = createCharacter("Current combat participant");
        String addedId = createCharacter("Added combat participant");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(currentId),
                                    "initiatives", Map.of(currentId, Map.of("total", 100))))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.participants", hasSize(1)));

            mockMvc.perform(post("/api/turns/next")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "addParticipantIds", List.of(addedId),
                                    "roundComplete", true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.round").value(2))
                    .andExpect(jsonPath("$.participants", hasSize(2)))
                    .andExpect(jsonPath("$.participants[0].id").value(currentId))
                    .andExpect(jsonPath("$.participants[1].id").value(addedId))
                    .andExpect(jsonPath("$.participants[1].dice.minimum").exists())
                    .andExpect(jsonPath("$.currentTurn").value(0));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + currentId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + addedId)).andExpect(status().isOk());
        }
    }

    @Test
    void removesParticipantsAtRoundEndWithoutDeletingTheirCharacters() throws Exception {
        String firstId = createCharacter("First round participant");
        String secondId = createCharacter("Second round participant");
        String thirdId = createCharacter("Third round participant");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(firstId, secondId, thirdId),
                                    "initiatives", Map.of(
                                            firstId, Map.of("total", 30),
                                            secondId, Map.of("total", 20),
                                            thirdId, Map.of("total", 10))))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/turns/next").contentType("application/json").content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentTurn").value(1));
            mockMvc.perform(post("/api/turns/next").contentType("application/json").content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentTurn").value(2));

            mockMvc.perform(post("/api/turns/next")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "removeParticipantIds", List.of(thirdId),
                                    "roundComplete", true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.round").value(2))
                    .andExpect(jsonPath("$.currentTurn").value(0))
                    .andExpect(jsonPath("$.participants", hasSize(2)))
                    .andExpect(jsonPath("$.participants[0].id").value(firstId));

            mockMvc.perform(get("/api/characters"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.id == '" + thirdId + "')]", hasSize(1)));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + firstId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + secondId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + thirdId)).andExpect(status().isOk());
        }
    }

    @Test
    void startsNextRoundWithSelectedParticipantsAndTheirManualInitiatives() throws Exception {
        String continuingId = createCharacter("Continuing participant");
        String removedId = createCharacter("Removed participant");
        String addedId = createCharacter("Added participant");
        String automaticId = createCharacter("Automatic initiative participant");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(continuingId, removedId),
                                    "initiatives", Map.of(
                                            continuingId, Map.of("total", 30),
                                            removedId, Map.of("total", 20))))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/turns/next")
                            .contentType("application/json")
                            .content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentTurn").value(1));

            MvcResult roundResult = mockMvc.perform(post("/api/turns/next")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(continuingId, addedId, automaticId),
                                    "initiatives", Map.of(
                                            continuingId, Map.of("dice", List.of(3, 4, 5)),
                                            addedId, Map.of("total", 25)),
                                    "roundComplete", true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.round").value(2))
                    .andExpect(jsonPath("$.currentTurn").value(0))
                    .andReturn();

            JsonNode participants = objectMapper.readTree(roundResult.getResponse().getContentAsString())
                    .path("participants");
            Map<String, JsonNode> participantsById = new HashMap<>();
            participants.forEach(participant -> participantsById.put(
                    participant.path("id").asText(),
                    participant));
            assertEquals(3, participantsById.size());
            assertEquals(25, participantsById.get(addedId).path("initiative").asInt());
            JsonNode manualDice = participantsById.get(addedId).path("dice");
            assertTrue(manualDice.isNull() || manualDice.isMissingNode());
            assertEquals(10, participantsById.get(continuingId).path("initiative").asInt());
            assertEquals(3, participantsById.get(continuingId).path("dice").path("minimum").asInt());
            assertEquals(4, participantsById.get(continuingId).path("dice").path("center").asInt());
            assertEquals(5, participantsById.get(continuingId).path("dice").path("maximum").asInt());
            assertTrue(participantsById.get(automaticId).path("dice").has("minimum"));
            assertFalse(participantsById.containsKey(removedId));

            mockMvc.perform(get("/api/characters"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.id == '" + removedId + "')]", hasSize(1)));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + continuingId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + removedId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + addedId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + automaticId)).andExpect(status().isOk());
        }
    }

    @Test
    void removesParticipantFromTurnTrackerWithoutDeletingCharacter() throws Exception {
        String firstId = createCharacter("Current removable participant");
        String secondId = createCharacter("Remaining participant");
        try {
            mockMvc.perform(post("/api/turns/start")
                            .contentType("application/json")
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "participantIds", List.of(firstId, secondId),
                                    "initiatives", Map.of(
                                            firstId, Map.of("total", 20),
                                            secondId, Map.of("total", 10))))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentTurn").value(0));

            mockMvc.perform(delete("/api/turns/participants/" + firstId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.started").value(true))
                    .andExpect(jsonPath("$.currentTurn").value(0))
                    .andExpect(jsonPath("$.participants", hasSize(1)))
                    .andExpect(jsonPath("$.participants[0].id").value(secondId));

            mockMvc.perform(get("/api/characters"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.id == '" + firstId + "')]", hasSize(1)));
        } finally {
            mockMvc.perform(delete("/api/turns"));
            mockMvc.perform(delete("/api/characters/" + firstId)).andExpect(status().isOk());
            mockMvc.perform(delete("/api/characters/" + secondId)).andExpect(status().isOk());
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
