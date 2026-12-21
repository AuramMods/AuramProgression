package art.arcane.auramprogression;

import art.arcane.auram.compat.adapt.AdaptKnowledgeNetwork;
import art.arcane.auram.compat.adapt.AdaptLegacyPlayerData;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.InsightFocusNetwork;
import art.arcane.auram.compat.adapt.LegacyUnlocks;
import art.arcane.auram.compat.dimensions.DimensionJournalNetwork;
import art.arcane.auram.compat.dimensions.DimensionMilestoneTask;
import art.arcane.auram.compat.dimensions.DimensionProgress;
import art.arcane.auram.compat.quests.AdaptQuestTypes;
import art.arcane.auramprogression.api.Families;
import art.arcane.auramprogression.api.Family;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod(AuramProgression.MOD_ID)
public final class AuramProgression {
    public static final String MOD_ID = "auramprogression";

    public static void registerNetworks() {
        DimensionJournalNetwork.register();
        AdaptKnowledgeNetwork.register();
        InsightFocusNetwork.register();
    }

    public static void install() {
        boolean quests = ModList.get().isLoaded("ftbquests");
        var families = Families.activate(ModList.get()::isLoaded);
        DimensionProgress.install();
        for (Family family : families.enabled()) family.install().run();
        LegacyUnlocks.install();
        AdaptLegacyPlayerData.install();
        AuramAdapt.install(quests, families);
        if (quests) {
            for (Family family : families.enabled()) family.quests().run();
            AdaptQuestTypes.register();
            DimensionMilestoneTask.register();
        }
    }
}
