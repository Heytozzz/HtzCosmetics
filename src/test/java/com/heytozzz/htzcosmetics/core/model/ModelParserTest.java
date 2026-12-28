package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelParserTest {
    private static final String CUBE = "{\"origin\":[-4,-16,-4],\"size\":[8,8,8],\"uv\":[0,0],\"inflate\":0.5}";

    private static String model(String bones) {
        return "{\"format\":1,\"texture\":{\"width\":64,\"height\":64},\"bones\":[" + bones + "]}";
    }

    private static CosmeticModel parse(String json) throws ValidationException {
        return ModelParser.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void parsesValidModel() throws Exception {
        CosmeticModel m = parse(model(
            "{\"name\":\"hat\",\"parent\":null,\"pivot\":[0,-8,0],\"cubes\":[" + CUBE + "]},"
                + "{\"name\":\"brim\",\"parent\":\"hat\",\"rotation\":[0,45,0],"
                + "\"cubes\":[{\"origin\":[-6,-9,-6],\"size\":[12,1,12],\"uv\":[0,16],\"mirror\":true}]}"));
        assertEquals(2, m.bones().size());
        assertEquals(2, m.cubeCount());
        assertEquals(0, m.bones().get(1).parentIndex());
        assertEquals(45.0, m.bones().get(1).rotation()[1]);
        assertEquals(0.5, m.bones().get(0).cubes().get(0).inflate());
    }

    @Test
    void ignoresUnknownKeysLikeFutureAnimations() throws Exception {
        String json = "{\"format\":1,\"particles\":{\"idle\":{}},\"texture\":{\"width\":64,\"height\":64},"
            + "\"bones\":[{\"name\":\"a\",\"cubes\":[" + CUBE + "]}]}";
        assertEquals(1, parse(json).cubeCount());
    }

    @Test
    void rejectsTooManyCubes() {
        String cubes = String.join(",", java.util.Collections.nCopies(300,
            "{\"origin\":[0,0,0],\"size\":[1,1,1],\"uv\":[0,0]}"));
        assertThrows(ValidationException.class, () -> parse(model("{\"name\":\"a\",\"cubes\":[" + cubes + "]}")));
    }

    @Test
    void rejectsTooManyCubesSpreadAcrossBones() {
        StringBuilder bones = new StringBuilder();
        String cubes = String.join(",", java.util.Collections.nCopies(200,
            "{\"origin\":[0,0,0],\"size\":[1,1,1],\"uv\":[0,0]}"));
        for (int i = 0; i < 2; i++) {
            if (i > 0) bones.append(',');
            bones.append("{\"name\":\"b").append(i).append("\",\"cubes\":[").append(cubes).append("]}");
        }
        assertThrows(ValidationException.class, () -> parse(model(bones.toString())));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[1e6,0,0],\"size\":[1,1,1],\"uv\":[0,0]}]}",      // far away
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[1e400,0,0],\"size\":[1,1,1],\"uv\":[0,0]}]}",    // infinity
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[0,0,0],\"size\":[-1,1,1],\"uv\":[0,0]}]}",       // negative size
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[30,0,0],\"size\":[8,1,1],\"uv\":[0,0]}]}",       // exceeds volume
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[0,0,0],\"size\":[1,1,1],\"uv\":[0.5,0]}]}",      // fractional uv
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[0,0,0],\"size\":[30,30,30],\"uv\":[0,0]}]}",     // uv outside texture
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[0,0,0],\"size\":[1,1,1],\"uv\":[0,0],\"inflate\":100}]}",
        "{\"name\":\"a\",\"cubes\":[{\"origin\":[0,0],\"size\":[1,1,1],\"uv\":[0,0]}]}",          // wrong vector size
        "{\"name\":\"a\",\"cubes\":[{\"origin\":\"0,0,0\",\"size\":[1,1,1],\"uv\":[0,0]}]}",      // wrong type
        "{\"name\":\"a\",\"rotation\":[0,99999,0],\"cubes\":[" + CUBE + "]}",                       // huge rotation
        "{\"name\":\"../x\",\"cubes\":[" + CUBE + "]}",                                             // bad bone name
        "{\"name\":\"a\",\"parent\":\"a\",\"cubes\":[" + CUBE + "]}",                               // self parent
        "{\"name\":\"a\",\"parent\":\"b\",\"cubes\":[" + CUBE + "]},{\"name\":\"b\",\"cubes\":[]}",  // forward ref
        "{\"name\":\"a\",\"cubes\":[" + CUBE + "]},{\"name\":\"a\",\"cubes\":[]}",                  // duplicate name
        "{\"name\":\"a\",\"cubes\":[]}"                                                              // no cubes at all
    })
    void rejectsMaliciousOrBrokenBones(String bones) {
        assertThrows(ValidationException.class, () -> parse(model(bones)));
    }

    @Test
    void rejectsWrongFormatAndTexture() {
        String valid = model("{\"name\":\"a\",\"cubes\":[" + CUBE + "]}");
        assertThrows(ValidationException.class, () -> parse(valid.replace("\"format\":1", "\"format\":4")));
        assertThrows(ValidationException.class,
            () -> parse(model("{\"name\":\"a\",\"cubes\":[" + CUBE + "]}").replace("\"width\":64", "\"width\":100000")));
        assertThrows(ValidationException.class, () -> parse(model("")));
    }

    @Test
    void rejectsNonJsonPayloads() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        byte[] classFile = {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, 65};
        byte[] zip = {'P', 'K', 3, 4, 0, 0};
        assertThrows(ValidationException.class, () -> ModelParser.parse(png));
        assertThrows(ValidationException.class, () -> ModelParser.parse(classFile));
        assertThrows(ValidationException.class, () -> ModelParser.parse(zip));
        assertThrows(ValidationException.class, () -> ModelParser.parse(new byte[200 * 1024]));
    }

    @Test
    void decimalSizesUseRoundedDownBoxUv() throws Exception {
        assertEquals(3, Cube.uvSpan(3.55));
        assertEquals(3, Cube.uvSpan(2.99999));
        assertEquals(0, Cube.uvSpan(0.5));
        // A 3.55 x 3.4 x 3.4 cube takes 2*(3+3) x (3+3) = 12 x 6 texture pixels: fits a 12 x 6 texture.
        String json = "{\"format\":1,\"texture\":{\"width\":12,\"height\":6},\"bones\":[{\"name\":\"b\","
            + "\"cubes\":[{\"origin\":[0,0,0],\"size\":[3.55,3.4,3.4],\"uv\":[0,0]}]}]}";
        Cube c = ModelParser.parse(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)).bones().get(0).cubes().get(0);
        assertArrayEquals(new int[]{3, 3, 3}, c.uvSize());
        assertFalse(c.wholeSize());
    }

    @Test
    void tintMaskRunsAreChecked() throws Exception {
        String base = "{\"format\":1,\"texture\":{\"width\":8,\"height\":8},\"bones\":[{\"name\":\"b\","
            + "\"cubes\":[{\"origin\":[0,0,0],\"size\":[1,1,1],\"uv\":[0,0]}]}],\"tintMask\":";
        TintMask m = ModelParser.parse((base + "{\"width\":8,\"height\":8,\"runs\":[0,2,10,1]}}")
            .getBytes(java.nio.charset.StandardCharsets.UTF_8)).tintMask();
        assertTrue(m.marked(1, 0));
        assertTrue(m.marked(2, 1));
        assertFalse(m.marked(2, 0));
        assertEquals(java.util.List.of(0, 2, 10, 1), m.runs());
        for (String bad : new String[]{"[0,2,1,1]", "[60,10]", "[0]", "[0,0]"}) {
            assertThrows(com.heytozzz.htzcosmetics.core.ValidationException.class, () -> ModelParser.parse(
                (base + "{\"width\":8,\"height\":8,\"runs\":" + bad + "}}").getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                bad);
        }
        // Hand-picked pixels take the colour whatever their colour; others stay.
        assertEquals(0xFF183880, com.heytozzz.htzcosmetics.core.manifest.Tint.apply(0xFF808080, 0x3070FF, true));
        assertEquals(0xFF808080, com.heytozzz.htzcosmetics.core.manifest.Tint.apply(0xFF808080, 0x3070FF, false));
        assertEquals(0xFF0D2049, com.heytozzz.htzcosmetics.core.manifest.Tint.apply(0xFF6E4628, 0x3070FF, true));
    }

    @Test
    void perFaceUvIsChecked() throws Exception {
        java.util.function.BiFunction<Integer, String, byte[]> model = (format, faces) -> ("{\"format\":" + format
            + ",\"texture\":{\"width\":16,\"height\":16},\"bones\":[{\"name\":\"b\",\"cubes\":[{\"origin\":[0,0,0],"
            + "\"size\":[2.5,2,2],\"faces\":" + faces + "}]}]}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Cube c = ModelParser.parse(model.apply(3, "{\"north\":[0,0,2.5,2],\"up\":[16,16,14,14,270]}"))
            .bones().get(0).cubes().get(0);
        assertTrue(c.perFace());
        assertArrayEquals(new double[]{16, 16, 14, 14, 270}, c.faces()[4], 1e-9);
        assertNull(c.faces()[1]);
        for (String bad : new String[]{"{}", "{\"front\":[0,0,1,1]}", "{\"north\":[0,0,17,1]}",
            "{\"north\":[0,0,1]}", "{\"north\":[0,0,1,1,45]}", "{\"north\":[-1,0,1,1]}"}) {
            assertThrows(com.heytozzz.htzcosmetics.core.ValidationException.class,
                () -> ModelParser.parse(model.apply(3, bad)), bad);
        }
        // Format 2 readers must not see per-face cubes as box UV ones.
        assertThrows(com.heytozzz.htzcosmetics.core.ValidationException.class,
            () -> ModelParser.parse(model.apply(2, "{\"north\":[0,0,1,1]}")));
    }
}
