package art.arcane.auramprogression.visibility;

import art.arcane.auramprogression.AuramProgression;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.List;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, value = Dist.CLIENT)
public final class AdaptActionKey {
    private static final KeyMapping KEY = new KeyMapping("key.auramprogression.action", GLFW.GLFW_KEY_SEMICOLON, "key.categories.gameplay");
    private static List<AdaptActions.Choice> choices = List.of();
    private static int selected;
    private static String held;
    private static boolean muted;

    private AdaptActionKey() {}

    enum Press {
        ACTIVATE, NEXT, TOGGLE_HINTS;

        static Press resolve(boolean control, boolean alt) {
            if (control) return TOGGLE_HINTS;
            return alt ? NEXT : ACTIVATE;
        }
    }

    @Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(KEY);
        }
    }

    static void choices(List<AdaptActions.Choice> next) {
        String previous = choices.isEmpty() ? null : choices.get(selected).id();
        choices = next;
        selected = 0;
        for (int index = 0; index < choices.size(); index++) {
            if (choices.get(index).id().equals(previous)) selected = index;
        }
    }

    static void reset() {
        choices(List.of());
        held = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return;
        boolean active = client.screen == null && client.isWindowActive() && !client.isPaused();
        while (KEY.consumeClick()) {
            if (!active || choices.isEmpty() || held != null) continue;
            switch (Press.resolve(Screen.hasControlDown(), Screen.hasAltDown())) {
                case TOGGLE_HINTS -> muted = !muted;
                case NEXT -> selected = (selected + 1) % choices.size();
                case ACTIVATE -> {
                    if (choices.get(selected).offer().ready()) {
                        held = choices.get(selected).id();
                        VisibilityNetwork.input(held, AdaptActions.Phase.START);
                    }
                }
            }
        }
        if (held == null) return;
        if (!active || !KEY.isDown()) {
            VisibilityNetwork.input(held, AdaptActions.Phase.STOP);
            held = null;
        } else if (client.player.tickCount % 4 == 0) {
            VisibilityNetwork.input(held, AdaptActions.Phase.HOLD);
        }
    }

    @SubscribeEvent
    public static void hint(RenderGuiEvent.Post event) {
        var client = Minecraft.getInstance();
        if (muted || choices.isEmpty() || client.options.hideGui || client.screen != null) return;
        var offer = choices.get(selected).offer();
        String key = KEY.getTranslatedKeyMessage().getString();
        String text = "[" + key + "] " + offer.label();
        if (choices.size() > 1) text += "  [Alt+" + key + "] next";
        int width = event.getWindow().getGuiScaledWidth();
        int top = event.getWindow().getGuiScaledHeight() - 84;
        var lines = client.font.split(net.minecraft.network.chat.Component.literal(text), width - 12);
        for (var line : lines) {
            event.getGuiGraphics().drawCenteredString(client.font, line, width / 2, top, offer.ready() ? 0xFFFFFF : 0xFFCB85);
            top += client.font.lineHeight;
        }
    }
}
