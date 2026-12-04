package de.jplag.scheme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SchemeTokenPositionTest {
    @Test
    void singleCharacterNumberHasExclusiveEnd(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("example.scm");
        Files.writeString(file, "(if #t 1 0)\n");

        var number = new SchemeLanguage().parse(Set.of(file.toFile()), false).stream().filter(token -> token.getType() == SchemeTokenType.S_NUMBER)
                .findFirst().orElseThrow();

        assertEquals(8, number.getStartColumn());
        assertEquals(9, number.getEndColumn());
    }
}
