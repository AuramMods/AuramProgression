package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.AuramSkills;
import art.arcane.auram.compat.adapt.GameplaySkillXp;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Stores personal arrivals and partial minutes alongside the player's vanilla data. */
public final class DimensionProgress {
    private static final String DATA = "AuramDimensionJournal";
    private static final String PENDING_FIELDWORK = "AuramDimensionFieldwork";
    private static final int TICKS_PER_PAYOUT = 1_200;
    private static final XpAward RESIDENCE_XP = XpAward.of(5).from("auram:dimension_residence").silent();
    private static final DimensionSkill[] REALMS = DimensionSkill.values();
    private static final Set<ServerPlayer> WAITING_FOR_ADAPT = Collections.newSetFromMap(new WeakHashMap<>());

    private DimensionProgress() {}

    public static void install() {
        for (DimensionSkill realm : REALMS) {
            if (realm.available()) realm.declare();
        }
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, DimensionProgress::loggedIn);
        bus.addListener(DimensionProgress::changedDimension);
        bus.addListener(DimensionProgress::respawned);
        bus.addListener(DimensionProgress::fieldwork);
        bus.addListener(DimensionProgress::tick);
        DimensionEffects.install();
    }

    public static boolean hasArrived(ServerPlayer player, ResourceLocation level) {
        DimensionSkill realm = DimensionSkill.at(level);
        return realm != null && visits(player).contains(realm.skill.getPath());
    }

    public static boolean permitsSkillReward(ServerPlayer player, Id skill) {
        DimensionSkill realm = DimensionSkill.forSkill(skill);
        return realm == null || hasArrived(player, realm.level) && AuramSkills.isAssigned(player, realm.skill);
    }

    public static boolean permitsChapterReward(ServerPlayer player, String filename) {
        DimensionSkill realm = DimensionSkill.forChapter(filename);
        return realm == null || hasArrived(player, realm.level);
    }

    static int arrivalMask(ServerPlayer player) {
        var visits = visits(player);
        int mask = 0;
        for (DimensionSkill realm : REALMS) {
            if (visits.contains(realm.skill.getPath())) mask |= 1 << realm.ordinal();
        }
        return mask;
    }

    public static boolean completed(ServerPlayer player, ResourceLocation advancementId) {
        var advancement = player.server.getAdvancements().getAdvancement(advancementId);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            arrive(player);
            DimensionJournalNetwork.sync(player);
            WAITING_FOR_ADAPT.add(player);
            queueQuestRewards(player);
        }
    }

    private static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncFirstArrival(player);
    }

    private static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncFirstArrival(player);
    }

    private static void syncFirstArrival(ServerPlayer player) {
        if (!arrive(player)) return;
        DimensionJournalNetwork.sync(player);
        queueQuestRewards(player);
    }

    private static void queueQuestRewards(ServerPlayer player) {
        if (ModList.get().isLoaded("ftbquests")) DimensionMilestoneTask.queueClaimableAdaptRewards(player);
    }

    private static void fieldwork(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !GameplaySkillXp.eligible(player)) return;
        ResourceLocation proof = event.getAdvancement().getId();
        DimensionSkill realm = DimensionSkill.at(player.level().dimension().location());
        if (realm == null || !"auram".equals(proof.getNamespace())) return;
        String path = "dimensions/" + realm.skill.getPath() + "/";
        if (!proof.getPath().startsWith(path) || !hasArrived(player, realm.level)) return;
        if (AuramSkills.isAssigned(player, realm.skill)) payFieldwork(player, realm, proof.getPath());
        else {
            var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            var pending = persisted.getCompound(PENDING_FIELDWORK);
            pending.putString(proof.getPath(), realm.level.toString());
            persisted.put(PENDING_FIELDWORK, pending);
            WAITING_FOR_ADAPT.add(player);
        }
    }

    private static void payFieldwork(ServerPlayer player, DimensionSkill realm, String proof) {
        GameplaySkillXp.first(player, realm.skill, "fieldwork", proof, 12);
    }

    private static boolean arrive(ServerPlayer player) {
        if (player instanceof FakePlayer) return false;
        DimensionSkill realm = DimensionSkill.at(player.level().dimension().location());
        if (realm == null || !realm.available()) return false;
        var visits = visits(player);
        String key = realm.skill.getPath();
        boolean first = !visits.contains(key);
        if (first) {
            visits.putInt(key, 0);
            var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            persisted.put(DATA, visits);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        }
        if (AuramSkills.assign(player, realm.skill) == AuramSkills.Change.PLAYER_NOT_READY) WAITING_FOR_ADAPT.add(player);
        return first;
    }

    private static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer || !player.isAlive()) return;

        DimensionSkill realm = DimensionSkill.at(player.level().dimension().location());
        boolean waiting = player.tickCount % 20 == 0 && WAITING_FOR_ADAPT.contains(player);
        if (realm == null && !waiting) return;
        var visits = visits(player);
        // The Adapt profile can finish loading after Forge's login event.
        if (waiting && AuramAdapt.profile(player) != null) {
            WAITING_FOR_ADAPT.remove(player);
            for (DimensionSkill visited : REALMS) {
                if (visits.contains(visited.skill.getPath())) AuramSkills.assign(player, visited.skill);
            }
            var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            var pending = persisted.getCompound(PENDING_FIELDWORK);
            if (!pending.isEmpty()) {
                if (!GameplaySkillXp.eligible(player)) {
                    WAITING_FOR_ADAPT.add(player);
                } else {
                    for (String proof : pending.getAllKeys()) {
                        DimensionSkill proven = DimensionSkill.at(ResourceLocation.tryParse(pending.getString(proof)));
                        if (proven != null && AuramSkills.isAssigned(player, proven.skill)) payFieldwork(player, proven, proof);
                    }
                    persisted.remove(PENDING_FIELDWORK);
                }
            }
        }

        if (realm == null || !GameplaySkillXp.eligible(player)) return;
        String key = realm.skill.getPath();
        if (!visits.contains(key)) return;
        int ticks = visits.getInt(key) + 1;
        if (ticks >= TICKS_PER_PAYOUT) {
            var profile = AuramAdapt.profile(player);
            if (profile != null && AuramSkills.isAssigned(player, realm.skill)) {
                var skill = profile.skill(realm.adaptId);
                if (skill.isAvailable()) {
                    skill.award(RESIDENCE_XP);
                    ticks = 0;
                }
            }
            ticks = Math.min(ticks, TICKS_PER_PAYOUT);
        }
        visits.putInt(key, ticks);
    }

    private static CompoundTag visits(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(DATA);
    }
}
