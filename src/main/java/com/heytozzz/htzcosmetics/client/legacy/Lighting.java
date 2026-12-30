package com.heytozzz.htzcosmetics.client.legacy;

/** The menu lights the mod uses, by their newer names. */
public final class Lighting {
    private Lighting() {
    }

    public enum Entry {
        ITEMS_3D, PLAYER_SKIN;

        public void setup() {
            if (this == ITEMS_3D) com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
            //? if >=1.21 {
            else com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
            //?} else {
            /*// 1.20.1 draws the inventory player with the depth turned around, so its first light comes from the other side.
            else com.mojang.blaze3d.systems.RenderSystem.setShaderLights(
                new org.joml.Vector3f(0.2F, -1.0F, 1.0F).normalize(), new org.joml.Vector3f(-0.2F, -1.0F, 0.0F).normalize());
            *///?}
        }
    }
}
