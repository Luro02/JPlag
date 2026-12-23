package de.jplag.java_cpg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;

/**
 * Tests for the graphs that {@link CpgAdapter} builds.
 */
class CpgAdapterTest {
    private static final int COLLECTION_ATTEMPTS = 50;

    /**
     * A graph must become collectable once its caller drops it. JPlag parses every submission of a run, so a graph kept
     * alive by process-wide state makes memory grow with the corpus and with every further run in the same JVM. CPG 11.0.6
     * kept every local variable in such a map (Fraunhofer-AISEC/cpg#3146); the fixture's captured local reaches it.
     * @param directory temporary fixture directory
     * @throws Exception if the fixture cannot be written or parsed, or the wait is interrupted
     */
    @Test
    void droppedGraphCanBeCollected(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("Capture.java");
        Files.writeString(file, """
                class Capture {
                    Runnable print(int value) {
                        int local = value;
                        return () -> System.out.println(local);
                    }
                }
                """);
        var graph = new WeakReference<>(new CpgAdapter().translate(Set.of(file)));

        // A single System.gc() call is only a request, so give the collector several chances.
        for (int attempt = 0; attempt < COLLECTION_ATTEMPTS && graph.get() != null; attempt++) {
            System.gc();
            Thread.sleep(20);
        }

        assertNull(graph.get(), "The translation result is still reachable after it was dropped");
    }

    /**
     * The superclass of an enum or a record is implicit. JavaParser 3.28.1 cannot resolve {@code super} there
     * (javaparser/javaparser#5328), which leaves the call, and every call chained onto it, with an unknown type.
     * @param directory temporary fixture directory
     * @throws Exception if the fixture cannot be written or parsed
     */
    @Test
    void superCallsInEnumsAndRecordsHaveAType(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("Card.java");
        Files.writeString(file, """
                enum Card {
                    ACE;
                    String label() { return super.name().trim(); }
                }
                record Point(int x) {
                    int hash() { return super.hashCode(); }
                }
                """);
        var graph = new CpgAdapter().translate(Set.of(file));

        assertEquals(Map.of("name", "java.lang.String", "trim", "java.lang.String", "hashCode", "int"), callTypes(graph));
    }

    /**
     * The common folder of files that share a package includes the package, so it is not their source root.
     * @param directory temporary fixture directory
     * @throws Exception if the fixture cannot be written or parsed
     */
    @Test
    void typesOfTheSamePackageResolve(@TempDir Path directory) throws Exception {
        Path folder = Files.createDirectory(directory.resolve("app"));
        Path entry = Files.writeString(folder.resolve("Entry.java"), """
                package app;
                class Entry { String word; }
                """);
        Path reader = Files.writeString(folder.resolve("Reader.java"), """
                package app;
                class Reader {
                    char first(Entry entry) { return entry.word.charAt(0); }
                }
                """);
        var graph = new CpgAdapter().translate(Set.of(entry, reader));

        assertEquals(Map.of("charAt", "char"), callTypes(graph));
    }

    private static Map<String, String> callTypes(TranslationResult graph) {
        return SubgraphWalker.INSTANCE.flattenAST(graph, node -> false).stream().filter(Call.class::isInstance).map(Call.class::cast)
                .collect(Collectors.toMap(call -> call.getName().getLocalName(), call -> call.getType().getTypeName()));
    }
}
