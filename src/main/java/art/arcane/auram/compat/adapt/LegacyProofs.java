package art.arcane.auram.compat.adapt;

import art.arcane.adapt.platform.value.Id;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public final class LegacyProofs {
    private final UUID owner;
    private final CompoundTag persisted;
    private final Predicate<ResourceLocation> completed;
    private final Map<Id, Boolean> answers = new LinkedHashMap<>();
    private final Map<Id, BooleanSupplier> missing = new LinkedHashMap<>();

    public static final class Unavailable extends IllegalStateException {
        public Unavailable(String source) {
            super(source);
        }
    }

    public LegacyProofs(UUID owner, CompoundTag persisted, Predicate<ResourceLocation> completed) {
        this.owner = owner;
        this.persisted = persisted;
        this.completed = completed;
    }

    public Map<Id, Boolean> answers() {
        return Map.copyOf(answers);
    }

    CompoundTag finishCapture() {
        var unresolved = new CompoundTag();
        missing.forEach((id, proof) -> {
            try {
                answers.put(id, proof.getAsBoolean());
            } catch (RuntimeException | LinkageError failure) {
                unresolved.putBoolean(id.toString(), true);
                if (!(failure instanceof Unavailable)) {
                    LogUtils.getLogger().warn("Legacy proof {} unavailable for {}: {}", id, owner, failure.toString());
                }
            }
        });
        missing.clear();
        return unresolved;
    }

    public boolean completed(String advancement) {
        return completed.test(ResourceLocation.parse(advancement));
    }

    public boolean flag(String key) {
        return persisted.getBoolean(key);
    }

    public Line line(String skill) {
        return line(skill, "auram." + skill);
    }

    public Line line(String skill, String history) {
        return new Line(skill, persisted.getCompound(history));
    }

    public final class Line {
        private final String skill;
        private final CompoundTag history;

        private Line(String skill, CompoundTag history) {
            this.skill = skill;
            this.history = history;
        }

        public boolean has(String key) {
            return history.getBoolean(key);
        }

        public void flag(String slot, String key) {
            check(slot, () -> has(key));
        }

        public void dimension(String slot, String proof) {
            check(slot, () -> history.contains(skill) && completed("auram:dimensions/" + skill + "/" + proof));
        }

        public void check(String slot, BooleanSupplier proof) {
            Id id = Id.of("auram", skill + "/" + slot);
            if (answers.containsKey(id) || missing.containsKey(id)) throw new IllegalArgumentException("Duplicate legacy proof: " + id);
            try {
                answers.put(id, proof.getAsBoolean());
            } catch (RuntimeException | LinkageError unavailable) {
                missing.put(id, proof);
            }
        }
    }
}
