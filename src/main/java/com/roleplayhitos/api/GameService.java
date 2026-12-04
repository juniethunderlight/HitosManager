package com.roleplayhitos.api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    private final Map<String, InitiativeResult> turnInitiatives = new LinkedHashMap<>();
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
                emptyAspects(CHARACTERISTICS),
                emptyAspects(SKILLS),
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
        Map<String, String> characteristicAspects = request.characteristicAspects() == null
                ? character.characteristicAspects
                : validateAspectValues(request.characteristicAspects(), CHARACTERISTICS, "aspectos de caracteristicas");
        Map<String, String> skillAspects = request.skillAspects() == null
                ? character.skillAspects
                : validateAspectValues(request.skillAspects(), SKILLS, "aspectos de habilidades");

        CharacterSheet updated = new CharacterSheet(
                character.id,
                request.name().trim(),
                new LinkedHashMap<>(request.characteristics()),
                new LinkedHashMap<>(request.skills()),
                characteristicAspects,
                skillAspects,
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
                base = initiativeBase(character);
                formula = "Iniciativa (" + describeAttribute(character, "Reflejos")
                        + " + " + describeAttribute(character, "Intelecto") + " / 2 = " + base
                        + ") + dado central";
            }
            case STAMINA -> {
                base = character.characteristics.get("Fortaleza")
                        + character.characteristics.get("Voluntad") / 2;
                formula = "Aguante (" + describeAttribute(character, "Fortaleza")
                        + " + " + describeAttribute(character, "Voluntad") + " / 2 = " + base
                        + ") + dado central";
            }
            case CHARACTERISTIC -> {
                int value = getAttribute(character.characteristics, request.characteristic(), "caracteristica");
                base = value + campaignLevel.skillPoints() / 4;
                formula = describeAttribute(character, request.characteristic()) + " + media de habilidades ("
                        + campaignLevel.skillPoints() / 4 + ") + dado central";
            }
            case CHARACTERISTIC_AND_SKILL -> {
                int characteristic = getAttribute(character.characteristics, request.characteristic(), "caracteristica");
                int skill = getAttribute(character.skills, request.skill(), "habilidad");
                base = characteristic + skill;
                formula = describeAttribute(character, request.characteristic()) + " + "
                        + describeAttribute(character, request.skill()) + " + dado central";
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

    public synchronized TurnResponse startTurns(TurnSetupRequest request) {
        List<String> participantIds = request == null
                ? List.copyOf(characters.keySet())
                : request.participantIds();
        if (participantIds == null || participantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona al menos un personaje para el combate.");
        }
        if (new LinkedHashSet<>(participantIds).size() != participantIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se puede seleccionar dos veces el mismo personaje.");
        }

        Map<String, ManualInitiativeRequest> manualInitiatives = request == null || request.initiatives() == null
                ? Map.of()
                : request.initiatives();
        if (!participantIds.containsAll(manualInitiatives.keySet())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La iniciativa manual debe pertenecer a un participante.");
        }
        if (manualInitiatives.values().stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La iniciativa manual no puede estar vacia.");
        }

        Map<String, InitiativeResult> newInitiatives = new LinkedHashMap<>();
        for (String id : participantIds) {
            CharacterSheet character = findCharacter(id);
            ManualInitiativeRequest manualInitiative = manualInitiatives.get(id);
            InitiativeResult initiative = manualInitiative == null
                    ? rollInitiative(character)
                    : createManualInitiative(character, manualInitiative);
            newInitiatives.put(id, initiative);
        }
        List<String> newTurnOrder = participantIds.stream()
                .sorted(Comparator.comparingInt((String id) -> newInitiatives.get(id).total()).reversed())
                .toList();
        turnInitiatives.clear();
        turnInitiatives.putAll(newInitiatives);
        turnOrder = newTurnOrder;
        currentTurn = 0;
        round = 1;
        turnsStarted = true;
        for (String id : participantIds) {
            addInitiativeEvent(findCharacter(id), turnInitiatives.get(id));
        }
        addEvent("Combate iniciado: " + currentCharacter().name + " comienza.");
        return toTurnResponse();
    }

    public synchronized TurnResponse nextTurn(NextTurnRequest request) {
        if (!turnsStarted) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inicia el seguimiento de turnos primero.");
        }
        if (request != null && (request.participantId() == null) != (request.initiative() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica el personaje y su iniciativa manual.");
        }
        boolean roundComplete = request != null
                && Boolean.TRUE.equals(request.roundComplete());
        if (roundComplete && currentTurn != turnOrder.size() - 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La ronda no ha llegado al final de la cola de turnos.");
        }
        if (roundComplete && request != null && request.participantIds() != null) {
            return finishRound(request);
        }
        List<String> addedParticipantIds = request == null || request.addParticipantIds() == null
                ? List.of()
                : request.addParticipantIds();
        if (new LinkedHashSet<>(addedParticipantIds).size() != addedParticipantIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se puede incorporar dos veces el mismo personaje.");
        }
        if (addedParticipantIds.stream().anyMatch(turnOrder::contains)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El personaje ya participa en el combate.");
        }
        if (!roundComplete && !addedParticipantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Los participantes solo se pueden incorporar al finalizar la ronda.");
        }
        List<String> removedParticipantIds = request == null || request.removeParticipantIds() == null
                ? List.of()
                : request.removeParticipantIds();
        if (new LinkedHashSet<>(removedParticipantIds).size() != removedParticipantIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se puede retirar dos veces el mismo personaje.");
        }
        if (!roundComplete && !removedParticipantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Los participantes solo se pueden retirar al finalizar la ronda.");
        }
        if (removedParticipantIds.stream().anyMatch(id -> !turnOrder.contains(id))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Solo se pueden retirar personajes que participan en el combate.");
        }
        if (removedParticipantIds.stream().anyMatch(addedParticipantIds::contains)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se puede retirar e incorporar el mismo personaje en una ronda.");
        }
        if (turnOrder.size() - removedParticipantIds.size() + addedParticipantIds.size() == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe quedar al menos un participante en el combate.");
        }

        String currentId = currentCharacter().id;
        CharacterSheet manualCharacter = null;
        InitiativeResult manualInitiative = null;
        if (request != null && request.initiative() != null) {
            if (removedParticipantIds.contains(request.participantId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se puede cambiar la iniciativa de un personaje que se va a retirar.");
            }
            manualCharacter = addedParticipantIds.contains(request.participantId())
                    ? findCharacter(request.participantId())
                    : findTurnParticipant(request.participantId());
            manualInitiative = createManualInitiative(manualCharacter, request.initiative());
        }

        Map<String, InitiativeResult> addedInitiatives = new LinkedHashMap<>();
        for (String id : addedParticipantIds) {
            CharacterSheet character = findCharacter(id);
            InitiativeResult initiative = manualCharacter != null && manualCharacter.id.equals(id)
                    ? manualInitiative
                    : rollInitiative(character);
            addedInitiatives.put(id, initiative);
        }

        List<String> updatedOrder = new ArrayList<>(turnOrder);
        updatedOrder.removeAll(removedParticipantIds);
        for (String id : removedParticipantIds) {
            turnInitiatives.remove(id);
            addEvent("Participante retirado del combate: " + findCharacter(id).name);
        }
        for (Map.Entry<String, InitiativeResult> entry : addedInitiatives.entrySet()) {
            CharacterSheet character = findCharacter(entry.getKey());
            turnInitiatives.put(entry.getKey(), entry.getValue());
            addInitiativeEvent(character, entry.getValue());
            updatedOrder.add(entry.getKey());
        }
        if (manualCharacter != null && !addedInitiatives.containsKey(manualCharacter.id)) {
            turnInitiatives.put(manualCharacter.id, manualInitiative);
            addInitiativeEvent(manualCharacter, manualInitiative);
        }
        if (!removedParticipantIds.isEmpty() || !addedInitiatives.isEmpty() || manualInitiative != null) {
            turnOrder = List.copyOf(updatedOrder);
            sortTurnOrder(currentId);
        }
        if (roundComplete) {
            currentTurn = 0;
            round++;
        } else {
            currentTurn++;
            if (currentTurn == turnOrder.size()) {
                currentTurn = 0;
                round++;
            }
        }
        addEvent("Turno de " + currentCharacter().name + " (ronda " + round + ")");
        return toTurnResponse();
    }

    private TurnResponse finishRound(NextTurnRequest request) {
        List<String> participantIds = request.participantIds();
        if (participantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona al menos un personaje para la siguiente ronda.");
        }
        if (new LinkedHashSet<>(participantIds).size() != participantIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se puede seleccionar dos veces el mismo personaje.");
        }
        if (request.participantId() != null || request.initiative() != null
                || (request.addParticipantIds() != null && !request.addParticipantIds().isEmpty())
                || (request.removeParticipantIds() != null && !request.removeParticipantIds().isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indica los participantes y las iniciativas de la ronda en una sola lista.");
        }

        Map<String, ManualInitiativeRequest> manualInitiatives =
                request.initiatives() == null ? Map.of() : request.initiatives();
        if (!participantIds.containsAll(manualInitiatives.keySet())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La iniciativa manual debe pertenecer a un participante de la siguiente ronda.");
        }
        if (manualInitiatives.values().stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La iniciativa manual no puede estar vacia.");
        }

        Map<String, InitiativeResult> newInitiatives = new LinkedHashMap<>();
        for (String id : participantIds) {
            CharacterSheet character = findCharacter(id);
            ManualInitiativeRequest manualInitiative = manualInitiatives.get(id);
            InitiativeResult initiative = manualInitiative == null
                    ? rollInitiative(character)
                    : createManualInitiative(character, manualInitiative);
            newInitiatives.put(id, initiative);
        }

        for (String id : turnOrder) {
            if (!newInitiatives.containsKey(id)) {
                addEvent("Participante retirado del combate: " + findCharacter(id).name);
            }
        }
        turnInitiatives.clear();
        turnInitiatives.putAll(newInitiatives);
        turnOrder = participantIds.stream()
                .sorted(Comparator.comparingInt((String id) -> turnInitiatives.get(id).total()).reversed())
                .toList();
        currentTurn = 0;
        round++;
        turnsStarted = true;
        for (String id : turnOrder) {
            addInitiativeEvent(findCharacter(id), turnInitiatives.get(id));
        }
        addEvent("Ronda " + round + " iniciada: " + currentCharacter().name + " comienza.");
        return toTurnResponse();
    }

    public synchronized TurnResponse repeatInitiative(String id) {
        CharacterSheet character = findTurnParticipant(id);
        String currentId = currentCharacter().id;
        InitiativeResult initiative = rollInitiative(character);
        turnInitiatives.put(id, initiative);
        addInitiativeEvent(character, initiative);
        sortTurnOrder(currentId);
        return toTurnResponse();
    }

    public synchronized TurnResponse setInitiative(String id, ManualInitiativeRequest request) {
        CharacterSheet character = findTurnParticipant(id);
        String currentId = currentCharacter().id;
        InitiativeResult initiative = createManualInitiative(character, request);
        turnInitiatives.put(id, initiative);
        addInitiativeEvent(character, initiative);
        sortTurnOrder(currentId);
        return toTurnResponse();
    }

    public synchronized TurnResponse removeTurnParticipant(String id) {
        CharacterSheet character = findTurnParticipant(id);
        removeFromTurnOrder(id);
        addEvent("Participante retirado del turn tracker: " + character.name);
        return toTurnResponse();
    }

    public synchronized TurnResponse resetTurns() {
        turnOrder = List.of();
        turnInitiatives.clear();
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
                storedAspects(file.characteristicAspects(), CHARACTERISTICS, "aspectos de caracteristicas"),
                storedAspects(file.skillAspects(), SKILLS, "aspectos de habilidades"),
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
                character.characteristicAspects,
                character.skillAspects,
                character.drama);
    }

    private void removeFromTurnOrder(String id) {
        int removedIndex = turnOrder.indexOf(id);
        turnInitiatives.remove(id);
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

    private Map<String, String> emptyAspects(List<String> names) {
        Map<String, String> aspects = new LinkedHashMap<>();
        names.forEach(name -> aspects.put(name, ""));
        return aspects;
    }

    private Map<String, String> storedAspects(Map<String, String> aspects, List<String> names, String label) {
        if (aspects == null) {
            return emptyAspects(names);
        }
        if (!aspects.keySet().equals(new LinkedHashSet<>(names))
                || names.stream().anyMatch(name -> aspects.get(name) == null)) {
            throw new IllegalStateException("La lista de " + label + " guardada no es valida.");
        }
        return new LinkedHashMap<>(aspects);
    }

    private Map<String, String> validateAspectValues(Map<String, String> aspects, List<String> names, String label) {
        if (aspects == null || !aspects.keySet().equals(new LinkedHashSet<>(names))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La lista de " + label + " no es valida.");
        }
        for (String name : names) {
            if (aspects.get(name) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El aspecto de " + name + " no puede ser nulo.");
            }
        }
        return new LinkedHashMap<>(aspects);
    }

    private String describeAttribute(CharacterSheet character, String name) {
        Integer value = character.characteristics.get(name);
        Map<String, String> aspects = character.characteristicAspects;
        if (value == null) {
            value = character.skills.get(name);
            aspects = character.skillAspects;
        }
        String aspect = aspects.get(name);
        String description = aspect == null || aspect.isBlank()
                ? name
                : name + ": \"" + aspect.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        return description + " (" + value + ")";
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
                Map.copyOf(character.characteristicAspects),
                Map.copyOf(character.skillAspects),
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
        return createDiceResponse(values);
    }

    private DiceResponse createDiceResponse(int[] values) {
        String special = null;
        if (values[0] == 1 && values[1] == 1) {
            special = values[2] == 1 ? "Pifia triple" : "Pifia doble";
        } else if (values[1] == 10 && values[2] == 10) {
            special = values[0] == 10 ? "Critico triple" : "Critico doble";
        }
        return new DiceResponse(values[0], values[1], values[2], special);
    }

    private InitiativeResult rollInitiative(CharacterSheet character) {
        DiceResponse dice = generateDice();
        return new InitiativeResult(initiativeBase(character) + dice.center(), dice);
    }

    private InitiativeResult createManualInitiative(
            CharacterSheet character,
            ManualInitiativeRequest request) {
        if (request == null || (request.total() == null) == (request.dice() == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Introduce la iniciativa total o los tres resultados de dados.");
        }
        if (request.total() != null) {
            if (request.total() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La iniciativa total no puede ser negativa.");
            }
            return new InitiativeResult(request.total(), null);
        }

        List<Integer> values = request.dice();
        if (values.size() != 3 || values.stream().anyMatch(value -> value == null || value < 0 || value > 10)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Introduce exactamente tres resultados entre 0 y 10.");
        }
        int[] sortedValues = values.stream()
                .mapToInt(value -> value == 0 ? 10 : value)
                .sorted()
                .toArray();
        DiceResponse dice = createDiceResponse(sortedValues);
        return new InitiativeResult(initiativeBase(character) + dice.center(), dice);
    }

    private int initiativeBase(CharacterSheet character) {
        return character.characteristics.get("Reflejos")
                + character.characteristics.get("Intelecto") / 2;
    }

    private void addInitiativeEvent(CharacterSheet character, InitiativeResult initiative) {
        String result = initiative.dice() == null
                ? initiative.total() + " (introducida manualmente)"
                : initiative.total() + " (" + formatDice(initiative.dice()) + ")";
        addEvent("Iniciativa de " + character.name + ": " + result);
    }

    private CharacterSheet findTurnParticipant(String id) {
        if (!turnsStarted || !turnOrder.contains(id)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El personaje no participa en el combate actual.");
        }
        return findCharacter(id);
    }

    private void sortTurnOrder(String currentCharacterId) {
        turnOrder = turnOrder.stream()
                .sorted(Comparator.comparingInt((String id) -> turnInitiatives.get(id).total()).reversed())
                .toList();
        currentTurn = turnOrder.indexOf(currentCharacterId);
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
                .map(character -> {
                    InitiativeResult initiative = turnInitiatives.get(character.id);
                    return new TurnParticipant(character.id, character.name, initiative.total(), initiative.dice());
                })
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
            @NotNull Map<String, Integer> skills,
            Map<String, String> characteristicAspects,
            Map<String, String> skillAspects) {
    }

    public record CreateCharacterRequest(@NotBlank String name) {
    }

    public record CharacterResponse(
            String id,
            String name,
            Map<String, Integer> characteristics,
            Map<String, Integer> skills,
            Map<String, String> characteristicAspects,
            Map<String, String> skillAspects,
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

    public record ManualInitiativeRequest(Integer total, List<Integer> dice) {
    }

    public record TurnSetupRequest(
            List<String> participantIds,
            Map<String, ManualInitiativeRequest> initiatives) {
    }

    public record NextTurnRequest(
            String participantId,
            ManualInitiativeRequest initiative,
            List<String> addParticipantIds,
            List<String> removeParticipantIds,
            Boolean roundComplete,
            List<String> participantIds,
            Map<String, ManualInitiativeRequest> initiatives) {
    }

    public record TurnParticipant(String id, String name, int initiative, DiceResponse dice) {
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

    private record InitiativeResult(int total, DiceResponse dice) {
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
        private final Map<String, String> characteristicAspects;
        private final Map<String, String> skillAspects;
        private final int drama;

        private CharacterSheet(
                String id,
                String name,
                Map<String, Integer> characteristics,
                Map<String, Integer> skills,
                Map<String, String> characteristicAspects,
                Map<String, String> skillAspects,
                int drama) {
            this.id = id;
            this.name = name;
            this.characteristics = characteristics;
            this.skills = skills;
            this.characteristicAspects = characteristicAspects;
            this.skillAspects = skillAspects;
            this.drama = drama;
        }
    }
}
