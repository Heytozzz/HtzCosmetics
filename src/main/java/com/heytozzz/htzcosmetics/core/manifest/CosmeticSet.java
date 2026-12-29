package com.heytozzz.htzcosmetics.core.manifest;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cosmetics made to be worn together. The mod brings its own list ({@code assets/htzcosmetics/sets.json}); the signed
 * manifest may add sets or change those ({@code "sets"}, same format), so new ones need no mod update. Builds that do
 * not know sets ignore that part of the manifest.
 *
 * <pre>{@code
 * [ { "id": "angelic", "name": { "en_us": "Angelic", "es_es": "Angelical" }, "pieces": ["angel_halo", "angel_wings"] } ]
 * }</pre>
 *
 * @param pieces cosmetic ids, best first: of several for the same category only one is worn. An empty list removes a
 *               set of the mod's own list.
 */
public record CosmeticSet(String id, Map<String, String> names, List<String> pieces) {
    public static final int MAX_SETS = 100;
    public static final int MAX_PIECES = 24;

    /** Name in the given Minecraft language code, falling back to English. */
    public String displayName(String languageCode) {
        String name = names.get(languageCode);
        return name != null ? name : names.get("en_us");
    }

    /** Reads a whole file with a list of sets. */
    public static List<CosmeticSet> parseFile(byte[] json) throws ValidationException {
        return parse(Json.asArray(StrictJsonParser.parse(json, Limits.MAX_MANIFEST_BYTES), "sets"));
    }

    /** Reads a list of sets; a bad or repeated one is skipped. */
    public static List<CosmeticSet> parse(List<Object> entries) {
        Map<String, CosmeticSet> out = new LinkedHashMap<>();
        for (Object entry : entries) {
            if (out.size() == MAX_SETS) break;
            try {
                CosmeticSet set = parseOne(entry);
                out.putIfAbsent(set.id(), set);
            } catch (ValidationException e) {
                // skipped
            }
        }
        return List.copyOf(out.values());
    }

    /** Reads one set; any problem rejects it. */
    public static CosmeticSet parseOne(Object entry) throws ValidationException {
        Map<String, Object> obj = Json.asObject(entry, "set");
        String id = Json.string(obj, "id", 32);
        if (!ManifestParser.isId(id)) throw new ValidationException("bad set id");
        Map<String, String> names = ManifestParser.parseNames(Json.object(obj, "name"));
        Set<String> pieces = new LinkedHashSet<>();
        for (Object piece : Json.array(obj, "pieces", MAX_PIECES)) {
            String text = Json.asString(piece, "piece", 32);
            if (!ManifestParser.isId(text)) throw new ValidationException("bad cosmetic id in a set");
            pieces.add(text);
        }
        return new CosmeticSet(id, names, List.copyOf(pieces));
    }

    /** {@code own} with the changes of {@code published}: same id replaces, new ones go last, empty ones go away. */
    public static List<CosmeticSet> merge(List<CosmeticSet> own, List<CosmeticSet> published) {
        Map<String, CosmeticSet> out = new LinkedHashMap<>();
        for (CosmeticSet set : own) out.put(set.id(), set);
        for (CosmeticSet set : published) out.put(set.id(), set);
        out.values().removeIf(set -> set.pieces().isEmpty());
        return List.copyOf(out.values());
    }
}
