package de.jplag.java_cpg.token;

import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.TranslationUnit;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;
import de.fraunhofer.aisec.cpg.sarif.PhysicalLocation;

/**
 * Tracks stable identities for AST nodes across graph transformations.
 * <p>
 * Before AST rewrites move, replace, or delete nodes, {@link #initialize(TranslationResult, UnaryOperator)} records
 * each node's original AST path (e.g., {@code /path/to/File.java#/0/2/1}). Later rewrites can pass that identity along
 * to replacement nodes via {@link #inherit(Node, Node)} so generated tokens remain traceable to their original source
 * location.
 */
public final class TokenIdentityTracker {
    private static final Comparator<Node> SOURCE_ORDER = Comparator
            .comparing(Node::getLocation, Comparator.nullsLast(Comparator.comparing(PhysicalLocation::getRegion)))
            .thenComparing(node -> node.getClass().getName()).thenComparing(Node::getName);

    private final Map<Node, String> anchors = new IdentityHashMap<>();

    /**
     * Walks the initial AST and records a deterministic identity for every node.
     * <p>
     * Must be called before any graph transformations run.
     * @param result the parsed translation result to index
     */
    public void initialize(TranslationResult result) {
        initialize(result, UnaryOperator.identity());
    }

    /**
     * Records deterministic identities against original source paths before any graph rewrites.
     * @param result the parsed translation result to index
     * @param originalPath resolves CPG's local paths to the input paths on their original file systems
     */
    public void initialize(TranslationResult result, UnaryOperator<Path> originalPath) {
        anchors.clear();
        // Sort translation units by file to guarantee a deterministic traversal order across runs
        result.getComponents().stream().flatMap(component -> component.getTranslationUnits().stream())
                .sorted(Comparator.comparing(unit -> sourceFile(unit).toString()))
                .forEach(unit -> initialize(unit, originalPath.apply(sourceFile(unit))));
    }

    /**
     * Returns the file a translation unit was parsed from.
     * <p>
     * CPG names a translation unit by its path relative to the analyzed directory, or only by its file name when it lies
     * outside that directory, so the name cannot be used to open the file. The unit's location still refers to the absolute
     * file. The Java frontend sets that location for every parsed file, including an empty one.
     * @param unit a translation unit created by the Java frontend
     * @return the absolute path of the parsed file, as CPG read it (before mapping back to the original input)
     */
    public static Path sourceFile(TranslationUnit unit) {
        return Path.of(unit.getLocation().getArtifactLocation().getUri());
    }

    static String sourceKey(Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        // A ZIP entry's path alone cannot distinguish the same entry in different archives.
        return normalized.getFileSystem() == FileSystems.getDefault() ? normalized.toString() : normalized.toUri().toString();
    }

    private void initialize(TranslationUnit unit, Path source) {
        anchors.put(unit, sourceKey(source) + "#");

        // Use an iterative walker to avoid stack overflows
        var walker = new SubgraphWalker.IterativeGraphWalker<AstNode>(node -> {
            // Children have to be sorted too to ensure sibling indices are deterministic
            var children = node.getAstChildren().stream().sorted(SOURCE_ORDER).toList();

            var prefix = anchors.get(node) + "/";
            for (int i = 0; i < children.size(); i++) {
                anchors.putIfAbsent(children.get(i), prefix + i);
            }
            return children.iterator();
        });
        walker.iterate(unit);
    }

    /**
     * Copies the identity of an original node to a replacement node created during an AST rewrite.
     * <p>
     * If {@code original} has no tracked identity, this method does nothing.
     * @param original the node being replaced
     * @param replacement the newly created node that takes its place
     */
    public void inherit(Node original, Node replacement) {
        String anchor = anchors.get(original);
        if (anchor != null) {
            anchors.put(replacement, anchor);
        }
    }

    /**
     * Looks up the tracked token identity for a node.
     * @param node the AST node emitting a token
     * @param endToken {@code true} if this represents the closing token of the node (e.g., a closing brace)
     * @return the tracked identity, or empty if the node was synthesized without an original anchor
     */
    public Optional<String> get(Node node, boolean endToken) {
        return Optional.ofNullable(anchors.get(node)).map(anchor -> anchor + (endToken ? "/end" : "/start"));
    }

    /**
     * Clears all stored node mappings to allow the AST to be garbage-collected.
     */
    public void clear() {
        anchors.clear();
    }
}
