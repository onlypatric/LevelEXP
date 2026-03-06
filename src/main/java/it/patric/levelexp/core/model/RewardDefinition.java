package it.patric.levelexp.core.model;

import java.util.List;

public record RewardDefinition(
        List<String> commands,
        List<String> callbackKeys
) {
    public RewardDefinition {
        commands = commands == null ? List.of() : List.copyOf(commands);
        callbackKeys = callbackKeys == null ? List.of() : List.copyOf(callbackKeys);
    }

    public static RewardDefinition empty() {
        return new RewardDefinition(List.of(), List.of());
    }
}
