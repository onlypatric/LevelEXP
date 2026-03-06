package it.patric.levelexp.api.event;

import it.patric.levelexp.api.model.LevelProgressSnapshot;
import org.bukkit.event.HandlerList;

public class LevelUpEvent extends LevelChangedEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    public LevelUpEvent(LevelProgressSnapshot snapshot) {
        super(snapshot);
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
