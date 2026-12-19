package art.arcane.auramprogression.mixin.adapt;

import art.arcane.adapt.api.insight.InsightBond;
import art.arcane.adapt.client.insight.InsightFocus;
import art.arcane.adapt.client.insight.InsightHud;
import art.arcane.adapt.client.insight.InsightSettings;
import art.arcane.adapt.client.insight.InsightState;
import art.arcane.adapt.client.protocol.ServerFrame.InsightMarks.Mark;
import art.arcane.adapt.client.protocol.ServerFrame.InsightTarget;
import art.arcane.adapt.client.protocol.ServerFrame.InsightTarget.Stat;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.auram.client.adapt.InsightEntityBars;
import art.arcane.auram.client.adapt.InsightVisibility;
import art.arcane.auram.compat.adapt.InsightFocusNetwork;
import art.arcane.auram.compat.adapt.InsightRanks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = InsightHud.class, remap = false)
abstract class InsightHudMixin {
    @Shadow @Final private InsightSettings settings;
    @Shadow @Final private InsightFocus focus;
    @Shadow @Final private InsightState state;
    @Shadow private void drawMark(UiDraw draw, UiCamera camera, Mark mark, float partialTick, double scale) {
        throw new AssertionError();
    }

    @Unique private final InsightEntityBars auram$bars = new InsightEntityBars();
    @Unique private final InsightState auram$localReadout = new InsightState(net.minecraft.Util::getMillis);
    @Unique private LivingEntity auram$displayed;
    @Unique private boolean auram$focused;

    @ModifyExpressionValue(method = "draw", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/insight/InsightSettings;enabled()Z"))
    private boolean auram$canRender(boolean enabled) {
        var minecraft = Minecraft.getInstance();
        boolean render = auram$bars.update(minecraft) && enabled && !minecraft.options.hideGui
                && InsightVisibility.rank() >= InsightRanks.HEALTH;
        if (!render) {
            auram$bars.sendFocus(auram$connection(minecraft), null);
            auram$localReadout.clear();
            auram$displayed = null;
        }
        return render;
    }

    @ModifyExpressionValue(method = "draw", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/insight/InsightState;active()Z"))
    private boolean auram$useLocalFocus(boolean active) {
        return true;
    }

    @ModifyExpressionValue(method = "draw", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/insight/InsightSettings;showMarks()Z"))
    private boolean auram$skipServerMarks(boolean configured) {
        return false;
    }

    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/insight/InsightHud;drawTarget(Lart/arcane/adapt/client/ui/UiDraw;"
                    + "Lart/arcane/adapt/client/ui/UiCamera;Lart/arcane/adapt/client/protocol/ServerFrame$InsightTarget;FD)V"))
    private void auram$drawEntityBars(InsightHud hud, UiDraw draw, UiCamera camera, InsightTarget serverView,
                                      float partialTick, double scale, Operation<Void> drawTarget) {
        var kinds = InsightVisibility.targets();
        int rank = InsightVisibility.rank();
        Connection connection = auram$connection(Minecraft.getInstance());
        double range = InsightFocusNetwork.range(connection, 6D + 18D * Math.min(rank, 5) / 5D);
        var selected = auram$bars.select(camera, partialTick, draw.width(), draw.height(), kinds, range, auram$displayed);
        auram$bars.sendFocus(connection, selected);
        auram$focused = selected != null;

        var displayed = selected;
        if (displayed == null && focus.eased() > 0D && auram$bars.tracks(auram$displayed)
                && auram$bars.visible(auram$displayed, camera, partialTick, draw.width(), draw.height(), kinds)) {
            displayed = auram$displayed;
        }

        if (settings.showMarks()) {
            Vec3 eye = new Vec3(camera.x(), camera.y(), camera.z());
            double markRange = InsightEntityBars.MARK_RANGE;
            for (var entity : auram$bars.nearby(camera, markRange)) {
                if (entity == displayed || entity.distanceToSqr(eye) > markRange * markRange
                        || !auram$bars.visible(entity, camera, partialTick, draw.width(), draw.height(), kinds)) continue;
                double maxHealth = entity.getMaxHealth();
                double health = maxHealth > 0D ? entity.getHealth() / maxHealth : 0D;
                drawMark(draw, camera, new Mark(entity.getId(), InsightEntityBars.kind(entity), health), partialTick, scale);
            }
        }

        if (displayed == null) {
            auram$localReadout.clear();
            auram$displayed = null;
            return;
        }
        if (displayed != auram$displayed) auram$localReadout.clear();
        auram$displayed = displayed;
        InsightTarget view = auram$readout(displayed, serverView, rank);
        auram$localReadout.target(view);
        drawTarget.call(hud, draw, camera, view, partialTick, scale);
    }

    @Unique
    private static Connection auram$connection(Minecraft minecraft) {
        var listener = minecraft.getConnection();
        return listener == null ? null : listener.getConnection();
    }

    @Unique
    private InsightTarget auram$readout(LivingEntity entity, InsightTarget serverView, int rank) {
        // Match the server's supplemental data by entity. Health and the first view are available immediately.
        boolean matching = serverView != null && serverView.entityId() == entity.getId();
        boolean full = InsightVisibility.fullDetails();
        boolean details = full && rank >= InsightRanks.DETAILS;
        List<Stat> stats = List.of();
        if (details) {
            if (matching) stats = serverView.stats();
            else {
                var tracked = new ArrayList<Stat>(3);
                auram$addSyncedStat(tracked, entity, Attributes.MOVEMENT_SPEED, "minecraft:movement_speed");
                auram$addSyncedStat(tracked, entity, Attributes.ARMOR_TOUGHNESS, "minecraft:armor_toughness");
                auram$addSyncedStat(tracked, entity, Attributes.KNOCKBACK_RESISTANCE, "minecraft:knockback_resistance");
                stats = tracked;
            }
        }
        return new InsightTarget(entity.getId(), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),
                entity.getDisplayName().getString(), InsightEntityBars.kind(entity), entity.getHealth(),
                entity.getMaxHealth(), matching ? state.absorption() : entity.getAbsorptionAmount(),
                full && rank >= InsightRanks.ARMOR ? entity.getArmorValue() : 0D,
                details && matching ? serverView.bond() : InsightBond.NONE,
                details && matching ? serverView.ownerName() : "",
                details && matching ? serverView.tags() : List.of(), stats,
                details && matching ? serverView.effects() : List.of());
    }

    @Unique
    private static void auram$addSyncedStat(List<Stat> stats, LivingEntity entity, Attribute attribute, String id) {
        if (!attribute.isClientSyncable()) return;
        var value = entity.getAttribute(attribute);
        if (value != null && value.getValue() > 0D) stats.add(new Stat(id, value.getValue()));
    }

    @ModifyArg(method = "drawTarget", at = @At(value = "INVOKE",
            target = "Lart/arcane/adapt/client/insight/InsightFocus;advance(IZJ)D"), index = 1)
    private boolean auram$usePickedTarget(boolean focused) {
        return auram$focused;
    }

    @ModifyExpressionValue(method = "drawTarget", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lart/arcane/adapt/client/insight/InsightHud;state:Lart/arcane/adapt/client/insight/InsightState;"),
            slice = @Slice(to = @At(value = "INVOKE",
                    target = "Lart/arcane/adapt/client/insight/InsightHud;bar(Lart/arcane/adapt/client/ui/UiDraw;IIIIDDDID)V")),
            require = 5)
    private InsightState auram$drawLocalVitals(InsightState original) {
        return auram$localReadout;
    }

    @ModifyConstant(method = {"drawMark", "drawTarget"}, constant = @Constant(doubleValue = 0.25D), require = 2)
    private double auram$raiseBars(double clearance) {
        return InsightEntityBars.HEAD_CLEARANCE;
    }

    @ModifyConstant(method = "drawMark", constant = @Constant(doubleValue = 14D))
    private double auram$centerWiderMarks(double width) {
        return InsightEntityBars.WIDTH;
    }

    @ModifyConstant(method = "drawMark", constant = @Constant(intValue = 14))
    private int auram$widenMarks(int width) {
        return InsightEntityBars.WIDTH;
    }

    @ModifyConstant(method = "drawTarget", constant = @Constant(doubleValue = 28D), require = 2)
    private double auram$widenCollapsedTarget(double width) {
        return InsightEntityBars.WIDTH;
    }
}
