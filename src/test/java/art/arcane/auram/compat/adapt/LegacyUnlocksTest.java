package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.dimensions.DimensionLegacyProofs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.UUID;

import static org.junit.Assert.*;

public class LegacyUnlocksTest {
    private static final Id VILLAGE = Id.parse("auram:earthling/trail_rations");
    private static final Id OASIS = Id.parse("auram:arid/caravan_rations");
    private final UUID owner = UUID.randomUUID();

    @Test
    public void journalAndPersonalAdvancementMustBothPrecedeLogin() {
        var data = new CompoundTag();
        var visits = new CompoundTag();
        visits.putInt("earthling", 0);
        data.put("AuramDimensionJournal", visits);
        var proofs = new LegacyProofs(owner, data, id -> id.getPath().endsWith("/village") || id.getPath().endsWith("/oasis"));
        DimensionLegacyProofs.capture(proofs);
        assertEquals(24, proofs.answers().size());
        assertEquals(Boolean.TRUE, proofs.answers().get(VILLAGE));
        assertEquals(Boolean.FALSE, proofs.answers().get(OASIS));
        assertEquals(1, proofs.answers().values().stream().filter(Boolean::booleanValue).count());
    }

    @Test
    public void delayedProfileAndRepeatedLoginsImportTheOriginalAnswersOnly() throws IOException {
        var data = new CompoundTag();
        var old = PlayerData.fromJson("{\"masteries\":[]}");
        LegacyUnlocks.captureOnce(owner, data, () -> {
            var proofs = new LegacyProofs(owner, data, id -> false);
            proofs.line("earthling").check("trail_rations", () -> true);
            proofs.line("arid").check("caravan_rations", () -> false);
            return proofs;
        });
        assertFalse(LegacyUnlocks.apply(owner, data, null));
        assertFalse(LegacyUnlocks.apply(owner, data, profile(old, owner, false)));
        assertFalse(LegacyUnlocks.apply(owner, data, profile(old, UUID.randomUUID(), true)));
        assertFalse(old.hasLegacyUnlock(VILLAGE.toString()));
        var restored = reload(data);
        LegacyUnlocks.captureOnce(owner, restored, () -> { throw new AssertionError("read post-login progress"); });
        assertTrue(LegacyUnlocks.apply(owner, restored, profile(old, owner, true)));
        var again = PlayerData.fromJson(old.toJson(true));
        assertFalse(again.importLegacyUnlock(OASIS.toString(), true));
        assertFalse(again.importLegacyUnlock(VILLAGE.toString(), false));
        var ready = profile(again, owner, true);
        assertTrue(LegacyUnlocks.apply(owner, reload(restored), ready));
        assertTrue(LegacyUnlocks.eligible(ready, VILLAGE, false));
        assertFalse(LegacyUnlocks.eligible(ready, OASIS, false));
        assertTrue(LegacyUnlocks.eligible(ready, OASIS, true));
        assertFalse(LegacyUnlocks.eligible(profile(again, owner, false), VILLAGE, false));
        var fresh = new PlayerData();
        assertTrue(LegacyUnlocks.apply(owner, restored, profile(fresh, owner, true)));
        assertFalse(fresh.hasLegacyUnlock(VILLAGE.toString()));
        var other = PlayerData.fromJson("{\"masteries\":[]}");
        var stranger = UUID.randomUUID();
        LegacyUnlocks.apply(stranger, restored, profile(other, stranger, true));
        assertFalse(other.hasLegacyUnlock(VILLAGE.toString()));
    }

    @Test
    public void retryStopsBeforeGameplayAndOnlyOwnerBackupFillsMissingAnswers() throws IOException {
        var data = new CompoundTag();
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var late = new java.util.concurrent.atomic.AtomicBoolean();
        LegacyUnlocks.captureOnce(owner, data, () -> {
            var proofs = new LegacyProofs(owner, data, id -> false);
            proofs.line("arid").check("caravan_rations", () -> {
                if (attempts.incrementAndGet() == 1) throw new IllegalStateException();
                return false;
            });
            proofs.line("earthling").check("trail_rations", () -> {
                if (!late.get()) throw new LegacyProofs.Unavailable("research");
                return true;
            });
            return proofs;
        });
        assertEquals(2, attempts.get());
        late.set(true);
        var persisted = reload(data);
        LegacyUnlocks.captureOnce(owner, persisted, () -> { throw new AssertionError(); });
        var profile = profile(PlayerData.fromJson("{\"masteries\":[]}"), owner, true);
        var backup = new CompoundTag();
        var answers = new CompoundTag();
        answers.putBoolean(VILLAGE.toString(), true);
        answers.putBoolean(OASIS.toString(), true);
        answers.putBoolean("auram:archival/splinter_tray", true);
        backup.put("answers", answers);
        backup.putUUID("owner", UUID.randomUUID());
        persisted.put(LegacyUnlocks.RECOVERY, backup);
        assertTrue(LegacyUnlocks.apply(owner, persisted, profile));
        assertFalse(profile.hasLegacyUnlock(VILLAGE));
        backup.putUUID("owner", owner);
        answers.putByte(VILLAGE.toString(), (byte) 2);
        assertTrue(LegacyUnlocks.apply(owner, persisted, profile));
        assertFalse(profile.hasLegacyUnlock(VILLAGE));
        answers.putBoolean(VILLAGE.toString(), true);
        persisted.put(LegacyUnlocks.RECOVERY, backup);
        assertTrue(LegacyUnlocks.apply(owner, persisted, profile));
        assertTrue(profile.hasLegacyUnlock(VILLAGE));
        assertFalse(profile.hasLegacyUnlock(OASIS));
        assertFalse(profile.hasLegacyUnlock(Id.parse("auram:archival/splinter_tray")));
        assertFalse(persisted.contains(LegacyUnlocks.RECOVERY));
        var restored = profile(PlayerData.fromJson("{\"masteries\":[]}"), owner, true);
        assertTrue(LegacyUnlocks.apply(owner, reload(persisted), restored));
        assertTrue(restored.hasLegacyUnlock(VILLAGE));
        assertFalse(restored.hasLegacyUnlock(OASIS));
    }

    @Test
    public void unavailableEvidenceIsNotAFalseAnswerOrAnEntitlement() {
        var data = new CompoundTag();
        var proofs = new LegacyProofs(owner, data, id -> { throw new IllegalStateException("missing advancement"); });
        proofs.line("arid").check("caravan_rations", () -> proofs.completed("auram:dimensions/arid/oasis"));
        proofs.line("earthling").flag("trail_rations", "village");
        assertFalse(proofs.answers().containsKey(OASIS));
        assertEquals(Boolean.FALSE, proofs.answers().get(VILLAGE));
        assertThrows(IllegalArgumentException.class, () -> proofs.line("earthling").flag("trail_rations", "other"));
    }

    private static CompoundTag reload(CompoundTag data) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(data, bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static PlayerProfile profile(PlayerData data, UUID id, boolean ready) {
        return (PlayerProfile) Proxy.newProxyInstance(PlayerProfile.class.getClassLoader(), new Class<?>[]{PlayerProfile.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "isReady" -> ready;
                    case "uuid" -> id;
                    case "importLegacyUnlock" -> data.importLegacyUnlock(arguments[0].toString(), (boolean) arguments[1]);
                    case "hasLegacyUnlock" -> data.hasLegacyUnlock(arguments[0].toString());
                    default -> throw new AssertionError(method);
                });
    }
}
