package art.arcane.auramprogression.visibility;

import art.arcane.auram.compat.adapt.GameplaySkillXp;
import art.arcane.auramprogression.AuramProgression;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID)
public final class AdaptActions {
    public record Offer(String label, boolean ready) {}
    public enum Phase { START, HOLD, STOP }
    public interface Handler {
        boolean handle(ServerPlayer player, Phase phase);
    }

    private record Action(Function<ServerPlayer, Offer> preview, Handler handler) {}
    record Choice(String id, Offer offer) {}
    private static final Map<String, Action> ACTIONS = new ConcurrentSkipListMap<>();
    private static final Map<ServerPlayer, AdaptActions> PLAYERS = new WeakHashMap<>();
    private List<Choice> sent = List.of();
    private String held;
    private long lastHandled;
    private long heartbeat;
    private long nextPress;

    private AdaptActions() {}

    public static void register(String id, Function<ServerPlayer, Offer> preview, Handler handler) {
        if (ACTIONS.putIfAbsent(id, new Action(preview, handler)) != null) {
            throw new IllegalArgumentException("Duplicate Adapt action: " + id);
        }
    }

    private static boolean available(ServerPlayer player) {
        return GameplaySkillXp.eligible(player) && player.isAlive() && !player.isSleeping()
                && player.containerMenu == player.inventoryMenu;
    }

    static void input(ServerPlayer player, String id, Phase phase) {
        var state = PLAYERS.get(player);
        if (state == null) return;
        long now = player.level().getGameTime();
        if (phase != Phase.START) {
            if (!id.equals(state.held)) return;
            if (phase == Phase.STOP) state.stop(player);
            else state.heartbeat = now;
            return;
        }
        if (state.held != null || now < state.nextPress || !available(player)) return;
        state.nextPress = now + 3;
        var action = ACTIONS.get(id);
        if (action == null || state.sent.stream().noneMatch(choice -> choice.id.equals(id) && choice.offer.ready)) return;
        Offer current = action.preview.apply(player);
        if (current != null && current.ready && action.handler.handle(player, Phase.START)) {
            state.held = id;
            state.lastHandled = now;
            state.heartbeat = now;
        }
        state.refresh(player);
    }

    private void stop(ServerPlayer player) {
        if (held == null) return;
        var action = ACTIONS.get(held);
        held = null;
        action.handler.handle(player, Phase.STOP);
    }

    private void refresh(ServerPlayer player) {
        List<Choice> choices = new ArrayList<>();
        if (available(player)) ACTIONS.forEach((id, action) -> {
            var offer = action.preview.apply(player);
            if (offer != null) choices.add(new Choice(id, offer));
        });
        if (!sent.equals(choices)) {
            sent = List.copyOf(choices);
            VisibilityNetwork.choices(player, sent);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || ACTIONS.isEmpty()) return;
        var state = PLAYERS.computeIfAbsent(player, ignored -> new AdaptActions());
        long now = player.level().getGameTime();
        if (state.held != null && state.lastHandled != now) {
            state.lastHandled = now;
            if (!available(player) || now - state.heartbeat > 8 || !ACTIONS.get(state.held).handler.handle(player, Phase.HOLD)) {
                state.stop(player);
            }
        }
        if (player.tickCount % 5 == 0) state.refresh(player);
    }

    static void forget(ServerPlayer player) {
        var state = PLAYERS.remove(player);
        if (state != null) state.stop(player);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer player) forget(player);
    }
}
