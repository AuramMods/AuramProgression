package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.asset.Icon;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptationLearnEvent;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.mod.platform.entity.ModPlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramAdapt;
import art.arcane.auram.compat.adapt.AuramSkills;
import art.arcane.auram.compat.adapt.GameplaySkillXp;
import art.arcane.auram.compat.adapt.LegacyUnlocks;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static art.arcane.auram.compat.dimensions.DimensionSkill.*;

public final class DimensionAdaptations {
    static final PlayerPreference<CommonPreferences.Toggle> DIRECTIONS =
            CommonPreferences.toggle("sandsight-directions", Text.literal("Sandsight directions"));
    static final PlayerPreference<CommonPreferences.Toggle> MARKS =
            CommonPreferences.toggle("dimension-marks", Text.literal("Visual markers"));

    public enum Perk {
        TRAIL_RATIONS(EARTHLING, "trail_rations", "Storm Sense", "lightning_rod", "village", "Reach a village.",
                "Hear and see lightning strikes within 32 blocks 3 seconds early.",
                "Find the nearest reachable roof within 8 blocks.",
                "Point at an exposed lightning rod within 16 blocks and use Adapt action to ground the strike.",
                "Automatic warning. Free. No cooldown."),
        DEEP_DELVER(EARTHLING, "deep_delver", "Sounding Pick", "iron_pickaxe", "diamonds", "Recover a diamond in the Overworld.",
                "Tap stone to hear the nearest opening up to 16 blocks below.",
                "Identify water, lava or an empty cavern.",
                "Trace the cavern roof and mark a clear shaft away from lava.",
                "Aim a pick at stone and use Adapt action. No wear. 2-second cooldown."),
        BLAST_COVER(EARTHLING, "blast_cover", "Hold the Door", "iron_door", "creeper", "Defeat a creeper in the Overworld.",
                "Face a creeper with your shield raised to save blocks behind you.",
                "Use Adapt action on a door to guard it against one blast for 60 seconds.",
                "Crouch and mark a shelter instead. Save a 7-block cube from one blast while occupied.",
                "Free. One mark at a time. No cooldown."),

        CINDER_STOMACH(HELLSCAPE, "cinder_stomach", "Cinder Stomach", "magma_cream", "blaze", "Defeat a blaze in the Nether.",
                "Spend 1 saturation to absorb a fire hit and put yourself out.",
                "Use Adapt action to breathe stored fire through 8 blocks of smoke.",
                "Aim at an idle furnace, smoker or blast furnace to fuel it for 20 seconds instead.",
                "Automatic catch. Stores one hit. 3-second catch cooldown."),
        ASHEN_EDGE(HELLSCAPE, "ashen_edge", "Ash Walker", "magma_block", "wither_skeleton", "Defeat a wither skeleton in the Nether.",
                "Launch across lava from a magma block.",
                "Crust your landing on lava for 3 seconds.",
                "Sprint to leave a 3-second path on the lava for your party.",
                "Use Adapt action on magma. Free. 8-second cooldown."),
        WITHERING_RESOLVE(HELLSCAPE, "withering_resolve", "Wither Crown", "wither_skeleton_skull", "ancient_debris", "Recover ancient debris in the Nether.",
                "Catch one Wither effect before it hurts you.",
                "Your next melee hit passes it to a monster.",
                "Face a flying wither skull and use Adapt action to spend the crown and stun nearby monsters for 3 seconds.",
                "Automatic catch. Free. 10-second catch cooldown."),

        CLOUDSTEP(HEAVENLY, "cloudstep", "Cloudstep", "feather", "skyroot", "Gather a Skyroot Log in the Aether.",
                "Jump while falling to plant a cloud for 3 seconds.",
                "Sprint off the edge to lay up to 8 more clouds.",
                "Friends and mounts can cross your path.",
                "Free. 8-second cooldown."),
        CROSSWIND(HEAVENLY, "crosswind", "Crosswind", "elytra", "slider", "Defeat a Slider in the Aether.",
                "Ride a gust sideways with gliding wings or an equipped Aether cape.",
                "Turn into the gust to climb.",
                "Leave a current for 5 seconds. The next glider or active Jet Boots pilot catches it.",
                "Use Adapt action in midair. Free. 8-second cooldown."),
        SKY_VANGUARD(HEAVENLY, "sky_vanguard", "Valkyrie Dive", "golden_sword", "valkyrie_queen", "Defeat a Valkyrie Queen in the Aether.",
                "Dive at a monster, break its guard and land safely.",
                "Kick back up for a second dive within 3 seconds.",
                "Land with a raised shield to launch nearby monsters.",
                "Aim within 12 blocks while falling and use Adapt action. Free. 8-second cooldown."),

        GLOAM_SIGHT(UMBRAL, "gloam_sight", "Gloam Sight", "lantern", "caverns", "Reach a Midnight cavern biome.",
                "See nearby monster silhouettes through smoke and haze within 12 blocks.",
                "Hold a lantern and use Adapt action to clear a narrow viewing lane.",
                "Aim at a hanging lantern to share the lane with camp for 30 seconds.",
                "Use Adapt action again to lower the lantern. Free. No cooldown."),
        NIGHT_SKIN(UMBRAL, "night_skin", "Rockshroom Veil", "brown_mushroom", "rockshroom", "Gather a Rockshroom with Silk Touch in the Midnight.",
                "Spend a Rockshroom to hide from monsters more than 6 blocks away for 30 seconds.",
                "Crouch to carry your shade.",
                "Mark two growing Rockshrooms up to 12 blocks apart to hide everyone crossing for 30 seconds.",
                "Use Adapt action with a Rockshroom or between two growing ones. One patch. No cooldown."),
        SHADOW_FEED(UMBRAL, "shadow_feed", "Shadow Hunt", "fermented_spider_eye", "hunter", "Defeat a Hunter in the Midnight.",
                "Take a slain monster's shadow and send it scouting up to 12 blocks into darkness.",
                "Lunge to your shadow when it finds a monster.",
                "Kill the quarry to send the shadow after another monster.",
                "Use Adapt action within 10 seconds of a kill and again to lunge. Free. No cooldown."),

        PEARL_SKIN(ALIEN, "pearl_skin", "Pearl Brake", "ender_pearl", "enderman", "Defeat an Enderman in the End.",
                "Recall a flying pearl to cancel the jump.",
                "Crouch to suspend or release the pearl for up to 10 seconds.",
                "Aim up while crouching to arm safe landing. Unsafe pearls wait for footing or return.",
                "Use Adapt action before impact. Only paid pearls return an item. No cooldown."),
        STILL_AIR(ALIEN, "still_air", "Levitation Pilot", "shulker_shell", "shulker", "Defeat a Shulker in the End.",
                "Steer Levitation where you look or crouch to hold height.",
                "Look down to dive and land safely.",
                "Hold a Shulker Shell to store or release the remaining lift.",
                "Hold Adapt action to fly. Tap with a shell to transfer. Free. No cooldown."),
        VOID_ANCHOR(ALIEN, "void_anchor", "Void Anchor", "end_crystal", "dragon", "Defeat the Ender Dragon in the End.",
                "Escape the void to your last safe footing every 180 seconds.",
                "Recover your mount and cargo too. Recharges in 120 seconds.",
                "Catch one consenting teammate too. Recharges in 75 seconds.",
                "Automatic. Free. Share a 30-second recovery with other rescues. Use /voidanchor follow <player> or /voidanchor stop."),

        SANDSIGHT(ARID, "caravan_rations", "Sandsight", "spyglass", "oasis", "Find an oasis in Atum.",
                "See 16 blocks through blowing sand and spot solid cover."),
        DUNE_SURF(ARID, "sun_tempered", "Dune Surf", "sand", "bandits", "Defeat a bandit in Atum, such as a Brigand.",
                "Slide downhill on sand and gravel without sinking or slowing down."),
        SCARAB_GUARD(ARID, "pharaohs_guard", "Scarab Guard", "shield", "pharaoh", "Defeat a Pharaoh in Atum.",
                "Block at the last moment to blind the attacking monster for 2 seconds."),

        QUIET_SOLES(SOUL, "quiet_soles", "Stolen Sound", "white_wool", "echoing_forest", "Reach the Echoing Forest in the Otherside.",
                "Catch your next step, splash or landing.",
                "Aim and throw the sound up to 12 blocks.",
                "Crouch to record up to 16 sounds over 8 seconds. Replay them down another passage.",
                "Use Adapt action to arm, then again to release. Free. No cooldown."),
        SONIC_WARD(SOUL, "sonic_ward", "Sound Barrier", "shield", "temple", "Reach an Ancient Temple in the Otherside.",
                "Raise a shield 5 to 10 ticks before a sonic boom to split it.",
                "Protect anyone directly behind you within 5 blocks.",
                "Send both waves sideways to push flanking monsters away.",
                "Face the source. Free. No cooldown."),
        SOUL_INSULATION(SOUL, "soul_insulation", "Echo Map", "echo_shard", "reinforced_echo", "Recover a Reinforced Echo Shard in the Otherside.",
                "Tap an Echo Shard to map openings in the dark within 12 blocks.",
                "See moving creatures as ripples even in Darkness.",
                "Crouch to map from a noise heard in the past 5 seconds without making a sound.",
                "Use Adapt action with a shard. Keep it. 2-second cooldown."),

        DUSK_HUNTER(NIGHTOWL, "dusk_hunter", "Serpent's Wake", "vine", "naga", "Defeat a Naga in the Twilight Forest.",
                "Dash in a curve through forest smoke.",
                "Look to steer and leave a clear trail for friends.",
                "Crouch as you start to raise a wall of scales against pursuing monsters.",
                "Use Adapt action on foot. Free. 8-second cooldown."),
        WINTER_HIDE(NIGHTOWL, "winter_hide", "Yeti Mantle", "packed_ice", "alpha_yeti", "Defeat an Alpha Yeti in the Twilight Forest.",
                "Catch freezing cold before you freeze solid.",
                "Spend the cold to slam an ice ridge toward a target.",
                "Use Adapt action on a chilled monster to throw it into the ridge and shatter it.",
                "Automatic catch. Use Adapt action on the ground. Free. No cooldown."),
        TWILIGHT_RECOVERY(NIGHTOWL, "twilight_recovery", "Lich's Last Trick", "amethyst_shard", "lich", "Defeat a Lich in the Twilight Forest.",
                "At 40% health or less, leave a mirror image to draw the next monster hit.",
                "Shatter the struck image to heal for the hit it took.",
                "Raise three images. Each struck image fires a bolt back.",
                "Automatic decoys last 6 seconds. Use Adapt action to heal. Free. 30-second cooldown.");

        final DimensionSkill realm;
        final Id id;
        final Id item;
        final ResourceLocation proof;
        final String name;
        final String description;
        final String stat;
        final List<String> details;

        Perk(DimensionSkill realm, String path, String name, String item, String proof, String description,
             String stat, String... details) {
            this.realm = realm;
            this.id = Id.of("auram", realm.skill.getPath() + "/" + path);
            this.item = Id.of("minecraft", item);
            this.proof = ResourceLocation.fromNamespaceAndPath("auram", "dimensions/" + realm.skill.getPath() + "/" + proof);
            this.name = name;
            this.description = description;
            this.stat = stat;
            this.details = List.of(details);
        }

        void stats(int level, StatLines lines) {
            switch (this) {
                case SANDSIGHT -> Sandsight.addStats(level, lines);
                case DUNE_SURF -> DimensionDuneSurf.addStats(level, lines);
                case SCARAB_GUARD -> DimensionScarabGuard.addStats(level, lines);
                default -> {
                    lines.addLore("I: " + stat);
                    if (level >= 2) lines.addLore("II: " + details.get(0));
                    if (level >= 3) lines.addLore("III: " + details.get(1));
                    lines.addLore("Unlock: " + description);
                    lines.addLore(details.get(2));
                    lines.addLore("Turn off in Adapt.");
                }
            }
        }

        boolean markers(ServerPlayer player) {
            var profile = AuramAdapt.profile(player);
            return profile != null && profile.preferences().get(id, MARKS) == CommonPreferences.Toggle.ON;
        }

        boolean qualified(boolean arrived, Predicate<ResourceLocation> completed) {
            return arrived && completed.test(proof);
        }
    }

    private DimensionAdaptations() {}

    public static void register(ContentRegistrar registrar) {
        var messages = MessageBundle.builder();
        var registered = new HashMap<Id, Perk>();
        for (Perk perk : Perk.values()) {
            if (!perk.realm.available()) continue;
            registered.put(perk.id, perk);
            String key = "adaptation." + perk.id.path().replace('/', '.');
            messages.message(key + ".name", perk.name);
            messages.message(key + ".description", perk.stat);
            registrar.adaptation(perk.realm.adaptId, perk.id, () -> new RealmAdaptation(perk));
        }
        registrar.messages(messages.build());
        registrar.listener(new Unlocks(registered));
    }

    static int benefit(ServerPlayer player, Perk perk) {
        if (!GameplaySkillXp.eligible(player)) return 0;
        var profile = AuramAdapt.profile(player);
        if (profile == null || !AuramSkills.permits(profile, perk.realm.adaptId)) return 0;
        int learned = profile.level(perk.id);
        if (learned <= 0 || !player.isAlive() || player.isRemoved() || !qualified(player, perk)) return 0;
        return AdaptApi.content().adaptation(perk.id)
                .map(adaptation -> rank(learned, adaptation.getActiveInteractLevel(profile.player(), profile.player().location())))
                .orElse(0);
    }

    static int rank(int learned, int active) {
        return Math.max(0, Math.min(3, Math.min(learned, active)));
    }

    private static boolean qualified(ServerPlayer player, Perk perk) {
        return perk.qualified(DimensionProgress.hasArrived(player, perk.realm.level),
                proof -> LegacyUnlocks.eligible(player, perk.id, DimensionProgress.completed(player, proof)));
    }

    public static final class Unlocks {
        private final Map<Id, Perk> registered;

        Unlocks(Map<Id, Perk> registered) {
            this.registered = Map.copyOf(registered);
        }

        @Handle
        public void onLearn(AdaptationLearnEvent event) {
            Perk perk = registered.get(event.adaptation());
            if (perk == null) return;
            if (!(event.player() instanceof ModPlayerRef reference)) {
                event.setCancelled(true);
                return;
            }
            if (!GameplaySkillXp.eligible(reference.handle()) || !qualified(reference.handle(), perk)) {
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
        public List<PlayerPreference<?>> getPlayerPreferences() {
            if (perk == Perk.SANDSIGHT) return List.of(CommonPreferences.ENABLED, DIRECTIONS);
            return switch (perk) {
                case TRAIL_RATIONS, DEEP_DELVER, GLOAM_SIGHT, SOUL_INSULATION, SHADOW_FEED -> List.of(CommonPreferences.ENABLED, MARKS);
                default -> List.of(CommonPreferences.ENABLED);
            };
        }

        @Override
        public void addStats(int level, StatLines lines) {
            perk.stats(level, lines);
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
