package de.jplag.java_cpg.transformation.operations;

import java.util.List;
import java.util.Objects;

import de.fraunhofer.aisec.cpg.graph.Node;
import de.jplag.NormalizationRecorder;
import de.jplag.java_cpg.token.TokenIdentityTracker;

/**
 * Mutable graph-editing state owned by one translation, whose passes execute sequentially.
 */
public final class GraphMutationContext implements AutoCloseable {
    private final Node dummyNeighbor;
    private final NormalizationRecorder recorder;
    private final TokenIdentityTracker tokenIdentities;
    private volatile boolean closed;

    /**
     * Creates independent intermediary state for one translation.
     */
    public GraphMutationContext() {
        this(NormalizationRecorder.DISABLED);
    }

    /**
     * Creates state shared by the passes of one translation.
     * @param recorder receives token snapshots during this translation
     */
    public GraphMutationContext(NormalizationRecorder recorder) {
        this.dummyNeighbor = new Node() {
        };
        this.closed = false;
        this.recorder = Objects.requireNonNull(recorder);
        this.tokenIdentities = new TokenIdentityTracker();
    }

    /**
     * Returns this translation's intermediary node.
     * @return the intermediary node
     */
    public Node getDummyNeighbor() {
        return dummyNeighbor;
    }

    /**
     * @return the recorder for this translation, possibly disabled
     */
    public NormalizationRecorder getRecorder() {
        return recorder;
    }

    /**
     * Returns token correlation anchors independently of transformation annotations.
     * @return translation-local token identities
     */
    public TokenIdentityTracker getTokenIdentities() {
        return tokenIdentities;
    }

    /**
     * Releases saved nodes and remaining intermediary edges after analysis has completed.
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        // Reattached halves are no longer in these lists and must survive the translation.
        List.copyOf(dummyNeighbor.getNextEOGEdges()).forEach(TransformationUtil::removeEogEdge);
        List.copyOf(dummyNeighbor.getPrevEOGEdges()).forEach(TransformationUtil::removeEogEdge);
        tokenIdentities.clear();

        closed = true;
    }
}
