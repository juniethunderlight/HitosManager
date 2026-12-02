package com.roleplayhitos.api;

import java.util.List;

import com.roleplayhitos.api.GameService.CharacterResponse;
import com.roleplayhitos.api.GameService.CampaignResponse;
import com.roleplayhitos.api.GameService.CampaignSelectionRequest;
import com.roleplayhitos.api.GameService.CreateCharacterRequest;
import com.roleplayhitos.api.GameService.DiceResponse;
import com.roleplayhitos.api.GameService.EventResponse;
import com.roleplayhitos.api.GameService.ManualInitiativeRequest;
import com.roleplayhitos.api.GameService.NextTurnRequest;
import com.roleplayhitos.api.GameService.RollRequest;
import com.roleplayhitos.api.GameService.RollResponse;
import com.roleplayhitos.api.GameService.TurnSetupRequest;
import com.roleplayhitos.api.GameService.TurnResponse;
import com.roleplayhitos.api.GameService.UpdateCharacterRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = {"http://localhost:5173", "http://localhost:3000"})
public class GameController {

    private final GameService gameService;

    public GameController(GameService gameService) {
        this.gameService = gameService;
    }

    @GetMapping("/campaigns")
    public List<CampaignResponse> getCampaignLevels() {
        return gameService.getCampaignLevels();
    }

    @PutMapping("/campaign")
    public List<CampaignResponse> selectCampaign(@Valid @RequestBody CampaignSelectionRequest request) {
        return gameService.selectCampaign(request.level());
    }

    @GetMapping("/dice/roll")
    public DiceResponse rollDice() {
        return gameService.rollDice();
    }

    @GetMapping("/characters")
    public List<CharacterResponse> getCharacters() {
        return gameService.getCharacters();
    }

    @PostMapping("/characters")
    public CharacterResponse createCharacter(@Valid @RequestBody CreateCharacterRequest request) {
        return gameService.createCharacter(request);
    }

    @PutMapping("/characters/{id}")
    public CharacterResponse updateCharacter(
            @PathVariable String id,
            @Valid @RequestBody UpdateCharacterRequest request) {
        return gameService.updateCharacter(id, request);
    }

    @DeleteMapping("/characters/{id}")
    public void deleteCharacter(@PathVariable String id) {
        gameService.deleteCharacter(id);
    }

    @PostMapping("/characters/{id}/rolls")
    public RollResponse rollForCharacter(
            @PathVariable String id,
            @Valid @RequestBody RollRequest request) {
        return gameService.rollForCharacter(id, request);
    }

    @GetMapping("/turns")
    public TurnResponse getTurns() {
        return gameService.getTurns();
    }

    @PostMapping("/turns/start")
    public TurnResponse startTurns(@RequestBody(required = false) TurnSetupRequest request) {
        return gameService.startTurns(request);
    }

    @PostMapping("/turns/next")
    public TurnResponse nextTurn(@RequestBody(required = false) NextTurnRequest request) {
        return gameService.nextTurn(request);
    }

    @PostMapping("/turns/participants/{id}/initiative/roll")
    public TurnResponse repeatInitiative(@PathVariable String id) {
        return gameService.repeatInitiative(id);
    }

    @PutMapping("/turns/participants/{id}/initiative")
    public TurnResponse setInitiative(
            @PathVariable String id,
            @Valid @RequestBody ManualInitiativeRequest request) {
        return gameService.setInitiative(id, request);
    }

    @DeleteMapping("/turns/participants/{id}")
    public TurnResponse removeTurnParticipant(@PathVariable String id) {
        return gameService.removeTurnParticipant(id);
    }

    @DeleteMapping("/turns")
    public TurnResponse resetTurns() {
        return gameService.resetTurns();
    }

    @GetMapping("/events")
    public List<EventResponse> getEvents() {
        return gameService.getEvents();
    }

    @DeleteMapping("/events")
    public List<EventResponse> clearEvents() {
        return gameService.clearEvents();
    }
}
