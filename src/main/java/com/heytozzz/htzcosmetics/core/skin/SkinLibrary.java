package com.heytozzz.htzcosmetics.core.skin;

import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The player's saved skins: the PNG files of one folder. A skin's name is its file's, so skins can also be added,
 * renamed or deleted outside the game. {@code skins.json} beside them remembers the arms and the texture's name of the
 * skins that were put on. Only used from one thread at a time.
 */
public final class SkinLibrary {
    public static final int MAX_SKINS = 60;
    public static final int MAX_NAME = 32;
    private static final String INDEX = "skins.json";
    private static final int MAX_INDEX_BYTES = 64 * 1024;

    /**
     * @param slim null = as the pixels look
     * @param hash its texture on textures.minecraft.net, once put on
     * @param date the file's date then: with another one the file was changed, and that texture is no longer its own
     */
    private record Notes(Boolean slim, String hash, long date) {
        static final Notes NONE = new Notes(null, null, 0);
    }

    /** @param modified the file's date, to notice changes made outside the game */
    public record Entry(String name, Boolean slim, String hash, long modified) {
    }

    private final Path folder;

    public SkinLibrary(Path folder) {
        this.folder = folder;
    }

    public Path folder() {
        return folder;
    }

    /** The saved skins, newest first. */
    public List<Entry> list() throws IOException {
        List<Entry> out = new ArrayList<>();
        if (!Files.isDirectory(folder)) return out;
        Map<String, Notes> notes = notes();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!name.toLowerCase(Locale.ROOT).endsWith(".png") || !Files.isRegularFile(file)
                    || Files.size(file) > SkinImage.MAX_FILE_BYTES) continue;
                name = name.substring(0, name.length() - 4);
                if (!Files.exists(file(name))) continue; // ".PNG" where that is another file
                Notes n = notes.getOrDefault(name, Notes.NONE);
                long date = date(name);
                out.add(new Entry(name, n.slim(), n.date() == date ? n.hash() : null, date));
            }
        }
        out.sort(Comparator.comparingLong(Entry::modified).reversed().thenComparing(Entry::name));
        return out.size() > MAX_SKINS ? List.copyOf(out.subList(0, MAX_SKINS)) : out;
    }

    private Path file(String name) {
        return folder.resolve(name + ".png");
    }

    public byte[] read(String name) throws IOException {
        try (InputStream in = Files.newInputStream(file(name))) {
            return in.readNBytes(SkinImage.MAX_FILE_BYTES + 1);
        }
    }

    /**
     * Saves a skin; if there is one with that name, the new one gets a number.
     *
     * @return the name it got, or null if the folder is full
     */
    public String add(String wanted, byte[] png, Boolean slim, String hash) throws IOException {
        if (list().size() >= MAX_SKINS) return null;
        Files.createDirectories(folder);
        String name = free(cleanName(wanted));
        Path tmp = folder.resolve(INDEX + ".new");
        Files.write(tmp, png);
        Files.move(tmp, file(name));
        note(name, new Notes(slim, hash, date(name)));
        return name;
    }

    /** @return the new name, or null if {@code wanted} has nothing usable */
    public String rename(String name, String wanted) throws IOException {
        String clean = cleanName(wanted);
        if (clean == null) return null;
        if (clean.equals(name)) return name;
        String to = clean.equalsIgnoreCase(name) ? clean : free(clean);
        Notes n = notes().getOrDefault(name, Notes.NONE);
        Files.move(file(name), file(to));
        note(name, null);
        note(to, n);
        return to;
    }

    public void delete(String name) throws IOException {
        Files.deleteIfExists(file(name));
        note(name, null);
    }

    /** Remembers the arms ({@code null} = as the pixels look) and the texture's name of a skin. */
    public void remember(String name, Boolean slim, String hash) throws IOException {
        note(name, new Notes(slim, hash, date(name)));
    }

    private long date(String name) throws IOException {
        return Files.getLastModifiedTime(file(name)).toMillis();
    }

    private String free(String wanted) {
        String base = wanted == null ? "Skin" : wanted;
        String name = base;
        for (int i = 2; Files.exists(file(name)); i++) name = base + " " + i;
        return name;
    }

    /** A name every system takes as a file: no signs with a meaning, no names Windows keeps for itself. */
    public static String cleanName(String raw) {
        if (raw == null) return null;
        StringBuilder sb = new StringBuilder();
        raw.codePoints().forEach(c -> {
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '-' || c == '_' || c == '(' || c == ')') sb.appendCodePoint(c);
        });
        String name = sb.toString().trim().replaceAll(" {2,}", " ");
        if (name.codePointCount(0, name.length()) > MAX_NAME) {
            name = name.substring(0, name.offsetByCodePoints(0, MAX_NAME)).trim();
        }
        if (name.matches("(?i)con|prn|aux|nul|com\\d|lpt\\d")) name = "_" + name;
        return name.isEmpty() ? null : name;
    }

    private Map<String, Notes> notes() {
        Map<String, Notes> out = new LinkedHashMap<>();
        try (InputStream in = Files.newInputStream(folder.resolve(INDEX))) {
            Object root = StrictJsonParser.parse(in.readNBytes(MAX_INDEX_BYTES + 1), MAX_INDEX_BYTES);
            for (Map.Entry<String, Object> e : Json.asObject(root, "skins").entrySet()) {
                if (!(e.getValue() instanceof Map<?, ?> v)) continue;
                String hash = v.get("texture") instanceof String h && SkinTextures.HASH.matcher(h).matches() ? h : null;
                out.put(e.getKey(), new Notes(v.get("slim") instanceof Boolean b ? b : null, hash,
                    v.get("date") instanceof Double d ? d.longValue() : 0));
            }
        } catch (IOException | ValidationException e) {
            // none yet, or broken: the skins themselves are what matters
        }
        return out;
    }

    /** Changes what is remembered about one skin (null = nothing), and forgets skins that are gone. */
    private void note(String name, Notes value) throws IOException {
        Map<String, Notes> all = notes();
        if (value == null) all.remove(name);
        else all.put(name, value);
        StringBuilder sb = new StringBuilder("{");
        int n = 0;
        for (Map.Entry<String, Notes> e : all.entrySet()) {
            Notes v = e.getValue();
            // Names from other programs may hold anything; those with signs that JSON escapes are not remembered.
            if (v.slim() == null && v.hash() == null || !e.getKey().equals(cleanName(e.getKey())) || !Files.exists(file(e.getKey()))) continue;
            sb.append(n++ == 0 ? "\n  \"" : ",\n  \"").append(e.getKey()).append("\": {");
            if (v.slim() != null) sb.append("\"slim\": ").append(v.slim());
            if (v.hash() != null) sb.append(v.slim() != null ? ", " : "").append("\"texture\": \"").append(v.hash()).append("\", \"date\": ").append(v.date());
            sb.append('}');
        }
        Path tmp = folder.resolve(INDEX + ".tmp");
        Files.write(tmp, sb.append("\n}\n").toString().getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, folder.resolve(INDEX), StandardCopyOption.REPLACE_EXISTING);
    }
}
