package art.arcane.auram.compat.adapt;

import art.arcane.auramprogression.api.OriginAccess;
import art.arcane.adapt.mod.platform.entity.ModPlayerRef;
import art.arcane.adapt.platform.entity.PlayerRef;

public final class ZeroAdapt {
    private ZeroAdapt() {}

    public static boolean suspended(PlayerRef player) {
        return player instanceof ModPlayerRef ref && ref.handle() != null && OriginAccess.contains(ref.handle().level());
    }
}
