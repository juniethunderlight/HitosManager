package com.roleplayhitos.api;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class CharacterFileRepository {

    private static final Pattern SAFE_ID = Pattern.compile("[a-zA-Z0-9-]+");

    private final Path directory;
    private final ObjectMapper objectMapper;

    public CharacterFileRepository(
            ObjectMapper objectMapper,
            @Value("${hitos.characters.directory:data/characters}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.objectMapper = objectMapper;
    }

    public synchronized List<CharacterFile> findAll() {
        try {
            Files.createDirectories(directory);
            List<CharacterFile> characters = new ArrayList<>();
            try (Stream<Path> files = Files.list(directory)) {
                for (Path file : files
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".json"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList()) {
                    CharacterFile character = objectMapper.readValue(file.toFile(), CharacterFile.class);
                    validateFileIdentity(file, character);
                    characters.add(character);
                }
            }
            return List.copyOf(characters);
        } catch (IOException exception) {
            throw new UncheckedIOException("No se pudieron leer las fichas de " + directory, exception);
        }
    }

    public synchronized CharacterFile save(CharacterFile character) {
        Path target = fileFor(character.id());
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, character.id(), ".tmp");
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), character);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return character;
        } catch (IOException exception) {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw new UncheckedIOException("No se pudo guardar la ficha " + character.id(), exception);
        }
    }

    public synchronized void delete(String id) {
        try {
            Files.deleteIfExists(fileFor(id));
        } catch (IOException exception) {
            throw new UncheckedIOException("No se pudo borrar la ficha " + id, exception);
        }
    }

    private Path fileFor(String id) {
        if (id == null || !SAFE_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("El identificador de ficha no es valido.");
        }
        Path file = directory.resolve(id + ".json").normalize();
        if (!file.getParent().equals(directory)) {
            throw new IllegalArgumentException("El identificador de ficha no es valido.");
        }
        return file;
    }

    private void validateFileIdentity(Path file, CharacterFile character) {
        if (character.id() == null || !file.getFileName().toString().equals(character.id() + ".json")) {
            throw new IllegalStateException("El nombre no coincide con el identificador de la ficha: " + file);
        }
        fileFor(character.id());
    }

    public record CharacterFile(
            String id,
            String name,
            Map<String, Integer> characteristics,
            Map<String, Integer> skills,
            Map<String, String> characteristicAspects,
            Map<String, String> skillAspects,
            int drama) {
    }
}
