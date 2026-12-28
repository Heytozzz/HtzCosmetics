package com.heytozzz.htzcosmetics.tools;

import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.heytozzz.htzcosmetics.core.model.CosmeticModel;
import com.heytozzz.htzcosmetics.core.model.ModelParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BbAnimationConverterTest {
    private static String keyframe(String channel, double time, String x, String y, String z, String interp) {
        return "{\"channel\":\"" + channel + "\",\"time\":" + time + ",\"interpolation\":\"" + interp + "\","
            + "\"data_points\":[{\"x\":" + x + ",\"y\":" + y + ",\"z\":" + z + "}]}";
    }

    private static String model(String animations) {
        return BbmodelConverterTest.bbmodel(BbmodelConverterTest.cube("c1", "-4,36,-4", "4,37,4", ""),
            "{\"name\":\"halo\",\"origin\":[0,36,0],\"uuid\":\"g1\",\"children\":[\"c1\"]}",
            ",\"animations\":[" + animations + "]");
    }

    private static BbmodelConverter.Result convert(String animations) {
        return BbmodelConverter.convert(model(animations).getBytes(StandardCharsets.UTF_8), Anchor.HEAD, "t");
    }

    @Test
    void convertsIdleAndWalkWithModelCoordinates() throws Exception {
        String idle = "{\"name\":\"animation.halo.idle\",\"loop\":\"loop\",\"length\":4,\"animators\":{\"g1\":{\"name\":\"halo\","
            + "\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 4, "0", "\"360\"", "0", "linear") + ","
            + keyframe("rotation", 0, "0", "0", "0", "linear") + ","
            + keyframe("position", 0, "0", "0", "0", "catmullrom") + ","
            + keyframe("position", 2, "0", "1", "0", "catmullrom") + ","
            + keyframe("position", 4, "0", "0", "0", "catmullrom") + "]},"
            + "\"effects\":{\"type\":\"effect\",\"keyframes\":[]}}}";
        String walk = "{\"name\":\"walk\",\"length\":1,\"animators\":{\"g1\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("scale", 0, "1", "1", "1", "step") + "," + keyframe("scale", 0.5, "2", "2", "2", "step") + "]}}}";
        String other = "{\"name\":\"dance\",\"length\":1,\"animators\":{}}";

        BbmodelConverter.Result r = convert(idle + "," + walk + "," + other);
        CosmeticModel m = ModelParser.parse(r.modelJson());
        assertEquals(2, m.animations().size());
        AnimationClip idleClip = m.animations().get(0);
        assertEquals(AnimationClip.Trigger.IDLE, idleClip.trigger());
        assertEquals(4f, idleClip.length());

        float[] out = new float[3];
        idleClip.tracks().get(0).rotation().sample(2, out);
        assertArrayEquals(new float[]{0, -180, 0}, out, 1e-3f);    // y flipped like the static model
        idleClip.tracks().get(0).position().sample(2, out);
        assertArrayEquals(new float[]{0, -1, 0}, out, 1e-3f);      // up in Blockbench = negative Y in Minecraft

        assertEquals(AnimationClip.Trigger.WALK, m.animations().get(1).trigger());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("dance")));
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("effect")));
    }

    @Test
    void rejectsMolangEverywhere() {
        for (String expr : new String[]{"\"math.sin(query.anim_time*90)*10\"", "\"q.life_time\"", "\"1+1\"",
            "\"v.x = 5; return v.x;\"", "\"NaN\"", "\"1e999\""}) {
            String anim = "{\"name\":\"idle\",\"length\":1,\"animators\":{\"g1\":{\"type\":\"bone\",\"keyframes\":["
                + keyframe("rotation", 0, "0", expr, "0", "linear") + "]}}}";
            ToolException e = assertThrows(ToolException.class, () -> convert(anim), expr);
            assertTrue(e.getMessage().contains("Molang"), e.getMessage());
        }
    }

    @Test
    void modelsWithoutAnimationsHaveNoAnimationsBlock() {
        BbmodelConverter.Result r = convert("");
        assertFalse(new String(r.modelJson(), StandardCharsets.US_ASCII).contains("animations"));
    }

    @Test
    void keepsLoopModeAndKnowsEverySituation() throws Exception {
        String body = ",\"length\":1,\"animators\":{\"g1\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 0, "0", "0", "0", "linear") + "]}}}";
        String anims = "{\"name\":\"animation.x.idle\",\"loop\":\"loop\"" + body
            + ",{\"name\":\"jump\",\"loop\":\"once\"" + body
            + ",{\"name\":\"elytra\",\"loop\":\"hold\"" + body
            + ",{\"name\":\"running\",\"loop\":\"loop\"" + body
            + ",{\"name\":\"swim\"" + body + ",{\"name\":\"flying\"" + body + ",{\"name\":\"ride\"" + body;
        BbmodelConverter.Result r = convert(anims);
        CosmeticModel m = ModelParser.parse(r.modelJson());
        assertEquals(7, m.animations().size());
        java.util.Map<AnimationClip.Trigger, AnimationClip.Loop> loops = new java.util.EnumMap<>(AnimationClip.Trigger.class);
        for (AnimationClip c : m.animations()) loops.put(c.trigger(), c.loop());
        assertEquals(AnimationClip.Loop.LOOP, loops.get(AnimationClip.Trigger.IDLE));
        assertEquals(AnimationClip.Loop.ONCE, loops.get(AnimationClip.Trigger.JUMP));
        assertEquals(AnimationClip.Loop.HOLD, loops.get(AnimationClip.Trigger.GLIDE));
        assertEquals(AnimationClip.Loop.LOOP, loops.get(AnimationClip.Trigger.SPRINT));
        assertTrue(loops.containsKey(AnimationClip.Trigger.SWIM) && loops.containsKey(AnimationClip.Trigger.FLY)
            && loops.containsKey(AnimationClip.Trigger.RIDE));
        assertTrue(r.warnings().stream().noneMatch(w -> w.contains("loop")), r.warnings().toString());
    }

    @Test
    void rejectsDuplicateTriggersAndTooLong() {
        String a = "{\"name\":\"idle\",\"length\":1,\"animators\":{\"g1\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 0, "0", "0", "0", "linear") + "]}}}";
        assertThrows(ToolException.class, () -> convert(a + "," + a));
        String longAnim = a.replace("\"length\":1", "\"length\":500");
        assertThrows(ToolException.class, () -> convert(longAnim));
    }

    private static final String PLAYER_OUTLINER = "{\"name\":\"player\",\"origin\":[0,0,0],\"uuid\":\"p0\",\"children\":["
        + "{\"name\":\"player_head\",\"origin\":[0,24,0],\"uuid\":\"p1\",\"children\":[]},"
        + "{\"name\":\"player_right_arm\",\"origin\":[5,22,0],\"uuid\":\"p2\",\"children\":[\"skin\","
        + "{\"name\":\"katana\",\"origin\":[6,12,0],\"uuid\":\"g2\",\"children\":[\"c1\"]}]}]}";

    private static String playerModel(String animations) {
        return BbmodelConverterTest.bbmodel(BbmodelConverterTest.cube("c1", "5,4,-1", "7,14,1", "") + ","
                + BbmodelConverterTest.cube("skin", "4,12,-2", "8,24,2", ""), PLAYER_OUTLINER,
            ",\"animations\":[" + animations + "]");
    }

    @Test
    void playerGroupsMoveThePlayerAndCarryWhatIsInside() throws Exception {
        String anim = "{\"name\":\"crouch\",\"length\":1,\"animators\":{"
            + "\"p2\":{\"type\":\"bone\",\"keyframes\":[" + keyframe("rotation", 0, "0", "0", "0", "linear") + ","
            + keyframe("rotation", 1, "-60", "0", "0", "linear") + "]},"
            + "\"p0\":{\"type\":\"bone\",\"keyframes\":[" + keyframe("position", 0, "0", "-2", "0", "linear") + "]},"
            + "\"g2\":{\"type\":\"bone\",\"keyframes\":[" + keyframe("position", 1, "0", "3", "0", "linear") + "]}}}";
        BbmodelConverter.Result r = BbmodelConverter.convert(playerModel(anim).getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.SHOULDER, Anchor.BODY, "t");
        CosmeticModel m = ModelParser.parse(r.modelJson());
        assertEquals(1, m.bones().size(), "only the katana: the skin cube and the player groups are not part of it");
        assertEquals("katana", m.bones().get(0).name());
        assertEquals(Anchor.RIGHT_ARM, m.bones().get(0).anchor());
        assertArrayEquals(new double[]{-1, 10, 0}, m.bones().get(0).pivot(), 1e-9);
        AnimationClip clip = m.animations().get(0);
        assertEquals(AnimationClip.Trigger.SNEAK, clip.trigger());
        assertEquals(1, clip.tracks().size());
        assertEquals(2, clip.player().size());
        float[] v = new float[3];
        AnimationClip.PlayerTrack arm = clip.player().stream()
            .filter(t -> t.part() == com.heytozzz.htzcosmetics.core.model.PlayerPart.RIGHT_ARM).findFirst().orElseThrow();
        arm.rotation().sample(1, v);
        assertEquals(60, v[0], 1e-4); // Blockbench -> Minecraft model space, like cosmetic bones
        AnimationClip.PlayerTrack root = clip.player().stream()
            .filter(t -> t.part() == com.heytozzz.htzcosmetics.core.model.PlayerPart.ROOT).findFirst().orElseThrow();
        root.position().sample(0, v);
        assertEquals(2, v[1], 1e-4);

        // A waist cosmetic cannot put things on the arm.
        assertThrows(ToolException.class, () -> BbmodelConverter.convert(playerModel(anim).getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.WAIST, Anchor.BODY, "t"));
    }

    @Test
    void anEmotePlaysOneAnimationAndMayDrawNothing() throws Exception {
        String head = ",\"length\":2,\"loop\":\"once\",\"animators\":{\"p1\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 0, "0", "0", "0", "linear") + "," + keyframe("rotation", 2, "20", "0", "0", "linear") + "]}}}";
        String bb = BbmodelConverterTest.bbmodel("", "{\"name\":\"player\",\"origin\":[0,0,0],\"uuid\":\"p0\","
            + "\"children\":[{\"name\":\"player_head\",\"origin\":[0,24,0],\"uuid\":\"p1\",\"children\":[]}]}",
            ",\"animations\":[{\"name\":\"nod\"" + head + ",{\"name\":\"emote\"" + head + "]");
        BbmodelConverter.Result r = BbmodelConverter.convert(bb.getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.EMOTE, Anchor.BODY, "t");
        CosmeticModel m = ModelParser.parse(r.modelJson());
        assertEquals(0, m.cubeCount());
        assertEquals(1, m.animations().size());
        assertEquals(AnimationClip.Trigger.EMOTE, m.animations().get(0).trigger());
        assertEquals(AnimationClip.Loop.ONCE, m.animations().get(0).loop());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("nod")), r.warnings().toString());

        String still = BbmodelConverterTest.bbmodel("", "{\"name\":\"player\",\"uuid\":\"p0\",\"children\":[]}", "");
        assertThrows(ToolException.class, () -> BbmodelConverter.convert(still.getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.EMOTE, Anchor.BODY, "t"), "an emote without animation");
    }

    @Test
    void bodyPartsMayCarryOthers() throws Exception {
        String head = ",\"length\":1,\"animators\":{\"b\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 0, "20", "0", "0", "linear") + "]}}}";
        String bb = BbmodelConverterTest.bbmodel("", "{\"name\":\"player\",\"origin\":[0,0,0],\"uuid\":\"p\",\"children\":["
            + "{\"name\":\"player_body\",\"origin\":[0,12,0],\"uuid\":\"b\",\"children\":["
            + "{\"name\":\"player_head\",\"origin\":[0,24,0],\"uuid\":\"h\",\"children\":[]}]}]}",
            ",\"animations\":[{\"name\":\"emote\"" + head + "]");
        CosmeticModel m = ModelParser.parse(BbmodelConverter.convert(bb.getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.EMOTE, Anchor.BODY, "t").modelJson());
        com.heytozzz.htzcosmetics.core.model.PlayerRig rig = m.animations().get(0).rig();
        int body = com.heytozzz.htzcosmetics.core.model.PlayerPart.BODY.ordinal();
        int headPart = com.heytozzz.htzcosmetics.core.model.PlayerPart.HEAD.ordinal();
        assertEquals(body, rig.parents()[headPart]);
        assertEquals(12, rig.pivots()[body][1], 1e-6); // the waist, in Minecraft model space
        assertEquals(0, rig.pivots()[headPart][1], 1e-6);
    }

    @Test
    void emotesKeepTheAnimationsForMoving() throws Exception {
        String head = ",\"length\":1,\"animators\":{\"p1\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 0, "20", "0", "0", "linear") + "]}}}";
        StringBuilder all = new StringBuilder();
        for (String name : new String[] {"emote", "walk", "animation.x.fly", "idle", "nod"}) {
            all.append(all.isEmpty() ? "" : ",").append("{\"name\":\"").append(name).append("\"").append(head);
        }
        String bb = BbmodelConverterTest.bbmodel("", "{\"name\":\"player\",\"origin\":[0,0,0],\"uuid\":\"p0\","
            + "\"children\":[{\"name\":\"player_head\",\"origin\":[0,24,0],\"uuid\":\"p1\",\"children\":[]}]}",
            ",\"animations\":[" + all + "]");
        BbmodelConverter.Result r = BbmodelConverter.convert(bb.getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.EMOTE, Anchor.BODY, "t");
        CosmeticModel m = ModelParser.parse(r.modelJson());
        assertEquals(java.util.List.of(AnimationClip.Trigger.EMOTE, AnimationClip.Trigger.WALK, AnimationClip.Trigger.FLY),
            m.animations().stream().map(AnimationClip::trigger).toList());
        assertTrue(AnimationClip.goesOnMoving(m.animations()));
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("nod")), r.warnings().toString());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("idle")), r.warnings().toString());
    }

    @Test
    void reactionsComeFromTheAnimationName() throws Exception {
        String head = ",\"length\":1,\"animators\":{\"p1\":{\"type\":\"bone\",\"keyframes\":["
            + keyframe("rotation", 0, "20", "0", "0", "linear") + "]}}}";
        StringBuilder all = new StringBuilder();
        for (String name : new String[] {"emote", "walk+lean", "Fly + Aim", "jump+spin"}) {
            all.append(all.isEmpty() ? "" : ",").append("{\"name\":\"").append(name).append("\"").append(head);
        }
        String bb = BbmodelConverterTest.bbmodel("", "{\"name\":\"player\",\"origin\":[0,0,0],\"uuid\":\"p0\","
            + "\"children\":[{\"name\":\"player_head\",\"origin\":[0,24,0],\"uuid\":\"p1\",\"children\":[]}]}",
            ",\"animations\":[" + all + "]");
        BbmodelConverter.Result r = BbmodelConverter.convert(bb.getBytes(StandardCharsets.UTF_8),
            com.heytozzz.htzcosmetics.core.manifest.Category.EMOTE, Anchor.BODY, "t");
        assertEquals(java.util.List.of(AnimationClip.React.NONE, AnimationClip.React.LEAN, AnimationClip.React.AIM,
            AnimationClip.React.NONE), ModelParser.parse(r.modelJson()).animations().stream().map(AnimationClip::react).toList());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("+spin")), r.warnings().toString());
    }
}
