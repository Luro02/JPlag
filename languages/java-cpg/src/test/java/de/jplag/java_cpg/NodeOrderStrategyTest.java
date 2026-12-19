package de.jplag.java_cpg;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.fraunhofer.aisec.cpg.TranslationConfiguration;
import de.fraunhofer.aisec.cpg.TranslationManager;
import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.frontends.java.JavaLanguage;
import de.fraunhofer.aisec.cpg.graph.Name;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;
import de.fraunhofer.aisec.cpg.sarif.PhysicalLocation;
import de.fraunhofer.aisec.cpg.sarif.Region;
import de.jplag.Token;
import de.jplag.java_cpg.visitor.NodeOrderStrategy;

import kotlin.jvm.JvmClassMappingKt;

/**
 * Checks file ordering and method ordering with and without a translation's call-graph order.
 */
class NodeOrderStrategyTest {
    private static final Path FILE = Path.of("src", "test", "resources", "java", "GetterSetter.java").toAbsolutePath();

    @Test
    void fileOrderIsStableWithinMainAndNonMainGroups(@TempDir Path directory) throws Exception {
        List<Path> files = new ArrayList<>();
        for (String relativePath : List.of("b/Main.java", "z/Main.java", "a/Example.java", "c/Example.java")) {
            Path file = directory.resolve(relativePath);
            Files.createDirectories(file.getParent());
            boolean main = relativePath.endsWith("Main.java");
            Files.writeString(file, "package " + file.getParent().getFileName() + "; class " + (main ? "Main" : "Example") + " { "
                    + (main ? "static void main() {}" : "int value;") + " }");
            files.add(file);
        }
        var language = new JavaCpgLanguage().withNormalizations(List.of());

        for (var inputOrder : List.of(files, files.reversed())) {
            var tokens = language.parse(new LinkedHashSet<>(inputOrder), false);
            assertEquals(files, tokens.stream().map(Token::getFile).distinct().toList());
        }
    }

    /**
     * The method order offers `Cell.lineToString` and `Cell.toString` as candidates of unresolved calls in the order of the
     * translation units, so their placement used to depend on the order in which the submission's files were passed in.
     * @param directory the submission directory
     * @throws Exception if the fixture cannot be written or parsed
     */
    @Test
    void methodOrderDoesNotDependOnInputFileOrder(@TempDir Path directory) throws Exception {
        Path main = writeGameClass(directory, "Main", """
                public final class Main {
                    public static void main(String[] args) {
                        Field field = new Field(3);
                        System.out.println(field.toString());
                    }
                }
                """);
        Path field = writeGameClass(directory, "Field", """
                public class Field {
                    private final Cell[][] field;
                    public Field(int size) { field = new Cell[size][size]; }
                    public String toString() {
                        StringBuilder output = new StringBuilder();
                        for (int i = 0; i < field.length; i++) {
                            StringBuilder row = new StringBuilder();
                            row.append(field[i][0].lineToString());
                            for (int j = 0; j < field[i].length; j++) {
                                row.append(field[i][j].toString());
                            }
                            output.append(row.toString().stripTrailing()).append(System.lineSeparator());
                        }
                        return output.toString();
                    }
                }
                """);
        Path cell = writeGameClass(directory, "Cell", """
                public class Cell {
                    private boolean rightOccupied;
                    public String lineToString() { return rightOccupied ? "|" : " "; }
                    public String toString() { return "   " + lineToString(); }
                }
                """);
        var language = new JavaCpgLanguage().withNormalizations(List.of());

        var expected = tokenPositions(language.parse(new LinkedHashSet<>(List.of(main, field, cell)), false));
        for (var inputOrder : List.of(List.of(main, cell, field), List.of(field, main, cell), List.of(field, cell, main), List.of(cell, main, field),
                List.of(cell, field, main))) {
            assertEquals(expected, tokenPositions(language.parse(new LinkedHashSet<>(inputOrder), false)), inputOrder::toString);
        }
    }

    private static Path writeGameClass(Path directory, String name, String body) throws IOException {
        Path file = directory.resolve("game").resolve(name + ".java");
        Files.createDirectories(file.getParent());
        return Files.writeString(file, "package game;\n" + body);
    }

    private static List<String> tokenPositions(List<Token> tokens) {
        return tokens.stream().map(token -> token.getType() + "@" + token.getFile().getFileName() + ":" + token.getLine()).toList();
    }

    @Test
    void sourceOrderPlacesMissingLocationsLast() {
        var record = new Record();
        record.setMethods(List.of(method("later", 11), method("implicit", 0), method("earlier", 7)));

        assertEquals(List.of("earlier", "later", "implicit"), methodNames(new NodeOrderStrategy(), record));
    }

    @Test
    void missingLocationsKeepInsertionOrder() {
        var record = new Record();
        record.setMethods(List.of(method("first", 0), method("second", 0)));

        assertEquals(List.of("first", "second"), methodNames(new NodeOrderStrategy(), record));
    }

    /**
     * Source positions may change after indexing; unranked methods must not precede ranked methods.
     * @throws Exception if the fixture cannot be read or parsed
     */
    @Test
    void callGraphOrderTakesPrecedenceOverSourceOrder() throws Exception {
        var configuration = new TranslationConfiguration.Builder().sourceLocations(FILE.toFile())
                .registerLanguage(JvmClassMappingKt.getKotlinClass(JavaLanguage.class)).build();
        var graph = TranslationManager.builder().config(configuration).build().analyze(null, null).get();
        var record = record(graph, "GetterSetter");
        var strategy = new NodeOrderStrategy();
        strategy.getIterator(graph);

        Method getter = record.getMethods().getFirst();
        Method setter = record.getMethods().getLast();
        PhysicalLocation getterLocation = getter.getLocation();
        getter.setLocation(setter.getLocation());
        setter.setLocation(getterLocation);
        record.addDeclaration(method("unrankedLater", 2));
        record.addDeclaration(method("unrankedEarlier", 1));

        assertEquals(List.of("getInstance", "setInstance", "unrankedEarlier", "unrankedLater"), methodNames(strategy, record));
    }

    /**
     * Reading {@code numbers.length} makes CPG infer a record for {@code int}. The call must still reach all overloads that
     * accept one argument.
     * @param directory temporary directory for the fixture
     * @throws Exception if the fixture cannot be written or parsed
     */
    @Test
    void callOrderIncludesAllOverloadsAcceptingTheArgumentCount(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("Main.java");
        Files.writeString(file, """
                import java.util.List;
                class Main {
                    public static void main(String[] args) {
                        int[] numbers = new int[2];
                        show(numbers.length);
                    }
                    static void show() {}
                    static void show(List values) {}
                    static void show(Object value) {}
                    static void show(int value, int... rest) {}
                }
                """);
        var graph = new CpgAdapter().translate(Set.of(file));
        var record = record(graph, "Main");
        var strategy = new NodeOrderStrategy();
        strategy.getIterator(graph);

        List<String> order = new ArrayList<>();
        strategy.getIterator(record).forEachRemaining(node -> {
            if (node instanceof Method method) {
                List<String> parameterTypes = method.getParameters().stream().map(p -> p.getType().getName().getLocalName()).toList();
                order.add(method.getName().getLocalName() + parameterTypes);
            }
        });

        assertEquals(List.of("main[String[]]", "show[List]", "show[Object]", "show[int, int[]]", "show[]"), order);
    }

    private static Record record(TranslationResult graph, String name) {
        return SubgraphWalker.INSTANCE.flattenAST(graph, _ -> false).stream().filter(Record.class::isInstance).map(Record.class::cast)
                .filter(candidate -> candidate.getName().getLocalName().equals(name)).findFirst().orElseThrow();
    }

    private static Method method(String name, int line) {
        var method = new Method();
        method.setName(new Name(name, null, "."));
        method.setBody(new Block());
        if (line > 0) {
            method.setLocation(new PhysicalLocation(FILE.toUri(), new Region(line, 1, line, 2)));
        }
        return method;
    }

    private static List<String> methodNames(NodeOrderStrategy strategy, Record record) {
        List<String> names = new ArrayList<>();
        strategy.getIterator(record).forEachRemaining(node -> {
            if (node instanceof Method method) {
                names.add(method.getName().getLocalName());
            }
        });
        return names;
    }
}
