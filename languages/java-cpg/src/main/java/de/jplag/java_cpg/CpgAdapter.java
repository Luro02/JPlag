package de.jplag.java_cpg;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.stream.Stream;

import de.fraunhofer.aisec.cpg.ConfigurationException;
import de.fraunhofer.aisec.cpg.InferenceConfiguration;
import de.fraunhofer.aisec.cpg.TranslationConfiguration;
import de.fraunhofer.aisec.cpg.TranslationManager;
import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.frontends.java.JavaLanguage;
import de.fraunhofer.aisec.cpg.passes.DynamicInvokeResolver;
import de.fraunhofer.aisec.cpg.passes.EvaluationOrderGraphPass;
import de.fraunhofer.aisec.cpg.passes.ImportResolver;
import de.fraunhofer.aisec.cpg.passes.Pass;
import de.fraunhofer.aisec.cpg.passes.SymbolResolver;
import de.fraunhofer.aisec.cpg.passes.TypeHierarchyResolver;
import de.fraunhofer.aisec.cpg.passes.TypeResolver;
import de.jplag.NormalizationRecorder;
import de.jplag.ParsingException;
import de.jplag.Token;
import de.jplag.java_cpg.passes.AstTransformationPass;
import de.jplag.java_cpg.passes.CpgTransformationPass;
import de.jplag.java_cpg.passes.DfgSortPass;
import de.jplag.java_cpg.passes.FixAstPass;
import de.jplag.java_cpg.passes.GraphMutationPassConfiguration;
import de.jplag.java_cpg.passes.PrepareTransformationPass;
import de.jplag.java_cpg.passes.TokenizationPass;
import de.jplag.java_cpg.passes.TransformationPassConfiguration;
import de.jplag.java_cpg.transformation.GraphTransformation;
import de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase;
import de.jplag.java_cpg.transformation.operations.GraphMutationContext;

import kotlin.jvm.JvmClassMappingKt;
import kotlin.reflect.KClass;

/**
 * This class handles the transformation of files of code to a token list.
 */
public class CpgAdapter {

    private final Collection<GraphTransformation> transformations = new LinkedHashSet<>();
    private boolean reorderingEnabled = true;

    /**
     * Constructs a new {@link CpgAdapter}.
     * @param transformations a list of {@link GraphTransformation}s
     */
    public CpgAdapter(GraphTransformation... transformations) {
        addTransformations(transformations);
    }

    @SuppressWarnings("unchecked")
    /* package-private */ List<Token> adapt(Set<Path> files, boolean normalize, NormalizationRecorder recorder)
            throws ParsingException, InterruptedException {
        assert !files.isEmpty();
        TranslationResult translate = translate(files, snapshot(normalize), recorder);

        return (List<Token>) translate.getScratch().getOrDefault("tokenList", List.of());
    }

    private static final class SourceFiles implements AutoCloseable {
        private final Map<Path, Path> originalPaths = new LinkedHashMap<>();
        private final Map<FileSystem, Path> stagingRoots = new HashMap<>();
        private Path stagingDirectory;

        private void add(Path original) throws IOException {
            Path source = original.toAbsolutePath().normalize();
            Path localPath = source;
            if (source.getFileSystem() != FileSystems.getDefault()) {
                // The CPG frontend needs local files; preserve the archive layout for multi-file submissions.
                if (stagingDirectory == null) {
                    stagingDirectory = Files.createTempDirectory("jplag-java-cpg-");
                }
                Path root = stagingRoots.computeIfAbsent(source.getFileSystem(),
                        _ -> stagingDirectory.resolve(Integer.toString(stagingRoots.size())));
                localPath = root.resolve(source.getRoot().relativize(source).toString()).normalize();
                if (!localPath.startsWith(root) || localPath.equals(root)) {
                    throw new IOException("Cannot stage source outside the translation directory: " + original);
                }
                Files.createDirectories(localPath.getParent());
                Files.copy(source, localPath);
            }
            originalPaths.put(localPath, original);
        }

        private Path originalPath(Path localPath) {
            return originalPaths.getOrDefault(localPath.toAbsolutePath().normalize(), localPath);
        }

        @Override
        public void close() throws IOException {
            if (stagingDirectory != null) {
                List<Path> paths;
                try (Stream<Path> walk = Files.walk(stagingDirectory)) {
                    paths = walk.sorted(Comparator.reverseOrder()).toList();
                }
                for (Path path : paths) {
                    Files.delete(path);
                }
            }
        }
    }

    /**
     * Adds a transformation once, preserving its first registration order within its phase.
     * @param transformation a {@link GraphTransformation}
     */
    public synchronized void addTransformation(GraphTransformation transformation) {
        transformations.add(Objects.requireNonNull(transformation));
    }

    /**
     * Registers the given transformations to be applied in the transformation step.
     * @param transformations the transformations
     */
    public synchronized void addTransformations(GraphTransformation[] transformations) {
        Arrays.stream(transformations).forEach(this::addTransformation);
    }

    /**
     * Clears all non-{@link ExecutionPhase#OBLIGATORY} transformations from the pipeline.
     */
    public synchronized void clearTransformations() {
        transformations.removeIf(transformation -> transformation.phase() != ExecutionPhase.OBLIGATORY);
    }

    private <T extends Pass<?>> KClass<T> getKClass(Class<T> javaPassClass) {
        return JvmClassMappingKt.getKotlinClass(javaPassClass);
    }

    /**
     * Sets {@code reorderingEnabled}. If true, statements may be reordered.
     * @param enabled value for reorderingEnabled.
     */
    public synchronized void setReorderingEnabled(boolean enabled) {
        this.reorderingEnabled = enabled;
    }

    /* package-private */ synchronized TransformationSnapshot snapshot(boolean normalize) {
        return new TransformationSnapshot(
                transformations.stream().filter(transformation -> normalize || transformation.phase() == ExecutionPhase.OBLIGATORY).toList(),
                normalize && reorderingEnabled);
    }

    /* package-private */ record TransformationSnapshot(List<GraphTransformation> transformations, boolean reorderingEnabled) {
        TransformationSnapshot {
            transformations = List.copyOf(transformations);
        }

        TransformationPassConfiguration forPhase(ExecutionPhase phase, GraphMutationContext mutationContext) {
            return new TransformationPassConfiguration(transformations.stream().filter(transformation -> transformation.phase() == phase).toList(),
                    mutationContext);
        }
    }

    /* package-private */ TranslationResult translate(Set<Path> files) throws ParsingException, InterruptedException {
        return translate(files, snapshot(true), NormalizationRecorder.DISABLED);
    }

    private TranslationResult translate(Set<Path> files, TransformationSnapshot snapshot, NormalizationRecorder recorder)
            throws ParsingException, InterruptedException {
        try {
            return analyze(files, snapshot, recorder).get();
        } catch (ConfigurationException | IOException | ExecutionException e) {
            throw new ParsingException(List.copyOf(files).getFirst(), e);
        }
    }

    private CompletableFuture<TranslationResult> analyze(Set<Path> files, TransformationSnapshot snapshot, NormalizationRecorder recorder)
            throws ConfigurationException, IOException {
        InferenceConfiguration inferenceConfiguration = InferenceConfiguration.builder().inferRecords(true).inferDfgForUnresolvedCalls(true).build();
        GraphMutationContext mutationContext = new GraphMutationContext(recorder);
        SourceFiles sources = new SourceFiles();
        CompletableFuture<TranslationResult> analysis;
        try {
            // Submissions arrive as hash sets whose order depends on the absolute paths. CPG keeps the order of the
            // source locations, and method ordering resolves ties through it, so sort to make the tokens independent
            // of where the submission is stored.
            for (Path file : files.stream().sorted().toList()) {
                sources.add(file);
            }
            TranslationConfiguration.Builder configBuilder = new TranslationConfiguration.Builder().inferenceConfiguration(inferenceConfiguration)
                    .sourceLocations(sources.originalPaths.keySet().stream().map(Path::toFile).toArray(File[]::new))
                    .registerLanguage(JvmClassMappingKt.getKotlinClass(JavaLanguage.class))
                    .configurePass(getKClass(TokenizationPass.class), new TokenizationPass.Configuration(sources::originalPath, mutationContext));

            configBuilder.configurePass(getKClass(PrepareTransformationPass.class), snapshot.forPhase(ExecutionPhase.OBLIGATORY, mutationContext));
            configBuilder.configurePass(getKClass(AstTransformationPass.class), snapshot.forPhase(ExecutionPhase.AST_TRANSFORM, mutationContext));
            configBuilder.configurePass(getKClass(CpgTransformationPass.class), snapshot.forPhase(ExecutionPhase.CPG_TRANSFORM, mutationContext));
            configBuilder.configurePass(getKClass(DfgSortPass.class), new GraphMutationPassConfiguration(mutationContext));

            Collection<Class<? extends Pass<?>>> passClasses = new ArrayList<>(List.of(TypeResolver.class, TypeHierarchyResolver.class,
                    ImportResolver.class, SymbolResolver.class, PrepareTransformationPass.class, FixAstPass.class, DynamicInvokeResolver.class,
                    AstTransformationPass.class, EvaluationOrderGraphPass.class,  // creates
                    // EOG
                    DfgSortPass.class, CpgTransformationPass.class, TokenizationPass.class));

            if (!snapshot.reorderingEnabled())
                passClasses.remove(DfgSortPass.class);

            for (Class<? extends Pass<?>> passClass : passClasses) {
                configBuilder.registerPass(getKClass(passClass));
            }

            analysis = TranslationManager.builder().config(configBuilder.build()).build().analyze(null, null);
        } catch (ConfigurationException | IOException | RuntimeException | Error failure) {
            try {
                closeTranslation(sources, mutationContext);
            } catch (IOException | RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }

        // The worker still owns the staged files if the waiting caller is interrupted.
        return analysis.whenComplete((_, _) -> {
            try {
                closeTranslation(sources, mutationContext);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        });
    }

    private static void closeTranslation(SourceFiles sources, GraphMutationContext mutationContext) throws IOException {
        try (sources) {
            mutationContext.close();
        }
    }
}
