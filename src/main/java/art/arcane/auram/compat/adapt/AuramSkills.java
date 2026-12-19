package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.event.KnowledgeEvent;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.PlayerSection;
import art.arcane.adapt.api.policy.AdaptPolicies;
import art.arcane.adapt.api.policy.SkillAccess;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Declares opt-in Adapt skill lines and manages access for individual players. */
public final class AuramSkills {
    private static final Map<String, Definition> LINES = new ConcurrentHashMap<>();
    private static volatile PlayerSection<Assignments> section;
    private static boolean declarationsClosed;

    private AuramSkills() {}

    public enum Change {
        CHANGED,
        UNCHANGED,
        UNKNOWN_SKILL,
        PLAYER_NOT_READY
    }

    /** Declares an Auram skill before Adapt starts and returns the ID used by quest files. */
    public static synchronized ResourceLocation register(String path, String name, String description,
                                                        ResourceLocation itemIcon, int rgb) {
        return register(path, name, description, itemIcon, rgb, false);
    }

    /** Declares a line that requires explicit assignment even when XP is awarded. */
    public static synchronized ResourceLocation registerDiscoveryOnly(String path, String name, String description,
                                                                     ResourceLocation itemIcon, int rgb) {
        return register(path, name, description, itemIcon, rgb, true);
    }

    private static ResourceLocation register(String path, String name, String description,
                                             ResourceLocation itemIcon, int rgb, boolean discoveryOnly) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("auram", path);
        ContentIds.requireSingleSegment(Id.parse(id.toString()), "Auram skill");
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) throw new IllegalArgumentException("Give " + id + " a display name");
        if (rgb < 0 || rgb > 0xffffff) throw new IllegalArgumentException("Expected a 24-bit RGB color");
        var definition = new Definition(id, name, Objects.requireNonNull(description, "description"),
                Objects.requireNonNull(itemIcon, "itemIcon"), rgb, discoveryOnly);
        Definition current = LINES.get(id.toString());
        if (definition.equals(current)) return id;
        if (current != null) throw new IllegalArgumentException("Conflicting declaration for " + id);
        if (declarationsClosed) throw new IllegalStateException("Declare " + id + " before Adapt starts");
        LINES.put(id.toString(), definition);
        return id;
    }

    /** Reveals a managed skill at its current level. Call on the server thread. */
    public static Change assign(ServerPlayer player, ResourceLocation skill) {
        return change(player, skill, true);
    }

    /** Withdraws access while preserving progress. Call on the server thread. */
    public static Change unassign(ServerPlayer player, ResourceLocation skill) {
        return change(player, skill, false);
    }

    /** Checks a loaded player's assignment. Call on the server thread. */
    public static boolean isAssigned(ServerPlayer player, ResourceLocation skill) {
        return isManaged(skill.toString()) && assigned(AuramAdapt.profile(player), skill.toString());
    }

    private static Change change(ServerPlayer player, ResourceLocation skill, boolean assign) {
        if (!player.server.isSameThread()) throw new IllegalStateException("Change skill access on the server thread");
        String key = skill.toString();
        if (!isManaged(key)) return Change.UNKNOWN_SKILL;
        return changeAssignment(AuramAdapt.profile(player), key, assign);
    }

    private static Change changeAssignment(PlayerProfile profile, String key, boolean assign) {
        var active = section;
        if (profile == null || active == null) return Change.PLAYER_NOT_READY;

        Set<String> skills = profile.section(active).skills;
        boolean changed = assign ? skills.add(key) : skills.remove(key);
        if (!changed) return Change.UNCHANGED;
        profile.requestSave();
        return Change.CHANGED;
    }

    static synchronized void registerContent(ContentRegistrar registrar) {
        declarationsClosed = true;
        section = registrar.playerSection("skill_assignments", Assignments.class, Assignments::new);
        if (LINES.isEmpty()) return;

        var messages = MessageBundle.builder();
        for (Definition definition : LINES.values()) {
            Id id = Id.parse(definition.id().toString());
            // Adapt prefixes add-on message keys with the registrar's namespace.
            String text = "skill." + id.path();
            messages.message(text + ".name", definition.name());
            messages.message(text + ".description", definition.description());
            registrar.skill(id, () -> new ManagedSkill(id, definition));
        }
        registrar.messages(messages.build());
        registrar.listener(new ProgressGuard());
    }

    /** Adapt asks this which players have a managed line, and lets play unlock lines that aren't discovery-only. */
    static void installAccess() {
        AdaptPolicies.skillAccess(new SkillAccess() {
            @Override
            public boolean canUse(PlayerRef player, Id skill) {
                return permits(player, skill);
            }

            @Override
            public boolean canEarn(PlayerRef player, Id skill) {
                Definition definition = skill == null ? null : LINES.get(skill.toString());
                return definition != null && !definition.discoveryOnly();
            }

            @Override
            public boolean credits(PlayerRef player, Id skill) {
                return unlockForXp(player, skill);
            }

            @Override
            public boolean alwaysListed(Id skill) {
                return isManaged(skill.toString());
            }
        });
    }

    /** The same public-facing metadata used to register the Adapt line. */
    public static Optional<String> displayName(String id) {
        return Optional.ofNullable(LINES.get(id)).map(Definition::name);
    }

    /** The item used as the Adapt line's icon. */
    public static Optional<ResourceLocation> itemIcon(String id) {
        return Optional.ofNullable(LINES.get(id)).map(Definition::icon);
    }

    public static boolean isManaged(String id) {
        return id != null && id.startsWith("auram:") && LINES.containsKey(id);
    }

    /** Checks only the assignment rule so callers can also apply existing Adapt rules. */
    public static boolean permits(PlayerProfile profile, Id skill) {
        if (!"auram".equals(skill.namespace())) return true;
        String id = skill.toString();
        return !isManaged(id) || assigned(profile, id);
    }

    public static boolean permits(PlayerRef player, Id skill) {
        if (skill == null || !"auram".equals(skill.namespace())) return true;
        String id = skill.toString();
        return !isManaged(id) || assigned(AuramAdapt.profile(player), id);
    }

    private static boolean assigned(PlayerProfile profile, String id) {
        var active = section;
        return profile != null && active != null && profile.section(active).skills.contains(id);
    }

    /** Assigns the line at the point Adapt is about to credit eligible XP. */
    static boolean unlockForXp(PlayerRef player, Id skill) {
        if (player == null || skill == null) return true;
        String key = skill.toString();
        Definition definition = LINES.get(key);
        if (definition == null) return true;
        PlayerProfile profile = AuramAdapt.profile(player);
        if (definition.discoveryOnly()) return assigned(profile, key);
        return changeAssignment(profile, key, true) != Change.PLAYER_NOT_READY;
    }

    private record Definition(ResourceLocation id, String name, String description, ResourceLocation icon, int rgb,
                              boolean discoveryOnly) {}

    private static final class ManagedSkill extends SimpleSkill<SkillConfig> {
        private ManagedSkill(Id id, Definition definition) {
            super(id);
            registerConfiguration(SkillConfig.class);
            setColor(Rgb.of(definition.rgb()));
            setIcon(Id.parse(definition.icon().toString()));
            // Managed lines take no part in mutations, so Adapt generates no kit for them.
            omitMutationKit();
        }
    }

    private static final class Assignments {
        private final Set<String> skills = new HashSet<>();
    }

    public static final class ProgressGuard {
        private ProgressGuard() {}

        @Handle
        public void on(KnowledgeEvent event) {
            if (event.amount() > 0 && !permits(event.player(), event.skill())) event.setCancelled(true);
        }
    }
}
