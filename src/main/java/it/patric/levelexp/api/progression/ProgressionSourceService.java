package it.patric.levelexp.api.progression;

import java.util.UUID;
import org.bukkit.entity.Player;

public interface ProgressionSourceService {

    SourceAwardResult award(Player player, String sourceKey, String subtype);

    SourceAwardResult award(UUID playerId, String sourceKey, String subtype, String worldName, String gameModeName);
}
