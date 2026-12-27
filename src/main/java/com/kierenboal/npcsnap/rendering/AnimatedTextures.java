package com.kierenboal.npcsnap.rendering;

import net.runelite.api.*;
import static net.runelite.api.gameval.ItemID.*;
import net.runelite.api.kit.KitType;

@lombok.experimental.UtilityClass
public class AnimatedTextures {
    private final float SCROLL_PER_SECOND = -0.25f;
    private final int[] CAPES = {
        TZHAAR_CAPE_FIRE, TZHAAR_CAPE_FIRE_DUMMY,
        TZHAAR_CAPE_FIRE_TROUVER, TZHAAR_CAPE_FIRE_BROKEN,
        INFERNAL_CAPE, INFERNAL_CAPE_DUMMY,
        INFERNAL_CAPE_TROUVER, INFERNAL_CAPE_BROKEN,
        BR_INFERNAL_CAPE
    };

    public int findAnimatedTextureId(Actor actor){
        if(!(actor instanceof Player)) return -1;

        var composition = ((Player) actor).getPlayerComposition();
        if(composition == null) return -1;

        int cape = animatedCape(composition.getEquipmentId(KitType.CAPE));
        if(cape != -1) return cape;
        int[] equipment = composition.getEquipmentIds();
        if(equipment != null) for(int id : equipment){
            cape = animatedCape(id);
            if(cape != -1) return cape;
        }
        return -1;
    }

    private int animatedCape(int id){
        if(id >= PlayerComposition.ITEM_OFFSET) id -= PlayerComposition.ITEM_OFFSET;
        return isAnimatedTextureId(id) ? id : -1;
    }

    public boolean isAnimatedTextureId(int id){
        for(int cape : CAPES) if(cape == id) return true;
        return false;
    }

    public float vOffset(long now, Texture texture){
        int speed = texture == null ? 1 : Math.max(1, texture.getAnimationSpeed());
        return (float)SpriteGeometry.wrapUnit(now/1000d*SCROLL_PER_SECOND*speed);
    }

    public int offsetStateHash(int textureId, long now){
        return isAnimatedTextureId(textureId) ? Float.floatToIntBits(vOffset(now, null)) : 0;
    }
}
