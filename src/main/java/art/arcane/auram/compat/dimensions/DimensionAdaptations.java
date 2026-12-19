package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.asset.Icon;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptationLearnEvent;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.mod.platform.entity.ModPlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.AuramSkills;
import art.arcane.auram.compat.adapt.GameplaySkillXp;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;

import static art.arcane.auram.compat.dimensions.DimensionSkill.*;

public final class DimensionAdaptations {
    private static final Map<Id, Perk> BY_ID = new HashMap<>();

    public enum Perk {
        TRAIL_RATIONS(EARTHLING, "trail_rations", "Trail Rations", "bread", "village", "Reach a village.",
                "Ordinary food restores up to %d extra saturation points", 2, 4, 6),
        DEEP_DELVER(EARTHLING, "deep_delver", "Deep Delver", "iron_pickaxe", "diamonds", "Recover a diamond in the Overworld.",
                "Earn %d%% more mining experience from Overworld ores", 30, 60, 100),
        BLAST_COVER(EARTHLING, "blast_cover", "Blast Cover", "shield", "creeper", "Defeat a creeper in the Overworld.",
                "Take %d%% less damage from creeper blasts", 20, 35, 50),

        CINDER_STOMACH(HELLSCAPE, "cinder_stomach", "Cinder Stomach", "magma_cream", "blaze", "Defeat a blaze in the Nether.",
                "Absorb a fire hit and snuff its flames for %d hundredths of saturation per point of damage", 45, 32, 20),
        ASHEN_EDGE(HELLSCAPE, "ashen_edge", "Ashen Edge", "stone_sword", "wither_skeleton", "Defeat a wither skeleton in the Nether.",
                "Deal %d%% more direct melee damage to hostile undead", 24, 40, 60),
        WITHERING_RESOLVE(HELLSCAPE, "withering_resolve", "Withering Resolve", "wither_skeleton_skull", "ancient_debris", "Recover ancient debris in the Nether.",
                "Take %d%% less damage from Wither and wither skulls", 35, 60, 85),

        CLOUDSTEP(HEAVENLY, "cloudstep", "Cloudstep", "feather", "skyroot", "Gather a Skyroot Log in the Aether.",
                "Subtract %d blocks from the fall distance used for fall damage", 5, 9, 14),
        CROSSWIND(HEAVENLY, "crosswind", "Crosswind", "tipped_arrow", "slider", "Defeat a Slider in the Aether.",
                "Take %d%% less projectile damage while falling or using an elytra", 30, 50, 70),
        SKY_VANGUARD(HEAVENLY, "sky_vanguard", "Sky Vanguard", "golden_sword", "valkyrie_queen", "Defeat a Valkyrie Queen in the Aether.",
                "Deal %d%% more direct melee damage to monsters while falling", 24, 40, 58),

        GLOAM_SIGHT(UMBRAL, "gloam_sight", "Gloam Sight", "golden_carrot", "caverns", "Reach a Midnight cavern biome.",
                "Gain Night Vision at combined light level %d or below", 4, 7, 10),
        NIGHT_SKIN(UMBRAL, "night_skin", "Night Skin", "crying_obsidian", "rockshroom", "Gather Rockshroom in the Midnight.",
                "Take %d%% less monster damage at light level 5 or below", 22, 37, 52),
        SHADOW_FEED(UMBRAL, "shadow_feed", "Shadow Feed", "fermented_spider_eye", "hunter", "Defeat a Hunter in the Midnight.",
                "Restore %d health from a hostile kill at light level 5 or below, at most once every 3 seconds", 2, 3, 4),

        PEARL_SKIN(ALIEN, "pearl_skin", "Pearl Skin", "ender_pearl", "enderman", "Defeat an Enderman in the End.",
                "Take %d%% less damage from your ender pearl teleport", 45, 75, 100),
        STILL_AIR(ALIEN, "still_air", "Still Air", "shulker_shell", "shulker", "Defeat a Shulker in the End.",
                "%d%% chance to resist a new Levitation effect", 50, 75, 100),
        VOID_ANCHOR(ALIEN, "void_anchor", "Void Anchor", "end_crystal", "dragon", "Defeat the Ender Dragon in the End.",
                "Escape the void to your last safe footing in this dimension once every %d seconds", 180, 120, 75),

        CARAVAN_RATIONS(ARID, "caravan_rations", "Caravan Rations", "dried_kelp", "oasis", "Find an oasis in Atum.",
                "Build up %d%% less hunger exhaustion", 22, 40, 58),
        SUN_TEMPERED(ARID, "sun_tempered", "Sun-Tempered", "chiseled_sandstone", "bandits", "Defeat an Atum bandit in the sands.",
                "Take %d%% less monster melee damage in hot biomes", 18, 32, 46),
        PHARAOHS_GUARD(ARID, "pharaohs_guard", "Pharaoh's Guard", "golden_chestplate", "pharaoh", "Defeat a Pharaoh in Atum.",
                "%d%% chance to prevent shield wear when blocking a hit", 40, 65, 90),

        QUIET_SOLES(SOUL, "quiet_soles", "Quiet Soles", "white_wool", "echoing_forest", "Reach the Echoing Forest in the Otherside.",
                "%d%% chance to muffle your step, swim, and landing vibrations", 45, 72, 95),
        SONIC_WARD(SOUL, "sonic_ward", "Sonic Ward", "echo_shard", "temple", "Reach an Ancient Temple in the Otherside.",
                "Take %d%% less damage from sonic booms", 55, 75, 90),
        SOUL_INSULATION(SOUL, "soul_insulation", "Soul Insulation", "sculk_catalyst", "reinforced_echo", "Recover a Reinforced Echo Shard in the Otherside.",
                "%d%% chance to resist a new Darkness or Blindness effect", 45, 70, 95),

        DUSK_HUNTER(NIGHTOWL, "dusk_hunter", "Dusk Hunter", "bow", "naga", "Defeat a Naga in the Twilight Forest.",
                "Deal %d%% more damage to monsters at light level 5 or below", 18, 33, 48),
        WINTER_HIDE(NIGHTOWL, "winter_hide", "Winter Hide", "leather_chestplate", "alpha_yeti", "Defeat an Alpha Yeti in the Twilight Forest.",
                "Take %d%% less freezing damage", 45, 75, 100),
        TWILIGHT_RECOVERY(NIGHTOWL, "twilight_recovery", "Twilight Recovery", "glistering_melon_slice", "lich", "Defeat a Lich in the Twilight Forest.",
                "Monster damage can restore 4 health when it leaves you below 40%% health, once every %d seconds", 75, 55, 40);

        final DimensionSkill realm;
        final Id id;
        final Id item;
        final ResourceLocation proof;
        final String name;
        final String description;
        final String stat;
        final int[] ranks;

        Perk(DimensionSkill realm, String path, String name, String item, String proof, String description,
             String stat, int... ranks) {
            this.realm = realm;
            this.id = Id.of("auram", realm.skill.getPath() + "/" + path);
            this.item = Id.of("minecraft", item);
            this.proof = ResourceLocation.fromNamespaceAndPath("auram", "dimensions/" + realm.skill.getPath() + "/" + proof);
            this.name = name;
            this.description = description;
            this.stat = stat;
            this.ranks = ranks;
        }

        int value(int rank) {
            return rank <= 0 ? 0 : ranks[Math.min(rank, ranks.length) - 1];
        }
    }

    private DimensionAdaptations() {}

    public static void register(ContentRegistrar registrar) {
        var messages = MessageBundle.builder();
        for (Perk perk : Perk.values()) {
            if (!perk.realm.available()) continue;
            BY_ID.put(perk.id, perk);
            String key = "adaptation." + perk.id.path().replace('/', '.');
            messages.message(key + ".name", perk.name);
            messages.message(key + ".description", perk.description);
            registrar.adaptation(perk.realm.adaptId, perk.id, () -> new RealmAdaptation(perk));
        }
        registrar.messages(messages.build());
        registrar.listener(new Unlocks());
    }

    static int benefit(ServerPlayer player, Perk perk) {
        if (!GameplaySkillXp.eligible(player)) return 0;
        var profile = AuramAdapt.profile(player);
        if (profile == null || !AuramSkills.permits(profile, perk.realm.adaptId)) return 0;
        return AdaptApi.content().adaptation(perk.id)
                .map(adaptation -> perk.value(adaptation.getActiveLevel(profile.player()))).orElse(0);
    }

    public static final class Unlocks {
        @Handle
        public void onLearn(AdaptationLearnEvent event) {
            Perk perk = BY_ID.get(event.adaptation());
            if (perk == null || event.forced() || !(event.player() instanceof ModPlayerRef reference)) return;
            if (!DimensionProgress.hasArrived(reference.handle(), perk.realm.level)
                    || !DimensionProgress.completed(reference.handle(), perk.proof)) {
                event.setCancelled(true);
                reference.handle().displayClientMessage(Component.literal(perk.description), true);
            }
        }
    }

    private static final class RealmAdaptation extends SimpleAdaptation<Ranked> {
        private final Perk perk;

        RealmAdaptation(Perk perk) {
            super(perk.id);
            this.perk = perk;
            registerConfiguration(Ranked.class);
            setIcon(Icon.item(perk.item));
        }

        @Override
        public void addStats(int level, StatLines lines) {
            lines.addLore(perk.stat.formatted(perk.value(Math.max(1, level))));
        }
    }

    public static final class Ranked extends AdaptationConfig {
        public Ranked() {
            initialCost = 1;
            baseCost = 2;
            maxLevel = 3;
        }
    }
}
