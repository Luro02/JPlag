package de.jplag.java_cpg;

import static de.jplag.java_cpg.token.CpgTokenType.ASSERT_STATEMENT;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeAssertion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.graph.declarations.RecordDeclaration;
import de.jplag.NormalizationRecorder;
import de.jplag.SharedTokenType;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.java_cpg.transformation.GraphTransformation;
import de.jplag.java_cpg.transformation.StructuralRole;
import de.jplag.java_cpg.transformation.matching.pattern.GraphPattern;
import de.jplag.java_cpg.transformation.matching.pattern.GraphPatternBuilder;
import de.jplag.java_cpg.transformation.matching.pattern.Match;
import de.jplag.java_cpg.transformation.matching.pattern.SimpleGraphPattern;
import de.jplag.java_cpg.transformation.operations.GraphMutationContext;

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

    @Test
    void zipTokenIdentitiesSurviveNormalizationAndDistinguishArchives(@TempDir Path temporaryDirectory) throws Exception {
        String source = "class Example { int value() { assert true; return 1; } }";
        try (FileSystem firstZip = FileSystems.newFileSystem(temporaryDirectory.resolve("first.zip"), Map.of("create", "true"));
                FileSystem secondZip = FileSystems.newFileSystem(temporaryDirectory.resolve("second.zip"), Map.of("create", "true"))) {
            Path firstEntry = write(firstZip.getPath("/"), "Example.java", source);
            Path secondEntry = write(secondZip.getPath("/"), "Example.java", source);
            List<Token> baseline = new JavaCpgLanguage().withNormalizations(List.of()).parse(Set.of(firstEntry), false);
            List<Token> normalized = new JavaCpgLanguage().withNormalizations(List.of(removeAssertion)).parse(Set.of(firstEntry), true);
            List<Token> otherArchive = new JavaCpgLanguage().parse(Set.of(secondEntry), false);

            assertTrue(baseline.stream().anyMatch(token -> token.getType() == ASSERT_STATEMENT));
            assertEquals(baseline.stream().filter(token -> token.getType() != ASSERT_STATEMENT).map(Token::identity).toList(),
                    normalized.stream().map(Token::identity).toList());
            assertTrue(Collections.disjoint(baseline.stream().map(Token::identity).toList(), otherArchive.stream().map(Token::identity).toList()));
        }
    }

    @Test
    void interruptedCallerDoesNotRemoveSourcesBeforeTranslationCompletes(@TempDir Path temporaryDirectory) throws Exception {
        String source = "class Example {}";
        try (FileSystem zip = FileSystems.newFileSystem(temporaryDirectory.resolve("submission.zip"), Map.of("create", "true"))) {
            Path archiveEntry = write(zip.getPath("/"), "Example.java", source);
            var stagedPath = new CompletableFuture<Path>();
            var releaseWorker = new CompletableFuture<Void>();
            var adapter = new CpgAdapter(blockingTransformation(stagedPath, releaseWorker));
            var translation = new FutureTask<>(() -> adapter.adapt(Set.of(archiveEntry), false, NormalizationRecorder.DISABLED));
            Thread caller = Thread.startVirtualThread(translation);

            Path stagedFile;
            try {
                stagedFile = stagedPath.get(10, TimeUnit.SECONDS);
                caller.interrupt();
                var failure = assertThrows(ExecutionException.class, () -> translation.get(10, TimeUnit.SECONDS));
                assertInstanceOf(InterruptedException.class, failure.getCause());
                assertEquals(source, Files.readString(stagedFile));
            } finally {
                releaseWorker.complete(null);
            }
            long waitStarted = System.nanoTime();
            while (Files.exists(stagedFile) && System.nanoTime() - waitStarted < TimeUnit.SECONDS.toNanos(10)) {
                Thread.sleep(10);
            }
            assertTrue(Files.notExists(stagedFile), "The translation did not clean up the staged ZIP source");
        }
    }

    private static GraphTransformation blockingTransformation(CompletableFuture<Path> stagedPath, CompletableFuture<Void> releaseWorker) {
        var pattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<RecordDeclaration> build() {
                return create(RecordDeclaration.class, StructuralRole.RECORD_DECLARATION);
            }
        }.build();
        return new GraphTransformation() {
            @Override
            public void apply(Match match, TranslationContext context, GraphMutationContext mutationContext) {
                stagedPath.complete(Path.of(match.getRepresentingNode().getLocation().getArtifactLocation().getUri()));
                releaseWorker.join();
            }

            @Override
            public ExecutionOrder executionOrder() {
                return ExecutionOrder.ASCENDING_LOCATION;
            }

            @Override
            public ExecutionPhase phase() {
                return ExecutionPhase.OBLIGATORY;
            }

            @Override
            public GraphPattern sourcePattern() {
                return pattern;
            }

            @Override
            public String name() {
                return "blockTranslation";
            }
        };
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
