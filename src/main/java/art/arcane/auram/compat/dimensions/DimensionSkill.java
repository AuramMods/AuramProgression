package art.arcane.auram.compat.dimensions;

import art.arcane.adapt.platform.value.Id;
import art.arcane.auram.compat.adapt.AuramSkills;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

import java.util.HashMap;
import java.util.Map;

enum DimensionSkill {
    EARTHLING("minecraft:overworld", "earthling", "Earthling", "Make a home on the surface and learn to thrive underground.", "minecraft:grass_block", 0x79BA55),
    HELLSCAPE("minecraft:the_nether", "hellscape", "Hellscape", "Learn to withstand heat, hostile strongholds and close-quarters ambushes.", "minecraft:magma_cream", 0xEF6540),
    HEAVENLY("aether:the_aether", "heavenly", "Heavenly", "Explore floating islands and learn how to survive far above the ground.", "minecraft:feather", 0xD2DC88),
    UMBRAL("midnight:the_midnight", "umbral", "Umbral", "Read the gloom and survive the creatures that hunt within it.", "minecraft:crying_obsidian", 0x8054C4),
    ALIEN("minecraft:the_end", "alien", "Alien", "Cross the void, outmaneuver its inhabitants and master its strange terrain.", "minecraft:chorus_fruit", 0xCD8BE1),
    ARID("atum:atum", "arid", "Arid", "Find shelter and supplies in the sands, and endure the trials beneath them.", "minecraft:chiseled_sandstone", 0xE7AF5D),
    SOUL("deeperdarker:otherside", "soul", "Soul", "Move carefully through the Otherside and learn to withstand its sculk and darkness.", "minecraft:echo_shard", 0x4CC3B7),
    NIGHTOWL("twilightforest:twilight_forest", "nightowl", "Nightowl", "Follow the forest's paths through dusk and learn from its strongest guardians.", "minecraft:amethyst_shard", 0x8DCB77);

    private static final Map<ResourceLocation, DimensionSkill> BY_LEVEL = new HashMap<>();
    private static final Map<Id, DimensionSkill> BY_SKILL = new HashMap<>();
    private static final Map<String, DimensionSkill> BY_CHAPTER = new HashMap<>();

    static {
        for (DimensionSkill realm : values()) {
            BY_LEVEL.put(realm.level, realm);
            BY_SKILL.put(realm.adaptId, realm);
            BY_CHAPTER.put("dimension_" + realm.skill.getPath(), realm);
        }
    }

    final ResourceLocation level;
    final ResourceLocation skill;
    final Id adaptId;
    final ResourceLocation icon;
    final String name;
    private final String description;
    private final int color;

    DimensionSkill(String level, String path, String name, String description, String icon, int color) {
        this.level = new ResourceLocation(level);
        skill = ResourceLocation.fromNamespaceAndPath("auram", path);
        adaptId = Id.parse(skill.toString());
        this.name = name;
        this.description = description;
        this.icon = new ResourceLocation(icon);
        this.color = color;
    }

    boolean available() {
        String namespace = level.getNamespace();
        return "minecraft".equals(namespace) || ModList.get().isLoaded(namespace);
    }

    void declare() {
        AuramSkills.registerDiscoveryOnly(skill.getPath(), name, description, icon, color);
    }

    static DimensionSkill at(ResourceLocation level) {
        return BY_LEVEL.get(level);
    }

    static DimensionSkill forSkill(Id skill) {
        return BY_SKILL.get(skill);
    }

    static DimensionSkill forChapter(String filename) {
        return BY_CHAPTER.get(filename);
    }
}
