package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.dimensions.DimensionLegacyProofs;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

public final class LegacyUnlocks {
    private static final String SNAPSHOT = "auram.legacy_proofs.v1";
    static final String RECOVERY = "auram.legacy_proofs.recovery.v1";
    private static final List<BiConsumer<ServerPlayer, LegacyProofs>> SOURCES = new CopyOnWriteArrayList<>();
    private static final Set<UUID> WAITING = new HashSet<>();

    private LegacyUnlocks() {}

    public static void register(BiConsumer<ServerPlayer, LegacyProofs> source) {
        SOURCES.add(source);
    }

    public static void install() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, LegacyUnlocks::login);
        bus.addListener(EventPriority.HIGHEST, LegacyUnlocks::retry);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) WAITING.remove(player.getUUID());
        });
    }

    public static boolean eligible(ServerPlayer player, Id slot, boolean personalProof) {
        return player != null && !(player instanceof FakePlayer) && player.server.isSameThread()
                && (personalProof || eligible(AuramAdapt.profile(player), slot, false));
    }

    public static boolean eligible(PlayerProfile profile, Id slot, boolean personalProof) {
        return personalProof || profile != null && profile.isReady() && profile.hasLegacyUnlock(slot);
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        var data = player.getPersistentData();
        var persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        captureOnce(player.getUUID(), persisted, () -> {
            var proofs = new LegacyProofs(player.getUUID(), persisted, id -> {
                var advancement = player.server.getAdvancements().getAdvancement(id);
                if (advancement == null) throw new IllegalStateException("Missing advancement: " + id);
                return player.getAdvancements().getOrStartProgress(advancement).isDone();
            });
            DimensionLegacyProofs.capture(proofs);
            for (var source : SOURCES) {
                try {
                    source.accept(player, proofs);
                } catch (RuntimeException | LinkageError failure) {
                    LogUtils.getLogger().warn("Legacy source failed for {}", player.getUUID(), failure);
                }
            }
            return proofs;
        });
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        if (!apply(player.getUUID(), persisted, AuramAdapt.profile(player))) WAITING.add(player.getUUID());
    }

    private static void retry(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !(event.player instanceof ServerPlayer player)
                || !WAITING.contains(player.getUUID()) || player instanceof FakePlayer) return;
        if (apply(player.getUUID(), player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG),
                AuramAdapt.profile(player))) WAITING.remove(player.getUUID());
    }

    static void captureOnce(UUID owner, CompoundTag persisted, Supplier<LegacyProofs> capture) {
        if (persisted.contains(SNAPSHOT)) return;
        var answers = new CompoundTag();
        var proofs = capture.get();
        var unresolved = proofs.finishCapture();
        proofs.answers().forEach((id, earned) -> answers.putBoolean(id.toString(), earned));
        var snapshot = new CompoundTag();
        snapshot.putUUID("owner", owner);
        snapshot.put("answers", answers);
        snapshot.put("unresolved", unresolved);
        persisted.put(SNAPSHOT, snapshot);
    }

    private static void recover(UUID owner, CompoundTag persisted, CompoundTag snapshot) {
        var backup = persisted.getCompound(RECOVERY);
        if (!backup.hasUUID("owner") || !owner.equals(backup.getUUID("owner"))) {
            LogUtils.getLogger().warn("Ignoring mismatched legacy recovery snapshot for {}", owner);
            return;
        }
        var answers = snapshot.getCompound("answers");
        var unresolved = snapshot.getCompound("unresolved");
        var saved = backup.getCompound("answers");
        for (String key : saved.getAllKeys()) {
            if (answers.contains(key) || !unresolved.getBoolean(key) || !saved.contains(key, Tag.TAG_BYTE)) continue;
            byte value = saved.getByte(key);
            if (value != 0 && value != 1) continue;
            answers.putByte(key, value);
            unresolved.remove(key);
            LogUtils.getLogger().info("Restored legacy answer {} for {} from backup", key, owner);
        }
        persisted.remove(RECOVERY);
    }

    static boolean apply(UUID owner, CompoundTag persisted, PlayerProfile profile) {
        if (profile == null || !profile.isReady() || !owner.equals(profile.uuid())) return false;
        var snapshot = persisted.getCompound(SNAPSHOT);
        if (!snapshot.hasUUID("owner") || !owner.equals(snapshot.getUUID("owner"))
                || !snapshot.contains("answers", Tag.TAG_COMPOUND)) {
            LogUtils.getLogger().warn("Ignoring invalid legacy proof snapshot for {}", owner);
            return true;
        }
        if (persisted.contains(RECOVERY, Tag.TAG_COMPOUND)) recover(owner, persisted, snapshot);
        var answers = snapshot.getCompound("answers");
        for (String key : answers.getAllKeys()) {
            Id id = Id.tryParse(key);
            if (id != null && answers.contains(key, Tag.TAG_BYTE) && (answers.getByte(key) == 0 || answers.getByte(key) == 1)) {
                profile.importLegacyUnlock(id, answers.getBoolean(key));
            }
        }
        return true;
    }
}
