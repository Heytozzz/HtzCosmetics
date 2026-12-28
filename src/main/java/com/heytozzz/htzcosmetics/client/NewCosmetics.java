package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.core.config.SeenCosmetics;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which cosmetics were published since the player last looked at the wardrobe. The first time there is nothing to
 * compare with, so everything there is counts as seen. Client thread only.
 */
public final class NewCosmetics {
    private static Set<String> seen;

    private NewCosmetics() {
    }

    public static boolean isNew(String id) {
        return seen().size() > 0 && !seen.contains(id);
    }

    /** The player has had these in front of them: they are not new any more. */
    public static void markSeen(Collection<String> ids) {
        if (ids.isEmpty() || !seen().addAll(ids)) return;
        save();
    }

    private static Set<String> seen() {
        if (seen != null) return seen;
        List<CosmeticDefinition> available = CosmeticLibrary.get().available();
        if (available.isEmpty()) return Set.of(); // still loading
        seen = SeenCosmetics.load(file());
        if (seen == null || seen.isEmpty()) {
            seen = new LinkedHashSet<>();
            for (CosmeticDefinition def : available) seen.add(def.id());
            save();
        }
        return seen;
    }

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(HtzCosmetics.MOD_ID + "-seen.txt");
    }

    private static void save() {
        List<String> snapshot = List.copyOf(seen);
        Path file = file();
        ClientState.NETWORK.execute(() -> {
            try {
                SeenCosmetics.save(file, snapshot);
            } catch (Exception e) {
                HtzCosmetics.LOGGER.warn("Could not save the list of seen cosmetics: {}", e.toString());
            }
        });
    }
}
