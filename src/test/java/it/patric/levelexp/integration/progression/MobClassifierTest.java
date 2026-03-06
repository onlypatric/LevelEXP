package it.patric.levelexp.integration.progression;

import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MobClassifierTest {

    @Test
    void shouldClassifyBossPassiveAndHostile() {
        MobClassifier classifier = new MobClassifier(ProgressionConfigModel.MobClassification.defaults());

        assertEquals(MobClassifier.MobType.BOSS, classifier.classify(EntityType.WITHER));
        assertEquals(MobClassifier.MobType.PASSIVE, classifier.classify(EntityType.COW));
        assertEquals(MobClassifier.MobType.HOSTILE, classifier.classify(EntityType.ZOMBIE));
    }
}
