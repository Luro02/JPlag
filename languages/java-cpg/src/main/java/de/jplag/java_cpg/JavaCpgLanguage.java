package de.jplag.java_cpg;

import static de.jplag.java_cpg.CpgNormalization.DFG_NORMALIZATION;
import static de.jplag.java_cpg.transformation.TransformationRepository.forStatementToWhileStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.ifWithNegatedConditionResolution;
import static de.jplag.java_cpg.transformation.TransformationRepository.inlineSingleUseConstant;
import static de.jplag.java_cpg.transformation.TransformationRepository.inlineSingleUseVariable;
import static de.jplag.java_cpg.transformation.TransformationRepository.moveConstantToOnlyUsingClass;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeAssertion;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeEmptyConstructor;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeEmptyDeclarationStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeEmptyRecord;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeGetterMethod;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeImplicitStandardConstructor;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeLibraryField;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeLibraryRecord;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeOptionalGetCall;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeOptionalOfCall;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeUnsupportedConstructor;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeUnsupportedMethod;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapDoStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapElseStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapForEachStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapForStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapThenStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapWhileStatement;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import de.jplag.Language;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.NormalizationRecorder;
import de.jplag.ParsingException;
import de.jplag.Token;
import de.jplag.java_cpg.transformation.GraphTransformation;
import de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase;

import com.google.auto.service.AutoService;

/**
 * This class represents the frond end of the CPG module of JPlag.
 */
@AutoService(Language.class)
public class JavaCpgLanguage implements NormalizableLanguage {
    private static final int DEFAULT_MINIMUM_TOKEN_MATCH = 9;
    private static final List<String> FILE_EXTENSIONS = List.of(".java");
    private static final String NAME = "Java Code Property Graph module";
    private static final String IDENTIFIER = "java-cpg";
    private final CpgAdapter cpgAdapter;

    /**
     * Creates a new {@link JavaCpgLanguage} with all transformations active.
     */
    public JavaCpgLanguage() {
        this.cpgAdapter = new CpgAdapter(obligatoryTransformations());
        this.cpgAdapter.addTransformations(allTransformations());
    }

    private JavaCpgLanguage(CpgAdapter cpgAdapter) {
        this.cpgAdapter = cpgAdapter;
    }

    /**
     * Adds the given {@link GraphTransformation} to the list to apply to the submissions.
     * @param transformation the transformation
     */
    public void addTransformation(GraphTransformation transformation) {
        this.cpgAdapter.addTransformation(transformation);
    }

    /**
     * Adds the given {@link GraphTransformation}s to the list to apply to the submissions.
     * @param transformations the transformations
     */
    public void addTransformations(GraphTransformation[] transformations) {
        this.cpgAdapter.addTransformations(transformations);
    }

    @Override
    public String getIdentifier() {
        return IDENTIFIER;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public int minimumTokenMatch() {
        return DEFAULT_MINIMUM_TOKEN_MATCH;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Graph transformations retain selection order within each execution phase; DFG normalization keeps its fixed pipeline
     * position. The copy retains all obligatory transformations registered on this instance.
     * @throws NullPointerException if the selection is null
     */
    @Override
    public JavaCpgLanguage withNormalizations(List<? extends Normalization> enabledNormalizations) {
        Objects.requireNonNull(enabledNormalizations);
        if (!new HashSet<>(availableNormalizations()).containsAll(enabledNormalizations)) {
            throw new IllegalArgumentException("Unsupported normalizations: " + enabledNormalizations);
        }

        var requiredTransformations = cpgAdapter.snapshot(false).transformations();
        var adapter = new CpgAdapter(requiredTransformations.toArray(GraphTransformation[]::new));

        for (Normalization normalization : enabledNormalizations) {
            if (normalization instanceof GraphTransformation transformation) {
                adapter.addTransformation(transformation);
            }
        }

        adapter.setReorderingEnabled(enabledNormalizations.contains(DFG_NORMALIZATION));
        return new JavaCpgLanguage(adapter);
    }

    @Override
    public String getVersionFlagInformation() {
        return "Java (CPG frontend)";
    }

    @Override
    public List<Token> parse(Set<Path> files, boolean normalize) throws ParsingException {
        return this.parse(files, normalize, NormalizationRecorder.DISABLED);
    }

    @Override
    public List<Token> parse(Set<Path> files, boolean normalize, NormalizationRecorder recorder) throws ParsingException {
        try {
            return cpgAdapter.adapt(files, normalize, recorder);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        }
    }

    @Override
    public boolean requiresCoreNormalization() {
        return false;
    }

    /**
     * Resets the set of transformations to the obligatory transformations only.
     */
    public void resetTransformations() {
        this.cpgAdapter.clearTransformations();
    }

    /**
     * Returns the set of transformations required to ensure that the tokenization works properly.
     * @return the array of obligatory transformations
     */
    private GraphTransformation[] obligatoryTransformations() {
        return new GraphTransformation[] {wrapThenStatement, wrapElseStatement, wrapForStatement, wrapForEachStatement, wrapWhileStatement,
                wrapDoStatement};
    }

    /**
     * Returns the suggested optional transformations, excluding obligatory rules.
     * @return the array of recommended transformations
     */
    public GraphTransformation[] standardTransformations() {
        return new GraphTransformation[] {removeOptionalOfCall, removeOptionalGetCall, moveConstantToOnlyUsingClass, inlineSingleUseVariable,
                removeLibraryRecord, removeEmptyRecord,};
    }

    /**
     * Returns all optional normalization and cleanup transformations, excluding obligatory rules.
     * @return the array of all transformations
     */
    public GraphTransformation[] allTransformations() {
        return new GraphTransformation[] {ifWithNegatedConditionResolution, forStatementToWhileStatement, removeOptionalOfCall, removeOptionalGetCall,
                removeGetterMethod, moveConstantToOnlyUsingClass, inlineSingleUseConstant, inlineSingleUseVariable, removeEmptyDeclarationStatement,
                removeImplicitStandardConstructor, removeLibraryRecord, removeLibraryField, removeEmptyConstructor, removeUnsupportedConstructor,
                removeUnsupportedMethod, removeEmptyRecord, removeAssertion,};
    }

    /**
     * {@inheritDoc}
     * <p>
     * Includes DFG normalization and built-in optional graph transformations, but not custom registrations.
     */
    @Override
    public List<Normalization> availableNormalizations() {
        List<Normalization> result = new ArrayList<>(List.of(DFG_NORMALIZATION));

        Arrays.stream(allTransformations()).filter(transformation -> transformation.phase() != ExecutionPhase.OBLIGATORY).forEach(result::add);

        return result;
    }

    @Override
    public List<String> fileExtensions() {
        return FILE_EXTENSIONS;
    }

    @Override
    public boolean supportsNormalization() {
        return true;
    }

    @Override
    public boolean hasPriority() {
        return false;
    }
}
