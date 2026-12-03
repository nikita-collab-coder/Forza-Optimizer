package dev.optimized.mod.access;

/**
 * Per-object occlusion state, stored on entities and block entities by mixins. The render thread reads the result and
 * queues tests; the culling thread writes results. Both fields are volatile.
 */
public interface CullState {
    /** {@code frame << 1 | hidden} of the last finished test, 0 if never tested. */
    long optimized$cullResult();

    void optimized$setCullResult(long result);

    /** Whether a test is queued and not finished yet. */
    boolean optimized$cullQueued();

    void optimized$setCullQueued(boolean queued);
}
