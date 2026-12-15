package de.jplag.java_cpg.transformation.operations;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.edges.flows.EvaluationOrder;
import de.jplag.NormalizationRecorder;
import de.jplag.java_cpg.token.TokenIdentityTracker;

/**
 * Mutable graph-editing state owned by one translation, whose passes execute sequentially.
 */
public final class GraphMutationContext implements AutoCloseable {
    private final Node dummyNeighbor;
    private final Map<EvaluationOrder, EvaluationOrder> detachedIncomingByOriginal;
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
        this.detachedIncomingByOriginal = new IdentityHashMap<>();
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

    void rememberDetachedIncomingHalf(EvaluationOrder original, EvaluationOrder incoming) {
        detachedIncomingByOriginal.put(original, incoming);
    }

    /**
     * Looks up the half that still enters the original target after an edge was cut. The original edge itself becomes the
     * half that leaves the original source. Saving that original object before editing distinguishes parallel cuts that
     * have the same endpoints.
     * @param original edge captured before the cut
     * @return the incoming half from the most recent cut, or {@code null} if no such half remains attached to the
     * intermediary node
     */
    @Nullable
    public EvaluationOrder getDetachedIncomingHalf(EvaluationOrder original) {
        var incoming = detachedIncomingByOriginal.get(original);
        if (incoming != null && incoming.getStart() == dummyNeighbor && dummyNeighbor.getNextEOGEdges().stream().anyMatch(edge -> edge == incoming)) {
            return incoming;
        }
        return null;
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
        detachedIncomingByOriginal.clear();
        tokenIdentities.clear();

        closed = true;
    }
}
