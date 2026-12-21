package art.arcane.auram.playtest;

import art.arcane.adapt.api.player.LearnOptions;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.dimensions.DimensionProgress;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.auram.playtest.Playtest.*;

final class DimensionIntegration implements Playtest.Scenario {
    private static final Id EARTH = Id.parse("auram:earthling");
    private static final Id PICK = Id.parse("auram:earthling/deep_delver");
    private static final Id BRACE = Id.parse("auram:earthling/blast_cover");
    private static final Id ARID = Id.parse("auram:arid");
    private static final Id SIGHT = Id.parse("auram:arid/caravan_rations");
    private static final Id SURF = Id.parse("auram:arid/sun_tempered");
    private static final Id GUARD = Id.parse("auram:arid/pharaohs_guard");
    private static final Id FOREST = Id.parse("auram:nightowl");
    private static final Id WAKE = Id.parse("auram:nightowl/dusk_hunter");
    private static final Id MANTLE = Id.parse("auram:nightowl/winter_hide");
    private static final Id MIRROR = Id.parse("auram:nightowl/twilight_recovery");
    static final BlockPos FEET = new BlockPos(84, 180, 84);
    private static final BlockPos DOOR = FEET.south(3);
    private final Readout owner = new Readout();
    private final Readout guest = new Readout();
    private final DimensionExpedition expedition = new DimensionExpedition();
    private final DimensionSkies skies = new DimensionSkies();
    private final DimensionDepths depths = new DimensionDepths();
    private ServerPlayer explorer;
    private ServerPlayer companion;
    private int phase;
    private int testedOff;
    private int next;
    private int windDeadline;
    private int marsPhase;
    private long awards;
    private double before;
    private Mob attacker;
    private BlockPos wall;
    private Vec3 wind;

    DimensionIntegration() {
        OriginIntegration.installLandings(false);
    }

    static final class Readout {
        final List<String> messages = new ArrayList<>();
        int shafts;
        int hazards;
        boolean personal;
        boolean nativeStorm;
        boolean dust;
        ResourceLocation dimension;
        BlockPos cover;
        BlockPos lee;
        Direction downwind;
        Vec3 wake;
        Vec3 end;

        void receive(Packet<?> packet) {
            if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()) messages.add(chat.content().getString());
            if (packet instanceof ClientboundLevelParticlesPacket particles) {
                if (particles.getParticle() == ParticleTypes.END_ROD) shafts++;
                if (particles.getParticle() == ParticleTypes.FLAME) hazards++;
            }
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.getIdentifier().getPath().equals("sandsight")) {
                var buffer = custom.getData();
                try {
                    buffer.readVarInt();
                    dimension = buffer.readResourceLocation();
                    buffer.readLong();
                    personal = buffer.readBoolean();
                    nativeStorm = buffer.readBoolean();
                    dust = buffer.readBoolean();
                    cover = buffer.readNullable(FriendlyByteBuf::readBlockPos);
                    lee = buffer.readNullable(FriendlyByteBuf::readBlockPos);
                    downwind = buffer.readNullable(input -> input.readEnum(Direction.class));
                    wake = buffer.readNullable(input -> {
                        input.readUUID();
                        var start = new Vec3(input.readDouble(), input.readDouble(), input.readDouble());
                        end = new Vec3(input.readDouble(), input.readDouble(), input.readDouble());
                        return start;
                    });
                } finally {
                    buffer.release();
                }
            }
        }

        void expect(String text) {
            check(messages.stream().anyMatch(message -> message.contains(text)), "Missing " + text + " in " + messages);
            messages.clear();
        }
    }

    @Override
    public boolean tick(MinecraftServer server, int ticks) throws Exception {
        boolean finished = expedition.tick(server, ticks) & skies.tick(server, ticks) & depths.tick(server, ticks);
        if (phase == 56) return finished;
        if (ticks == 5) {
            explorer = join(server, "DuneScout", owner::receive);
            companion = join(server, "Caravan", guest::receive);
        }
        if (ticks < 30 || ticks < next || profile(explorer) == null || profile(companion) == null) return false;
        if (phase == 0 && !(enterOverworld(explorer) & enterOverworld(companion))) return false;
        var world = server.overworld();
        next = ticks + 10;
        switch (phase) {
            case 0 -> {
                prepare(world);
                place(explorer, world, FEET, 90);
                place(companion, world, FEET.east(5), 90);
                var team = server.getScoreboard().addPlayerTeam("Caravan");
                server.getScoreboard().addPlayerToTeam(explorer.getScoreboardName(), team);
                server.getScoreboard().addPlayerToTeam(companion.getScoreboardName(), team);
                locked(explorer, EARTH, PICK);
                locked(companion, EARTH, PICK);
                locked(explorer, EARTH, BRACE);
                awards = gameplayAwards(explorer, EARTH);
                explorer.getInventory().add(new ItemStack(Items.DIAMOND));
                explorer.inventoryMenu.broadcastChanges();
            }
            case 1 -> {
                proof(explorer, "earthling/diamonds");
                locked(companion, EARTH, PICK);
                check(gameplayAwards(explorer, EARTH) == awards + 1, "Expected one closed-journal diamond award");
                awards++;
                purchase(explorer, EARTH, PICK, 1);
                explorer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                companion.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            }
            case 2 -> {
                use(PICK);
                owner.expect("84, 176, 84 · Opening");
                check(owner.shafts == 0 && owner.hazards == 0, "Rank I leaked hazard map");
                press(companion, PICK.toString());
                purchase(explorer, EARTH, PICK, 2);
            }
            case 3 -> {
                press(explorer, PICK.toString());
                check(owner.messages.stream().noneMatch(text -> text.contains("176")), "Cooldown bypass after upgrading");
                next = ticks + 36;
            }
            case 4 -> {
                use(PICK);
                owner.expect("84, 176, 84 · LAVA");
                check(owner.shafts == 0, "Rank II showed shaft map");
                purchase(explorer, EARTH, PICK, 3);
                next = ticks + 46;
            }
            case 5 -> {
                use(PICK);
                owner.expect("LAVA · Shaft: 87, 175, 84");
                check(owner.hazards > 0 && owner.shafts > 0 && guest.hazards == 0 && guest.shafts == 0, "Private hazard trace");
                check(explorer.getMainHandItem().getDamageValue() == 0, "Probe damaged pick");
                check(guest.messages.stream().noneMatch(text -> text.contains("Opening") || text.contains("Shaft:")), "Guest heard survey");
                next = ticks + 46;
            }
            case 6 -> {
                expectAction(explorer, PICK.toString());
                enabled(PICK, false);
                press(explorer, PICK.toString());
                check(owner.messages.stream().noneMatch(text -> text.contains("Shaft:")), "Off accepted stale offer");
                enabled(PICK, true);
                check(gameplayAwards(explorer, EARTH) == awards, "Probing farmed XP");
            }
            case 7 -> {
                expectAction(explorer, PICK.toString());
                check(profile(explorer).unlearn(PICK, 0, LearnOptions.paying()).succeeded(), "Unlearn pick");
                press(explorer, PICK.toString());
                check(owner.messages.stream().noneMatch(text -> text.contains("Shaft:")), "Unlearn accepted stale offer");
                var creeper = EntityType.CREEPER.create(world);
                creeper.moveTo(Vec3.atBottomCenterOf(FEET.south(2)));
                check(world.addFreshEntity(creeper), "Spawn creeper");
                creeper.hurt(explorer.damageSources().playerAttack(explorer), 100);
                proof(explorer, "earthling/creeper");
                locked(companion, EARTH, BRACE);
                purchase(explorer, EARTH, BRACE, 1);
                place(explorer, world, FEET, 0);
                explorer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
                check(!protectedFrom(world, FEET.south(2), FEET.north()), "Lowered shield protected blocks");
                explorer.startUsingItem(InteractionHand.MAIN_HAND);
            }
            case 8 -> {
                enabled(BRACE, false);
                check(explorer.isBlocking() && !protectedFrom(world, FEET.south(2), FEET.north()), "Disabled blast shelter");
                enabled(BRACE, true);
                check(explorer.isBlocking() && protectedFrom(world, FEET.south(2), FEET.north()), "Raised shield failed");
                check(!protectedFrom(world, FEET.north(2), FEET.north()), "Protected against rear blast");
                explorer.stopUsingItem();
                purchase(explorer, EARTH, BRACE, 2);
                var door = Blocks.OAK_DOOR.defaultBlockState();
                world.setBlock(DOOR, door, 2);
                world.setBlock(DOOR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
            }
            case 9 -> {
                use(BRACE);
                owner.expect("Braced for one blast");
                place(explorer, world, FEET.west(7), 90);
                check(protectedFrom(world, DOOR.south(), DOOR.north()), "Remote door failed");
                check(!protectedFrom(world, DOOR.south(), DOOR.north()), "Door brace reused");
                purchase(explorer, EARTH, BRACE, 3);
                place(explorer, world, FEET, 90);
                explorer.setShiftKeyDown(true);
            }
            case 10 -> {
                use(BRACE);
                place(explorer, world, FEET.west(7), 0);
                check(!protectedFrom(world, FEET.north(), FEET.east()), "Empty shelter protected");
                place(companion, world, FEET, 0);
                check(protectedFrom(world, FEET.north(), FEET.east()), "Occupied shelter failed");
                check(!protectedFrom(world, FEET.north(), FEET.east()), "Shelter brace reused");
                LogUtils.getLogger().info("PLAYTEST D07 diamond and creeper, personal gates and costs, pick I-III, cooldown, off, unlearn, shield, doorway and occupied shelter passed");
                explorer.setShiftKeyDown(false);
                var atum = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("atum:atum")));
                check(atum != null, "The dimension playtest needs Atum");
                prepare(atum);
                atum.getChunk(FEET.east(15));
                command(server, "execute in atum:atum run fillbiome 80 176 80 99 187 95 minecraft:desert");
                place(explorer, atum, FEET, 0);
                place(companion, atum, FEET.east(11), 0);
                command(server, "execute as DuneScout at @s run weather affect wind 100 0 5 90");
                windDeadline = ticks + 400;
                next = ticks + 30;
            }
            case 11 -> {
                locked(explorer, ARID, SIGHT);
                locked(companion, ARID, SIGHT);
                locked(explorer, ARID, SURF);
                locked(explorer, ARID, GUARD);
                awards = gameplayAwards(explorer, ARID);
                command(server, "execute in atum:atum run fillbiome 80 176 80 91 187 91 atum:oasis");
                var biome = explorer.serverLevel().getBiome(explorer.blockPosition());
                check(biome.is(ResourceLocation.parse("atum:oasis")), "Expected oasis at " + explorer.position() + ", got " + biome);
                var handler = Class.forName("com.teammetallurgy.atum.world.SandstormHandler");
                var instance = handler.getField("INSTANCE").get(null);
                handler.getField("stormTime").setInt(instance, 2400);
                handler.getField("stormStrength").setFloat(instance, 1);
                next = ticks + 30;
            }
            case 12 -> {
                proof(explorer, "arid/oasis");
                check(gameplayAwards(explorer, ARID) == awards + 1, "Expected one oasis fieldwork award");
                var sample = blowingSand(explorer);
                if (sample == null || Math.abs(sample[1]) < 0.1 && Math.abs(sample[2]) < 0.1) {
                    check(ticks < windDeadline, "No Atum wind sample from Atmos: " + java.util.Arrays.toString(sample));
                    return false;
                }
                locked(companion, ARID, SIGHT);
                check(!owner.personal && !guest.personal && owner.wake == null && guest.wake == null, "Stock Atum storm relief");
                wind = new Vec3(sample[1], 0, sample[2]).normalize();
                var upwind = Direction.getNearest(wind.x, 0, wind.z).getOpposite();
                wall = FEET.relative(upwind, 4);
                explorer.setYRot(upwind.toYRot());
                explorer.serverLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                explorer.serverLevel().setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
                purchase(explorer, ARID, SIGHT, 1);
            }
            case 13 -> {
                check(owner.personal && owner.nativeStorm && wall.above().equals(owner.cover) && owner.lee == null
                        && owner.downwind == null && !guest.personal && guest.wake == null, "Sandsight I: private storm and cover, got " + owner.cover);
                purchase(explorer, ARID, SIGHT, 2);
            }
            case 14 -> {
                check(owner.downwind != null && wall.above().relative(owner.downwind).equals(owner.lee), "No shelter on lee side of " + wall);
                purchase(explorer, ARID, SIGHT, 3);
                explorer.serverLevel().removeBlock(wall, false);
                explorer.serverLevel().removeBlock(wall.above(), false);
                command(server, "execute in atum:atum run fillbiome 80 176 80 91 187 91 minecraft:desert");
                check(command(companion, "sandsight follow DuneScout") == 0, "Joined before leader opted in");
            }
            case 15 -> use(SIGHT);
            case 16 -> {
                check(owner.wake != null && guest.wake == null, "No leader wake or shared without consent");
                wind = owner.end.subtract(owner.wake).normalize();
                place(companion, explorer.serverLevel(), BlockPos.containing(explorer.position().add(wind.scale(4))), 0);
                check(command(companion, "sandsight follow DuneScout") == 1, "Teammate could not join");
            }
            case 17 -> {
                check(owner.wake.equals(guest.wake) && !guest.personal && guest.cover == null,
                        "Missing wake or leaked map: " + owner.wake + " to " + owner.end + ", follower " + companion.getEyePosition() + " saw " + guest.wake);
                place(explorer, explorer.serverLevel(), BlockPos.containing(explorer.position().add(wind.scale(2))), 0);
            }
            case 18 -> {
                check(guest.wake != null && guest.wake.distanceToSqr(explorer.getEyePosition()) < 0.01, "Wake did not move with leader");
                place(companion, explorer.serverLevel(), FEET.west(22), 0);
            }
            case 19 -> {
                check(guest.wake == null && command(companion, "sandsight follow DuneScout") == 0, "Wake beyond 16 blocks");
                enabled(SIGHT, false);
            }
            case 20 -> {
                if (ModList.get().isLoaded("ad_astra") && !mars(server, ticks)) return false;
                check(!owner.personal && owner.wake == null && !guest.personal && guest.wake == null, "Disabled Sandsight kept storm relief");
                LogUtils.getLogger().info("PLAYTEST D02 real Atum oasis, storm packets, lee, cooperative moving wake, distance and disable passed");
                place(explorer, explorer.serverLevel(), FEET, 0);
                defeat("atum:brigand", "arid/bandits");
                defeat("atum:pharaoh", "arid/pharaoh");
                locked(companion, ARID, SURF);
                locked(companion, ARID, GUARD);
                purchase(explorer, ARID, SURF, 1);
                purchase(explorer, ARID, GUARD, 1);
                prepare(world);
                world.setBlockAndUpdate(FEET.below(), Blocks.SAND.defaultBlockState());
                world.removeBlock(FEET.south().below(), false);
                world.setBlockAndUpdate(FEET.south().below(2), Blocks.GRAVEL.defaultBlockState());
                world.setBlockAndUpdate(FEET.south(2).below(), Blocks.SAND.defaultBlockState());
                place(explorer, world, FEET, 0);
                attacker = husk(world, FEET.north(2));
                before = explorer.getStepHeight();
            }
            case 21, 23, 25 -> {
                if (explorer.level().getGameTime() % 2 == 0) {
                    next = ticks + 1;
                    return false;
                }
                if (phase == 21 && testedOff != phase) {
                    disabledPress(explorer, SURF);
                    check(explorer.getDeltaMovement().z < 0.1, "Disabled downhill slide");
                    testedOff = phase;
                    return false;
                }
                use(SURF);
                check(explorer.getDeltaMovement().z >= 0.51, "No downhill slide");
                place(explorer, world, FEET.south().below(), 0);
                explorer.setDeltaMovement(0, -0.08, 0);
                next = ticks + 1;
            }
            case 22, 24, 26 -> {
                check((explorer.getDeltaMovement().z > 0.5) == (phase > 22)
                        && (phase == 22 ? explorer.getStepHeight() == before : explorer.getStepHeight() >= 1),
                        "Uphill gust at phase " + phase + ": " + explorer.getDeltaMovement() + ", step " + before + " -> " + explorer.getStepHeight()
                                + " at " + explorer.position() + " on " + explorer.getOnPos() + " grounded " + explorer.onGround());
                check(attacker.hasLineOfSight(explorer) == (phase < 26), "Dust sight at phase " + phase);
                if (phase < 26) {
                    purchase(explorer, ARID, SURF, phase == 22 ? 2 : 3);
                    place(explorer, world, FEET, 0);
                } else {
                    attacker.discard();
                    enabled(SURF, false);
                    place(explorer, world, FEET, 0);
                    prepare(world);
                    attacker = husk(world, FEET.south(2));
                }
            }
            case 27, 29, 31 -> {
                explorer.startUsingItem(InteractionHand.MAIN_HAND);
                next = ticks + 7;
            }
            case 28, 30, 32 -> {
                check(attacker.hasLineOfSight(explorer), "Husk blind before parry");
                if (phase == 28 && testedOff != phase) {
                    enabled(GUARD, false);
                    check(explorer.isBlocking(), "Off parry needs a raised shield");
                    int wear = explorer.getUseItem().getDamageValue();
                    explorer.hurt(explorer.damageSources().mobAttack(attacker), 4);
                    check(explorer.getUseItem().getDamageValue() > wear && attacker.hasLineOfSight(explorer), "Disabled parry or no block");
                    explorer.stopUsingItem();
                    enabled(GUARD, true);
                    testedOff = phase;
                    phase--;
                    next = ticks + 22;
                    return false;
                }
                explorer.hurt(explorer.damageSources().mobAttack(attacker), 4);
                explorer.stopUsingItem();
                check(!attacker.hasLineOfSight(explorer), "Scarab blind missing");
                var images = world.getEntitiesOfClass(ArmorStand.class, explorer.getBoundingBox().inflate(2));
                check(images.size() == (phase == 28 ? 0 : 1), "Unexpected sand doubles");
                if (!images.isEmpty()) {
                    var image = images.get(0);
                    check(attacker.getTarget() == image, "Double failed to draw attacker");
                    if (phase == 32) {
                        attacker.moveTo(Vec3.atBottomCenterOf(FEET.south(5)));
                        world.setBlockAndUpdate(FEET.south(3).above(), Blocks.STONE.defaultBlockState());
                    }
                    check(image.hurt(explorer.damageSources().mobAttack(attacker), 4) && image.isRemoved(), "Double did not take the hit");
                }
                if (phase < 32) {
                    purchase(explorer, ARID, GUARD, phase == 28 ? 2 : 3);
                    next = ticks + 161;
                } else next = ticks + 30;
            }
            case 33 -> {
                check(attacker.getHealth() < attacker.getMaxHealth(), "Scarabs did not reach attacker behind cover");
                attacker.discard();
                world.removeBlock(FEET.south(3).above(), false);
                LogUtils.getLogger().info("PLAYTEST D02 Atum bandit and Pharaoh, Dune Surf downhill and gust, Scarab parry, double and swarm passed");
                var forest = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("twilightforest:twilight_forest")));
                check(forest != null, "The dimension playtest needs Twilight Forest");
                prepare(forest);
                command(server, "execute in twilightforest:twilight_forest run fillbiome 80 176 80 95 187 95 twilightforest:forest");
                place(explorer, forest, FEET, 0);
                place(companion, forest, FEET.east(5), 0);
                next = ticks + 30;
            }
            case 35, 45 -> {
                if (testedOff != phase) {
                    if (phase == 35) {
                        check(explorer.getTicksFrozen() > 0, "Disabled Mantle caught cold");
                        enabled(MANTLE, true);
                        explorer.setTicksFrozen(explorer.getTicksRequiredToFreeze() - 2);
                    } else {
                        check(attacker.getTarget() == explorer && world.getEntitiesOfClass(ArmorStand.class,
                                explorer.getBoundingBox().inflate(2)).isEmpty(), "Disabled mirror lure");
                        enabled(MIRROR, true);
                    }
                    testedOff = phase;
                    return false;
                }
                twilight(server, ticks);
            }
            default -> twilight(server, ticks);
        }
        phase++;
        return false;
    }

    private void twilight(MinecraftServer server, int ticks) throws Exception {
        var world = server.overworld();
        switch (phase) {
            case 34 -> {
                for (var perk : List.of(WAKE, MANTLE, MIRROR)) locked(explorer, FOREST, perk);
                defeat("twilightforest:naga", "nightowl/naga");
                defeat("twilightforest:alpha_yeti", "nightowl/alpha_yeti");
                defeat("twilightforest:lich", "nightowl/lich");
                for (var perk : List.of(WAKE, MANTLE, MIRROR)) {
                    locked(companion, FOREST, perk);
                    purchase(explorer, FOREST, perk, 1);
                }
                place(explorer, world, FEET, 0);
                explorer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                enabled(MANTLE, false);
                explorer.setTicksFrozen(explorer.getTicksRequiredToFreeze() - 2);
            }
            case 35 -> {
                check(explorer.getTicksFrozen() == 0, "Mantle did not catch cold");
                use(WAKE);
            }
            case 36 -> {
                check(explorer.getZ() > FEET.getZ() + 6 && explorer.getX() < FEET.getX() - 1, "No curved dash: " + explorer.position());
                place(explorer, world, FEET, 0);
                attacker = husk(world, FEET.south(3));
                purchase(explorer, FOREST, MANTLE, 2);
            }
            case 37 -> use(MANTLE);
            case 38 -> {
                check(attacker.getTicksFrozen() > 0, "Ridge missed monster");
                purchase(explorer, FOREST, MANTLE, 3);
            }
            case 39 -> {
                attacker.setNoAi(false);
                use(MANTLE);
            }
            case 40 -> {
                check(attacker.getZ() >= FEET.getZ() + 7 && attacker.getHealth() < attacker.getMaxHealth() - 5,
                        "No shatter: " + attacker.position() + " health " + attacker.getHealth());
                attacker.discard();
                purchase(explorer, FOREST, WAKE, 2);
                next = ticks + 125;
            }
            case 41 -> {
                use(WAKE);
                explorer.setYRot(40);
            }
            case 42 -> {
                check(explorer.getX() < FEET.getX() - 3, "Could not steer dash: " + explorer.position());
                purchase(explorer, FOREST, WAKE, 3);
                place(explorer, world, FEET, 0);
                explorer.setShiftKeyDown(true);
                next = ticks + 155;
            }
            case 43 -> use(WAKE);
            case 44 -> {
                attacker = husk(world, FEET.south(3).east(2));
                attacker.move(MoverType.SELF, new Vec3(-4, 0, 0));
                check(attacker.getX() > FEET.getX() + 1, "Pursuer crossed scales");
                enabled(WAKE, false);
                attacker.move(MoverType.SELF, new Vec3(-4, 0, 0));
                check(attacker.getX() < FEET.getX(), "Scales still active when off");
                explorer.setShiftKeyDown(false);
                place(explorer, world, FEET, 0);
                explorer.getFoodData().setFoodLevel(14);
                enabled(MIRROR, false);
                explorer.setHealth(6);
                attacker.setTarget(explorer);
            }
            case 45, 48, 51 -> {
                int rank = (phase - 45) / 3 + 1;
                var images = world.getEntitiesOfClass(ArmorStand.class, explorer.getBoundingBox().inflate(2));
                check(images.size() == (rank == 3 ? 3 : 1) && images.contains(attacker.getTarget()), "No mirror lure at rank " + rank);
                var health = attacker.getHealth();
                explorer.hurt(explorer.damageSources().mobAttack(attacker), 4);
                check(explorer.getHealth() == 6 && (attacker.getHealth() < health) == (rank == 3), "Mirror hit at rank " + rank);
                if (rank == 1) check(images.get(0).isRemoved(), "Rank I mirror reused");
            }
            case 46, 49, 52 -> {
                if (phase > 46) {
                    float before = explorer.getHealth();
                    explorer.heal(4);
                    float expected = explorer.getHealth();
                    explorer.setHealth(before);
                    use(MIRROR);
                    LogUtils.getLogger().info("PLAYTEST D08 Shatter: before {}, native heal(4) {}, after {}", before, expected, explorer.getHealth());
                    check(expected > before && Math.abs(explorer.getHealth() - expected) < .001F,
                            "Shatter did not match native healing for the intercepted hit");
                }
                if (phase == 52) {
                    attacker.discard();
                    LogUtils.getLogger().info("PLAYTEST D08 Twilight guardian proofs, curved dash, steering, scale collision and off, cold capture, ridge, throw and mirrors I-III passed");
                    return;
                }
                explorer.setHealth(20);
                purchase(explorer, FOREST, MIRROR, phase == 46 ? 2 : 3);
                next = ticks + 601;
            }
            case 47, 50 -> {
                explorer.setHealth(6);
                attacker.setTarget(explorer);
            }
            case 53 -> {
                enabled(WAKE, true);
                var forest = companion.serverLevel();
                prepare(forest);
                var rule = net.minecraftforge.fml.ModList.get().isLoaded("pdgamerules") ? "pdgamerule" : "gamerule";
                command(server, "execute in twilightforest:twilight_forest run " + rule + " tfEnforcedProgression true");
                command(server, "execute in twilightforest:twilight_forest run fillbiome 76 176 76 95 187 95 twilightforest:highlands");
                place(explorer, forest, FEET, 0);
            }
            case 54 -> {
                var forest = explorer.serverLevel();
                var highlands = forest.getBiome(FEET);
                check(highlands.is(ResourceLocation.parse("twilightforest:highlands")), "Missing highlands");
                check((boolean) Class.forName("twilightforest.util.LandmarkUtil")
                        .getMethod("isProgressionEnforced", net.minecraft.world.level.Level.class).invoke(null, forest), "Twilight rule not enabled");
                check(!(boolean) Class.forName("twilightforest.init.custom.Restrictions")
                        .getMethod("isBiomeSafeFor", net.minecraft.world.level.biome.Biome.class, net.minecraft.world.entity.Entity.class)
                        .invoke(null, highlands.value(), explorer), "Highlands unlocked before test");
                var before = explorer.position();
                use(WAKE);
                check(explorer.position().equals(before), "Dash bypassed Twilight progression: " + before + " to " + explorer.position());
                command(server, "execute in twilightforest:twilight_forest run fillbiome 76 176 76 95 187 95 twilightforest:forest");
            }
            case 55 -> {
                use(WAKE);
                check(explorer.getZ() > FEET.getZ() + 1, "Rejected dash spent cooldown");
                LogUtils.getLogger().info("PLAYTEST D08 enforced Twilight highlands blocked the dash without spending cooldown, forest accepted it");
            }
        }
    }

    static Mob husk(ServerLevel world, BlockPos pos) {
        var mob = EntityType.HUSK.create(world);
        mob.setNoAi(true);
        mob.moveTo(Vec3.atBottomCenterOf(pos));
        check(world.addFreshEntity(mob), "Husk spawn");
        return mob;
    }

    private void defeat(String type, String key) throws ReflectiveOperationException {
        defeat(explorer, type, key);
    }

    static void defeat(ServerPlayer player, String type, String key) throws ReflectiveOperationException {
        var world = player.serverLevel();
        var mob = (Mob) ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse(type)).create(world);
        mob.moveTo(Vec3.atBottomCenterOf(FEET.south(2)));
        check(world.addFreshEntity(mob), "Spawn " + type);
        if (type.equals("twilightforest:lich")) mob.getClass().getMethod("setShieldStrength", int.class).invoke(mob, 0);
        if (type.equals("aether:valkyrie_queen")) mob.getClass().getMethod("setReady", boolean.class).invoke(mob, true);
        if (type.startsWith("aether:")) mob.setHealth(1);
        if (mob instanceof EnderDragon dragon) dragon.getPhaseManager().setPhase(EnderDragonPhase.SITTING_SCANNING);
        mob.hurt(player.damageSources().playerAttack(player), 10000);
        check(!mob.isAlive(), "Failed to defeat " + type + " at " + mob.getHealth() + " HP");
        proof(player, key);
    }

    private static float[] blowingSand(ServerPlayer player) throws ReflectiveOperationException {
        var weather = Class.forName("art.arcane.auram.weather.OverworldWeather");
        return (float[]) weather.getMethod("blowingSand", ServerLevel.class, BlockPos.class)
                .invoke(null, player.serverLevel(), BlockPos.containing(player.getEyePosition()));
    }

    private boolean mars(MinecraftServer server, int ticks) throws Exception {
        var id = ResourceLocation.parse("ad_astra:mars");
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        switch (marsPhase) {
            case 0 -> {
                check(!owner.personal && owner.wake == null && guest.wake == null, "Disabled Atum visibility");
                enabled(SIGHT, true);
                check(profile(explorer).unlearn(SIGHT, 0, LearnOptions.paying()).succeeded(), "Unlearn Sandsight");
                prepare(level);
                for (var player : List.of(explorer, companion)) {
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 4));
                    place(player, level, player == explorer ? FEET : FEET.east(3), 0);
                }
                command(server, "execute as DuneScout at @s run weather speed 10 30");
                command(server, "execute as DuneScout at @s run weather affect pressure 100 12 90");
                for (int gust = 0; gust < 3; gust++) {
                    command(server, "execute as DuneScout at @s run weather affect wind 100 0 12 90");
                }
                windDeadline = ticks + 400;
            }
            case 1 -> {
                check(explorer.serverLevel() == level && companion.serverLevel() == level, "Players left Mars");
                var sample = blowingSand(explorer);
                var other = blowingSand(companion);
                if (sample == null || other == null || sample[0] <= .035 || other[0] <= .035 || sample[1] <= .1) {
                    check(ticks < windDeadline, "No blowing sand on Mars: " + java.util.Arrays.toString(sample)
                            + " and " + java.util.Arrays.toString(other));
                    return false;
                }
                LogUtils.getLogger().info("PLAYTEST D02 stock Mars dust: leader {}, guest {}", sample[0], other[0]);
                check(!owner.personal && !guest.personal && owner.wake == null && guest.wake == null, "Stock Mars relief");
                var upwind = Direction.getNearest(sample[1], 0, sample[2]).getOpposite();
                explorer.setYRot(upwind.toYRot());
                wall = FEET.relative(upwind, 4);
                level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
                purchase(explorer, ARID, SIGHT, 1);
            }
            case 2 -> {
                check(id.equals(owner.dimension) && owner.personal && owner.dust && !owner.nativeStorm && wall.above().equals(owner.cover)
                        && owner.lee == null && !guest.personal && guest.wake == null, "Mars I private cover: " + owner.cover);
                purchase(explorer, ARID, SIGHT, 2);
            }
            case 3 -> {
                check(owner.downwind != null && wall.above().relative(owner.downwind).equals(owner.lee)
                        && guest.lee == null, "Mars II private lee");
                purchase(explorer, ARID, SIGHT, 3);
            }
            case 4 -> use(SIGHT);
            case 5 -> {
                check(owner.wake != null && guest.wake == null, "Mars III missing wake or missing consent");
                var downwind = owner.end.subtract(owner.wake).normalize();
                place(companion, level, BlockPos.containing(explorer.position().add(downwind.scale(3))), 0);
                check(command(companion, "sandsight follow DuneScout") == 1, "Mars crew consent");
            }
            case 6 -> {
                check(id.equals(guest.dimension) && guest.dust && !guest.nativeStorm && !guest.personal && guest.cover == null
                        && guest.wake != null && guest.wake.equals(owner.wake), "Mars III guest visibility");
                enabled(SIGHT, false);
            }
            case 7 -> {
                check(!owner.personal && !guest.personal && owner.wake == null && guest.wake == null
                                && blowingSand(explorer)[0] > .035 && blowingSand(companion)[0] > .035,
                        "Disabled Mars windbreak or storm stopped");
                var atum = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("atum:atum")));
                place(explorer, atum, FEET, 0);
                place(companion, atum, FEET.east(11), 0);
                for (var player : List.of(explorer, companion)) player.removeEffect(MobEffects.DAMAGE_RESISTANCE);
                LogUtils.getLogger().info("PLAYTEST D02 Atmos Mars dust: stock, private cover I, lee II, consenting wake III, off for both passed");
                return true;
            }
        }
        marsPhase++;
        return false;
    }

    static void command(MinecraftServer server, String text) throws Exception {
        check(server.getCommands().getDispatcher().execute(text, server.createCommandSourceStack()) > 0, text);
    }

    static int command(ServerPlayer actor, String text) throws Exception {
        return actor.server.getCommands().getDispatcher().execute(text, actor.createCommandSourceStack());
    }

    static void prepare(ServerLevel world) {
        prepare(world, FEET);
    }

    static void prepare(ServerLevel world, BlockPos feet) {
        for (var pos : BlockPos.betweenClosed(feet.offset(-8, -6, -4), feet.offset(8, 3, 12))) {
            world.setBlock(pos, (pos.getY() < feet.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
        }
        world.setBlock(feet.below(4), Blocks.LAVA.defaultBlockState(), 2);
        world.setBlock(feet.east(3).below(5), Blocks.AIR.defaultBlockState(), 2);
        world.setBlock(feet.east(3).below(6), Blocks.AIR.defaultBlockState(), 2);
    }

    static void structure(ServerLevel level, BlockPos feet, String id) {
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ResourceLocation.parse(id));
        var chunk = level.getChunkAt(feet);
        var piece = new NetherFortressPieces.StartPiece(level.random, feet.getX(), feet.getZ());
        var bounds = piece.getBoundingBox();
        piece.move(feet.getX() - bounds.minX(), feet.getY() - bounds.minY(), feet.getZ() - bounds.minZ());
        chunk.setStartForStructure(structure, new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(List.of(piece))));
        chunk.addReferenceForStructure(structure, chunk.getPos().toLong());
        check(level.structureManager().getStructureAt(feet, structure).isValid(), "Location fixture: " + id);
    }

    private static boolean protectedFrom(ServerLevel world, BlockPos from, BlockPos behind) {
        var blast = new Explosion(world, EntityType.CREEPER.create(world), from.getX() + 0.5, from.getY(), from.getZ() + 0.5,
                3, List.of(behind, behind.west(10)));
        MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Detonate(world, blast, new ArrayList<>()));
        check(blast.getToBlow().contains(behind.west(10)), "Unrelated block protected");
        return !blast.getToBlow().contains(behind);
    }

    private void use(Id power) throws ReflectiveOperationException {
        expectAction(explorer, power.toString());
        press(explorer, power.toString());
    }

    static void proof(ServerPlayer player, String key) {
        check(DimensionProgress.completed(player, ResourceLocation.parse("auram:dimensions/" + key)), "No personal " + key);
    }

    private void enabled(Id power, boolean on) {
        enabled(explorer, power, on);
    }

    static void enabled(ServerPlayer actor, Id power, boolean on) {
        check(profile(actor).preferences().set(power, "enabled", on ? "ON" : "OFF"), "Toggle " + power);
    }

    static void disabledPress(ServerPlayer actor, Id power) throws ReflectiveOperationException {
        expectAction(actor, power.toString());
        enabled(actor, power, false);
        press(actor, power.toString());
        enabled(actor, power, true);
    }

    static void place(ServerPlayer actor, ServerLevel world, BlockPos pos, float pitch) {
        actor.teleportTo(world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, pitch);
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    @Override public String toString() {
        return "Dimensions phase=" + phase + " expedition=" + expedition.phase() + " skies=" + skies.phase() + " depths=" + depths.phase();
    }
}
