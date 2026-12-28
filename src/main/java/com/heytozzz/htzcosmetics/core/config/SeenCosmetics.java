package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.Limits;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Ids of the cosmetics the player has already seen in the wardrobe, one per line in a small file of their own (the
 * options file has a size limit, and this list grows with the catalogue). Only used for the "New" tags.
 */
public final class SeenCosmetics {
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,64}");
    /** Room for every cosmetic a manifest may have, twice. */
    static final int MAX_IDS = Limits.MAX_COSMETICS * 2;
    private static final int MAX_FILE_BYTES = MAX_IDS * 65;

    private SeenCosmetics() {
    }

    /** @return the seen ids, or null if nothing was ever stored (or it cannot be read) */
    public static Set<String> load(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try (InputStream in = Files.newInputStream(file)) {
            byte[] data = in.readNBytes(MAX_FILE_BYTES + 1);
            if (data.length > MAX_FILE_BYTES) return null;
            Set<String> out = new LinkedHashSet<>();
            for (String line : new String(data, StandardCharsets.US_ASCII).split("\\R")) {
                if (out.size() < MAX_IDS && ID.matcher(line).matches()) out.add(line);
            }
            return out;
        } catch (IOException e) {
            return null;
        }
    }

    public static void save(Path file, Collection<String> ids) throws IOException {
        StringBuilder sb = new StringBuilder();
        int written = 0;
        for (String id : ids) {
            if (written == MAX_IDS) break;
            if (!ID.matcher(id).matches()) continue;
            sb.append(id).append('\n');
            written++;
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, sb.toString().getBytes(StandardCharsets.US_ASCII));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
