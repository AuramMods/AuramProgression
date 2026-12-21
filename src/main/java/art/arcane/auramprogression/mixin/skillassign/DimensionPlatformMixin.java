package art.arcane.auramprogression.mixin.skillassign;

import art.arcane.auram.compat.dimensions.DimensionPlatforms;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(Entity.class)
abstract class DimensionPlatformMixin {
    @ModifyVariable(method = "collideBoundingBox", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static List<VoxelShape> auram$footing(List<VoxelShape> original, Entity entity, Vec3 movement,
                                                AABB bounds, Level level, List<VoxelShape> collisions) {
        return DimensionPlatforms.collisions(entity, level, bounds, movement, original);
    }
}
