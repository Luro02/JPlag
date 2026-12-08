package de.jplag.java_cpg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.jplag.SharedTokenType;
import de.jplag.Token;
import de.jplag.TokenType;

class ZipSourceTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void zipSourcesKeepTheirPathsAndTokenPositions(boolean normalize, @TempDir Path temporaryDirectory) throws Exception {
        Path directoryRoot = Files.createDirectory(temporaryDirectory.resolve("submission"));
        Path archive = temporaryDirectory.resolve("submission.zip");
        try (FileSystem zip = FileSystems.newFileSystem(archive, Map.of("create", "true"))) {
            Path archiveRoot = zip.getPath("/");
            String entry = "sample/Example.java";
            String helper = "sample/Helper.java";
            String entrySource = "package sample; class Example { int example() { return new Helper().value(); } }";
            String helperSource = "package sample; class Helper { int value() { return 1; } }";
            Set<Path> directoryFiles = new LinkedHashSet<>(
                    List.of(write(directoryRoot, entry, entrySource), write(directoryRoot, helper, helperSource)));
            Set<Path> archiveFiles = new LinkedHashSet<>(List.of(write(archiveRoot, entry, entrySource), write(archiveRoot, helper, helperSource)));

            JavaCpgLanguage language = new JavaCpgLanguage();
            List<Token> directoryTokens = language.parse(directoryFiles, normalize);
            List<Token> archiveTokens = language.parse(archiveFiles, normalize);

            assertTrue(directoryTokens.stream().anyMatch(token -> token.getType() != SharedTokenType.FILE_END));
            assertEquals(directoryFiles, directoryTokens.stream().map(Token::getFile).collect(Collectors.toSet()));
            assertEquals(archiveFiles, archiveTokens.stream().map(Token::getFile).collect(Collectors.toSet()));
            assertEquals(archiveFiles, archiveTokens.stream().filter(token -> token.getType() == SharedTokenType.FILE_END).map(Token::getFile)
                    .collect(Collectors.toSet()));
            assertEquals(locations(directoryRoot, directoryTokens), locations(archiveRoot, archiveTokens));
        }
    }

    private static Path write(Path root, String path, String content) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private static List<TokenLocation> locations(Path root, List<Token> tokens) {
        return tokens.stream().map(token -> new TokenLocation(token.getType(), root.relativize(token.getFile()).toString().replace('\\', '/'),
                token.getStartLine(), token.getStartColumn(), token.getEndLine(), token.getEndColumn())).toList();
    }

    private record TokenLocation(TokenType type, String path, int line, int column, int endLine, int endColumn) {
    }
}
