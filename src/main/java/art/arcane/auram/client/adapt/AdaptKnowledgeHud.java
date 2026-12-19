package art.arcane.auram.client.adapt;

import art.arcane.adapt.api.client.AdaptClientApi;
import art.arcane.adapt.api.client.InsightFocusTiming;
import art.arcane.auramprogression.AuramProgression;
import art.arcane.auram.client.menu.AuramMenu;
import art.arcane.auram.compat.adapt.AdaptKnowledgeNetwork;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AdaptKnowledgeHud {
    private AdaptKnowledgeHud() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        if (ModList.get().isLoaded("adapt")) {
            event.enqueueWork(() -> {
                AdaptClientApi.insightFocusTiming(new InsightFocusTiming(65, 155));
                var hud = AdaptClientApi.hud();
                hud.holdNotificationsWhile(AuramMenu::holdsXpNotifications);
                AdaptKnowledgeNetwork.setReceiver(gain -> hud.showKnowledge(gain.skill(), gain.amount(), gain.level(), gain.progress()));
            });
        }
    }
}
