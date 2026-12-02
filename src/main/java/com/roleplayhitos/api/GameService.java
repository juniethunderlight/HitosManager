package com.roleplayhitos.api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GameService {

    private static final List<String> CHARACTERISTICS =
            List.of("Fortaleza", "Voluntad", "Reflejos", "Intelecto");
    private static final List<String> SKILLS =
            List.of("Forma_Fisica", "Combate", "Interaccion", "Percepcion", "Subterfugio", "Cultura", "Profesion");
    private static final int MAX_EVENTS = 100;

    private final CharacterFileRepository characterRepository;
    private final CampaignSettingsRepository campaignSettingsRepository;
    private final Map<String, CharacterSheet> characters = new LinkedHashMap<>();
    private final List<EventResponse> events = new ArrayList<>();
    private List<String> turnOrder = List.of();
    private CampaignLevel campaignLevel;
    private boolean turnsStarted;
    private int currentTurn;
    private int round;

    public GameService(
            CharacterFileRepository characterRepository,
            CampaignSettingsRepository campaignSettingsRepository) {
        this.characterRepository = characterRepository;
        this.campaignSettingsRepository = campaignSettingsRepository;
        try {
            campaignLevel = CampaignLevel.valueOf(campaignSettingsRepository.loadLevel());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("El nivel de campana guardado no es valido.", exception);
        }
        for (CharacterFileRepository.CharacterFile character : characterRepository.findAll()) {
            loadCharacter(character);
        }
    }

    public synchronized List<CampaignResponse> getCampaignLevels() {
        return Arrays.stream(CampaignLevel.values())
                .map(level -> new CampaignResponse(
                        level.name(),
                        level.characterPoints(),
                        level.maximumValue(),
                        level.skillPoints(),
                        level.drama(),
                        level == campaignLevel))
                .toList();
    }

    public synchronized List<CampaignResponse> selectCampaign(String name) {
        CampaignLevel selected;
        try {
            selected = CampaignLevel.valueOf(name);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona un nivel de campana valido.");
        }
        campaignSettingsRepository.saveLevel(selected.name());
        campaignLevel = selected;
        addEvent("Nivel de campana seleccionado: " + selected.name());
        return getCampaignLevels();
    }

    public synchronized DiceResponse rollDice() {
        DiceResponse dice = generateDice();
        addEvent("Tirada general: " + formatDice(dice));
        return dice;
    }

    public synchronized List<CharacterResponse> getCharacters() {
        return characters.values().stream().map(this::toResponse).toList();
    }

    public synchronized CharacterResponse createCharacter(CreateCharacterRequest request) {
        String id = UUID.randomUUID().toString();
        CharacterSheet character = new CharacterSheet(
                id,
                request.name().trim(),
                distributePoints(CHARACTERISTICS, campaignLevel.characterPoints(), campaignLevel.maximumValue()),
                distributePoints(SKILLS, campaignLevel.skillPoints(), campaignLevel.maximumValue()),
                campaignLevel.drama());
        characterRepository.save(toFile(character));
        characters.put(id, character);
        addEvent("Ficha creada: " + character.name);
        return toResponse(character);
    }

    public synchronized CharacterResponse updateCharacter(String id, UpdateCharacterRequest request) {
        CharacterSheet character = findCharacter(id);
        validateAttributeValues(request.characteristics(), CHARACTERISTICS, "caracteristicas");
        validateAttributeValues(request.skills(), SKILLS, "habilidades");

        CharacterSheet updated = new CharacterSheet(
                character.id,
                request.name().trim(),
                new LinkedHashMap<>(request.characteristics()),
                new LinkedHashMap<>(request.skills()),
                character.drama);
        characterRepository.save(toFile(updated));
        characters.put(id, updated);
        addEvent("Ficha actualizada: " + updated.name);
        return toResponse(updated);
    }

    public synchronized void deleteCharacter(String id) {
        CharacterSheet character = findCharacter(id);
        characterRepository.delete(id);
        characters.remove(id);
        removeFromTurnOrder(id);
        addEvent("Ficha eliminada: " + character.name);
    }

    public synchronized RollResponse rollForCharacter(String id, RollRequest request) {
        CharacterSheet character = findCharacter(id);
        int base;
        String formula;

        switch (request.type()) {
            case INITIATIVE -> {
                base = character.characteristics.get("Reflejos")
                        + character.characteristics.get("Intelecto") / 2;
                formula = "Iniciativa (" + base + ") + dado central";
            }
            case STAMINA -> {
                base = character.characteristics.get("Fortaleza")
                        + character.characteristics.get("Voluntad") / 2;
                formula = "Aguante (" + base + ") + dado central";
            }
            case CHARACTERISTIC -> {
                int value = getAttribute(character.characteristics, request.characteristic(), "caracteristica");
                base = value + campaignLevel.skillPoints() / 4;
                formula = request.characteristic() + " (" + value + ") + media de habilidades ("
                        + campaignLevel.skillPoints() / 4 + ") + dado central";
            }
            case CHARACTERISTIC_AND_SKILL -> {
                int characteristic = getAttribute(character.characteristics, request.characteristic(), "caracteristica");
                int skill = getAttribute(character.skills, request.skill(), "habilidad");
                base = characteristic + skill;
                formula = request.characteristic() + " (" + characteristic + ") + "
                        + request.skill() + " (" + skill + ") + dado central";
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de tirada desconocido.");
        }

        DiceResponse dice = generateDice();
        int total = base + dice.center();
        String special = dice.special();
        String message = character.name + ": " + formula + " = " + total
                + (special == null ? "" : " - " + special);
        addEvent(message);
        return new RollResponse(id, character.name, request.type(), formula, base, dice, total, message, Instant.now());
    }

    public synchronized TurnResponse getTurns() {
        return toTurnResponse();
    }

    public synchronized TurnResponse startTurns() {
        if (characters.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Crea al menos una ficha antes de iniciar los turnos.");
        }
        turnOrder = List.copyOf(characters.keySet());
        currentTurn = 0;
        round = 1;
        turnsStarted = true;
        addEvent("Turnos iniciados: " + currentCharacter().name);
        return toTurnResponse();
    }

    public synchronized TurnResponse nextTurn() {
        if (!turnsStarted) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inicia el seguimiento de turnos primero.");
        }
        currentTurn++;
        if (currentTurn == turnOrder.size()) {
            currentTurn = 0;
            round++;
        }
        addEvent("Turno de " + currentCharacter().name + " (ronda " + round + ")");
        return toTurnResponse();
    }

    public synchronized TurnResponse resetTurns() {
        turnOrder = List.of();
        currentTurn = 0;
        round = 0;
        turnsStarted = false;
        addEvent("Seguimiento de turnos reiniciado.");
        return toTurnResponse();
    }

    public synchronized List<EventResponse> getEvents() {
        return List.copyOf(events);
    }

    public synchronized List<EventResponse> clearEvents() {
        events.clear();
        return List.of();
    }

    private void loadCharacter(CharacterFileRepository.CharacterFile file) {
        if (file == null || file.name() == null || file.name().isBlank()
                || file.characteristics() == null || file.skills() == null) {
            String id = file == null ? "(desconocido)" : file.id();
            throw new IllegalStateException("La ficha " + id + " tiene campos obligatorios vacios.");
        }
        validateStoredAttributes(file.characteristics(), CHARACTERISTICS, "caracteristicas");
        validateStoredAttributes(file.skills(), SKILLS, "habilidades");
        CharacterSheet character = new CharacterSheet(
                file.id(),
                file.name(),
                new LinkedHashMap<>(file.characteristics()),
                new LinkedHashMap<>(file.skills()),
                file.drama());
        if (characters.putIfAbsent(character.id, character) != null) {
            throw new IllegalStateException("El identificador de ficha esta duplicado: " + character.id);
        }
    }

    private CharacterFileRepository.CharacterFile toFile(CharacterSheet character) {
        return new CharacterFileRepository.CharacterFile(
                character.id,
                character.name,
                character.characteristics,
                character.skills,
                character.drama);
    }

    private void removeFromTurnOrder(String id) {
        int removedIndex = turnOrder.indexOf(id);
        if (removedIndex < 0) {
            return;
        }
        List<String> updatedOrder = new ArrayList<>(turnOrder);
        updatedOrder.remove(removedIndex);
        turnOrder = List.copyOf(updatedOrder);
        if (turnOrder.isEmpty()) {
            turnsStarted = false;
            currentTurn = 0;
            round = 0;
        } else if (removedIndex < currentTurn || currentTurn >= turnOrder.size()) {
            currentTurn = removedIndex < currentTurn ? currentTurn - 1 : 0;
        }
    }

    private Map<String, Integer> distributePoints(List<String> names, int points, int maximumValue) {
        Map<String, Integer> attributes = new LinkedHashMap<>();
        int evenlyDistributed = points / names.size();
        int remainder = points % names.size();
        for (int index = 0; index < names.size(); index++) {
            int value = evenlyDistributed + (index < remainder ? 1 : 0);
            if (value > maximumValue) {
                throw new IllegalStateException("El presupuesto de puntos no se puede distribuir con este maximo.");
            }
            attributes.put(names.get(index), value);
        }
        return attributes;
    }

    private void validateStoredAttributes(Map<String, Integer> attributes, List<String> names, String label) {
        if (attributes == null || !attributes.keySet().equals(new LinkedHashSet<>(names))) {
            throw new IllegalStateException("La lista de " + label + " no es valida.");
        }
        for (String name : names) {
            Integer value = attributes.get(name);
            if (value == null || value < 0 || value > 12) {
                throw new IllegalStateException("El valor de " + name + " en una ficha JSON no es valido.");
            }
        }
    }

    private void validateAttributeValues(Map<String, Integer> attributes, List<String> names, String label) {
        if (attributes == null || !attributes.keySet().equals(new LinkedHashSet<>(names))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La lista de " + label + " no es valida.");
        }
        for (String name : names) {
            Integer value = attributes.get(name);
            if (value == null || value < 0 || value > 12) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "El valor de " + name + " debe estar entre 0 y 12.");
            }
        }
    }

    private int getAttribute(Map<String, Integer> attributes, String name, String label) {
        Integer value = attributes.get(name);
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona una " + label + " valida.");
        }
        return value;
    }

    private CharacterSheet findCharacter(String id) {
        CharacterSheet character = characters.get(id);
        if (character == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontro el personaje.");
        }
        return character;
    }

    private CharacterResponse toResponse(CharacterSheet character) {
        int fortitude = character.characteristics.get("Fortaleza");
        int willpower = character.characteristics.get("Voluntad");
        int reflexes = character.characteristics.get("Reflejos");
        int intellect = character.characteristics.get("Intelecto");
        int combat = character.skills.get("Combate");
        int stamina = fortitude + willpower / 2;
        int defense = Math.max(character.skills.get("Forma_Fisica"), combat) + 5;

        return new CharacterResponse(
                character.id,
                character.name,
                Map.copyOf(character.characteristics),
                Map.copyOf(character.skills),
                character.drama,
                reflexes + intellect / 2,
                stamina,
                stamina * 3,
                defense,
                defense - 2,
                (fortitude + combat) / 4,
                combat / 4,
                campaignLevel.characterPoints(),
                campaignLevel.skillPoints());
    }

    private DiceResponse generateDice() {
        int[] values = {
                ThreadLocalRandom.current().nextInt(1, 11),
                ThreadLocalRandom.current().nextInt(1, 11),
                ThreadLocalRandom.current().nextInt(1, 11)
        };
        Arrays.sort(values);
        String special = null;
        if (values[0] == 1 && values[1] == 1) {
            special = values[2] == 1 ? "Pifia triple" : "Pifia doble";
        } else if (values[1] == 10 && values[2] == 10) {
            special = values[0] == 10 ? "Critico triple" : "Critico doble";
        }
        return new DiceResponse(values[0], values[1], values[2], special);
    }

    private String formatDice(DiceResponse dice) {
        return dice.minimum() + ", " + dice.center() + ", " + dice.maximum();
    }

    private void addEvent(String message) {
        events.add(0, new EventResponse(Instant.now(), message));
        if (events.size() > MAX_EVENTS) {
            events.remove(events.size() - 1);
        }
    }

    private CharacterSheet currentCharacter() {
        return findCharacter(turnOrder.get(currentTurn));
    }

    private TurnResponse toTurnResponse() {
        List<TurnParticipant> participants = turnOrder.stream()
                .map(this::findCharacter)
                .map(character -> new TurnParticipant(character.id, character.name))
                .toList();
        return new TurnResponse(turnsStarted, round, currentTurn, participants);
    }

    public record CampaignResponse(
            String name,
            int characterPoints,
            int maximumValue,
            int skillPoints,
            int drama,
            boolean selected) {
    }

    public record CampaignSelectionRequest(@NotBlank String level) {
    }

    public record DiceResponse(int minimum, int center, int maximum, String special) {
    }

    public record UpdateCharacterRequest(
            @NotBlank String name,
            @NotNull Map<String, Integer> characteristics,
            @NotNull Map<String, Integer> skills) {
    }

    public record CreateCharacterRequest(@NotBlank String name) {
    }

    public record CharacterResponse(
            String id,
            String name,
            Map<String, Integer> characteristics,
            Map<String, Integer> skills,
            int drama,
            int initiative,
            int stamina,
            int resistanceTotal,
            int defense,
            int unawareDefense,
            int cac,
            int dis,
            int characterPoints,
            int skillPoints) {
    }

    public record RollRequest(@NotNull RollType type, String characteristic, String skill) {
    }

    public record RollResponse(
            String characterId,
            String characterName,
            RollType type,
            String formula,
            int baseValue,
            DiceResponse dice,
            int total,
            String message,
            Instant createdAt) {
    }

    public record EventResponse(Instant createdAt, String message) {
    }

    public record TurnParticipant(String id, String name) {
    }

    public record TurnResponse(
            boolean started,
            int round,
            int currentTurn,
            List<TurnParticipant> participants) {
    }

    public enum RollType {
        INITIATIVE,
        STAMINA,
        CHARACTERISTIC,
        CHARACTERISTIC_AND_SKILL
    }

    private enum CampaignLevel {
        TITANS(30, 12, 50, 2),
        HEROES(24, 10, 40, 3),
        PROTAGONISTS(18, 9, 40, 4),
        PEOPLE(16, 7, 35, 5);

        private final int characterPoints;
        private final int maximumValue;
        private final int skillPoints;
        private final int drama;

        CampaignLevel(int characterPoints, int maximumValue, int skillPoints, int drama) {
            this.characterPoints = characterPoints;
            this.maximumValue = maximumValue;
            this.skillPoints = skillPoints;
            this.drama = drama;
        }

        public int characterPoints() {
            return characterPoints;
        }

        public int maximumValue() {
            return maximumValue;
        }

        public int skillPoints() {
            return skillPoints;
        }

        public int drama() {
            return drama;
        }
    }

    private static class CharacterSheet {
        private final String id;
        private final String name;
        private final Map<String, Integer> characteristics;
        private final Map<String, Integer> skills;
        private final int drama;

        private CharacterSheet(
                String id,
                String name,
                Map<String, Integer> characteristics,
                Map<String, Integer> skills,
                int drama) {
            this.id = id;
            this.name = name;
            this.characteristics = characteristics;
            this.skills = skills;
            this.drama = drama;
        }
    }
}
