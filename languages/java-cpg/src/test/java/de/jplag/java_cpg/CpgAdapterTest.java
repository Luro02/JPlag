package de.jplag.java_cpg;

import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the lifecycle of the graphs that {@link CpgAdapter} builds.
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
}
