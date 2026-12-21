package art.arcane.auram.compat.dimensions;

import art.arcane.auramprogression.AuramProgression;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.ref.WeakReference;
import java.util.List;

@Mod.EventBusSubscriber(modid = AuramProgression.MOD_ID, value = Dist.CLIENT)
public final class DimensionPlatformClient {
    private static boolean pressed;
    private static WeakReference<Level> scene = new WeakReference<>(null);
    private static int[] outlines = new int[0];
    private static long expires;
    private static DimensionEcho.Frame echo;
    private static WeakReference<Level> room = new WeakReference<>(null);
    private static long fade;
    private static WeakReference<Level> current = new WeakReference<>(null);
    private static List<DimensionPlatforms.Tile> surfaces = List.of();

    private DimensionPlatformClient() {}

    static void echo(DimensionEcho.Frame frame) {
        var level = Minecraft.getInstance().level;
        if (level == null || !frame.dimension().equals(level.dimension().location())) return;
        room = new WeakReference<>(level);
        echo = frame;
        fade = level.getGameTime() + 7;
    }

    @SubscribeEvent
    public static void renderEcho(RenderGuiEvent.Post event) {
        var client = Minecraft.getInstance();
        var player = client.player;
        if (echo == null || player == null || room.get() != player.level() || player.level().getGameTime() >= fade
                || !player.isAlive() || player.isSpectator() || client.options.hideGui || client.screen != null) return;
        var gui = event.getGuiGraphics();
        int left = gui.guiWidth() / 2 - 23;
        int top = gui.guiHeight() / 2 - 72;
        gui.fill(left - 2, top - 2, left + 48, top + 48, 0xaa06191f);
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        var right = forward.cross(new Vec3(0, 1, 0));
        for (int ray = 0; ray < DimensionEcho.RAYS; ray++) {
            var direction = DimensionEcho.direction(ray);
            for (int step = 1; step <= echo.ranges()[ray] / 2; step++) {
                int east = left + 23 + (int) Math.round(direction.dot(right) * step);
                int down = top + 23 - (int) Math.round(direction.dot(forward) * step);
                gui.fill(east, down, east + 1, down + 1, 0xff55bab7);
            }
        }
        for (var point : echo.movement()) {
            var delta = point.subtract(echo.origin()).scale(2);
            int east = left + 23 + (int) Math.round(delta.dot(right));
            int down = top + 23 - (int) Math.round(delta.dot(forward));
            int radius = 1 + player.tickCount / 3 % 3;
            gui.renderOutline(east - radius, down - radius, radius * 2 + 1, radius * 2 + 1, 0xfff9de97);
        }
        gui.fill(left + 22, top + 22, left + 25, top + 25, 0xffffffff);
    }

    static void outlines(ResourceLocation dimension, int[] ids) {
        var level = Minecraft.getInstance().level;
        if (level == null || !dimension.equals(level.dimension().location())) return;
        scene = new WeakReference<>(level);
        outlines = ids;
        expires = level.getGameTime() + 7;
    }

    public static boolean silhouette(Entity target) {
        if (outlines.length == 0 || scene.get() != target.level() || target.level().getGameTime() >= expires) return false;
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || player != client.getCameraEntity() || !player.isAlive() || player.isSpectator()) return false;
        for (int id : outlines) {
            if (id == target.getId()) return target.isAlive() && !target.isInvisibleTo(player)
                    && player.distanceToSqr(target) <= 144 && player.hasLineOfSight(target);
        }
        return false;
    }

    @SubscribeEvent
    public static void input(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        var player = client.player;
        boolean jump = player != null && client.screen == null && client.options.keyJump.isDown();
        if (jump && !pressed && !player.onGround() && player.getDeltaMovement().y < 0 && !player.isPassenger()) {
            DimensionPlatforms.jump(player.connection.getConnection());
        }
        pressed = jump;
    }

    static void receive(ResourceLocation dimension, List<DimensionPlatforms.Tile> tiles) {
        var level = Minecraft.getInstance().level;
        if (level == null || !dimension.equals(level.dimension().location())) return;
        current = new WeakReference<>(level);
        surfaces = tiles;
    }

    static List<DimensionPlatforms.Tile> tiles(Level level) {
        return current.get() == level ? surfaces : List.of();
    }
}
