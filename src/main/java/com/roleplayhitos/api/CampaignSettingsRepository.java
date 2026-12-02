package com.roleplayhitos.api;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class CampaignSettingsRepository {

    private final Path file;
    private final ObjectMapper objectMapper;

    public CampaignSettingsRepository(
            ObjectMapper objectMapper,
            @Value("${hitos.campaign.file:data/campaign.json}") String file) {
        this.file = Path.of(file).toAbsolutePath().normalize();
        this.objectMapper = objectMapper;
    }

    public synchronized String loadLevel() {
        if (!Files.exists(file)) {
            return "PEOPLE";
        }
        try {
            CampaignSettings settings = objectMapper.readValue(file.toFile(), CampaignSettings.class);
            if (settings == null || settings.level() == null || settings.level().isBlank()) {
                throw new IllegalStateException("El nivel de campana no esta definido en " + file);
            }
            return settings.level();
        } catch (IOException exception) {
            throw new UncheckedIOException("No se pudo leer la configuracion de campana " + file, exception);
        }
    }

    public synchronized void saveLevel(String level) {
        Path temporary = null;
        try {
            Files.createDirectories(file.getParent());
            temporary = Files.createTempFile(file.getParent(), "campaign-", ".tmp");
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(temporary.toFile(), new CampaignSettings(level));
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw new UncheckedIOException("No se pudo guardar el nivel de campana en " + file, exception);
        }
    }

    public record CampaignSettings(String level) {
    }
}
