package it.patric.levelexp.core.port;

import it.patric.levelexp.api.model.LevelProfile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfileRepository {

    default void init() {
        // default no-op
    }

    default boolean ping() {
        return true;
    }

    default List<LevelProfile> loadAll() {
        return List.of();
    }

    default String backendId() {
        return "unknown";
    }

    Optional<LevelProfile> load(UUID playerId);

    void save(LevelProfile profile);

    boolean setBossBarEnabled(UUID playerId, boolean enabled);

    default boolean tryClaimProgressionKey(UUID playerId, String sourceKey, String claimKey) {
        return false;
    }

    default int loadAdvancementSyncLevel(UUID playerId) {
        return 0;
    }

    default void saveAdvancementSyncLevel(UUID playerId, int level) {
        // default no-op
    }

    default long appendClusterChange(
            UUID playerId,
            String sourceNodeId,
            long points,
            int level,
            boolean bossBarEnabled,
            String reason,
            long changedAtEpochMs
    ) {
        return 0L;
    }

    default List<ClusterChangeEntry> fetchClusterChangesAfter(long changeId, String currentNodeId, int limit) {
        return List.of();
    }

    default long findClusterReplayCursor(long replayWindowSeconds) {
        return 0L;
    }

    default long latestClusterChangeId() {
        return 0L;
    }

    default long estimateClusterLagMs(long lastSeenChangeId, String currentNodeId) {
        return 0L;
    }

    default void close() {
        // default no-op
    }
}
