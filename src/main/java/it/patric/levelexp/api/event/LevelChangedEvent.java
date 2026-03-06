package it.patric.levelexp.api.event;

import it.patric.levelexp.api.model.LevelProgressSnapshot;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class LevelChangedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final LevelProgressSnapshot snapshot;

    public LevelChangedEvent(LevelProgressSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public LevelProgressSnapshot snapshot() {
        return snapshot;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
