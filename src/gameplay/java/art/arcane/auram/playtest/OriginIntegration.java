package art.arcane.auram.playtest;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramSkills;
import art.arcane.auram.compat.dimensions.DimensionProgress;
import art.arcane.auram.compat.quests.PersonalQuestReward;
import art.arcane.auramprogression.RescueWindow;
import art.arcane.auramprogression.api.OriginAccess;
import art.arcane.auramprogression.visibility.AdaptActions;
import com.mojang.logging.LogUtils;
import com.simibubi.create.Create;
import com.simibubi.create.content.schematics.SchematicItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlock;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackTargetingBehaviour;
import com.simibubi.create.foundation.utility.CreatePaths;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import net.createmod.catnip.data.Couple;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static art.arcane.auram.playtest.DimensionIntegration.*;
import static art.arcane.auram.playtest.Playtest.*;

final class OriginIntegration implements Playtest.Scenario {
    private static final ResourceLocation RANDOM = ResourceLocation.parse("auram:random");
    private static final ResourceKey<Level> ZERO = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("auram:zero"));
    private static final long HYBRID = 0x7AD2060000000911L;
    private final List<Trial> travelers = new ArrayList<>();
    private final Map<Route, Readout> reports = new EnumMap<>(Route.class);
    private final Map<Route, Throwable> failures = new EnumMap<>(Route.class);
    private Mob watcher;
    private int[] outlines = new int[0];
    private int sense;
    private ServerPlayer random;
    private ServerPlayer removal;
    private Route revealed;
    private int phase;
    private int next;
    private long heldSince;

    OriginIntegration() {
        installLandings(true);
    }

    private record Trial(ServerPlayer actor, Route route) {}

    private enum Route {
        ARCANE("twilightforest:twilight_forest", "twilightforest:mushroom_forest", "nightowl", "dusk_hunter", "naga", 0x7AD2010000000611L),
        ARISTOCRAT("minecraft:overworld", null, "earthling", "deep_delver", "diamonds", 0x7AD2060000000A11L),
        CLOUD("aether:the_aether", null, "heavenly", "cloudstep", "skyroot", 0x7AD2050000000B11L),
        DUNE("atum:atum", "minecraft:desert", "arid", "caravan_rations", "oasis", 0x7AD2030000000911L),
        HELL("minecraft:the_nether", "regions_unexplored:infernal_holt", "hellscape", "cinder_stomach", "blaze", 0x7AD2020000000611L),
        UMBRAL("midnight:the_midnight", "midnight:towering_vigilant_forest", "umbral", "gloam_sight", "caverns", 0x7AD2040000000811L),
        KITCHEN_SINK("minecraft:overworld", null, "earthling", "deep_delver", "diamonds", 0);

        final ResourceLocation id = ResourceLocation.fromNamespaceAndPath("auram", name().toLowerCase(Locale.ROOT));
        final ResourceKey<Level> home;
        final String biome;
        final Id skill;
        final Id power;
        final String proof;
        final long reward;

        Route(String level, String biome, String skill, String power, String proof, long reward) {
            home = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(level));
            this.biome = biome;
            this.skill = Id.parse("auram:" + skill);
            this.power = Id.parse("auram:" + skill + "/" + power);
            this.proof = skill + "/" + proof;
            this.reward = reward;
        }

        BlockPos landing() {
            return switch (this) {
                case KITCHEN_SINK -> FEET.east(32);
                case HELL -> FEET.atY(80);
                default -> FEET;
            };
        }
    }

    static void installLandings(boolean allRoutes) {
        if (!ModList.get().isLoaded("auramorigins")) return;
        if (!ModList.get().isLoaded("auram")) {
            bootstrap("connect");
            FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLCommonSetupEvent event) ->
                    event.enqueueWork(() -> bootstrap("registerQuests")));
        }
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ServerStartedEvent event) -> {
            var server = event.getServer();
            var tag = new CompoundTag();
            for (var route : Route.values()) {
                var feet = route.landing();
                tag.putLong(route == Route.CLOUD ? "CloudCitadel" : route.id.toString(), feet.asLong());
                if (!allRoutes && route != Route.KITCHEN_SINK) continue;
                var level = server.getLevel(route.home);
                check(level != null, "Missing " + route.home);
                prepare(level, feet);
                if (route.biome != null) biome(level, feet, route.biome);
            }
            try {
                var load = originMethod("OriginPreparation", "load", CompoundTag.class);
                server.overworld().getDataStorage().set("auram_origin_preparation", (SavedData) load.invoke(null, tag));
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot stage disposable origin landings", failure);
            }
        });
    }

    private static void bootstrap(String name) {
        try {
            Class.forName("art.arcane.auramorigins.AuramOrigins").getMethod(name).invoke(null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(name, failure);
        }
    }

    private static Method originMethod(String owner, String name, Class<?>... parameters) throws ReflectiveOperationException {
        return method(Class.forName("art.arcane.auram.origin." + owner), name, parameters);
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws ReflectiveOperationException {
        var method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static void biome(ServerLevel level, BlockPos feet, String biome) {
        var server = level.getServer();
        String text = "execute in " + level.dimension().location() + " run fillbiome 80 " + (feet.getY() - 4)
                + " 80 91 " + (feet.getY() + 7) + " 91 " + biome;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), text);
        check(level.getBiome(feet).is(ResourceLocation.parse(biome)), "Expected " + biome + " at " + feet);
    }

    @Override
    public boolean tick(MinecraftServer server, int ticks) throws Exception {
        if (ticks < 5 || ticks < next) return false;
        switch (phase) {
            case 0 -> {
                for (var route : Route.values()) {
                    reports.put(route, new Readout());
                    travelers.add(new Trial(join(server, route.name(), packet -> receive(route, packet)), route));
                }
                removal = join(server, "Removal", packet -> {});
                travelers.add(new Trial(removal, Route.ARISTOCRAT));
                random = join(server, "Random", packet -> {});
                next = ticks + 30;
            }
            case 1 -> {
                if (profile(random) == null || travelers.stream().anyMatch(trial -> profile(trial.actor) == null)) return false;
                var choices = (List<?>) field(snapshot(random), "choices");
                var cards = new ArrayList<ResourceLocation>();
                for (var card : choices) cards.add((ResourceLocation) field(card, "id"));
                check(cards.contains(RANDOM), "No Random card: " + cards);
                for (var trial : travelers) {
                    check(cards.contains(trial.route.id), "Missing " + trial.route.id + " in " + cards);
                    start(trial.actor, trial.route.id);
                }
                start(random, RANDOM);
                heldSince = System.nanoTime();
            }
            case 2 -> {
                if (System.nanoTime() - heldSince < 1_600_000_000L) return false;
                for (var trial : travelers) choose(trial.actor, "CONFIRM", trial.route.id);
                choose(random, "CONFIRM", RANDOM);
                var card = field(snapshot(random), "revealed");
                check(card != null, "No Random reveal");
                var rolled = field(card, "id");
                revealed = travelers.stream().map(Trial::route).filter(route -> route.id.equals(rolled)).findFirst().orElseThrow();
                choose(random, "REVEAL_SEEN", RANDOM);
                next = ticks + 10;
            }
            case 3 -> {
                if (travelers.stream().anyMatch(trial -> OriginAccess.selected(trial.actor) == null)) return false;
                check(OriginAccess.contains(random.level()) && OriginAccess.selected(random) == null
                        && revealed.id.equals(field(field(snapshot(random), "revealed"), "id")), "Random left before acknowledging its roll");
                for (var trial : travelers) {
                    verifyArrival(trial);
                    place(trial.actor, trial.actor.serverLevel(), trial.route.landing().east(trial.actor == removal ? 4 : 2), 0);
                }
                choose(random, "REVEAL_SEEN", revealed.id);
            }
            case 4 -> {
                if (OriginAccess.selected(random) == null) return false;
                var rolled = new Trial(random, revealed);
                verifyArrival(rolled);
                travelers.add(rolled);
                LogUtils.getLogger().info("PLAYTEST Origins: seven homes, personal starters, protection, premature confirmation and Random -> {} passed", revealed.id);
                var team = server.getScoreboard().addPlayerTeam("Residents");
                for (var trial : travelers) server.getScoreboard().addPlayerToTeam(trial.actor.getScoreboardName(), team);
                give(actor(Route.KITCHEN_SINK), new ItemStack(Items.DIAMOND));
                next = ticks + 10;
            }
            case 5 -> {
                proof(actor(Route.KITCHEN_SINK), Route.KITCHEN_SINK.proof);
                locked(actor(Route.ARISTOCRAT), Route.ARISTOCRAT.skill, Route.ARISTOCRAT.power);
                for (var trial : travelers) {
                    var actor = trial.actor;
                    switch (trial.route) {
                        case ARCANE -> defeat(actor, "twilightforest:naga", trial.route.proof);
                        case HELL -> defeat(actor, "minecraft:blaze", trial.route.proof);
                        case CLOUD -> give(actor, stack("aether:skyroot_log"));
                        case DUNE -> biome(actor.serverLevel(), trial.route.landing(), "atum:oasis");
                        case UMBRAL -> biome(actor.serverLevel(), trial.route.landing(), "midnight:caverns");
                        case KITCHEN_SINK, ARISTOCRAT -> {
                            if (actor != actor(Route.KITCHEN_SINK)) give(actor, new ItemStack(Items.DIAMOND));
                        }
                    }
                }
                next = ticks + 35;
            }
            case 6 -> {
                for (var trial : travelers) {
                    var route = trial.route;
                    proof(trial.actor, route.proof);
                    purchase(trial.actor, route.skill, route.power, 1);
                    if (route.reward != 0) {
                        var reward = reward(route.reward);
                        check(!canClaim(reward, trial.actor) && !canClaim(reward, actor(Route.KITCHEN_SINK)), "Early or foreign claim: " + route);
                        reward.claim(trial.actor, false);
                    }
                    travel(trial.actor, route == Route.KITCHEN_SINK);
                    LogUtils.getLogger().info("PLAYTEST Origin {} -> {}: {} unlocked {} without changing travel", trial.actor.getScoreboardName(), route.id, route.proof, route.power);
                }
                if (ModList.get().isLoaded("auram")) {
                    for (var route : List.of(Route.ARCANE, Route.HELL, Route.DUNE, Route.UMBRAL, Route.CLOUD)) capstone(route);
                    travel(random, revealed == Route.KITCHEN_SINK);
                    place(random, random.serverLevel(), revealed.landing().west(6), 0);
                    place(removal, removal.serverLevel(), FEET.west(4), 0);
                    for (var route : Route.values()) place(actor(route), actor(route).serverLevel(), route.landing(), 0);
                } else phase = 11;
                next = ticks + 10;
            }
            case 7, 8, 9, 10, 11 -> {
                for (var route : Route.values()) {
                    if (failures.containsKey(route)) continue;
                    try {
                        journey(route, phase - 7);
                    } catch (Exception | AssertionError failure) {
                        failures.put(route, failure);
                        LogUtils.getLogger().error("PLAYTEST Origin journey {} phase {}", route, phase, failure);
                    }
                }
                next = ticks + 20;
            }
            case 12 -> {
                check(failures.isEmpty(), "Origin journeys: " + failures);
                var resident = actor(Route.ARISTOCRAT);
                aristocrat(resident, true);
                check(!canClaim(reward(HYBRID), removal), "Shared Aristocrat credit");
                aristocrat(removal, false);
                place(resident, server.getLevel(Level.NETHER), Route.HELL.landing().west(3), 0);
                place(actor(Route.KITCHEN_SINK), server.getLevel(Level.NETHER), Route.HELL.landing().west(5), 0);
                next = ticks + 10;
            }
            case 13 -> {
                for (var visitor : List.of(actor(Route.KITCHEN_SINK), actor(Route.ARISTOCRAT))) {
                    check(visitor.level().dimension().equals(Level.NETHER) && arrived(visitor, Route.HELL)
                            && arrived(visitor, Route.KITCHEN_SINK) && profile(visitor).level(Route.KITCHEN_SINK.power) == 1,
                            "Did not keep both skills on travel: " + visitor);
                    locked(visitor, Route.HELL.skill, Route.HELL.power);
                }
                var cloud = actor(Route.CLOUD);
                cloud.setPos(cloud.getX(), cloud.level().getMinBuildHeight(), cloud.getZ());
                check(denied(cloud, Level.OVERWORLD) && !cloud.isAlive(), "Cloud fell through to another world");
                LogUtils.getLogger().info("PLAYTEST Origins: retained purchases, second realm personal gate and Cloud void death passed");
                return true;
            }
        }
        phase++;
        return false;
    }

    private ServerPlayer actor(Route route) {
        return travelers.stream().filter(trial -> trial.route == route).findFirst().orElseThrow().actor;
    }

    private void receive(Route route, Packet<?> packet) {
        var report = reports.get(route);
        report.receive(packet);
        if (packet instanceof ClientboundSystemChatPacket chat && !chat.overlay()) report.messages.add(chat.content().getString());
        if (!(packet instanceof ClientboundCustomPayloadPacket payload)) return;
        var channel = payload.getIdentifier().getPath();
        if (route == Route.ARCANE && channel.equals("thaumic_sight")) {
            var buffer = payload.getData();
            try {
                buffer.readVarInt();
                sense = buffer.readUnsignedByte();
            } finally {
                buffer.release();
            }
        } else if (route == Route.UMBRAL && channel.equals("dimension_platforms")) {
            var buffer = payload.getData();
            try {
                if (buffer.readVarInt() == 2) {
                    buffer.readResourceLocation();
                    outlines = buffer.readVarIntArray(12);
                }
            } finally {
                buffer.release();
            }
        }
    }

    private static void buy(ServerPlayer actor, String path, int ranks) {
        var skill = Id.parse("auram:" + path.split("/")[0]);
        AuramSkills.assign(actor, ResourceLocation.parse(skill.toString()));
        profile(actor).skill(skill).addKnowledge(10);
        for (int rank = 1; rank <= ranks; rank++) purchase(actor, skill, Id.parse("auram:" + path), rank);
    }

    private static void use(ServerPlayer actor, String action) throws Exception {
        expectAction(actor, action);
        press(actor, action);
    }

    private static void hands(ServerPlayer actor, ItemStack main, ItemStack other) {
        actor.setItemInHand(InteractionHand.MAIN_HAND, main);
        actor.setItemInHand(InteractionHand.OFF_HAND, other);
    }

    private static void block(ServerPlayer actor, BlockPos pos, String key) {
        var block = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse(key));
        check(block != null && block != Blocks.AIR, "Missing block: " + key);
        actor.level().setBlockAndUpdate(pos, block.defaultBlockState());
    }

    private void journey(Route route, int step) throws Exception {
        var player = actor(route);
        if (step == 0) reports.get(route).messages.clear();
        switch (route) {
            case ARCANE -> arcane(player, step);
            case CLOUD -> cloud(player, step);
            case HELL -> hell(player, step);
            case DUNE -> dune(player, step);
            case UMBRAL -> umbral(player, step);
            case ARISTOCRAT -> manor(player, step);
            case KITCHEN_SINK -> {
                if (step == 0) equipPick(player, route);
                if (step == 1) {
                    cellar(player, route);
                    travel(player, true);
                }
            }
        }
        if (step == 4) LogUtils.getLogger().info("PLAYTEST Origin journey {} passed with staged receipts", route);
    }

    private void arcane(ServerPlayer actor, int step) throws Exception {
        var level = actor.serverLevel();
        var source = FEET.south(3);
        var hit = FEET.south(5);
        switch (step) {
            case 0 -> {
                give(actor, stack("thaumaturge:crystal_aer"));
                Class.forName("com.leclowndu93150.thaumaturge.content.research.ResearchManager")
                        .getMethod("complete", ServerPlayer.class, ResourceLocation.class)
                        .invoke(null, actor, ResourceLocation.parse("thaumaturge:gotcrystals"));
                buy(actor, "thaumaturge/thaumic_sense", 1);
                give(actor, stack("botania:runic_altar"));
            }
            case 1 -> {
                check(sense == 1, "Missing Thaumic Sense packet");
                buy(actor, "elven/mana_steward", 2);
                block(actor, source, "botania:mana_spreader");
                block(actor, hit, "minecraft:stone");
                hands(actor, stack("botania:twig_wand"), ItemStack.EMPTY);
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, source.getCenter());
            }
            case 2 -> {
                var type = Class.forName("vazkii.botania.common.entity.ManaBurstEntity");
                var burst = type.getConstructor(Level.class, BlockPos.class, float.class, float.class, boolean.class)
                        .newInstance(level, source, 0f, 0f, false);
                type.getMethod("setShooterUUID", UUID.class).invoke(burst, actor.getUUID());
                type.getMethod("setBurstSourceCoords", BlockPos.class).invoke(burst, source);
                Class.forName("art.arcane.aurammagicprogression.compat.botania.ManaRoutes")
                        .getMethod("record", type, BlockPos.class, boolean.class).invoke(null, burst, hit, false);
                use(actor, "auram:elven/mana_steward/trace");
                check(reports.get(Route.ARCANE).messages.stream().anyMatch(text -> text.contains("stopped at ") && text.endsWith(hit.toShortString())),
                        "Missing Mana Steward impact: " + reports.get(Route.ARCANE).messages);
                level.removeBlock(source, false);
                level.removeBlock(hit, false);
                hands(actor, ItemStack.EMPTY, ItemStack.EMPTY);
                place(actor, level, FEET, 0);
            }
            case 3 -> use(actor, Route.ARCANE.power.toString());
            case 4 -> check(actor.getZ() > FEET.getZ() + 6, "Serpent's Wake missed the forest path");
        }
    }

    private void cloud(ServerPlayer actor, int step) throws Exception {
        String api = "com.github.minecraftschurlimods.arsmagicalegacy.api.";
        var ars = Class.forName(api + "ArsMagicaAPI");
        var magic = ars.getMethod("get").invoke(null);
        var burnout = ars.getMethod("getBurnoutHelper").invoke(magic);
        var helper = Class.forName(api + "magic.IBurnoutHelper");
        String calendar = "auram:astrosorcerer/night_reader/calendar";
        switch (step) {
            case 0 -> {
                Class.forName(api + "magic.IMagicHelper").getMethod("setLevel", Player.class, int.class)
                        .invoke(ars.getMethod("getMagicHelper").invoke(magic), actor, 10);
                helper.getMethod("setBurnout", LivingEntity.class, float.class).invoke(burnout, actor, 40f);
                buy(actor, "archmage/cool_casting", 2);
                place(actor, actor.serverLevel(), FEET, 80);
            }
            case 1 -> {
                var read = helper.getMethod("getBurnout", LivingEntity.class);
                float before = (float) read.invoke(burnout, actor);
                use(actor, "auram:archmage/cool_casting/nova");
                check(actor.getDeltaMovement().y > .6 && Math.abs((float) read.invoke(burnout, actor) - before / 2) < .01,
                        "Burnout Nova launch/payment");
                var air = FEET.above(3);
                place(actor, actor.serverLevel(), air, 0);
                actor.setOnGround(false);
                actor.fallDistance = 3;
                method(Class.forName("art.arcane.auram.compat.dimensions.DimensionHeavenly"), "jump", ServerPlayer.class).invoke(null, actor);
                check(actor.fallDistance == 0 && DimensionExpedition.supported(actor, air), "Cloudstep after Nova");
                discoverArmara(actor);
                buy(actor, "astrosorcerer/night_reader", 2);
                hands(actor, stack("astralsorcery:astrolabe"), ItemStack.EMPTY);
                place(actor, actor.server.overworld(), FEET.east(6), 0);
            }
            case 2 -> {
                use(actor, calendar);
                check(reports.get(Route.CLOUD).messages.stream().anyMatch(text -> text.contains("next in ") || text.contains("no fixed return")),
                        "No Star Calendar forecast: " + reports.get(Route.CLOUD).messages);
                actor.setShiftKeyDown(true);
            }
            case 3 -> {
                use(actor, calendar);
                reports.get(Route.CLOUD).expect("Ritual pinned: ");
                LogUtils.getLogger().info("PLAYTEST Cloud: paper alone refused, Armara discovered, Star Calendar forecast and pin passed");
                actor.setShiftKeyDown(false);
                place(actor, actor.server.getLevel(Route.CLOUD.home), FEET, 0);
            }
        }
    }

    private static void discoverArmara(ServerPlayer actor) throws ReflectiveOperationException {
        String astral = "hellfirepvp.astralsorcery.common.";
        var research = Class.forName(astral + "research.ResearchHelper");
        var constellation = Class.forName(astral + "constellation.BaseConstellation");
        var armara = ((Supplier<?>) Class.forName(astral + "lib.ConstellationsAS").getField("ARMARA").get(null)).get();
        var progress = method(Class.forName("art.arcane.aurammagicprogression.compat.astral.AstralProgress"), "research", ServerPlayer.class)
                .invoke(null, actor);
        var discovered = progress.getClass().getMethod("hasDiscoveredConstellation", constellation);
        AuramSkills.assign(actor, ResourceLocation.parse("auram:astrosorcerer"));
        research.getMethod("memorizeConstellation", ServerPlayer.class, constellation).invoke(null, actor, armara);
        check((boolean) progress.getClass().getMethod("hasSeenConstellation", constellation).invoke(progress, armara)
                && !(boolean) discovered.invoke(progress, armara), "Expected only Armara paper knowledge");
        locked(actor, Id.parse("auram:astrosorcerer"), Id.parse("auram:astrosorcerer/night_reader"));
        research.getMethod("discoverConstellation", ServerPlayer.class, constellation).invoke(null, actor, armara);
        check((boolean) discovered.invoke(progress, armara), "Armara missing from known constellations");
    }

    private void hell(ServerPlayer actor, int step) throws Exception {
        var cut = Route.HELL.landing().south(3);
        switch (step) {
            case 0 -> {
                originMethod("OriginSpawnProtection", "setExpiration", ServerPlayer.class, long.class).invoke(null, actor, 0L);
                actor.getFoodData().setSaturation(2);
                var health = actor.getHealth();
                actor.setSecondsOnFire(5);
                actor.hurt(actor.damageSources().inFire(), 2);
                check(actor.getHealth() == health && !actor.isOnFire() && actor.getFoodData().getSaturationLevel() == 1, "Cinder Stomach");
                receipts(actor, "magicprogression.compat.bloodmagic.BloodMagicProgress", "mark", "offering");
                buy(actor, "demonic/crimson_yield", 1);
            }
            case 1 -> {
                Class.forName("art.arcane.auramadventureprogression.compat.terramity.AdventuringProgress")
                        .getMethod("mark", Player.class, String.class).invoke(null, actor, "perish/converted");
                buy(actor, "adventuring/patient_decay", 1);
                hands(actor, stack("terramity:perish_staff"), ItemStack.EMPTY);
                block(actor, cut, "minecraft:bedrock");
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, cut.getCenter());
            }
            case 2 -> {
                var staff = actor.getMainHandItem().copy();
                use(actor, "auram:adventuring/trace");
                reports.get(Route.HELL).expect("Decay: 1 blocks. End: " + cut.toShortString());
                check(actor.level().getBlockState(cut).is(Blocks.BEDROCK) && ItemStack.matches(staff, actor.getMainHandItem()), "Paid for a preview");
                hands(actor, ItemStack.EMPTY, ItemStack.EMPTY);
            }
            case 3 -> {
                var network = Class.forName("wayoftime.bloodmagic.util.helper.NetworkHelper").getMethod("getSoulNetwork", Player.class).invoke(null, actor);
                network.getClass().getMethod("setCurrentEssence", int.class).invoke(network, 25000);
                actor.hurt(actor.damageSources().generic(), 1000);
                var balance = network.getClass().getMethod("getCurrentEssence").invoke(network);
                check(actor.isAlive() && actor.getHealth() == 2 && RescueWindow.remaining(actor) > 0 && balance.equals(0),
                        "Blood Debt: " + actor.getHealth() + " HP, " + balance + " LP, cooldown " + RescueWindow.remaining(actor));
                LogUtils.getLogger().info("PLAYTEST Blood Debt: 1000 damage, {} HP, {} LP, {} rescue ticks remaining",
                        actor.getHealth(), balance, RescueWindow.remaining(actor));
            }
        }
    }

    private static void equipPick(ServerPlayer actor, Route route) {
        place(actor, actor.serverLevel(), route.landing(), 90);
        hands(actor, new ItemStack(Items.IRON_PICKAXE), ItemStack.EMPTY);
    }

    private void cellar(ServerPlayer actor, Route route) throws Exception {
        use(actor, route.power.toString());
        reports.get(route).expect(route.landing().below(4).toShortString() + " · Opening");
    }

    private void manor(ServerPlayer actor, int step) throws Exception {
        var core = FEET.south(3);
        var first = FEET.east(2).south();
        switch (step) {
            case 0 -> {
                receipts(actor, "adventureprogression.compat.imperium.AlterationProgress", "remember", "edit/set");
                buy(actor, "alteration/survey_prism", 1);
                block(actor, core, "imperium:roh_core");
                var tile = actor.level().getBlockEntity(core);
                var wand = stack("imperium:wand");
                var type = Class.forName("art.arcane.imperium.item.WandItem");
                var world = actor.level().dimension().location();
                type.getMethod("bindToCore", ItemStack.class, BlockPos.class, ResourceLocation.class, UUID.class)
                        .invoke(null, wand, core, world, tile.getClass().getMethod("getNetworkId").invoke(tile));
                type.getMethod("setSelectionPos1", ItemStack.class, BlockPos.class, ResourceLocation.class).invoke(null, wand, first, world);
                type.getMethod("setSelectionPos2", ItemStack.class, BlockPos.class, ResourceLocation.class).invoke(null, wand, first.east(), world);
                hands(actor, wand, new ItemStack(Items.BRICKS));
            }
            case 1 -> {
                var rules = Class.forName("art.arcane.imperium.customization.RuleActor");
                var service = Class.forName("art.arcane.imperium.portable.PortableCoreService");
                try (var scope = (AutoCloseable) rules.getMethod("enter", ServerPlayer.class).invoke(null, actor)) {
                    var personal = service.getMethod("active", ServerPlayer.class).invoke(null, actor);
                    check(personal != null, "Missing Aristocrat starter core");
                    personal.getClass().getMethod("setStoredRoh", double.class).invoke(personal, 1d);
                    use(actor, "auram:alteration/ghost");
                    double balance = (double) personal.getClass().getMethod("getStoredRoh").invoke(personal);
                    check(Math.abs(balance - .8) < 1e-6, "Personal scan debit: " + balance + " Roh, " + reports.get(Route.ARISTOCRAT).messages);
                }
                reports.get(Route.ARISTOCRAT).expect("Projected 2 blocks");
                check(actor.level().isEmptyBlock(first) && actor.level().isEmptyBlock(first.east()), "Ghost placed blocks");
                for (var count : List.of("placements", "removals")) {
                    check(originMethod("AristocratProgress", count, ServerPlayer.class).invoke(null, actor).equals(0), "Ghost earned " + count);
                }
            }
            case 2 -> {
                circle(actor, core);
                equipPick(actor, Route.ARISTOCRAT);
            }
            case 3 -> cellar(actor, Route.ARISTOCRAT);
        }
    }

    private static void circle(ServerPlayer actor, BlockPos center) throws Exception {
        dried(actor);
        var type = Class.forName("ivorius.psychedelicraft.entity.drug.PeyoteFlight");
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        var flight = constructor.newInstance();
        var tick = method(type, "tick", Player.class, double.class);
        actor.getFoodData().setSaturation(6);
        place(actor, actor.serverLevel(), FEET.above(2), 0);
        actor.setOnGround(false);
        actor.lookAt(EntityAnchorArgument.Anchor.EYES, center.getCenter());
        hands(actor, new ItemStack(Items.FEATHER), ItemStack.EMPTY);
        tick.invoke(flight, actor, 1d);
        check(actor.getAbilities().mayfly, "Peyote Flight grant");
        actor.getAbilities().flying = true;
        tick.invoke(flight, actor, 1d);
        buy(actor, "drugs/dry_bench", 2);
        tick.invoke(flight, actor, 1d);
        var players = AdaptActions.class.getDeclaredField("PLAYERS");
        players.setAccessible(true);
        method(AdaptActions.class, "refresh", ServerPlayer.class).invoke(((Map<?, ?>) players.get(null)).get(actor), actor);
        use(actor, "auram:drugs/circle");
        float before = actor.getFoodData().getSaturationLevel();
        tick.invoke(flight, actor, 1d);
        check(actor.getDeltaMovement().horizontalDistance() > .05 && actor.getFoodData().getSaturationLevel() < before,
                "Survey Flight circle and saturation");
        tick.invoke(flight, actor, 0d);
        check(!actor.getAbilities().flying, "Peyote flight outlasted its dose");
    }

    private static ItemStack map(ServerPlayer actor) {
        return MapItem.create(actor.level(), actor.getBlockX(), actor.getBlockZ(), (byte) 2, true, true);
    }

    private static void tap(ServerPlayer actor, BlockPos pos) {
        actor.setShiftKeyDown(true);
        var tap = new PlayerInteractEvent.LeftClickBlock(actor, pos, Direction.UP, PlayerInteractEvent.LeftClickBlock.Action.START);
        MinecraftForge.EVENT_BUS.post(tap);
        actor.setShiftKeyDown(false);
        check(tap.isCanceled(), "Unhandled " + actor.getMainHandItem() + " at " + pos);
    }

    private void dune(ServerPlayer actor, int step) throws Exception {
        var report = reports.get(Route.DUNE);
        switch (step) {
            case 0 -> {
                var handler = Class.forName("com.teammetallurgy.atum.world.SandstormHandler");
                var instance = handler.getField("INSTANCE").get(null);
                handler.getField("stormTime").setInt(instance, 2400);
                handler.getField("stormStrength").setFloat(instance, 1);
            }
            case 1 -> {
                check(report.personal && report.nativeStorm, "Dune missed Sandsight");
                receipts(actor, "techprogression.compat.engineer.EngineerProgress", "remember", "survey/sample");
                buy(actor, "engineer/survey_drill_economy", 1);
                var sample = stack("immersiveengineering:coresample");
                var type = Class.forName("blusunrize.immersiveengineering.common.items.CoresampleItem");
                type.getMethod("setCoords", ItemStack.class, BlockPos.class).invoke(null, sample, FEET);
                type.getMethod("setDimension", ItemStack.class, ResourceKey.class).invoke(null, sample, actor.level().dimension());
                var chart = map(actor);
                hands(actor, sample, chart);
                tap(actor, FEET.below());
                check(chart.getOrCreateTag().getList("Decorations", 10).size() == 1
                        && chart.getOrCreateTagElement("display").getList("Lore", 8).size() == 1, "Core Survey map: " + report.messages);
            }
            case 4 -> {
                receipts(actor, "techprogression.compat.create.progression.CreationistProgress", "remember", "build/paid_shot");
                buy(actor, "creationist/printer_cadence", 1);
                var station = FEET.south(2);
                block(actor, station, "create:track_station");
                hands(actor, new ItemStack(Items.PAPER), stack("create:wrench"));
                Freight.select(actor, station);
                report.expect("Park your freight train at this station first.");
                new Freight(actor.serverLevel()).deliver(actor, station);
                report.expect("Railhead linked.");
                LogUtils.getLogger().info("PLAYTEST Dune: empty station refused, freight arrived, one cannon shot paid and placed in Atum");
            }
        }
    }

    private static final class Freight {
        private final ServerLevel level;
        private final TrackGraph graph = new TrackGraph();
        private final TrackNode west;
        private final TrackNode east;
        private final TrackEdge edge;

        Freight(ServerLevel level) {
            this.level = level;
            west = node(-12, 1001);
            east = node(12, 1002);
            edge = new TrackEdge(west, east, null, TrackMaterial.ANDESITE);
            graph.putConnection(west, east, edge);
            graph.putConnection(east, west, new TrackEdge(east, west, null, TrackMaterial.ANDESITE));
        }

        private TrackNode node(int offset, int id) {
            var location = new TrackNodeLocation(FEET.getX() + offset, FEET.getY(), FEET.getZ() + 3.5).in(level);
            var node = new TrackNode(location, id, new Vec3(0, 1, 0));
            graph.addNode(node);
            return node;
        }

        private GlobalStation station(ServerPlayer actor, BlockPos pos, double distance) {
            var station = EdgePointType.STATION.create();
            station.setId(UUID.randomUUID());
            station.setLocation(Couple.create(west.getLocation(), east.getLocation()), distance);
            station.blockEntityPos = pos;
            station.blockEntityDimension = level.dimension();
            graph.addPoint(EdgePointType.STATION, station);
            block(actor, pos, "create:track_station");
            var tile = (StationBlockEntity) level.getBlockEntity(pos);
            tile.edgePoint = new TrackTargetingBehaviour<>(tile, EdgePointType.STATION) {
                @Override public GlobalStation getEdgePoint() { return station; }
            };
            return station;
        }

        private static void select(ServerPlayer actor, BlockPos pos) {
            actor.setShiftKeyDown(true);
            var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
            var event = new PlayerInteractEvent.RightClickBlock(actor, InteractionHand.MAIN_HAND, pos, hit);
            check(MinecraftForge.EVENT_BUS.post(event) && event.getCancellationResult().consumesAction(), "Railhead selection " + pos);
            actor.setShiftKeyDown(false);
        }

        private ItemStack plan(ServerPlayer actor, BlockPos target) throws IOException {
            var template = new StructureTemplate();
            level.setBlockAndUpdate(FEET.below(), Blocks.STONE.defaultBlockState());
            template.fillFromWorld(level, FEET.below(), new Vec3i(1, 1, 1), false, Blocks.AIR);
            var name = actor.getScoreboardName();
            var directory = Files.createDirectories(CreatePaths.UPLOADED_SCHEMATICS_DIR.resolve(name));
            String file = "DuneOutpost.nbt";
            NbtIo.writeCompressed(template.save(new CompoundTag()), directory.resolve(file).toFile());
            var schematic = SchematicItem.create(level, file, name);
            schematic.getOrCreateTag().putBoolean("Deployed", true);
            schematic.getOrCreateTag().put("Anchor", NbtUtils.writeBlockPos(target));
            return schematic;
        }

        private Carriage carriage() {
            var bogey = (AbstractBogeyBlock<?>) ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("create:small_bogey"));
            return new Carriage(new CarriageBogey(bogey, false, new CompoundTag(),
                    new TravellingPoint(west, east, edge, 6.5, false), new TravellingPoint(west, east, edge, 4.5, false)), null, 0);
        }

        private Entity mount(Carriage car) {
            var barrel = FEET.west(4);
            level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
            car.storage.addBlock(level, level.getBlockState(barrel), barrel, BlockPos.ZERO, level.getBlockEntity(barrel));
            car.storage.initialize();
            level.removeBlock(barrel, false);
            var body = new CarriageContraption(Direction.EAST);
            body.anchor = FEET.south(3);
            body.bounds = new AABB(BlockPos.ZERO);
            body.blockConductors = Couple.create(true, false);
            body.getBlocks().put(BlockPos.ZERO, new StructureTemplate.StructureBlockInfo(BlockPos.ZERO, Blocks.BARREL.defaultBlockState(), null));
            var entity = CarriageContraptionEntity.create(level, body);
            ((Entity) entity).setPos(body.anchor.getCenter());
            car.getDimensional(level).entity = new WeakReference<>(entity);
            entity.setCarriage(car);
            car.updateConductors();
            return entity;
        }

        void deliver(ServerPlayer actor, BlockPos dockPos) throws Exception {
            var car = carriage();
            var train = new Train(UUID.randomUUID(), actor.getUUID(), graph, List.of(car), List.of(), false);
            var entity = mount(car);
            var dock = station(actor, dockPos, 18);
            var source = station(actor, dockPos.west(4), 6.5);
            var cannonPos = FEET.south(3).east();
            var target = FEET.south(8);
            Create.RAILWAYS.trains.put(train.id, train);
            try {
                train.setCurrentStation(dock);
                dock.reserveFor(train);
                block(actor, cannonPos, "create:schematicannon");
                var cannon = (SchematicannonBlockEntity) level.getBlockEntity(cannonPos);
                method(Class.forName("art.arcane.auramtechprogression.compat.create.progression.CreationistProgress"),
                        "assignOwner", BlockEntity.class, ServerPlayer.class).invoke(null, cannon, actor);
                cannon.inventory.setStackInSlot(0, plan(actor, target));
                cannon.inventory.setStackInSlot(4, new ItemStack(Items.GUNPOWDER));
                cannon.state = SchematicannonBlockEntity.State.RUNNING;
                cannon.tick();
                check(cannon.printer.isLoaded(), "Load outpost: " + cannon.statusMsg);
                select(actor, dockPos);
                select(actor, cannonPos);
                var stock = car.storage.getMountedItems();
                train.leaveStation();
                train.setCurrentStation(source);
                source.reserveFor(train);
                stock.setStackInSlot(0, new ItemStack(Items.STONE, 2));
                cannon.state = SchematicannonBlockEntity.State.RUNNING;
                for (int tick = 0; tick < 40; tick++) cannon.tick();
                check(source.getPresentTrain() == train && stock.getStackInSlot(0).getCount() == 2 && level.isEmptyBlock(target)
                        && cannon.missingItem != null, "Expected cannon waiting on remote freight: " + cannon.statusMsg);
                train.navigation.startNavigation(train.navigation.findPathTo(dock, 256));
                for (int tick = 0; tick < 200 && train.navigation.isActive(); tick++) train.tick(level);
                check(dock.getPresentTrain() == train && train.speed == 0, "Train did not reach the outpost");
                cannon.state = SchematicannonBlockEntity.State.RUNNING;
                for (int tick = 0; tick < 80; tick++) cannon.tick();
                check(stock.getStackInSlot(0).getCount() == 1 && level.getBlockState(target).is(Blocks.STONE)
                        && cannon.remainingFuel == cannon.getShotsPerGunpowder() - 1, "Outpost freight payment: " + cannon.statusMsg
                        + " cargo " + stock.getStackInSlot(0) + " fuel " + cannon.remainingFuel + " target " + level.getBlockState(target));
            } finally {
                Create.RAILWAYS.trains.remove(train.id);
                entity.discard();
            }
        }
    }

    private void umbral(ServerPlayer actor, int step) throws Exception {
        var level = actor.serverLevel();
        var report = reports.get(Route.UMBRAL);
        switch (step) {
            case 0 -> {
                hands(actor, new ItemStack(Items.LANTERN), ItemStack.EMPTY);
                watcher = husk(level, FEET.south(10));
            }
            case 1 -> {
                check(Arrays.stream(outlines).anyMatch(id -> id == watcher.getId()), "No Gloam outline");
                receipts(actor, "techprogression.compat.networking.NetworkingProgress", "remember", "compass/charged");
                buy(actor, "networking/charge_control", 2);
                var crater = FEET.east(32);
                block(actor, crater, "ae2:mysterious_cube");
                block(actor, crater.above(), "ae2:sky_stone_block");
                Class.forName("appeng.server.services.compass.CompassService").getMethod("notifyBlockChange", ServerLevel.class, BlockPos.class)
                        .invoke(null, level, crater);
                hands(actor, stack("ae2:meteorite_compass"), map(actor));
                tap(actor, FEET.below());
                check(actor.getOffhandItem().getOrCreateTag().getList("Decorations", 10).size() == 5, "Impact bearing: " + report.messages);
            }
            case 2 -> {
                var second = FEET.south(16);
                level.setBlockAndUpdate(second.below(), Blocks.STONE.defaultBlockState());
                place(actor, level, second, 0);
                tap(actor, second.below());
                report.expect("Search the chunk around ");
                var pins = actor.getOffhandItem().getOrCreateTag().getList("Decorations", 10);
                check(pins.size() == 6 && pins.getCompound(5).getString("id").endsWith(":found"), "Impact crossing: " + pins);
                place(actor, level, FEET, 0);
            }
            case 3 -> {
                receipts(actor, "techprogression.compat.enderio.EnderProgress", "remember", "ore");
                buy(actor, "enderneering/balanced_rotor", 1);
                var mill = FEET.south(3);
                bundle(actor, mill);
                hands(actor, stack("enderio:conduit_probe"), new ItemStack(Items.RAW_IRON));
                tap(actor, mill);
                report.expect("Route at " + mill.east().toShortString());
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void bundle(ServerPlayer actor, BlockPos pos) throws Exception {
        var level = actor.serverLevel();
        block(actor, pos, "enderio:sag_mill");
        var mill = level.getBlockEntity(pos);
        mill.getClass().getMethod("setMachineOwner", UUID.class).invoke(mill, actor.getUUID());
        var outputs = mill.getClass().getField("OUTPUT").get(null);
        var slot = outputs.getClass().getMethod("get", int.class).invoke(outputs, 0);
        String mod = "com.enderio.enderio.";
        slot.getClass().getMethod("setStackInSlot", Class.forName(mod + "foundation.block.entity.MachineInventoryHolder"), ItemStack.class)
                .invoke(slot, mill, new ItemStack(Items.RAW_IRON));
        block(actor, pos.east(2), "minecraft:chest");
        block(actor, pos.east(), "enderio:conduit");
        var bundle = level.getBlockEntity(pos.east());
        var key = (ResourceKey) Class.forName(mod + "api.EnderIORegistries$Keys").getField("CONDUIT").get(null);
        Registry registry = level.registryAccess().registryOrThrow(key);
        var line = registry.getHolderOrThrow((ResourceKey) Class.forName(mod + "init.EIOConduits").getField("ITEM").get(null));
        bundle.getClass().getMethod("addConduit", Holder.class, Direction.class, Player.class).invoke(bundle, line, null, actor);
        var config = Class.forName(mod + "content.conduits.type.item.ItemConduitConnectionConfig");
        var defaults = config.getField("DEFAULT").get(null);
        var extract = config.getMethod("withIsExtract", boolean.class);
        var insert = config.getMethod("withIsInsert", boolean.class);
        var set = bundle.getClass().getMethod("setConnectionConfig", Holder.class, Direction.class,
                Class.forName(mod + "api.conduits.connection.config.ConnectionConfig"));
        set.invoke(bundle, line, Direction.WEST, extract.invoke(defaults, true));
        set.invoke(bundle, line, Direction.EAST, insert.invoke(extract.invoke(defaults, false), true));
    }

    private static void choose(ServerPlayer player, String action, ResourceLocation id) throws ReflectiveOperationException {
        var type = Class.forName("art.arcane.auram.origin.OriginNetwork$Action");
        originMethod("OriginStart", "choose", ServerPlayer.class, type, ResourceLocation.class)
                .invoke(null, player, type.getField(action).get(null), id);
    }

    private static Object snapshot(ServerPlayer actor) throws ReflectiveOperationException {
        return originMethod("OriginNetwork", "snapshot", ServerPlayer.class).invoke(null, actor);
    }

    private static Object field(Object record, String name) throws ReflectiveOperationException {
        return record.getClass().getMethod(name).invoke(record);
    }

    private static boolean denied(ServerPlayer actor, ResourceKey<Level> destination) {
        return MinecraftForge.EVENT_BUS.post(new EntityTravelToDimensionEvent(actor, destination));
    }

    private static void travel(ServerPlayer actor, boolean unlocked) throws ReflectiveOperationException {
        boolean allowed = (boolean) originMethod("OriginApi", "isOriginTravelUnlocked", ServerPlayer.class).invoke(null, actor);
        check(allowed == unlocked && denied(actor, Level.END) != unlocked && denied(actor, ZERO), "Travel gate: " + actor);
    }

    private static void start(ServerPlayer actor, ResourceLocation id) throws ReflectiveOperationException {
        check(actor.isSpectator() && OriginAccess.contains(actor.level()) && OriginAccess.selected(actor) == null
                && denied(actor, Level.OVERWORLD), "Selection room: " + actor);
        for (var route : Route.values()) {
            check(!DimensionProgress.hasArrived(actor, route.home.location()) && !assigned(actor, route), "Early skill: " + route.skill);
        }
        choose(actor, "BEGIN", id);
        choose(actor, "CONFIRM", id);
        check("READY".equals(field(snapshot(actor), "status").toString()), "Short hold accepted: " + id);
        choose(actor, "BEGIN", id);
    }

    private static boolean assigned(ServerPlayer actor, Route route) {
        return AuramSkills.isAssigned(actor, ResourceLocation.parse(route.skill.toString()));
    }

    private static boolean arrived(ServerPlayer actor, Route route) {
        return DimensionProgress.hasArrived(actor, route.home.location()) && assigned(actor, route);
    }

    private static void verifyArrival(Trial trial) throws ReflectiveOperationException {
        var actor = trial.actor;
        var route = trial.route;
        var mode = route == Route.ARISTOCRAT ? GameType.ADVENTURE : GameType.SURVIVAL;
        check(route.id.equals(OriginAccess.selected(actor)) && actor.level().dimension().equals(route.home)
                && route.home.equals(actor.getRespawnDimension()) && route.landing().equals(actor.getRespawnPosition())
                && actor.gameMode.getGameModeForPlayer() == mode, "Wrong home/mode: " + actor + " expected " + route);
        check(arrived(actor, route) && profile(actor).level(route.power) == 0, "Missing skill or free rank: " + actor);
        for (var other : Route.values()) {
            if (!route.home.equals(other.home)) check(!assigned(actor, other), "Unexpected skill " + other.skill + " for " + actor);
        }
        var health = actor.getHealth();
        check(!actor.hurt(actor.damageSources().generic(), 3) && actor.getHealth() == health, "Unprotected arrival: " + actor);
        var items = actor.getInventory();
        boolean starter = switch (route) {
            case ARCANE -> items.items.stream().anyMatch(stack -> stack.is(Items.GOLDEN_AXE) && stack.getEnchantmentLevel(Enchantments.UNBREAKING) == 3);
            case ARISTOCRAT -> items.countItem(Items.DARK_OAK_PLANKS) == 8;
            case CLOUD, KITCHEN_SINK -> items.countItem(Items.STONE_AXE) == 1;
            case DUNE -> items.countItem(Items.SLIME_BALL) >= 8 && items.countItem(Items.SLIME_BALL) <= 16;
            case HELL -> items.countItem(Items.BLACKSTONE) == 24 && items.items.stream().noneMatch(stack ->
                    ResourceLocation.parse("terramity:perish_staff").equals(ForgeRegistries.ITEMS.getKey(stack.getItem())));
            case UMBRAL -> items.countItem(Items.GLOWSTONE_DUST) == 36;
        };
        check(starter, "Starter for " + route + ": " + items.items);
        travel(actor, route == Route.KITCHEN_SINK);
        choose(actor, "BEGIN", RANDOM);
        check(((List<?>) field(snapshot(actor), "choices")).isEmpty(), "Second selection: " + actor);
        locked(actor, route.skill, route.power);
    }

    private static void give(ServerPlayer actor, ItemStack stack) {
        check(actor.getInventory().add(stack), "Inventory full: " + actor);
        actor.inventoryMenu.broadcastChanges();
    }

    private static ItemStack stack(String item) {
        var value = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse(item));
        check(value != null && value != Items.AIR, "Missing " + item);
        return new ItemStack(value);
    }

    private static Reward reward(long id) {
        var reward = ServerQuestFile.INSTANCE.getReward(id);
        check(reward instanceof PersonalQuestReward, "No personal reward " + Long.toHexString(id));
        return reward;
    }

    private static boolean canClaim(Reward reward, ServerPlayer actor) {
        return ((PersonalQuestReward) reward).canClaim(actor, false);
    }

    private void capstone(Route route) throws ReflectiveOperationException {
        var actor = actor(route);
        var reward = reward(route.reward);
        switch (route) {
            case ARCANE -> {
                receipts(actor, "magicprogression.compat.botania.BotaniaProgress", "mark", "rune_craft");
                killCriterion(actor, "twilightforest:hydra", "nightowl/hydra");
                check(!canClaim(reward, actor), "Only one Twilight boss");
                killCriterion(actor, "twilightforest:snow_queen", "nightowl/snow_queen");
            }
            case HELL -> {
                receipts(actor, "magicprogression.compat.bloodmagic.BloodMagicProgress", "mark", "altar_tier/3", "item/infusedslate");
                check(!canClaim(reward, actor), "Missing Gundalf");
                Class.forName("art.arcane.auramadventureprogression.compat.terramity.AdventuringProgress")
                        .getMethod("mark", Player.class, String.class).invoke(null, actor, "boss/gundalf");
            }
            case DUNE -> {
                receipts(actor, "techprogression.compat.create.progression.CreationistProgress", "remember", "work/precision");
                check(!canClaim(reward, actor), "Missing Pharaoh");
                defeat(actor, "atum:pharaoh", "arid/pharaoh");
            }
            case UMBRAL -> {
                receipts(actor, "techprogression.compat.networking.NetworkingProgress", "remember", "umbral/storage/in", "umbral/storage/out");
                receipts(actor, "techprogression.compat.enderio.EnderProgress", "remember", "operation/sag_mill", "routed_energy",
                        "recipe/alloy_smelting/energetic_alloy_ingot");
                check(!canClaim(reward, actor), "Missing Hunter");
                defeat(actor, "midnight:hunter", "umbral/hunter");
            }
            case CLOUD -> {
                receipts(actor, "magicprogression.compat.ars.ArsProgress", "mark", "altar", "cast", "advanced_altar", "etherium_link");
                var astral = Class.forName("art.arcane.aurammagicprogression.compat.astral.AstralProgress");
                var progress = method(astral, "research", ServerPlayer.class).invoke(null, actor);
                var tier = Class.forName("hellfirepvp.astralsorcery.common.research.ResearchTier");
                var research = Class.forName("hellfirepvp.astralsorcery.common.research.PlayerProgress");
                method(research, "setProgression", tier).invoke(progress, tier.getField("RESONANCE").get(null));
                method(research, "setWasOnceAttuned", boolean.class).invoke(progress, true);
                give(actor, stack("aether:enchanted_gravitite"));
                proof(actor, "heavenly/gravitite");
                actor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
                defeat(actor, "aether:slider", "heavenly/slider");
                defeat(actor, "aether:valkyrie_queen", "heavenly/valkyrie_queen");
                check(!canClaim(reward, actor), "Missing Sun Spirit");
                killCriterion(actor, "aether:sun_spirit", "heavenly/sun_spirit");
            }
            default -> throw new AssertionError(route);
        }
        check(canClaim(reward, actor) && !canClaim(reward, random), "Personal capstone: " + route);
        reward.claim(actor, false);
        travel(actor, true);
        LogUtils.getLogger().info("PLAYTEST {} staged family receipts: incomplete refused, personal travel reward accepted", route);
    }

    private static void receipts(ServerPlayer actor, String owner, String name, String... proofs) throws ReflectiveOperationException {
        var record = method(Class.forName("art.arcane.auram" + owner), name, ServerPlayer.class, String.class);
        for (var proof : proofs) record.invoke(null, actor, proof);
    }

    private static void killCriterion(ServerPlayer actor, String type, String key) {
        var mob = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse(type)).create(actor.level());
        mob.moveTo(actor.position());
        CriteriaTriggers.PLAYER_KILLED_ENTITY.trigger(actor, mob, actor.damageSources().playerAttack(actor));
        proof(actor, key);
    }

    private static void dried(ServerPlayer actor) throws ReflectiveOperationException {
        Class.forName("art.arcane.auramadventureprogression.compat.drugs.DrugsProgress")
                .getMethod("dried", Player.class, ItemStack.class, int.class)
                .invoke(null, actor, stack("psychedelicraft:dried_peyote"), 1);
    }

    private static void aristocrat(ServerPlayer actor, boolean placing) throws ReflectiveOperationException {
        var hybrid = reward(HYBRID);
        var release = reward(Route.ARISTOCRAT.reward);
        var prove = originMethod("AristocratProgress", "prove", ServerPlayer.class, String.class);
        var edit = originMethod("AristocratProgress", "rohEdit", ServerPlayer.class, boolean.class, boolean.class);
        var manual = originMethod("AristocratProgress", "manualEdits", ServerPlayer.class, int.class, int.class);
        for (var proof : List.of("ManorSupplies", "AmbientRoh", "PoweredRoh", "PeyotePlanted", "PeyoteHarvested", "PeyoteFlight")) {
            prove.invoke(null, actor, proof);
        }
        for (var crafted : List.of("psychedelicraft:drying_table", "psychedelicraft:peyote_joint")) {
            actor.awardStat(Stats.ITEM_CRAFTED.get(stack(crafted).getItem()));
        }
        dried(actor);
        edit.invoke(null, actor, false, false);
        manual.invoke(null, actor, 25000, 25000);
        var qualifies = originMethod("AristocratProgress", "qualifies", ServerPlayer.class, String.class);
        for (int count = 1; count <= 7999; count++) {
            edit.invoke(null, actor, true, true);
            if (count == 999 || count == 1000) {
                check(qualifies.invoke(null, actor, "first_edits").equals(count == 1000), "First edits at " + count);
            }
        }
        check(!canClaim(hybrid, actor) && !canClaim(release, actor), "Preview or manual edit counted in Adventure");
        hybrid.claim(actor, false);
        check(actor.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "Early hybrid");
        edit.invoke(null, actor, true, true);
        check(canClaim(hybrid, actor), "Hybrid blocked at 8,000 Roh edits");
        hybrid.claim(actor, false);
        check(actor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && Boolean.TRUE.equals(field(snapshot(actor), "strictTools")), "Missing hybrid restrictions");
        manual.invoke(null, actor, 16999, 16999);
        check(!canClaim(release, actor), "Summed placements and removals instead of requiring 25,000 of one");
        travel(actor, false);
        manual.invoke(null, actor, placing ? 1 : 0, placing ? 0 : 1);
        check(canClaim(release, actor), "Release blocked at 25,000");
        release.claim(actor, false);
        travel(actor, true);
        check(Boolean.FALSE.equals(field(snapshot(actor), "strictTools")), "Tools still restricted");
        edit.invoke(null, actor, true, true);
        var unchanged = originMethod("AristocratProgress", placing ? "removals" : "placements", ServerPlayer.class);
        check(unchanged.invoke(null, actor).equals(24999), "More credit after release");
        LogUtils.getLogger().info("PLAYTEST Aristocrat: hybrid at 8000, travel at 25000 {}, adjacent denials passed", placing ? "placements" : "removals");
    }

    @Override public String toString() {
        return "Origins phase=" + phase + " waiting=" + travelers.stream().filter(trial -> OriginAccess.selected(trial.actor) == null)
                .map(Trial::route).toList() + " Random=" + revealed;
    }
}
