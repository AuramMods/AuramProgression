package art.arcane.auram.compat.quests;

import net.minecraft.server.level.ServerPlayer;

/** A reward paid to its claimant, with a check before FTB records the claim. */
public interface PersonalQuestReward {
    boolean canClaim(ServerPlayer player, boolean notify);
}
