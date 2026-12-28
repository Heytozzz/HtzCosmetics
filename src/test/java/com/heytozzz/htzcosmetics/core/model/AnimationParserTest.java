package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimationParserTest {
    private static final String CUBE = "{\"origin\":[-4,-16,-4],\"size\":[8,1,8],\"uv\":[0,0]}";

    private static CosmeticModel parse(String animations) throws ValidationException {
        String json = "{\"format\":1,\"texture\":{\"width\":64,\"height\":64},"
            + "\"bones\":[{\"name\":\"halo\",\"cubes\":[" + CUBE + "]}],\"animations\":[" + animations + "]}";
        return ModelParser.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String clip(String trigger, String channels) {
        return "{\"trigger\":\"" + trigger + "\",\"length\":4,\"bones\":{\"halo\":{" + channels + "}}}";
    }

    @Test
    void parsesAndSamplesKeyframes() throws Exception {
        CosmeticModel m = parse(clip("idle",
            "\"rotation\":{\"keyframes\":[[0,0,0,0],[4,0,360,0]]},"
                + "\"position\":{\"interpolation\":\"step\",\"keyframes\":[[0,0,0,0],[2,0,-1,0]]},"
                + "\"scale\":{\"interpolation\":\"smooth\",\"keyframes\":[[0,1,1,1],[2,2,2,2],[4,1,1,1]]}"));
        AnimationClip c = m.animations().get(0);
        assertEquals(AnimationClip.Trigger.IDLE, c.trigger());
        AnimationClip.BoneTrack t = c.tracks().get(0);
        float[] out = new float[3];
        t.rotation().sample(1, out);
        assertArrayEquals(new float[]{0, 90, 0}, out, 1e-4f);         // linear
        t.position().sample(1.99f, out);
        assertArrayEquals(new float[]{0, 0, 0}, out, 1e-4f);          // step holds the previous keyframe
        t.position().sample(3, out);
        assertArrayEquals(new float[]{0, -1, 0}, out, 1e-4f);         // after the last keyframe: hold
        t.scale().sample(2, out);
        assertArrayEquals(new float[]{2, 2, 2}, out, 1e-4f);          // smooth passes through keyframes
        t.scale().sample(1, out);
        assertEquals(1.5f + 0.125f, out[0], 0.2f);                    // smooth curve between them
    }

    @Test
    void modelsWithoutAnimationsStillWorkAndUnknownTriggersAreIgnored() throws Exception {
        String json = "{\"format\":1,\"texture\":{\"width\":64,\"height\":64},\"particles\":{},"
            + "\"bones\":[{\"name\":\"halo\",\"cubes\":[" + CUBE + "]}]}";
        assertEquals(0, ModelParser.parse(json.getBytes(StandardCharsets.UTF_8)).animations().size());
        assertEquals(0, parse(clip("dance", "\"rotation\":{\"keyframes\":[[0,0,0,0]]}")).animations().size());
        assertNull(parse(clip("walk", "\"unknownChannel\":{}")).animations().get(0).tracks().stream().findFirst().orElse(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // Expressions are not numbers: Molang/JS/anything is rejected.
        "\"rotation\":{\"keyframes\":[[0,\"math.sin(query.anim_time*90)\",0,0]]}",
        "\"rotation\":{\"keyframes\":[[0,\"10\",0,0]]}",
        "\"rotation\":{\"keyframes\":[[0,1e400,0,0]]}",                      // infinity
        "\"rotation\":{\"keyframes\":[[0,99999,0,0]]}",                      // out of range
        "\"position\":{\"keyframes\":[[0,0,500,0]]}",
        "\"scale\":{\"keyframes\":[[0,-1,1,1]]}",                            // negative scale
        "\"scale\":{\"keyframes\":[[0,100,1,1]]}",
        "\"rotation\":{\"keyframes\":[[2,0,0,0],[1,0,0,0]]}",                // times going backwards
        "\"rotation\":{\"keyframes\":[[1,0,0,0],[1,0,0,0]]}",                // duplicate time
        "\"rotation\":{\"keyframes\":[[5,0,0,0]]}",                          // after the clip length
        "\"rotation\":{\"keyframes\":[[-1,0,0,0]]}",
        "\"rotation\":{\"keyframes\":[[0,0,0]]}",                            // wrong size
        "\"rotation\":{\"keyframes\":[]}",
        "\"rotation\":{\"interpolation\":\"bezier\",\"keyframes\":[[0,0,0,0]]}",
        "\"rotation\":{\"keyframes\":\"[[0,0,0,0]]\"}"
    })
    void rejectsBadChannels(String channels) {
        assertThrows(ValidationException.class, () -> parse(clip("idle", channels)));
    }

    @Test
    void rejectsStructuralAbuse() {
        String ok = "\"rotation\":{\"keyframes\":[[0,0,0,0]]}";
        assertThrows(ValidationException.class, () -> parse(clip("idle", ok) + "," + clip("idle", ok)));      // duplicate trigger
        assertThrows(ValidationException.class,                                                               // unknown bone
            () -> parse("{\"trigger\":\"idle\",\"length\":1,\"bones\":{\"../evil\":{" + ok + "}}}"));
        assertThrows(ValidationException.class,
            () -> parse("{\"trigger\":\"idle\",\"length\":0,\"bones\":{}}"));                               // zero length
        assertThrows(ValidationException.class,
            () -> parse("{\"trigger\":\"idle\",\"length\":100000,\"bones\":{}}"));
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 65; i++) many.append(i == 0 ? "" : ",").append("[").append(i * 0.01).append(",0,0,0]");
        assertThrows(ValidationException.class,                                                               // > 64 keyframes
            () -> parse(clip("idle", "\"rotation\":{\"keyframes\":[" + many + "]}")));
        StringBuilder clips = new StringBuilder();
        for (int i = 0; i < 13; i++) clips.append(i == 0 ? "" : ",").append(clip("future" + i, ok));
        assertThrows(ValidationException.class, () -> parse(clips.toString()));                              // > 12 clips
    }

    @Test
    void everySituationHasATriggerAndFallsBackToIdle() throws Exception {
        String ok = "\"rotation\":{\"keyframes\":[[0,0,0,0]]}";
        StringBuilder clips = new StringBuilder();
        String[] names = {"idle", "walk", "sneak", "sprint", "jump", "glide", "swim", "fly", "ride"};
        for (int i = 0; i < names.length; i++) clips.append(i == 0 ? "" : ",").append(clip(names[i], ok));
        assertEquals(names.length, parse(clips.toString()).animations().size());
        assertEquals(AnimationClip.Trigger.WALK, AnimationClip.Trigger.SPRINT.fallback());
        for (AnimationClip.Trigger t : AnimationClip.Trigger.values()) {
            if (t == AnimationClip.Trigger.IDLE || t == AnimationClip.Trigger.EMOTE) assertNull(t.fallback());
            else if (t != AnimationClip.Trigger.SPRINT) assertEquals(AnimationClip.Trigger.IDLE, t.fallback());
        }
    }

    @Test
    void clipsMayMoveThePlayer() throws Exception {
        CosmeticModel m = parse("{\"trigger\":\"sneak\",\"length\":1,\"bones\":{},\"player\":{"
            + "\"right_arm\":{\"rotation\":{\"keyframes\":[[0,0,0,0],[1,-60,0,0]]}},"
            + "\"root\":{\"position\":{\"keyframes\":[[0,0,-4,0]]}},"
            + "\"tail\":{\"rotation\":{\"keyframes\":[[0,0,0,0]]}}}}"); // unknown part: ignored
        AnimationClip clip = m.animations().get(0);
        assertTrue(clip.tracks().isEmpty());
        assertEquals(2, clip.player().size());
        assertEquals(PlayerPart.RIGHT_ARM, clip.player().get(0).part());
        assertEquals(PlayerPart.ROOT, clip.player().get(1).part());
        float[] v = new float[3];
        clip.player().get(0).rotation().sample(1, v);
        assertEquals(-60, v[0], 1e-4);

        assertThrows(ValidationException.class, () -> parse("{\"trigger\":\"idle\",\"length\":1,\"player\":{"
            + "\"head\":{\"rotation\":{\"keyframes\":[[0,\"math.sin(1)\",0,0]]}}}}"), "no expressions");
        assertThrows(ValidationException.class, () -> parse("{\"trigger\":\"idle\",\"length\":1,\"player\":{"
            + "\"head\":{\"rotation\":{\"keyframes\":[[0,9999,0,0]]}}}}"), "rotation limit");
    }

    @Test
    void anEmoteModelMayHaveNothingToDraw() throws Exception {
        String emote = "{\"format\":1,\"texture\":{\"width\":16,\"height\":16},\"bones\":[],\"animations\":["
            + "{\"trigger\":\"emote\",\"length\":2,\"loop\":\"once\",\"bones\":{},\"player\":{"
            + "\"right_arm\":{\"rotation\":{\"keyframes\":[[0,0,0,0],[1,-150,0,0],[2,0,0,0]]}}}}]}";
        CosmeticModel m = ModelParser.parse(emote.getBytes(StandardCharsets.UTF_8));
        assertEquals(0, m.cubeCount());
        assertEquals(AnimationClip.Trigger.EMOTE, m.animations().get(0).trigger());

        String nothing = "{\"format\":1,\"texture\":{\"width\":16,\"height\":16},\"bones\":[],\"animations\":["
            + "{\"trigger\":\"emote\",\"length\":2,\"bones\":{}}]}";
        assertThrows(ValidationException.class, () -> ModelParser.parse(nothing.getBytes(StandardCharsets.UTF_8)),
            "a model that neither draws nor moves the player");
    }

    @Test
    void loopModesAreKept() throws Exception {
        String ok = "\"rotation\":{\"keyframes\":[[0,0,0,0]]}";
        AnimationClip loop = parse(clip("idle", ok)).animations().get(0);
        assertEquals(AnimationClip.Loop.LOOP, loop.loop());                         // default
        assertEquals(1, loop.sampleTime(5), 1e-4f);                                  // 5 s into a 4 s loop
        AnimationClip once = parse(clip("jump", ok).replace("\"length\":4", "\"length\":4,\"loop\":\"once\""))
            .animations().get(0);
        assertEquals(AnimationClip.Loop.ONCE, once.loop());
        assertEquals(3, once.sampleTime(3), 1e-4f);
        assertEquals(-1, once.sampleTime(5), 1e-4f);                                 // over: rest pose
        AnimationClip hold = parse(clip("glide", ok).replace("\"length\":4", "\"length\":4,\"loop\":\"hold\""))
            .animations().get(0);
        assertEquals(4, hold.sampleTime(50), 1e-4f);                                 // stays on the last frame
        assertThrows(ValidationException.class,
            () -> parse(clip("idle", ok).replace("\"length\":4", "\"length\":4,\"loop\":\"bounce\"")));
    }

    @Test
    void playerRigGivesPivotsAndCarriers() throws Exception {
        String clip = "{\"trigger\":\"emote\",\"length\":1,\"bones\":{},\"player\":{"
            + "\"body\":{\"rotation\":{\"keyframes\":[[0,30,0,0]]}}}}";
        String rig = "\"playerRig\":{\"body\":{\"pivot\":[0,12,0]},\"head\":{\"pivot\":[0,0,0],\"parent\":\"body\"},"
            + "\"root\":{\"pivot\":[0,24,0]},\"tail\":{\"pivot\":[0,0,0]}}";
        String json = "{\"format\":1,\"texture\":{\"width\":16,\"height\":16},\"bones\":[]," + rig
            + ",\"animations\":[" + clip + "]}";
        PlayerRig r = ModelParser.parse(json.getBytes(StandardCharsets.UTF_8)).animations().get(0).rig();
        assertEquals(12, r.pivots()[PlayerPart.BODY.ordinal()][1], 1e-6);
        assertEquals(PlayerPart.BODY.ordinal(), r.parents()[PlayerPart.HEAD.ordinal()]);
        assertEquals(-1, r.parents()[PlayerPart.BODY.ordinal()]);

        String loop = json.replace("\"body\":{\"pivot\":[0,12,0]}", "\"body\":{\"pivot\":[0,12,0],\"parent\":\"head\"}");
        assertThrows(ValidationException.class, () -> ModelParser.parse(loop.getBytes(StandardCharsets.UTF_8)));
    }

    private static java.util.List<AnimationClip> emote(String... triggers) throws Exception {
        StringBuilder clips = new StringBuilder();
        for (String t : triggers) {
            clips.append(clips.isEmpty() ? "" : ",").append("{\"trigger\":\"").append(t).append("\",\"length\":1,\"bones\":{},")
                .append("\"player\":{\"body\":{\"rotation\":{\"keyframes\":[[0,30,0,0]]}}}}");
        }
        String json = "{\"format\":1,\"texture\":{\"width\":16,\"height\":16},\"bones\":[],\"animations\":[" + clips + "]}";
        return ModelParser.parse(json.getBytes(StandardCharsets.UTF_8)).animations();
    }

    @Test
    void emotesWithMovingClipsGoOnWhileMoving() throws Exception {
        java.util.List<AnimationClip> plain = emote("emote");
        assertEquals(false, AnimationClip.goesOnMoving(plain));

        java.util.List<AnimationClip> moving = emote("emote", "walk", "fly");
        assertEquals(true, AnimationClip.goesOnMoving(moving));
        assertEquals(AnimationClip.Trigger.EMOTE, AnimationClip.emoteClip(moving, AnimationClip.Trigger.IDLE).trigger());
        assertEquals(AnimationClip.Trigger.WALK, AnimationClip.emoteClip(moving, AnimationClip.Trigger.WALK).trigger());
        assertEquals(AnimationClip.Trigger.WALK, AnimationClip.emoteClip(moving, AnimationClip.Trigger.SPRINT).trigger());
        assertEquals(AnimationClip.Trigger.FLY, AnimationClip.emoteClip(moving, AnimationClip.Trigger.FLY).trigger());
        assertEquals(AnimationClip.Trigger.EMOTE, AnimationClip.emoteClip(moving, AnimationClip.Trigger.JUMP).trigger());
    }

    @Test
    void reactionsAreReadAndUnknownOnesIgnored() throws Exception {
        String ok = "\"rotation\":{\"keyframes\":[[0,0,0,0]]}";
        assertEquals(AnimationClip.React.NONE, parse(clip("fly", ok)).animations().get(0).react());
        for (String name : new String[] {"aim", "somersault"}) {
            AnimationClip c = parse(clip("fly", ok).replace("\"length\":4", "\"length\":4,\"react\":\"" + name + "\""))
                .animations().get(0);
            assertEquals(name.equals("aim") ? AnimationClip.React.AIM : AnimationClip.React.NONE, c.react());
        }
    }

    @Test
    void loopsCanRunBackwards() throws Exception {
        AnimationClip loop = parse(clip("idle", "\"rotation\":{\"keyframes\":[[0,0,0,0]]}")).animations().get(0); // 4 s
        assertEquals(3, loop.sampleSigned(-1), 1e-4f);
        assertEquals(3, loop.sampleSigned(-9), 1e-4f);
        assertEquals(1, loop.sampleSigned(5), 1e-4f);
    }
}
