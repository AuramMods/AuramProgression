package art.arcane.auram.compat.dimensions;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class SandsightWeather {
    private static final Method BLOWING_SAND = atmos();
    private static final NativeStorm ATUM = atum();
    private static boolean warned;

    private record NativeStorm(Object handler, Field strength) {}

    private SandsightWeather() {}

    static Sandsight.Storm at(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        if (!level.hasChunkAt(eye) || !level.getWorldBorder().isWithinBounds(eye)) return null;
        var dimension = level.dimension().location();
        boolean nativeStorm = false;
        float[] sample = null;
        try {
            nativeStorm = ATUM != null && dimension.equals(DimensionSkill.ARID.level) && player.getBlockY() >= 56
                    && ATUM.strength.getFloat(ATUM.handler) > 0;
            if (BLOWING_SAND != null) sample = (float[]) BLOWING_SAND.invoke(null, level, eye);
        } catch (ReflectiveOperationException failure) {
            if (!warned) LogUtils.getLogger().warn("Sandsight could not read blowing sand", failure);
            warned = true;
        }
        int top = dimension.toString().equals("ad_astra:mars") ? 384 : 216;
        boolean exposed = sample != null && player.getEyeY() > 48 && player.getEyeY() < top && level.canSeeSky(eye);
        return Sandsight.storm(sample, nativeStorm, exposed);
    }

    private static Method atmos() {
        if (!ModList.get().isLoaded("auramatmos")) return null;
        try {
            return Class.forName("art.arcane.auram.weather.OverworldWeather")
                    .getMethod("blowingSand", ServerLevel.class, BlockPos.class);
        } catch (ReflectiveOperationException failure) {
            LogUtils.getLogger().warn("Sandsight needs AuramAtmos blowingSand for wind and local dust", failure);
            return null;
        }
    }

    private static NativeStorm atum() {
        try {
            var type = Class.forName("com.teammetallurgy.atum.world.SandstormHandler");
            return new NativeStorm(type.getField("INSTANCE").get(null), type.getField("stormStrength"));
        } catch (ReflectiveOperationException failure) {
            LogUtils.getLogger().warn("Sandsight cannot read native Atum storms", failure);
            return null;
        }
    }
}
