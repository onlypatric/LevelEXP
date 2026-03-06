package it.patric.levelexp.integration.cluster;

public record ClusterSyncStatus(
        String mode,
        String backend,
        String nodeId,
        long lastSeenChangeId,
        long lagMs,
        int lastBatchSize,
        int lastReconcileCount
) {
}
