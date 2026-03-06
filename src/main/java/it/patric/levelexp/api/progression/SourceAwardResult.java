package it.patric.levelexp.api.progression;

import it.patric.levelexp.api.model.LevelProgressSnapshot;

public record SourceAwardResult(
        boolean accepted,
        long awardedPoints,
        String sourceKey,
        String reason,
        String rejectReason,
        LevelProgressSnapshot snapshotNullable
) {

    public static SourceAwardResult accepted(String sourceKey, long awardedPoints, String reason, LevelProgressSnapshot snapshot) {
        return new SourceAwardResult(true, Math.max(0L, awardedPoints), sourceKey, reason, "", snapshot);
    }

    public static SourceAwardResult rejected(String sourceKey, String rejectReason) {
        return new SourceAwardResult(false, 0L, sourceKey, "", rejectReason == null ? "unknown" : rejectReason, null);
    }
}
