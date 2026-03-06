package it.patric.levelexp.core.port;

import java.util.UUID;

public record ClusterChangeEntry(
        long changeId,
        UUID playerId,
        String sourceNodeId,
        long points,
        int level,
        boolean bossBarEnabled,
        String reason,
        long changedAtEpochMs
) {
}
