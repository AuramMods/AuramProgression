package art.arcane.auramprogression;

import art.arcane.auram.compat.adapt.GameplaySkillXp;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID)
public final class RescueWindow {
    public enum Kind { FAIRY_MEDIC, BLOOD_DEBT }

    private record Rescue(Function<ServerPlayer, String> preview, Predicate<ServerPlayer> pay) {}
    private static final Map<Kind, Rescue> SAVES = new ConcurrentSkipListMap<>();
    private static final Map<ServerPlayer, String> ANNOUNCED = new WeakHashMap<>();
    private static final String UNTIL = "auram:rescue_until";
    public static final int RECOVERY_TICKS = 20 * 30;

    private RescueWindow() {}

    public static void register(Kind kind, Function<ServerPlayer, String> preview, Predicate<ServerPlayer> pay) {
        if (SAVES.putIfAbsent(kind, new Rescue(preview, pay)) != null) {
            throw new IllegalStateException("Duplicate rescue: " + kind);
        }
    }

    public static boolean tryRescue(ServerPlayer victim, BooleanSupplier action) {
        return GameplaySkillXp.eligible(victim) && !victim.isRemoved()
                && attempt(victim.getPersistentData(), victim.server.overworld().getGameTime(), action);
    }

    static boolean attempt(CompoundTag data, long now, BooleanSupplier action) {
        var persistent = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (persistent.getLong(UNTIL) > now) return false;
        persistent.putLong(UNTIL, now + RECOVERY_TICKS);
        data.put(Player.PERSISTED_NBT_TAG, persistent);
        boolean saved = false;
        try {
            saved = action.getAsBoolean();
            return saved;
        } finally {
            if (!saved) persistent.remove(UNTIL);
        }
    }

    public static int remaining(ServerPlayer victim) {
        long until = victim.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(UNTIL);
        return (int) Math.max(0L, until - victim.server.overworld().getGameTime());
    }

    @SubscribeEvent
    public static void preview(TickEvent.PlayerTickEvent event) {
        if (SAVES.isEmpty() || event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer victim)
                || victim.tickCount % 20 != 0 || !GameplaySkillXp.eligible(victim) || !victim.isAlive()) return;
        if (remaining(victim) == 0) {
            for (var rescue : SAVES.values()) {
                String label = rescue.preview.apply(victim);
                if (label == null) continue;
                if (!label.equals(ANNOUNCED.put(victim, label))) {
                    victim.displayClientMessage(Component.literal("After totems: " + label), true);
                }
                return;
            }
        }
        if (ANNOUNCED.remove(victim) != null) {
            victim.displayClientMessage(Component.literal("No Adapt rescue ready."), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (SAVES.isEmpty() || !(event.getEntity() instanceof ServerPlayer victim)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || victim.getHealth() > 0 || !GameplaySkillXp.eligible(victim)) return;
        for (var rescue : SAVES.values()) {
            String label = rescue.preview.apply(victim);
            if (label == null || !tryRescue(victim, () -> rescue.pay.test(victim))) continue;
            if (victim.getHealth() < 2) victim.setHealth(2);
            event.setCanceled(true);
            ANNOUNCED.remove(victim);
            victim.sendSystemMessage(Component.literal(label + " saved you. Adapt rescues recover in 30 seconds."));
            return;
        }
    }
}
