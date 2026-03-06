package it.patric.levelexp.integration.progression;

import java.util.Locale;
import java.util.Set;
import org.bukkit.entity.EntityType;

public class MobClassifier {

    public enum MobType {
        PASSIVE,
        HOSTILE,
        BOSS,
        OTHER
    }

    private static final Set<String> DEFAULT_BOSS = Set.of("WITHER", "ENDER_DRAGON", "WARDEN");
    private static final Set<String> DEFAULT_PASSIVE = Set.of(
            "ALLAY", "AXOLOTL", "BAT", "CAT", "CHICKEN", "COD", "COW", "DOLPHIN", "DONKEY", "FOX", "FROG",
            "GLOW_SQUID", "GOAT", "HORSE", "LLAMA", "MULE", "MUSHROOM_COW", "OCELOT", "PANDA", "PARROT",
            "PIG", "POLAR_BEAR", "PUFFERFISH", "RABBIT", "SALMON", "SHEEP", "SKELETON_HORSE", "SNIFFER",
            "SNOWMAN", "SQUID", "STRIDER", "TADPOLE", "TROPICAL_FISH", "TURTLE", "VILLAGER", "WANDERING_TRADER",
            "CAMEL"
    );
    private static final Set<String> DEFAULT_HOSTILE = Set.of(
            "BLAZE", "BOGGED", "BREEZE", "CAVE_SPIDER", "CREEPER", "DROWNED", "ELDER_GUARDIAN", "ENDERMAN",
            "ENDERMITE", "EVOKER", "GHAST", "GIANT", "GUARDIAN", "HOGLIN", "HUSK", "MAGMA_CUBE", "PHANTOM",
            "PIGLIN", "PIGLIN_BRUTE", "PILLAGER", "RAVAGER", "SHULKER", "SILVERFISH", "SKELETON", "SLIME",
            "SPIDER", "STRAY", "VEX", "VINDICATOR", "WARDEN", "WITCH", "WITHER", "WITHER_SKELETON",
            "ZOGLIN", "ZOMBIE", "ZOMBIE_VILLAGER", "ZOMBIFIED_PIGLIN", "ENDER_DRAGON"
    );

    private final ProgressionConfigModel.MobClassification classification;

    public MobClassifier(ProgressionConfigModel.MobClassification classification) {
        this.classification = classification == null
                ? ProgressionConfigModel.MobClassification.defaults()
                : classification;
    }

    public MobType classify(EntityType type) {
        if (type == null) {
            return MobType.OTHER;
        }
        String key = type.name().toUpperCase(Locale.ROOT);

        if (isBoss(key)) {
            return MobType.BOSS;
        }
        if (isPassive(key)) {
            return MobType.PASSIVE;
        }
        if (isHostile(key)) {
            return MobType.HOSTILE;
        }
        return MobType.OTHER;
    }

    private boolean isBoss(String key) {
        if (classification.bossExclude().contains(key)) {
            return false;
        }
        return classification.bossInclude().contains(key) || DEFAULT_BOSS.contains(key);
    }

    private boolean isPassive(String key) {
        if (classification.passiveExclude().contains(key)) {
            return false;
        }
        if (classification.passiveInclude().contains(key)) {
            return true;
        }
        return DEFAULT_PASSIVE.contains(key);
    }

    private boolean isHostile(String key) {
        if (classification.hostileExclude().contains(key)) {
            return false;
        }
        if (classification.hostileInclude().contains(key)) {
            return true;
        }
        return DEFAULT_HOSTILE.contains(key);
    }
}
