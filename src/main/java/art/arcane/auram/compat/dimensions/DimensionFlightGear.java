package art.arcane.auram.compat.dimensions;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.function.Predicate;
import java.util.function.Supplier;

final class DimensionFlightGear {
    private static final String ARMOR = "me.desht.pneumaticcraft.common.pneumatic_armor.";

    private DimensionFlightGear() {}

    static boolean cape(ServerPlayer player) {
        if (!ModList.get().isLoaded("curios")) return false;
        try {
            var api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            var inventory = (LazyOptional<?>) api.getMethod("getCuriosInventory", LivingEntity.class).invoke(null, player);
            var handler = inventory.resolve().orElse(null);
            if (handler == null) return false;
            Predicate<ItemStack> cape = stack -> {
                var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                return id != null && id.getNamespace().equals("aether") && (id.getPath().endsWith("_cape") || id.getPath().equals("invisibility_cloak"));
            };
            return (boolean) Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler")
                    .getMethod("isEquipped", Predicate.class).invoke(handler, cape);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
    }

    static boolean jet(ServerPlayer player) {
        var feet = EquipmentSlot.FEET;
        var id = ForgeRegistries.ITEMS.getKey(player.getItemBySlot(feet).getItem());
        if (id == null || !id.toString().equals("pneumaticcraft:pneumatic_boots")) return false;
        try {
            var trackers = Class.forName(ARMOR + "JetBootsStateTracker");
            var tracker = trackers.getMethod("getServerTracker").invoke(null);
            var state = trackers.getMethod("getJetBootsState", Player.class).invoke(tracker, player);
            if (state == null || !(boolean) state.getClass().getMethod("isEnabled").invoke(state)
                    || !(boolean) state.getClass().getMethod("isActive").invoke(state)) return false;
            var armor = Class.forName(ARMOR + "CommonArmorHandler");
            var handler = armor.getMethod("getHandlerForPlayer", Player.class).invoke(null, player);
            var upgrade = (Supplier<?>) Class.forName("me.desht.pneumaticcraft.common.upgrades.ModUpgrades").getField("JET_BOOTS").get(null);
            return handler != null && (boolean) armor.getMethod("isArmorReady", EquipmentSlot.class).invoke(handler, feet)
                    && (boolean) armor.getMethod("hasMinPressure", EquipmentSlot.class).invoke(handler, feet)
                    && (int) armor.getMethod("getUpgradeCount", EquipmentSlot.class, Class.forName("me.desht.pneumaticcraft.api.upgrade.PNCUpgrade"))
                    .invoke(handler, feet, upgrade.get()) > 0;
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return false;
        }
    }
}
