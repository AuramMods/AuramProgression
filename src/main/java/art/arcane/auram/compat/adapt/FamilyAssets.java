package art.arcane.auram.compat.adapt;

import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.api.asset.JarResources;
import art.arcane.auramprogression.api.Family;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FamilyAssets implements AssetBundle {
    private static final String ROOT = "adapt-assets/auram/";
    private final Map<AssetEntry, Class<?>> sources = new HashMap<>();
    private final List<AssetEntry> entries;

    FamilyAssets(List<Family> families) {
        for (Family family : families) {
            String path = "textures/gui/adaptation/" + family.id().substring("auram:".length());
            for (String file : JarResources.list(family.owner(), ROOT + path)) {
                AssetEntry entry = AssetBundle.classify(namespace(), path + "/" + file);
                sources.put(entry, family.owner());
            }
        }
        entries = sources.keySet().stream().sorted(Comparator.comparing(AssetEntry::path)).toList();
    }

    @Override public String namespace() { return "auram"; }
    @Override public List<AssetEntry> entries() { return entries; }

    @Override
    public byte[] read(AssetEntry entry) {
        Class<?> owner = sources.get(entry);
        if (owner == null) throw new IllegalArgumentException(entry.path());
        return JarResources.read(owner, ROOT + entry.path());
    }
}
